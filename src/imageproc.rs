//! Turning photos into printable black ink, rebuilt from the original's native
//! image code (libXBitmap.so / libQYAI_SDK.so, see MECHANICS.md for addresses):
//!
//! * Rasterung (photo mode 0, default): white background, scale, sharpen
//!   [0 -1 0; -1 5 -1; 0 -1 0], grey (BT.601), auto contrast (0.05 % clip), white
//!   cleanup with levels, light noise (±15) and Jarvis-Judice-Ninke dithering /48.
//! * Graustufen (mode 1): grey only; the printer step dithers it later.
//! * Strichzeichnung (mode 2): adaptive Gaussian threshold (block 61, C 20) AND a
//!   sharpened grey cut at 120.
//! * Schwarz-Weiß: grey > threshold (default 127) is white.
//!
//! Brightness, contrast and invert are extra controls of this rebuild (0 = off).

use crate::model::{ImageProps, ImgMode};
use image::RgbaImage;

/// OpenCV-style integer RGB→grey (weights 0.299, 0.587, 0.114 in 14-bit fixed point).
fn grey(r: u8, g: u8, b: u8) -> u8 {
    ((r as u32 * 4899 + g as u32 * 9617 + b as u32 * 1868 + 8192) >> 14).min(255) as u8
}

fn reflect101(i: i32, n: i32) -> usize {
    if n == 1 {
        return 0;
    }
    let mut i = i;
    while i < 0 || i >= n {
        if i < 0 {
            i = -i;
        }
        if i >= n {
            i = 2 * n - 2 - i;
        }
    }
    i as usize
}

/// 3x3 sharpen [0 -1 0; -1 5 -1; 0 -1 0] on one channel, saturated.
fn sharpen(src: &[u8], w: usize, h: usize) -> Vec<u8> {
    let mut out = vec![0u8; w * h];
    let at = |x: i32, y: i32| src[reflect101(y, h as i32) * w + reflect101(x, w as i32)] as i32;
    for y in 0..h as i32 {
        for x in 0..w as i32 {
            let v = 5 * at(x, y) - at(x - 1, y) - at(x + 1, y) - at(x, y - 1) - at(x, y + 1);
            out[y as usize * w + x as usize] = v.clamp(0, 255) as u8;
        }
    }
    out
}

fn gaussian_kernel(ksize: usize, sigma: f64) -> Vec<f64> {
    let r = (ksize / 2) as i32;
    let mut k: Vec<f64> = (-r..=r).map(|i| (-(i * i) as f64 / (2.0 * sigma * sigma)).exp()).collect();
    let s: f64 = k.iter().sum();
    for v in &mut k {
        *v /= s;
    }
    k
}

/// Separable Gaussian blur; `replicate` picks the border rule.
fn gaussian_blur(src: &[u8], w: usize, h: usize, ksize: usize, sigma: f64, replicate: bool) -> Vec<u8> {
    let k = gaussian_kernel(ksize, sigma);
    let r = (ksize / 2) as i32;
    let idx = |i: i32, n: i32| -> usize {
        if replicate {
            i.clamp(0, n - 1) as usize
        } else {
            reflect101(i, n)
        }
    };
    let mut tmp = vec![0f64; w * h];
    for y in 0..h {
        for x in 0..w as i32 {
            let mut s = 0.0;
            for (j, kv) in k.iter().enumerate() {
                s += kv * src[y * w + idx(x + j as i32 - r, w as i32)] as f64;
            }
            tmp[y * w + x as usize] = s;
        }
    }
    let mut out = vec![0u8; w * h];
    for y in 0..h as i32 {
        for x in 0..w {
            let mut s = 0.0;
            for (j, kv) in k.iter().enumerate() {
                s += kv * tmp[idx(y + j as i32 - r, h as i32) * w + x];
            }
            out[y as usize * w + x] = s.round().clamp(0.0, 255.0) as u8;
        }
    }
    out
}

/// AutoContrast: cut 0.05 % of pixels at each end of the histogram and stretch.
fn auto_contrast(g: &mut [u8]) {
    let total = g.len() as i64;
    let mut hist = [0i64; 256];
    for v in g.iter() {
        hist[*v as usize] += 1;
    }
    let mut cum = [0i64; 256];
    let mut s = 0;
    for i in 0..256 {
        s += hist[i];
        cum[i] = s;
    }
    let clip = ((total as f64) * 0.05 / 100.0) as i64;
    let low = (0..256).find(|i| cum[*i] > clip).unwrap_or(0) as i64;
    let mut high: i64 = -1;
    for k in (0..256).rev() {
        if cum[k] < total - clip {
            high = k as i64;
            break;
        }
    }
    let range = if high < 0 { 255 - low } else { high - low };
    if range <= 0 {
        return;
    }
    let scale = 255.0 / range as f32;
    let offset = -(low as f32) * scale;
    if offset <= -300.0 {
        return;
    }
    for v in g.iter_mut() {
        *v = (*v as f32 * scale + offset).round().clamp(0.0, 255.0) as u8;
    }
}

/// SetColorLevel(in_low, gamma, in_high) with output 0..255.
fn levels(g: &mut [u8], in_low: i32, gamma: f32, in_high: i32) {
    let gamma = gamma.clamp(0.01, 9.99) as f64;
    let in_high = in_high.min(255);
    let in_low = in_low.max(0).min(in_high - 2);
    let span = in_high - in_low;
    let mut lut = [0u8; 256];
    for (i, slot) in lut.iter_mut().enumerate() {
        let x = if span != 0 { ((i as i32 - in_low) * 255 / span).clamp(0, 255) } else { 0 };
        let y = ((x as f64 / 255.0).powf(1.0 / gamma) * 255.0) as i32;
        *slot = (255 * y / 255).clamp(0, 255) as u8;
    }
    for v in g.iter_mut() {
        *v = lut[*v as usize];
    }
}

/// AddRandomNoise(15): uniform ±strength on pixels up to 240. The original
/// seeds from /dev/urandom; a fixed seed keeps the preview steady.
fn add_noise(g: &mut [u8], strength: f32) {
    let mut s: u32 = 0x9e37_79b9;
    for v in g.iter_mut() {
        if *v as f32 <= 240.0 {
            s ^= s << 13;
            s ^= s >> 17;
            s ^= s << 5;
            let r = s as f32 / u32::MAX as f32;
            let n = (-strength + r * 2.0 * strength).clamp(-strength, strength);
            *v = (*v as f32 + n).round().clamp(0.0, 255.0) as u8;
        }
    }
}

/// Core::FSDither(img, 1 bit, kernel 1): Jarvis-Judice-Ninke /48. Pixels with
/// v >= 128 become white. Like the original, no error is passed on from the
/// first column, the last two columns or the last two rows.
fn jjn_dither(g: &mut [u8], w: usize, h: usize) {
    const K: [(i32, i32, i32); 12] = [
        (1, 0, 7),
        (2, 0, 5),
        (-2, 1, 3),
        (-1, 1, 5),
        (0, 1, 7),
        (1, 1, 5),
        (2, 1, 3),
        (-2, 2, 1),
        (-1, 2, 3),
        (0, 2, 5),
        (1, 2, 3),
        (2, 2, 1),
    ];
    for y in 0..h {
        for x in 0..w {
            let i = y * w + x;
            let old = g[i] as i32;
            let q = (old >> 7) * 255;
            g[i] = q as u8;
            if x == 0 || x + 2 >= w || y + 2 >= h {
                continue;
            }
            let err = old - q;
            for (dx, dy, k) in K.iter() {
                let nx = x as i32 + dx;
                let ny = y as i32 + dy;
                if nx < 0 || nx >= w as i32 || ny >= h as i32 {
                    continue;
                }
                let j = ny as usize * w + nx as usize;
                g[j] = (g[j] as i32 + err * k / 48).clamp(0, 255) as u8;
            }
        }
    }
}

/// The printer step (libXBitmap 0xdd44): Stucki /42, black when v <= 128,
/// errors in whole numbers clamped to 0..255. Returns ink (255 = black).
pub fn stucki_print(g: &mut [u8], w: usize, h: usize) -> Vec<u8> {
    const K: [(i32, i32, i32); 12] = [
        (1, 0, 8),
        (2, 0, 4),
        (-2, 1, 2),
        (-1, 1, 4),
        (0, 1, 8),
        (1, 1, 4),
        (2, 1, 2),
        (-2, 2, 1),
        (-1, 2, 2),
        (0, 2, 4),
        (1, 2, 2),
        (2, 2, 1),
    ];
    let mut out = vec![0u8; w * h];
    for y in 0..h {
        for x in 0..w {
            let i = y * w + x;
            let v = g[i] as i32;
            let black = v < 0x81;
            out[i] = if black { 255 } else { 0 };
            let err = if black { v } else { v - 255 };
            for (dx, dy, k) in K.iter() {
                let nx = x as i32 + dx;
                let ny = y as i32 + dy;
                if nx < 0 || nx >= w as i32 || ny >= h as i32 {
                    continue;
                }
                let j = ny as usize * w + nx as usize;
                g[j] = (g[j] as i32 + err * k / 42).clamp(0, 255) as u8;
            }
        }
    }
    out
}

/// Line art (ThinLine_Threshold): white only where both the adaptive Gaussian
/// threshold (block 61, C = 20) and the sharpened grey cut at 120 are white.
fn thin_line(g: &[u8], w: usize, h: usize) -> Vec<u8> {
    let sigma = 0.3 * ((61.0 - 1.0) * 0.5 - 1.0) + 0.8;
    let mean = gaussian_blur(g, w, h, 61, sigma, true);
    let sharp = sharpen(g, w, h);
    (0..w * h)
        .map(|i| {
            let adaptive_white = g[i] as i32 - mean[i] as i32 > -20;
            let sharp_white = sharp[i] > 120;
            if adaptive_white && sharp_white {
                0
            } else {
                255
            }
        })
        .collect()
}

/// The full "Rasterung" path (nDitheringWithResize → ImageEnhance, level 2).
fn enhance_and_dither(g: &mut Vec<u8>, w: usize, h: usize) {
    auto_contrast(g);
    let white_mask: Vec<u8> = g.iter().map(|v| if *v >= 250 { 255 } else { 0 }).collect();
    let white_share = white_mask.iter().filter(|v| **v != 0).count() as f64 / (w * h) as f64;
    if white_share > 0.6 {
        levels(g, 0, 0.5, 255);
        *g = sharpen(g, w, h);
    }
    add_noise(g, 15.0);
    let ksize = ((3.0f64 * 3.0 * 2.0 + 1.0).round() as usize) | 1;
    let alpha = gaussian_blur(&white_mask, w, h, ksize, 3.0, false);
    let mut lev = g.clone();
    levels(&mut lev, 0, 1.0, 240);
    for i in 0..g.len() {
        let a = alpha[i] as f32 / 255.0;
        let v = (1.0 - a) * (g[i] as f32 / 255.0) + a * (lev[i] as f32 / 255.0);
        g[i] = (v.clamp(0.0, 1.0) * 255.0).round() as u8;
    }
    jjn_dither(g, w, h);
}

/// Result: ink coverage 0..255 (255 = black), `w * h` values.
pub fn process(src: &RgbaImage, w: usize, h: usize, p: &ImageProps) -> Vec<u8> {
    let mut ink = vec![0u8; w * h];
    if w == 0 || h == 0 || src.width() == 0 || src.height() == 0 {
        return ink;
    }
    let (tw, th) = if p.keep_aspect {
        let s = (w as f32 / src.width() as f32).min(h as f32 / src.height() as f32);
        (
            ((src.width() as f32 * s).round() as usize).clamp(1, w),
            ((src.height() as f32 * s).round() as usize).clamp(1, h),
        )
    } else {
        (w, h)
    };
    let ox = (w - tw) / 2;
    let oy = (h - th) / 2;
    let scaled = image::imageops::resize(src, tw as u32, th as u32, image::imageops::FilterType::Triangle);

    // White background under transparent parts (addWhiteBackground), per channel.
    let n = tw * th;
    let mut ch = [vec![0u8; n], vec![0u8; n], vec![0u8; n]];
    for (i, px) in scaled.pixels().enumerate() {
        let [r, gr, b, a] = px.0;
        let a = a as f32 / 255.0;
        for (c, v) in [r, gr, b].iter().enumerate() {
            ch[c][i] = (*v as f32 * a + 255.0 * (1.0 - a)).round() as u8;
        }
    }
    if p.mode == ImgMode::Dither {
        for c in ch.iter_mut() {
            *c = sharpen(c, tw, th);
        }
    }
    let mut g: Vec<u8> = (0..n).map(|i| grey(ch[0][i], ch[1][i], ch[2][i])).collect();

    // Extra controls of this rebuild.
    if p.brightness != 0.0 || p.contrast != 0.0 || p.invert {
        let contrast = p.contrast.clamp(-100.0, 100.0) * 2.55;
        let factor = (259.0 * (contrast + 255.0)) / (255.0 * (259.0 - contrast));
        for v in g.iter_mut() {
            let mut f = *v as f32 + p.brightness.clamp(-100.0, 100.0) * 2.55;
            f = factor * (f - 128.0) + 128.0;
            f = f.clamp(0.0, 255.0);
            if p.invert {
                f = 255.0 - f;
            }
            *v = f.round() as u8;
        }
    }

    let out: Vec<u8> = match p.mode {
        ImgMode::Gray => g.iter().map(|v| 255 - *v).collect(),
        ImgMode::Threshold => g.iter().map(|v| if *v > p.threshold { 0 } else { 255 }).collect(),
        ImgMode::Sketch => thin_line(&g, tw, th),
        ImgMode::Dither => {
            enhance_and_dither(&mut g, tw, th);
            g.iter().map(|v| 255 - *v).collect()
        }
    };
    for y in 0..th {
        for x in 0..tw {
            ink[(y + oy) * w + x + ox] = out[y * tw + x];
        }
    }
    ink
}

/// A built-in sample picture (a lit ball on a soft gradient) for the
/// "Beispielbild" placeholder, so the conversion can be seen without a photo.
pub fn sample_picture() -> RgbaImage {
    let n = 240u32;
    let mut img = RgbaImage::new(n, n);
    for y in 0..n {
        for x in 0..n {
            let fx = x as f32 / n as f32;
            let fy = y as f32 / n as f32;
            let bg = 235.0 - fy * 90.0;
            let dx = fx - 0.5;
            let dy = fy - 0.47;
            let d = (dx * dx + dy * dy).sqrt();
            let v = if d < 0.33 {
                let lx = fx - 0.38;
                let ly = fy - 0.35;
                let l = (lx * lx + ly * ly).sqrt();
                (250.0 - l * 420.0).clamp(25.0, 250.0)
            } else {
                let sx = (fx - 0.55) / 0.36;
                let sy = (fy - 0.86) / 0.07;
                let s = sx * sx + sy * sy;
                if s < 1.0 {
                    bg * (0.45 + 0.55 * s)
                } else {
                    bg
                }
            };
            let c = v as u8;
            img.put_pixel(x, y, image::Rgba([c, c, c, 255]));
        }
    }
    img
}
