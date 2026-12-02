//! The label document: a label size in millimetres and a list of elements.
//! Values and defaults come from app/MECHANICS.md.

use serde::{Deserialize, Serialize};

/// Text sizes offered in steps (pt). The original stores a size *index*
/// with default 3 (TextProperty.c, "TextSize" default 3); the pt values of
/// each step are estimated.
pub const SIZE_STEPS: [f32; 16] = [
    6.0, 7.0, 8.0, 10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 24.0, 28.0, 32.0, 36.0, 48.0, 60.0, 72.0,
];
pub const DEFAULT_SIZE_INDEX: usize = 3;

/// Date/time formats for the time element (strftime, plus {WT} = German
/// weekday and {MON} = German month name).
pub const TIME_FORMATS: [&str; 10] = [
    "%d.%m.%Y",
    "%d.%m.%Y %H:%M",
    "%d.%m.%y",
    "%Y-%m-%d",
    "%Y-%m-%d %H:%M",
    "%H:%M",
    "%H:%M:%S",
    "%d. {MON} %Y",
    "{WT}, %d.%m.%Y",
    "%m/%Y",
];

/// Label size presets in millimetres (width, height).
pub const LABEL_PRESETS: [(f32, f32); 10] = [
    (40.0, 12.0),
    (40.0, 14.0),
    (30.0, 15.0),
    (40.0, 30.0),
    (50.0, 30.0),
    (60.0, 40.0),
    (70.0, 30.0),
    (75.0, 50.0),
    (100.0, 50.0),
    (100.0, 150.0),
];

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum Align {
    Left,
    Center,
    Right,
}

#[derive(Clone, Serialize, Deserialize)]
pub struct TextProps {
    pub text: String,
    pub font: String,
    pub size_pt: f32,
    pub bold: bool,
    pub italic: bool,
    pub underline: bool,
    pub strike: bool,
    pub align: Align,
    /// Extra space between characters in mm (original default 0.3).
    pub letter_spacing: f32,
    /// Line spacing factor (original default 1.0).
    pub line_spacing: f32,
    #[serde(default)]
    pub invert: bool,
}

impl TextProps {
    pub fn new(text: &str, font: &str) -> Self {
        TextProps {
            text: text.to_string(),
            font: font.to_string(),
            size_pt: SIZE_STEPS[DEFAULT_SIZE_INDEX],
            bold: false,
            italic: false,
            underline: false,
            strike: false,
            align: Align::Left,
            letter_spacing: 0.3,
            line_spacing: 1.0,
            invert: false,
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct TimeProps {
    pub prefix: String,
    pub format: String,
    /// true: always the current time when shown/printed; false: fixed date.
    pub live: bool,
    /// Fixed date (Unix seconds) when `live` is false.
    pub timestamp: i64,
    /// Days added to the date (e.g. best-before date).
    pub offset_days: i32,
    pub style: TextProps,
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum BarFormat {
    Code128,
    Code39,
    Ean13,
    Ean8,
    UpcA,
    Itf,
}

impl BarFormat {
    pub const ALL: [BarFormat; 6] = [
        BarFormat::Code128,
        BarFormat::Code39,
        BarFormat::Ean13,
        BarFormat::Ean8,
        BarFormat::UpcA,
        BarFormat::Itf,
    ];
    pub fn name(self) -> &'static str {
        match self {
            BarFormat::Code128 => "Code 128",
            BarFormat::Code39 => "Code 39",
            BarFormat::Ean13 => "EAN-13",
            BarFormat::Ean8 => "EAN-8",
            BarFormat::UpcA => "UPC-A",
            BarFormat::Itf => "ITF (2 aus 5)",
        }
    }
    pub fn sample(self) -> &'static str {
        match self {
            BarFormat::Code128 => "ABC-12345",
            BarFormat::Code39 => "CODE39",
            BarFormat::Ean13 => "400638133393",
            BarFormat::Ean8 => "9638507",
            BarFormat::UpcA => "03600029145",
            BarFormat::Itf => "12345678",
        }
    }
    pub fn hint(self) -> &'static str {
        match self {
            BarFormat::Code128 => "Buchstaben, Ziffern und Zeichen",
            BarFormat::Code39 => "A-Z, 0-9 und - . $ / + % Leerzeichen",
            BarFormat::Ean13 => "12 Ziffern (Prüfziffer wird ergänzt)",
            BarFormat::Ean8 => "7 Ziffern (Prüfziffer wird ergänzt)",
            BarFormat::UpcA => "11 Ziffern (Prüfziffer wird ergänzt)",
            BarFormat::Itf => "nur Ziffern",
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum TextPos {
    None,
    Above,
    Below,
}

#[derive(Clone, Serialize, Deserialize)]
pub struct BarcodeProps {
    pub data: String,
    pub format: BarFormat,
    /// Where the readable digits go (original default 2 = below).
    pub text_pos: TextPos,
    /// Longer guard bars on EAN/UPC (original "ShowLongLine" default true).
    pub long_guards: bool,
    pub text_size_pt: f32,
    pub font: String,
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum Ecc {
    L,
    M,
    Q,
    H,
}

impl Ecc {
    pub const ALL: [Ecc; 4] = [Ecc::L, Ecc::M, Ecc::Q, Ecc::H];
    pub fn name(self) -> &'static str {
        match self {
            Ecc::L => "Niedrig (7 %)",
            Ecc::M => "Mittel (15 %)",
            Ecc::Q => "Hoch (25 %)",
            Ecc::H => "Sehr hoch (30 %)",
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct QrProps {
    pub data: String,
    pub ecc: Ecc,
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum IconKind {
    Heart,
    Star,
    House,
    Check,
    Cross,
    Warning,
    Bolt,
    Clock,
    Mail,
    Arrow,
    Pin,
    Drop,
    Snow,
    Sun,
    Moon,
    Cloud,
    Note,
    Cart,
    Leaf,
    Phone,
}

impl IconKind {
    pub const ALL: [IconKind; 20] = [
        IconKind::Heart,
        IconKind::Star,
        IconKind::House,
        IconKind::Check,
        IconKind::Cross,
        IconKind::Warning,
        IconKind::Bolt,
        IconKind::Clock,
        IconKind::Mail,
        IconKind::Arrow,
        IconKind::Pin,
        IconKind::Drop,
        IconKind::Snow,
        IconKind::Sun,
        IconKind::Moon,
        IconKind::Cloud,
        IconKind::Note,
        IconKind::Cart,
        IconKind::Leaf,
        IconKind::Phone,
    ];
    pub fn name(self) -> &'static str {
        match self {
            IconKind::Heart => "Herz",
            IconKind::Star => "Stern",
            IconKind::House => "Haus",
            IconKind::Check => "Haken",
            IconKind::Cross => "Kreuz",
            IconKind::Warning => "Achtung",
            IconKind::Bolt => "Blitz",
            IconKind::Clock => "Uhr",
            IconKind::Mail => "Brief",
            IconKind::Arrow => "Pfeil",
            IconKind::Pin => "Ort",
            IconKind::Drop => "Tropfen",
            IconKind::Snow => "Schnee",
            IconKind::Sun => "Sonne",
            IconKind::Moon => "Mond",
            IconKind::Cloud => "Wolke",
            IconKind::Note => "Musik",
            IconKind::Cart => "Einkauf",
            IconKind::Leaf => "Blatt",
            IconKind::Phone => "Telefon",
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct IconProps {
    pub icon: IconKind,
    pub outline: bool,
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum ShapeKind {
    Rect,
    RoundRect,
    Ellipse,
    Triangle,
    Line,
}

impl ShapeKind {
    pub const ALL: [ShapeKind; 5] = [
        ShapeKind::Rect,
        ShapeKind::RoundRect,
        ShapeKind::Ellipse,
        ShapeKind::Triangle,
        ShapeKind::Line,
    ];
    pub fn name(self) -> &'static str {
        match self {
            ShapeKind::Rect => "Rechteck",
            ShapeKind::RoundRect => "Abgerundetes Rechteck",
            ShapeKind::Ellipse => "Kreis / Ellipse",
            ShapeKind::Triangle => "Dreieck",
            ShapeKind::Line => "Linie",
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum LineStyle {
    Solid,
    Dashed,
    Dotted,
}

impl LineStyle {
    pub const ALL: [LineStyle; 3] = [LineStyle::Solid, LineStyle::Dashed, LineStyle::Dotted];
    pub fn name(self) -> &'static str {
        match self {
            LineStyle::Solid => "Durchgezogen",
            LineStyle::Dashed => "Gestrichelt",
            LineStyle::Dotted => "Gepunktet",
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct ShapeProps {
    pub shape: ShapeKind,
    pub filled: bool,
    pub stroke_mm: f32,
    pub style: LineStyle,
    pub corner_mm: f32,
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum FrameStyle {
    Single,
    Double,
    Rounded,
    Dashed,
    Dotted,
    Corners,
    Ornament,
    Scallop,
}

impl FrameStyle {
    pub const ALL: [FrameStyle; 8] = [
        FrameStyle::Single,
        FrameStyle::Double,
        FrameStyle::Rounded,
        FrameStyle::Dashed,
        FrameStyle::Dotted,
        FrameStyle::Corners,
        FrameStyle::Ornament,
        FrameStyle::Scallop,
    ];
    pub fn name(self) -> &'static str {
        match self {
            FrameStyle::Single => "Einfach",
            FrameStyle::Double => "Doppelt",
            FrameStyle::Rounded => "Abgerundet",
            FrameStyle::Dashed => "Gestrichelt",
            FrameStyle::Dotted => "Gepunktet",
            FrameStyle::Corners => "Ecken",
            FrameStyle::Ornament => "Verziert",
            FrameStyle::Scallop => "Wellenrand",
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct FrameProps {
    pub style: FrameStyle,
    pub stroke_mm: f32,
}

#[derive(Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Debug)]
pub enum ImgMode {
    Dither,
    Threshold,
    Gray,
    Sketch,
}

impl ImgMode {
    /// Order of the original's photo editor (CropAndAdjustActivity.r0:
    /// 0 = dithering, 1 = grey, 2 = line art), then black/white.
    pub const ALL: [ImgMode; 4] = [ImgMode::Dither, ImgMode::Gray, ImgMode::Sketch, ImgMode::Threshold];
    pub fn name(self) -> &'static str {
        match self {
            ImgMode::Dither => "Rasterung (Foto)",
            ImgMode::Threshold => "Schwarz-Weiß",
            ImgMode::Gray => "Graustufen",
            ImgMode::Sketch => "Strichzeichnung",
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct ImageProps {
    /// Empty path = built-in sample picture.
    pub path: String,
    pub mode: ImgMode,
    pub threshold: u8,
    pub brightness: f32,
    pub contrast: f32,
    pub invert: bool,
    /// Keep the picture's proportions (original "FitXY" default false = keep).
    pub keep_aspect: bool,
}

#[derive(Clone, Serialize, Deserialize)]
#[serde(tag = "type")]
pub enum Kind {
    Text(TextProps),
    Time(TimeProps),
    Barcode(BarcodeProps),
    Qr(QrProps),
    Icon(IconProps),
    Shape(ShapeProps),
    Frame(FrameProps),
    Image(ImageProps),
}

impl Kind {
    pub fn name(&self) -> &'static str {
        match self {
            Kind::Text(_) => "Text",
            Kind::Time(_) => "Zeit",
            Kind::Barcode(_) => "Barcode",
            Kind::Qr(_) => "QR-Code",
            Kind::Icon(_) => "Icon",
            Kind::Shape(_) => "Form",
            Kind::Frame(_) => "Rahmen",
            Kind::Image(_) => "Bild",
        }
    }
}

#[derive(Clone, Serialize, Deserialize)]
pub struct Element {
    pub id: u64,
    pub x: f32,
    pub y: f32,
    pub w: f32,
    pub h: f32,
    #[serde(default)]
    pub rotation: f32,
    pub kind: Kind,
}

#[derive(Clone, Serialize, Deserialize)]
pub struct Label {
    pub name: String,
    pub width_mm: f32,
    pub height_mm: f32,
    pub elements: Vec<Element>,
    #[serde(default)]
    pub next_id: u64,
}

impl Label {
    pub fn empty(w: f32, h: f32) -> Self {
        Label { name: "Neues Etikett".into(), width_mm: w, height_mm: h, elements: Vec::new(), next_id: 1 }
    }

    pub fn fix_ids(&mut self) {
        let max = self.elements.iter().map(|e| e.id).max().unwrap_or(0);
        if self.next_id <= max {
            self.next_id = max + 1;
        }
    }

    pub fn push(&mut self, x: f32, y: f32, w: f32, h: f32, kind: Kind) -> u64 {
        let id = self.next_id.max(1);
        self.next_id = id + 1;
        self.elements.push(Element { id, x, y, w, h, rotation: 0.0, kind });
        id
    }

    pub fn find(&self, id: u64) -> Option<&Element> {
        self.elements.iter().find(|e| e.id == id)
    }

    pub fn find_mut(&mut self, id: u64) -> Option<&mut Element> {
        self.elements.iter_mut().find(|e| e.id == id)
    }
}

pub fn now_ts() -> i64 {
    chrono::Local::now().timestamp()
}

pub fn new_text(font: &str, text: &str) -> Kind {
    Kind::Text(TextProps::new(text, font))
}

pub fn new_time(font: &str) -> Kind {
    Kind::Time(TimeProps {
        prefix: String::new(),
        format: TIME_FORMATS[0].to_string(),
        live: true,
        timestamp: now_ts(),
        offset_days: 0,
        style: TextProps::new("", font),
    })
}

pub fn new_barcode(font: &str, format: BarFormat) -> Kind {
    Kind::Barcode(BarcodeProps {
        data: format.sample().to_string(),
        format,
        text_pos: TextPos::Below,
        long_guards: true,
        text_size_pt: 7.0,
        font: font.to_string(),
    })
}

pub fn new_qr(data: &str) -> Kind {
    Kind::Qr(QrProps { data: data.to_string(), ecc: Ecc::M })
}

pub fn new_icon(icon: IconKind) -> Kind {
    Kind::Icon(IconProps { icon, outline: false })
}

pub fn new_shape(shape: ShapeKind) -> Kind {
    Kind::Shape(ShapeProps { shape, filled: false, stroke_mm: 0.4, style: LineStyle::Solid, corner_mm: 2.0 })
}

pub fn new_frame(style: FrameStyle) -> Kind {
    Kind::Frame(FrameProps { style, stroke_mm: 0.5 })
}

pub fn new_image(path: &str) -> Kind {
    Kind::Image(ImageProps {
        path: path.to_string(),
        mode: ImgMode::Dither,
        // XBitmapUtil.threshold(): const/16 0x7f
        threshold: 127,
        brightness: 0.0,
        contrast: 0.0,
        invert: false,
        keep_aspect: true,
    })
}

fn text_with(font: &str, text: &str, size: f32, bold: bool, align: Align) -> Kind {
    let mut t = TextProps::new(text, font);
    t.size_pt = size;
    t.bold = bold;
    t.align = align;
    Kind::Text(t)
}

/// Built-in starting designs (the original loads its templates from a server).
pub const TEMPLATES: [&str; 6] = [
    "Vorratsglas",
    "Gefrierdose",
    "Preisschild",
    "Adressetikett",
    "Kabeletikett",
    "Leeres Etikett",
];

pub fn template(name: &str, font: &str) -> Label {
    match name {
        "Gefrierdose" => {
            let mut l = Label::empty(50.0, 30.0);
            l.name = "Gefrierdose".into();
            l.push(0.0, 0.0, 50.0, 30.0, new_frame(FrameStyle::Dashed));
            l.push(3.0, 3.0, 8.0, 8.0, new_icon(IconKind::Snow));
            l.push(12.5, 3.0, 35.0, 8.0, text_with(font, "Gemüsesuppe", 12.0, true, Align::Left));
            if let Kind::Time(mut t) = new_time(font) {
                t.prefix = "Eingefroren: ".into();
                t.style.size_pt = 8.0;
                l.push(3.0, 13.0, 44.0, 5.5, Kind::Time(t));
            }
            if let Kind::Time(mut t) = new_time(font) {
                t.prefix = "Haltbar bis: ".into();
                t.offset_days = 90;
                t.style.size_pt = 8.0;
                t.style.bold = true;
                l.push(3.0, 19.0, 44.0, 5.5, Kind::Time(t));
            }
            l
        }
        "Preisschild" => {
            let mut l = Label::empty(40.0, 30.0);
            l.name = "Preisschild".into();
            l.push(2.0, 1.5, 36.0, 6.0, text_with(font, "Bio-Äpfel 1 kg", 9.0, false, Align::Center));
            l.push(2.0, 7.0, 36.0, 11.0, text_with(font, "2,99 €", 24.0, true, Align::Center));
            l.push(4.0, 18.5, 32.0, 10.5, new_barcode(font, BarFormat::Ean13));
            l
        }
        "Adressetikett" => {
            let mut l = Label::empty(70.0, 30.0);
            l.name = "Adressetikett".into();
            l.push(0.0, 0.0, 70.0, 30.0, new_frame(FrameStyle::Single));
            l.push(3.5, 9.0, 12.0, 12.0, new_icon(IconKind::House));
            l.push(18.0, 4.0, 49.0, 7.0, text_with(font, "Maria Muster", 12.0, true, Align::Left));
            l.push(18.0, 11.5, 49.0, 14.0, text_with(font, "Beispielweg 12\n12345 Musterstadt", 9.0, false, Align::Left));
            l
        }
        "Kabeletikett" => {
            let mut l = Label::empty(40.0, 12.0);
            l.name = "Kabeletikett".into();
            l.push(1.0, 1.0, 10.0, 10.0, new_qr("Router LAN 1"));
            l.push(12.5, 1.0, 26.5, 10.0, text_with(font, "Router LAN 1", 10.0, true, Align::Left));
            l
        }
        "Leeres Etikett" => Label::empty(50.0, 30.0),
        _ => {
            // "Vorratsglas" – also the start screen.
            let mut l = Label::empty(60.0, 40.0);
            l.name = "Vorratsglas".into();
            l.push(0.0, 0.0, 60.0, 40.0, new_frame(FrameStyle::Rounded));
            l.push(3.5, 3.5, 7.5, 7.5, new_icon(IconKind::Heart));
            l.push(12.5, 2.5, 45.0, 8.5, text_with(font, "Erdbeer-Marmelade", 12.0, true, Align::Left));
            if let Kind::Time(mut t) = new_time(font) {
                t.prefix = "Abgefüllt am ".into();
                t.style.size_pt = 8.0;
                l.push(12.5, 10.5, 45.0, 5.0, Kind::Time(t));
            }
            l.push(3.5, 17.0, 16.0, 19.5, new_image(""));
            l.push(21.5, 17.5, 22.0, 18.5, new_barcode(font, BarFormat::Ean13));
            l.push(45.0, 20.0, 12.0, 12.0, new_qr("https://example.com"));
            l
        }
    }
}
