//! Own barcode encoders: Code 128 (sets B and C), Code 39, EAN-13, EAN-8,
//! UPC-A and Interleaved 2 of 5. Output is a row of modules (true = bar).

use crate::model::BarFormat;

pub struct Code {
    pub modules: Vec<bool>,
    /// Modules that belong to EAN/UPC guard bars (drawn longer).
    pub guard: Vec<bool>,
    /// Human readable text.
    pub text: String,
    /// EAN/UPC: text pieces placed between the guard bars
    /// (start module, end module, text). Empty = one centred line.
    pub segments: Vec<(usize, usize, String)>,
}

fn digit_str(d: &[u32]) -> String {
    d.iter().map(|v| char::from_digit(*v, 10).unwrap_or('0')).collect()
}

/// Quiet modules left of an EAN-13 / UPC-A symbol that hold the leading digit.
const LEAD: usize = 7;

/// Code 128 bar/space widths for values 0..=105, then the stop pattern.
const C128: [&str; 107] = [
    "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212",
    "221213", "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221",
    "223211", "221132", "221231", "213212", "223112", "312131", "311222", "321122", "321221",
    "312212", "322112", "322211", "212123", "212321", "232121", "111323", "131123", "131321",
    "112313", "132113", "132311", "211313", "231113", "231311", "112133", "112331", "132131",
    "113123", "113321", "133121", "313121", "211331", "231131", "213113", "213311", "213131",
    "311123", "311321", "331121", "312113", "312311", "332111", "314111", "221411", "431111",
    "111224", "111422", "121124", "121421", "141122", "141221", "112214", "112412", "122114",
    "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111", "111242",
    "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
    "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311",
    "113141", "114131", "311141", "411131", "211412", "211214", "211232", "2331112",
];

const EAN_L: [&str; 10] = [
    "0001101", "0011001", "0010011", "0111101", "0100011", "0110001", "0101111", "0111011",
    "0110111", "0001011",
];
const EAN_G: [&str; 10] = [
    "0100111", "0110011", "0011011", "0100001", "0011101", "0111001", "0000101", "0010001",
    "0001001", "0010111",
];
const EAN_R: [&str; 10] = [
    "1110010", "1100110", "1101100", "1000010", "1011100", "1001110", "1010000", "1000100",
    "1001000", "1110100",
];
const EAN_PARITY: [&str; 10] = [
    "LLLLLL", "LLGLGG", "LLGGLG", "LLGGGL", "LGLLGG", "LGGLLG", "LGGGLL", "LGLGLG", "LGLGGL",
    "LGGLGL",
];

const C39_CHARS: &str = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. *$/+%";
const C39: [&str; 44] = [
    "nnnwwnwnn", "wnnwnnnnw", "nnwwnnnnw", "wnwwnnnnn", "nnnwwnnnw", "wnnwwnnnn", "nnwwwnnnn",
    "nnnwnnwnw", "wnnwnnwnn", "nnwwnnwnn", "wnnnnwnnw", "nnwnnwnnw", "wnwnnwnnn", "nnnnwwnnw",
    "wnnnwwnnn", "nnwnwwnnn", "nnnnnwwnw", "wnnnnwwnn", "nnwnnwwnn", "nnnnwwwnn", "wnnnnnnww",
    "nnwnnnnww", "wnwnnnnwn", "nnnnwnnww", "wnnnwnnwn", "nnwnwnnwn", "nnnnnnwww", "wnnnnnwwn",
    "nnwnnnwwn", "nnnnwnwwn", "wwnnnnnnw", "nwwnnnnnw", "wwwnnnnnn", "nwnnwnnnw", "wwnnwnnnn",
    "nwwnwnnnn", "nwnnnnwnw", "wwnnnnwnn", "nwwnnnwnn", "nwnnwnwnn", "nwnwnwnnn", "nwnwnnnwn",
    "nwnnnwnwn", "nnnwnwnwn",
];

const ITF: [&str; 10] = [
    "nnwwn", "wnnnw", "nwnnw", "wwnnn", "nnwnw", "wnwnn", "nwwnn", "nnnww", "wnnwn", "nwnwn",
];

fn push_widths(out: &mut Vec<bool>, widths: &str) {
    let mut bar = true;
    for ch in widths.chars() {
        let n = ch.to_digit(10).unwrap_or(1);
        for _ in 0..n {
            out.push(bar);
        }
        bar = !bar;
    }
}

fn push_bits(out: &mut Vec<bool>, guard: &mut Vec<bool>, bits: &str, is_guard: bool) {
    for ch in bits.chars() {
        out.push(ch == '1');
        guard.push(is_guard);
    }
}

fn digits(s: &str) -> Result<Vec<u32>, String> {
    s.chars()
        .filter(|c| !c.is_whitespace())
        .map(|c| c.to_digit(10).ok_or_else(|| "Nur Ziffern erlaubt".to_string()))
        .collect()
}

/// GS1 check digit: weights 3,1,3,... from the rightmost data digit.
pub fn gs1_check(d: &[u32]) -> u32 {
    let mut sum = 0;
    for (i, v) in d.iter().rev().enumerate() {
        sum += if i % 2 == 0 { v * 3 } else { *v };
    }
    (10 - sum % 10) % 10
}

fn with_check(s: &str, data_len: usize) -> Result<Vec<u32>, String> {
    let mut d = digits(s)?;
    if d.len() == data_len {
        let c = gs1_check(&d);
        d.push(c);
        Ok(d)
    } else if d.len() == data_len + 1 {
        let c = gs1_check(&d[..data_len]);
        if c != d[data_len] {
            return Err(format!("Prüfziffer falsch (richtig wäre {})", c));
        }
        Ok(d)
    } else {
        Err(format!("Bitte {} Ziffern eingeben", data_len))
    }
}

fn ean13(d: &[u32]) -> Code {
    let mut m = vec![false; LEAD];
    let mut g = vec![false; LEAD];
    push_bits(&mut m, &mut g, "101", true);
    let parity = EAN_PARITY[d[0] as usize].as_bytes();
    for i in 1..7 {
        let v = d[i] as usize;
        let p = if parity[i - 1] == b'L' { EAN_L[v] } else { EAN_G[v] };
        push_bits(&mut m, &mut g, p, false);
    }
    push_bits(&mut m, &mut g, "01010", true);
    for i in 7..13 {
        push_bits(&mut m, &mut g, EAN_R[d[i] as usize], false);
    }
    push_bits(&mut m, &mut g, "101", true);
    let segments = vec![
        (0, LEAD, digit_str(&d[0..1])),
        (LEAD + 3, LEAD + 45, digit_str(&d[1..7])),
        (LEAD + 50, LEAD + 92, digit_str(&d[7..13])),
    ];
    Code { modules: m, guard: g, text: digit_str(d), segments }
}

fn ean8(d: &[u32]) -> Code {
    let mut m = Vec::new();
    let mut g = Vec::new();
    push_bits(&mut m, &mut g, "101", true);
    for i in 0..4 {
        push_bits(&mut m, &mut g, EAN_L[d[i] as usize], false);
    }
    push_bits(&mut m, &mut g, "01010", true);
    for i in 4..8 {
        push_bits(&mut m, &mut g, EAN_R[d[i] as usize], false);
    }
    push_bits(&mut m, &mut g, "101", true);
    let segments = vec![(3, 31, digit_str(&d[0..4])), (36, 64, digit_str(&d[4..8]))];
    Code { modules: m, guard: g, text: digit_str(d), segments }
}

fn code128(s: &str) -> Result<Code, String> {
    if s.is_empty() {
        return Err("Bitte Inhalt eingeben".into());
    }
    let all_digits = s.chars().all(|c| c.is_ascii_digit());
    let mut values: Vec<usize> = Vec::new();
    if all_digits && s.len() >= 4 && s.len() % 2 == 0 {
        values.push(105); // Start C
        let b = s.as_bytes();
        for pair in b.chunks(2) {
            values.push(((pair[0] - b'0') * 10 + (pair[1] - b'0')) as usize);
        }
    } else {
        values.push(104); // Start B
        for c in s.chars() {
            let code = c as u32;
            if !(32..=126).contains(&code) {
                return Err(format!("Zeichen '{}' geht in Code 128 nicht", c));
            }
            values.push((code - 32) as usize);
        }
    }
    let mut sum = values[0];
    for (i, v) in values.iter().enumerate().skip(1) {
        sum += v * i;
    }
    values.push(sum % 103);
    let mut m = Vec::new();
    for v in &values {
        push_widths(&mut m, C128[*v]);
    }
    push_widths(&mut m, C128[106]);
    let n = m.len();
    Ok(Code { modules: m, guard: vec![false; n], text: s.to_string(), segments: Vec::new() })
}

fn code39(s: &str) -> Result<Code, String> {
    let up = s.to_uppercase();
    if up.is_empty() {
        return Err("Bitte Inhalt eingeben".into());
    }
    let mut m = Vec::new();
    let full = format!("*{}*", up);
    for (k, c) in full.chars().enumerate() {
        if c == '*' && k != 0 && k != full.chars().count() - 1 {
            return Err("'*' ist nicht erlaubt".into());
        }
        let idx = C39_CHARS.find(c).ok_or_else(|| format!("Zeichen '{}' geht in Code 39 nicht", c))?;
        let mut bar = true;
        for e in C39[idx].chars() {
            let n = if e == 'w' { 3 } else { 1 };
            for _ in 0..n {
                m.push(bar);
            }
            bar = !bar;
        }
        m.push(false); // gap between characters
    }
    m.pop();
    let n = m.len();
    Ok(Code { modules: m, guard: vec![false; n], text: up, segments: Vec::new() })
}

fn itf(s: &str) -> Result<Code, String> {
    let mut d = digits(s)?;
    if d.is_empty() {
        return Err("Bitte Ziffern eingeben".into());
    }
    if d.len() % 2 == 1 {
        d.insert(0, 0);
    }
    let mut m = Vec::new();
    push_widths(&mut m, "1111");
    for pair in d.chunks(2) {
        let a = ITF[pair[0] as usize].as_bytes();
        let b = ITF[pair[1] as usize].as_bytes();
        for i in 0..5 {
            let wb = if a[i] == b'w' { 3 } else { 1 };
            let ws = if b[i] == b'w' { 3 } else { 1 };
            for _ in 0..wb {
                m.push(true);
            }
            for _ in 0..ws {
                m.push(false);
            }
        }
    }
    push_widths(&mut m, "311");
    let n = m.len();
    let text: String = d.iter().map(|v| char::from_digit(*v, 10).unwrap_or('0')).collect();
    Ok(Code { modules: m, guard: vec![false; n], text, segments: Vec::new() })
}

pub fn encode(format: BarFormat, data: &str) -> Result<Code, String> {
    match format {
        BarFormat::Code128 => code128(data),
        BarFormat::Code39 => code39(data),
        BarFormat::Ean13 => with_check(data, 12).map(|d| ean13(&d)),
        BarFormat::Ean8 => with_check(data, 7).map(|d| ean8(&d)),
        BarFormat::UpcA => with_check(data, 11).map(|d| {
            let mut full = vec![0];
            full.extend_from_slice(&d);
            let mut c = ean13(&full);
            // UPC-A: first and last digit sit outside the bars.
            c.modules.extend(std::iter::repeat(false).take(LEAD));
            c.guard.extend(std::iter::repeat(false).take(LEAD));
            let end = c.modules.len();
            c.segments = vec![
                (0, LEAD, digit_str(&d[0..1])),
                (LEAD + 3, LEAD + 45, digit_str(&d[1..6])),
                (LEAD + 50, LEAD + 92, digit_str(&d[6..11])),
                (end - LEAD, end, digit_str(&d[11..12])),
            ];
            c.text = digit_str(&d);
            c
        }),
        BarFormat::Itf => itf(data),
    }
}
