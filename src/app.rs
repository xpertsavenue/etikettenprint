//! The window: tools on the left, the label in the middle, settings on the right.

use crate::model::*;
use crate::render::{self, RenderCtx, PRINT_DPMM};
use chrono::{Datelike, Local, TimeZone, Timelike};
use eframe::egui::{self, pos2, vec2, Align2, Color32, FontId, Pos2, Rect, RichText, Sense, Stroke, Vec2};
use std::collections::HashMap;
use std::path::PathBuf;

const ACCENT: Color32 = Color32::from_rgb(0x1f, 0x7a, 0xe0);
const ACCENT_SOFT: Color32 = Color32::from_rgb(0xe3, 0xef, 0xfc);
const CANVAS_BG: Color32 = Color32::from_rgb(0xe4, 0xe8, 0xee);
const TEXT_DIM: Color32 = Color32::from_rgb(0x6b, 0x72, 0x80);
const DANGER: Color32 = Color32::from_rgb(0xd0, 0x36, 0x36);
const GUIDE: Color32 = Color32::from_rgb(0xe0, 0x3c, 0x8a);

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Tool {
    Text,
    Time,
    Barcode,
    Qr,
    Image,
    Icon,
    Shape,
    Frame,
    Line,
}

impl Tool {
    const ALL: [Tool; 9] =
        [Tool::Text, Tool::Time, Tool::Barcode, Tool::Qr, Tool::Image, Tool::Icon, Tool::Shape, Tool::Frame, Tool::Line];
    fn name(self) -> &'static str {
        match self {
            Tool::Text => "Text",
            Tool::Time => "Zeit",
            Tool::Barcode => "Barcode",
            Tool::Qr => "QR-Code",
            Tool::Image => "Foto",
            Tool::Icon => "Icons",
            Tool::Shape => "Formen",
            Tool::Frame => "Rahmen",
            Tool::Line => "Linie",
        }
    }
}

#[derive(Clone, Copy, PartialEq)]
enum DragMode {
    Move,
    Resize,
}

#[derive(Clone, Copy)]
struct Drag {
    id: u64,
    mode: DragMode,
    start: Pos2,
    orig: (f32, f32, f32, f32),
    aspect: f32,
}

enum Action {
    None,
    Delete,
    Duplicate,
    Front,
    Back,
    PickImage,
    LoadFont,
}

pub struct App {
    label: Label,
    selected: Option<u64>,
    rc: RenderCtx,
    tex: Option<egui::TextureHandle>,
    tex_key: String,
    thumbs: HashMap<String, egui::TextureHandle>,
    zoom: f32,
    auto_zoom: bool,
    committed: String,
    undo: Vec<String>,
    redo: Vec<String>,
    drag: Option<Drag>,
    guides: (bool, bool),
    file: Option<PathBuf>,
    status: String,
    mono: bool,
    export_dpi: u32,
    export_mono: bool,
    chooser: Option<Tool>,
    default_font: String,
    shot: Option<PathBuf>,
    frames: u64,
    shot_sent: bool,
}

fn load_file(p: &PathBuf) -> Result<Label, String> {
    let s = std::fs::read_to_string(p).map_err(|e| format!("Datei nicht lesbar: {}", e))?;
    let mut l: Label = serde_json::from_str(&s).map_err(|e| format!("Keine Etikett-Datei: {}", e))?;
    l.fix_ids();
    Ok(l)
}

fn from_local(el: &Element, lx: f32, ly: f32) -> Pos2 {
    let (s, c) = el.rotation.to_radians().sin_cos();
    let dx = lx - el.w / 2.0;
    let dy = ly - el.h / 2.0;
    pos2(el.x + el.w / 2.0 + dx * c - dy * s, el.y + el.h / 2.0 + dx * s + dy * c)
}

fn to_local(el: &Element, p: Pos2) -> (f32, f32) {
    let (s, c) = el.rotation.to_radians().sin_cos();
    let wx = p.x - (el.x + el.w / 2.0);
    let wy = p.y - (el.y + el.h / 2.0);
    (wx * c + wy * s + el.w / 2.0, -wx * s + wy * c + el.h / 2.0)
}

fn hit(label: &Label, p: Pos2) -> Option<u64> {
    for el in label.elements.iter().rev() {
        let (lx, ly) = to_local(el, p);
        let ty = if el.h < 3.0 { 1.5 - el.h / 2.0 } else { 0.0 };
        let inside = lx >= 0.0 && lx <= el.w && ly >= -ty && ly <= el.h + ty;
        if !inside {
            continue;
        }
        if let Kind::Frame(_) = el.kind {
            let b = 2.5;
            if !(lx < b || ly < b || lx > el.w - b || ly > el.h - b) {
                continue;
            }
        }
        return Some(el.id);
    }
    None
}

fn fmt_mm(v: f32) -> String {
    if (v - v.round()).abs() < 0.05 {
        format!("{}", v.round() as i32)
    } else {
        format!("{:.1}", v)
    }
}

fn summary(el: &Element) -> String {
    let s = match &el.kind {
        Kind::Text(t) => t.text.replace('\n', " "),
        Kind::Time(t) => render::time_text(t),
        Kind::Barcode(b) => format!("{} {}", b.format.name(), b.data),
        Kind::Qr(q) => q.data.clone(),
        Kind::Icon(i) => i.icon.name().to_string(),
        Kind::Shape(s) => s.shape.name().to_string(),
        Kind::Frame(f) => f.style.name().to_string(),
        Kind::Image(p) => {
            if p.path.is_empty() {
                "Beispielbild".to_string()
            } else {
                std::path::Path::new(&p.path).file_name().map(|f| f.to_string_lossy().to_string()).unwrap_or_default()
            }
        }
    };
    let short: String = s.chars().take(22).collect();
    if s.chars().count() > 22 {
        format!("{}…", short)
    } else {
        short
    }
}

fn ink_image(ink: &render::Ink) -> egui::ColorImage {
    egui::ColorImage {
        size: [ink.w, ink.h],
        pixels: ink.a.iter().map(|a| Color32::from_black_alpha(((*a as u32) * 235 / 255) as u8)).collect(),
    }
}

/// A rounded clickable tile with a drawing and an optional caption.
fn tile(ui: &mut egui::Ui, size: Vec2, selected: bool, caption: Option<&str>, paint: impl FnOnce(&egui::Painter, Rect)) -> egui::Response {
    let (rect, resp) = ui.allocate_exact_size(size, Sense::click());
    let hovered = resp.hovered();
    let p = ui.painter();
    let bg = if selected {
        ACCENT_SOFT
    } else if hovered {
        Color32::from_rgb(0xf0, 0xf5, 0xfc)
    } else {
        Color32::WHITE
    };
    let border = if selected || hovered { ACCENT } else { Color32::from_gray(220) };
    p.rect_filled(rect, 9.0, bg);
    p.rect_stroke(rect, 9.0, Stroke::new(1.0f32, border));
    let icon_rect = if caption.is_some() {
        Rect::from_min_max(rect.min + vec2(10.0, 7.0), pos2(rect.max.x - 10.0, rect.max.y - 24.0))
    } else {
        rect.shrink(7.0)
    };
    paint(p, icon_rect);
    if let Some(t) = caption {
        p.text(pos2(rect.center().x, rect.max.y - 13.0), Align2::CENTER_CENTER, t, FontId::proportional(13.0), Color32::from_gray(45));
    }
    resp.on_hover_cursor(egui::CursorIcon::PointingHand)
}

fn paint_thumb(p: &egui::Painter, r: Rect, tex: Option<&egui::TextureHandle>) {
    if let Some(t) = tex {
        let s = t.size_vec2();
        let k = (r.width() / s.x).min(r.height() / s.y);
        let rr = Rect::from_center_size(r.center(), s * k);
        p.image(t.id(), rr, Rect::from_min_max(pos2(0.0, 0.0), pos2(1.0, 1.0)), Color32::WHITE);
    }
}

fn paint_tool(p: &egui::Painter, r: Rect, tool: Tool) {
    let col = Color32::from_rgb(0x2a, 0x33, 0x40);
    let c = r.center();
    let s = r.width().min(r.height());
    let st = Stroke::new(2.0f32, col);
    let half = s / 2.0;
    match tool {
        Tool::Text => {
            p.text(c, Align2::CENTER_CENTER, "T", FontId::proportional(s * 0.95), col);
        }
        Tool::Time => {
            p.circle_stroke(c, half * 0.8, st);
            p.line_segment([c, c + vec2(0.0, -half * 0.5)], st);
            p.line_segment([c, c + vec2(half * 0.38, half * 0.12)], st);
        }
        Tool::Barcode => {
            let widths = [2.0, 1.0, 1.0, 3.0, 1.0, 2.0, 1.0, 1.0, 3.0, 2.0, 1.0, 2.0];
            let total: f32 = widths.iter().sum::<f32>() * 2.0 - 1.0;
            let unit = (s * 1.3) / total;
            let mut x = c.x - s * 0.65;
            for (i, w) in widths.iter().enumerate() {
                p.rect_filled(Rect::from_min_size(pos2(x, c.y - half * 0.75), vec2(w * unit, s * 0.75)), 0.0, col);
                x += w * unit + unit * if i % 2 == 0 { 1.0 } else { 1.5 };
            }
        }
        Tool::Qr => {
            let q = s * 0.8;
            let o = c - vec2(q / 2.0, q / 2.0);
            let f = q * 0.36;
            for (dx, dy) in [(0.0, 0.0), (q - f, 0.0), (0.0, q - f)] {
                let rr = Rect::from_min_size(o + vec2(dx, dy), vec2(f, f));
                p.rect_stroke(rr.shrink(1.0), 1.0, st);
                p.rect_filled(rr.shrink(f * 0.32), 0.0, col);
            }
            let m = q * 0.12;
            for (i, j) in [(5, 5), (6, 7), (7, 5), (5, 7), (7, 7), (6, 6)] {
                p.rect_filled(Rect::from_min_size(o + vec2(i as f32 * m, j as f32 * m), vec2(m, m)), 0.0, col);
            }
        }
        Tool::Image => {
            let rr = Rect::from_center_size(c, vec2(s * 1.1, s * 0.85));
            p.rect_stroke(rr, 3.0, st);
            p.add(egui::Shape::line(
                vec![
                    pos2(rr.min.x + 3.0, rr.max.y - 4.0),
                    pos2(rr.min.x + rr.width() * 0.38, rr.min.y + rr.height() * 0.45),
                    pos2(rr.min.x + rr.width() * 0.58, rr.min.y + rr.height() * 0.7),
                    pos2(rr.min.x + rr.width() * 0.75, rr.min.y + rr.height() * 0.55),
                    pos2(rr.max.x - 3.0, rr.max.y - 4.0),
                ],
                st,
            ));
            p.circle_filled(pos2(rr.max.x - rr.width() * 0.25, rr.min.y + rr.height() * 0.28), s * 0.08, col);
        }
        Tool::Icon => {
            let mut pts = Vec::new();
            for i in 0..10 {
                let rad = if i % 2 == 0 { half * 0.95 } else { half * 0.4 };
                let a = -std::f32::consts::FRAC_PI_2 + i as f32 * std::f32::consts::PI / 5.0;
                pts.push(pos2(c.x + rad * a.cos(), c.y + 2.0 + rad * a.sin()));
            }
            p.add(egui::Shape::closed_line(pts, st));
        }
        Tool::Shape => {
            p.circle_stroke(c + vec2(-half * 0.25, -half * 0.2), half * 0.55, st);
            p.rect_stroke(Rect::from_min_size(c + vec2(-half * 0.1, -half * 0.05), vec2(half * 0.9, half * 0.8)), 2.0, st);
        }
        Tool::Frame => {
            let rr = Rect::from_center_size(c, vec2(s * 1.2, s * 0.85));
            p.rect_stroke(rr, 2.0, st);
            p.rect_stroke(rr.shrink(4.0), 4.0, Stroke::new(1.2f32, col));
        }
        Tool::Line => {
            p.line_segment([c + vec2(-half * 1.1, 0.0), c + vec2(half * 1.1, 0.0)], Stroke::new(2.5f32, col));
            p.line_segment([c + vec2(-half * 1.1, half * 0.5), c + vec2(half * 1.1, half * 0.5)], Stroke::new(1.0f32, col));
        }
    }
}

fn section(ui: &mut egui::Ui, title: &str) {
    ui.add_space(8.0);
    ui.label(RichText::new(title).strong().size(13.5).color(Color32::from_gray(40)));
    ui.add_space(2.0);
}

fn mm_value(ui: &mut egui::Ui, v: &mut f32, min: f32, max: f32) -> egui::Response {
    ui.add(egui::DragValue::new(v).speed(0.1).range(min..=max).max_decimals(1).suffix(" mm"))
}

fn text_style_ui(ui: &mut egui::Ui, t: &mut TextProps, names: &[String], action: &mut Action) {
    section(ui, "Schrift");
    ui.horizontal(|ui| {
        egui::ComboBox::from_id_salt("font_combo").selected_text(t.font.clone()).width(170.0).show_ui(ui, |ui| {
            for n in names {
                ui.selectable_value(&mut t.font, n.clone(), n.as_str());
            }
        });
        if ui.button("Laden…").on_hover_text("Eine Schriftdatei (.ttf/.otf) hinzufügen").clicked() {
            *action = Action::LoadFont;
        }
    });
    ui.horizontal(|ui| {
        if ui.button("A−").on_hover_text("Kleiner").clicked() {
            let next = SIZE_STEPS.iter().rev().find(|s| **s < t.size_pt - 0.01).copied();
            t.size_pt = next.unwrap_or(SIZE_STEPS[0]);
        }
        ui.add(egui::DragValue::new(&mut t.size_pt).speed(0.2).range(3.0..=200.0).max_decimals(1).suffix(" pt"));
        if ui.button("A+").on_hover_text("Größer").clicked() {
            let next = SIZE_STEPS.iter().find(|s| **s > t.size_pt + 0.01).copied();
            t.size_pt = next.unwrap_or(t.size_pt + 4.0);
        }
    });
    ui.horizontal(|ui| {
        ui.toggle_value(&mut t.bold, RichText::new(" B ").strong()).on_hover_text("Fett");
        ui.toggle_value(&mut t.italic, RichText::new(" I ").italics()).on_hover_text("Kursiv");
        ui.toggle_value(&mut t.underline, RichText::new(" U ").underline()).on_hover_text("Unterstrichen");
        ui.toggle_value(&mut t.strike, RichText::new(" S ").strikethrough()).on_hover_text("Durchgestrichen");
    });
    ui.horizontal(|ui| {
        ui.selectable_value(&mut t.align, Align::Left, "Links");
        ui.selectable_value(&mut t.align, Align::Center, "Mitte");
        ui.selectable_value(&mut t.align, Align::Right, "Rechts");
    });
    ui.add(egui::Slider::new(&mut t.letter_spacing, 0.0..=3.0).step_by(0.05).text("Zeichenabstand (mm)"));
    ui.add(egui::Slider::new(&mut t.line_spacing, 0.6..=3.0).step_by(0.05).text("Zeilenabstand"));
    ui.checkbox(&mut t.invert, "Weiß auf Schwarz");
}

fn element_panel(ui: &mut egui::Ui, el: &mut Element, names: &[String], rc: &mut RenderCtx, lw: f32, lh: f32, thumbs: &HashMap<String, egui::TextureHandle>) -> Action {
    let mut action = Action::None;
    match &mut el.kind {
        Kind::Text(t) => {
            section(ui, "Inhalt");
            ui.add(egui::TextEdit::multiline(&mut t.text).desired_rows(3).desired_width(f32::INFINITY).hint_text("Text eingeben"));
            text_style_ui(ui, t, names, &mut action);
            if ui.button("Höhe an den Text anpassen").clicked() {
                let h = render::text_height_mm(t, &t.text, el.w, &mut rc.fonts);
                el.h = (h * 10.0).round() / 10.0;
            }
        }
        Kind::Time(tp) => {
            section(ui, "Datum und Uhrzeit");
            ui.label(RichText::new(render::time_text(tp)).size(15.0).color(ACCENT));
            ui.horizontal(|ui| {
                ui.label("Vortext");
                ui.add(egui::TextEdit::singleline(&mut tp.prefix).hint_text("z. B. Haltbar bis: ").desired_width(f32::INFINITY));
            });
            egui::ComboBox::from_id_salt("time_format")
                .selected_text(render::format_time(&tp.format, tp.live, tp.timestamp, tp.offset_days))
                .width(230.0)
                .show_ui(ui, |ui| {
                    for f in TIME_FORMATS.iter() {
                        let example = render::format_time(f, tp.live, tp.timestamp, tp.offset_days);
                        ui.selectable_value(&mut tp.format, f.to_string(), example);
                    }
                });
            ui.checkbox(&mut tp.live, "Immer die aktuelle Zeit verwenden");
            if !tp.live {
                let dt = Local.timestamp_opt(tp.timestamp, 0).single().unwrap_or_else(Local::now);
                let (mut y, mut mo, mut d, mut hh, mut mi) = (dt.year(), dt.month(), dt.day(), dt.hour(), dt.minute());
                let mut changed = false;
                ui.horizontal(|ui| {
                    ui.label("Datum");
                    changed |= ui.add(egui::DragValue::new(&mut d).range(1..=31)).changed();
                    ui.label(".");
                    changed |= ui.add(egui::DragValue::new(&mut mo).range(1..=12)).changed();
                    ui.label(".");
                    changed |= ui.add(egui::DragValue::new(&mut y).range(1970..=2100)).changed();
                });
                ui.horizontal(|ui| {
                    ui.label("Uhrzeit");
                    changed |= ui.add(egui::DragValue::new(&mut hh).range(0..=23)).changed();
                    ui.label(":");
                    changed |= ui.add(egui::DragValue::new(&mut mi).range(0..=59)).changed();
                    if ui.button("Jetzt").clicked() {
                        tp.timestamp = now_ts();
                    }
                });
                if changed {
                    if let Some(n) = Local.with_ymd_and_hms(y, mo, d, hh, mi, 0).single() {
                        tp.timestamp = n.timestamp();
                    }
                }
            }
            ui.horizontal(|ui| {
                ui.label("Tage dazu");
                ui.add(egui::DragValue::new(&mut tp.offset_days).range(-3650..=3650));
                ui.label(RichText::new("(z. B. Haltbarkeit)").color(TEXT_DIM));
            });
            text_style_ui(ui, &mut tp.style, names, &mut action);
        }
        Kind::Barcode(b) => {
            section(ui, "Barcode");
            let before = b.format;
            egui::ComboBox::from_id_salt("bar_format").selected_text(b.format.name()).width(200.0).show_ui(ui, |ui| {
                for f in BarFormat::ALL {
                    ui.selectable_value(&mut b.format, f, f.name());
                }
            });
            if before != b.format && crate::barcode::encode(b.format, &b.data).is_err() {
                b.data = b.format.sample().to_string();
            }
            ui.add(egui::TextEdit::singleline(&mut b.data).desired_width(f32::INFINITY));
            ui.label(RichText::new(b.format.hint()).color(TEXT_DIM).size(12.5));
            section(ui, "Klartext");
            ui.horizontal(|ui| {
                ui.selectable_value(&mut b.text_pos, TextPos::None, "Keiner");
                ui.selectable_value(&mut b.text_pos, TextPos::Above, "Oben");
                ui.selectable_value(&mut b.text_pos, TextPos::Below, "Unten");
            });
            if b.text_pos != TextPos::None {
                ui.add(egui::Slider::new(&mut b.text_size_pt, 4.0..=24.0).step_by(0.5).text("Textgröße (pt)"));
                egui::ComboBox::from_id_salt("bar_font").selected_text(b.font.clone()).width(170.0).show_ui(ui, |ui| {
                    for n in names {
                        ui.selectable_value(&mut b.font, n.clone(), n.as_str());
                    }
                });
            }
            if matches!(b.format, BarFormat::Ean13 | BarFormat::Ean8 | BarFormat::UpcA) {
                ui.checkbox(&mut b.long_guards, "Lange Randstriche");
            }
        }
        Kind::Qr(q) => {
            section(ui, "Inhalt des QR-Codes");
            ui.add(egui::TextEdit::multiline(&mut q.data).desired_rows(3).desired_width(f32::INFINITY));
            ui.horizontal_wrapped(|ui| {
                if ui.small_button("Webseite").clicked() {
                    q.data = "https://www.example.com".into();
                }
                if ui.small_button("WLAN").clicked() {
                    q.data = "WIFI:T:WPA;S:MeinNetz;P:Passwort;;".into();
                }
                if ui.small_button("Telefon").clicked() {
                    q.data = "tel:+49123456789".into();
                }
                if ui.small_button("E-Mail").clicked() {
                    q.data = "mailto:name@example.com".into();
                }
                if ui.small_button("Kontakt").clicked() {
                    q.data = "BEGIN:VCARD\nVERSION:3.0\nN:Muster;Maria\nTEL:+49123456789\nEND:VCARD".into();
                }
            });
            section(ui, "Fehlerkorrektur");
            egui::ComboBox::from_id_salt("qr_ecc").selected_text(q.ecc.name()).width(200.0).show_ui(ui, |ui| {
                for e in Ecc::ALL {
                    ui.selectable_value(&mut q.ecc, e, e.name());
                }
            });
        }
        Kind::Icon(i) => {
            section(ui, "Icon");
            egui::Grid::new("icon_grid").spacing(vec2(6.0, 6.0)).show(ui, |ui| {
                for (n, k) in IconKind::ALL.iter().enumerate() {
                    let key = format!("icon:{:?}", k);
                    if tile(ui, vec2(46.0, 46.0), i.icon == *k, None, |p, r| paint_thumb(p, r, thumbs.get(&key)))
                        .on_hover_text(k.name())
                        .clicked()
                    {
                        i.icon = *k;
                    }
                    if (n + 1) % 5 == 0 {
                        ui.end_row();
                    }
                }
            });
            ui.checkbox(&mut i.outline, "Nur Umriss");
        }
        Kind::Shape(s) => {
            section(ui, "Form");
            egui::ComboBox::from_id_salt("shape_kind").selected_text(s.shape.name()).width(200.0).show_ui(ui, |ui| {
                for k in ShapeKind::ALL {
                    ui.selectable_value(&mut s.shape, k, k.name());
                }
            });
            if s.shape != ShapeKind::Line {
                ui.checkbox(&mut s.filled, "Ausgefüllt");
            }
            if !s.filled || s.shape == ShapeKind::Line {
                ui.add(egui::Slider::new(&mut s.stroke_mm, 0.1..=4.0).step_by(0.05).text("Linienstärke (mm)"));
                egui::ComboBox::from_id_salt("line_style").selected_text(s.style.name()).width(200.0).show_ui(ui, |ui| {
                    for k in LineStyle::ALL {
                        ui.selectable_value(&mut s.style, k, k.name());
                    }
                });
            }
            if s.shape == ShapeKind::RoundRect {
                ui.add(egui::Slider::new(&mut s.corner_mm, 0.0..=20.0).step_by(0.1).text("Eckenradius (mm)"));
            }
        }
        Kind::Frame(f) => {
            section(ui, "Rahmen");
            egui::Grid::new("frame_grid").spacing(vec2(6.0, 6.0)).show(ui, |ui| {
                for (n, k) in FrameStyle::ALL.iter().enumerate() {
                    let key = format!("frame:{:?}", k);
                    if tile(ui, vec2(78.0, 56.0), f.style == *k, None, |p, r| paint_thumb(p, r, thumbs.get(&key)))
                        .on_hover_text(k.name())
                        .clicked()
                    {
                        f.style = *k;
                    }
                    if (n + 1) % 3 == 0 {
                        ui.end_row();
                    }
                }
            });
            ui.add(egui::Slider::new(&mut f.stroke_mm, 0.1..=3.0).step_by(0.05).text("Linienstärke (mm)"));
            if ui.button("An das Etikett anpassen").clicked() {
                el.x = 0.0;
                el.y = 0.0;
                el.w = lw;
                el.h = lh;
                el.rotation = 0.0;
            }
        }
        Kind::Image(p) => {
            section(ui, "Foto");
            let name = if p.path.is_empty() {
                "Beispielbild".to_string()
            } else {
                std::path::Path::new(&p.path).file_name().map(|f| f.to_string_lossy().to_string()).unwrap_or_default()
            };
            ui.label(RichText::new(name).color(TEXT_DIM));
            if ui.button("Foto wählen…").clicked() {
                action = Action::PickImage;
            }
            section(ui, "Umwandlung für den Druck");
            for m in ImgMode::ALL {
                ui.radio_value(&mut p.mode, m, m.name());
            }
            if p.mode == ImgMode::Threshold {
                ui.add(egui::Slider::new(&mut p.threshold, 1..=254).text("Schwelle"));
            }
            ui.label(
                RichText::new(match p.mode {
                    ImgMode::Dither => "Kontrast automatisch, Rasterpunkte für Fotos",
                    ImgMode::Gray => "Graustufen – der Drucker rastert sie beim Drucken",
                    ImgMode::Sketch => "Nur Linien und Kanten, gut für Zeichnungen",
                    ImgMode::Threshold => "Hell wird weiß, dunkel wird schwarz",
                })
                .size(12.5)
                .color(TEXT_DIM),
            );
            ui.add(egui::Slider::new(&mut p.brightness, -100.0..=100.0).step_by(1.0).text("Helligkeit"));
            ui.add(egui::Slider::new(&mut p.contrast, -100.0..=100.0).step_by(1.0).text("Kontrast"));
            ui.checkbox(&mut p.invert, "Umkehren (Negativ)");
            ui.checkbox(&mut p.keep_aspect, "Seitenverhältnis behalten");
            if ui.button("Zurücksetzen").clicked() {
                p.threshold = 127;
                p.brightness = 0.0;
                p.contrast = 0.0;
                p.invert = false;
            }
        }
    }

    if let Some(problem) = render::element_problem(el) {
        ui.add_space(4.0);
        ui.label(RichText::new(format!("Hinweis: {}", problem)).color(DANGER));
    }

    section(ui, "Position und Größe");
    egui::Grid::new("geom").num_columns(4).spacing(vec2(6.0, 6.0)).show(ui, |ui| {
        ui.label("X");
        mm_value(ui, &mut el.x, -500.0, 500.0);
        ui.label("Y");
        mm_value(ui, &mut el.y, -500.0, 500.0);
        ui.end_row();
        ui.label("Breite");
        mm_value(ui, &mut el.w, 0.5, 500.0);
        ui.label("Höhe");
        mm_value(ui, &mut el.h, 0.3, 500.0);
        ui.end_row();
    });
    ui.horizontal(|ui| {
        ui.label("Drehen");
        if ui.button("90° links").clicked() {
            el.rotation = (el.rotation - 90.0).rem_euclid(360.0);
        }
        if ui.button("90° rechts").clicked() {
            el.rotation = (el.rotation + 90.0).rem_euclid(360.0);
        }
        ui.add(egui::DragValue::new(&mut el.rotation).speed(1.0).range(0.0..=359.0).suffix("°"));
    });
    ui.horizontal(|ui| {
        if ui.button("Waagrecht mittig").clicked() {
            el.x = (lw - el.w) / 2.0;
        }
        if ui.button("Senkrecht mittig").clicked() {
            el.y = (lh - el.h) / 2.0;
        }
    });

    section(ui, "Anordnen");
    ui.horizontal(|ui| {
        if ui.button("Nach vorne").clicked() {
            action = Action::Front;
        }
        if ui.button("Nach hinten").clicked() {
            action = Action::Back;
        }
        if ui.button("Duplizieren").clicked() {
            action = Action::Duplicate;
        }
    });
    ui.add_space(4.0);
    if ui.add(egui::Button::new(RichText::new("Element löschen").color(Color32::WHITE)).fill(DANGER)).clicked() {
        action = Action::Delete;
    }
    action
}

impl App {
    pub fn new(cc: &eframe::CreationContext<'_>, shot: Option<PathBuf>, open: Option<PathBuf>) -> Self {
        let rc = RenderCtx::new();
        let default_font = rc.fonts.default_name();
        let mut label = template("Vorratsglas", &default_font);
        let mut file = None;
        let mut status = "Bereit".to_string();
        if let Some(p) = open {
            match load_file(&p) {
                Ok(l) => {
                    label = l;
                    status = format!("Geöffnet: {}", p.display());
                    file = Some(p);
                }
                Err(e) => status = e,
            }
        }

        let ctx = &cc.egui_ctx;
        let mut style = (*ctx.style()).clone();
        style.visuals = egui::Visuals::light();
        style.visuals.selection.bg_fill = ACCENT;
        style.visuals.selection.stroke = Stroke::new(1.0f32, Color32::WHITE);
        style.visuals.hyperlink_color = ACCENT;
        style.visuals.panel_fill = Color32::from_rgb(0xf7, 0xf8, 0xfa);
        style.visuals.window_rounding = egui::Rounding::same(12.0);
        style.visuals.widgets.inactive.rounding = egui::Rounding::same(6.0);
        style.visuals.widgets.hovered.rounding = egui::Rounding::same(6.0);
        style.visuals.widgets.active.rounding = egui::Rounding::same(6.0);
        style.visuals.widgets.noninteractive.rounding = egui::Rounding::same(6.0);
        style.spacing.item_spacing = vec2(8.0, 7.0);
        style.spacing.button_padding = vec2(10.0, 5.0);
        style.spacing.slider_width = 150.0;
        style.text_styles.insert(egui::TextStyle::Heading, FontId::proportional(19.0));
        style.text_styles.insert(egui::TextStyle::Body, FontId::proportional(14.5));
        style.text_styles.insert(egui::TextStyle::Button, FontId::proportional(14.5));
        style.text_styles.insert(egui::TextStyle::Small, FontId::proportional(12.0));
        ctx.set_style(style);

        let mut app = App {
            label,
            selected: None,
            rc,
            tex: None,
            tex_key: String::new(),
            thumbs: HashMap::new(),
            zoom: 8.0,
            auto_zoom: true,
            committed: String::new(),
            undo: Vec::new(),
            redo: Vec::new(),
            drag: None,
            guides: (false, false),
            file,
            status,
            mono: false,
            export_dpi: 203,
            export_mono: true,
            chooser: None,
            default_font,
            shot,
            frames: 0,
            shot_sent: false,
        };
        app.build_thumbs(ctx);
        app.committed = app.json();
        if app.shot.is_some() {
            app.selected = app.label.elements.iter().find(|e| matches!(e.kind, Kind::Text(_))).map(|e| e.id);
        }
        app
    }

    fn json(&self) -> String {
        serde_json::to_string(&self.label).unwrap_or_default()
    }

    fn build_thumbs(&mut self, ctx: &egui::Context) {
        let mut add = |rc: &mut RenderCtx, key: String, kind: Kind, w: f32, h: f32, ppm: f32| {
            let el = Element { id: 0, x: 0.0, y: 0.0, w, h, rotation: 0.0, kind };
            if let Some(ink) = render::render_element(&el, ppm, rc) {
                let tex = ctx.load_texture(key.clone(), ink_image(&ink), egui::TextureOptions::LINEAR);
                self.thumbs.insert(key, tex);
            }
        };
        for k in IconKind::ALL {
            add(&mut self.rc, format!("icon:{:?}", k), new_icon(k), 10.0, 10.0, 8.0);
        }
        for s in ShapeKind::ALL {
            let mut kind = new_shape(s);
            if let Kind::Shape(sp) = &mut kind {
                sp.stroke_mm = 0.7;
            }
            let h = if s == ShapeKind::Line { 4.0 } else { 10.0 };
            add(&mut self.rc, format!("shape:{:?}", s), kind, 14.0, h, 6.0);
        }
        for f in FrameStyle::ALL {
            let mut kind = new_frame(f);
            if let Kind::Frame(fp) = &mut kind {
                fp.stroke_mm = 0.6;
            }
            add(&mut self.rc, format!("frame:{:?}", f), kind, 30.0, 20.0, 4.0);
        }
    }

    fn has_live_time(&self) -> bool {
        self.label.elements.iter().any(|e| matches!(&e.kind, Kind::Time(t) if t.live))
    }

    fn ensure_texture(&mut self, ctx: &egui::Context, ppm: f32) {
        let tick = if self.has_live_time() { Local::now().format("%Y%m%d%H%M%S").to_string() } else { String::new() };
        let key = format!("{}|{}|{}|{}", self.json(), ppm, self.mono, tick);
        if self.tex.is_some() && key == self.tex_key {
            return;
        }
        let pm = render::render_label(&self.label, ppm, self.mono, &mut self.rc);
        let img = egui::ColorImage::from_rgba_premultiplied([pm.width() as usize, pm.height() as usize], pm.data());
        let opts = if self.mono { egui::TextureOptions::NEAREST } else { egui::TextureOptions::LINEAR };
        match &mut self.tex {
            Some(t) => t.set(img, opts),
            None => self.tex = Some(ctx.load_texture("label", img, opts)),
        }
        self.tex_key = key;
    }

    fn commit_undo(&mut self, ctx: &egui::Context) {
        if ctx.input(|i| i.pointer.any_down()) {
            return;
        }
        let now = self.json();
        if now != self.committed {
            let prev = std::mem::replace(&mut self.committed, now);
            self.undo.push(prev);
            if self.undo.len() > 200 {
                self.undo.remove(0);
            }
            self.redo.clear();
        }
    }

    fn restore(&mut self, s: String) -> bool {
        match serde_json::from_str::<Label>(&s) {
            Ok(l) => {
                self.label = l;
                self.committed = s;
                let label = &self.label;
                self.selected = self.selected.filter(|id| label.find(*id).is_some());
                true
            }
            Err(_) => false,
        }
    }

    fn do_undo(&mut self) {
        if let Some(prev) = self.undo.pop() {
            let cur = self.committed.clone();
            if self.restore(prev) {
                self.redo.push(cur);
            }
        }
    }

    fn do_redo(&mut self) {
        if let Some(next) = self.redo.pop() {
            let cur = self.committed.clone();
            if self.restore(next) {
                self.undo.push(cur);
            }
        }
    }

    fn set_label(&mut self, l: Label) {
        self.label = l;
        self.selected = None;
        self.auto_zoom = true;
    }

    fn add_centered(&mut self, kind: Kind, w: f32, h: f32) {
        let lw = self.label.width_mm;
        let lh = self.label.height_mm;
        let w = w.min(lw).max(1.0);
        let h = h.min(lh).max(0.5);
        let id = self.label.push((lw - w) / 2.0, (lh - h) / 2.0, w, h, kind);
        self.selected = Some(id);
    }

    fn add_tool(&mut self, tool: Tool) {
        let lw = self.label.width_mm;
        let lh = self.label.height_mm;
        let font = self.default_font.clone();
        match tool {
            Tool::Text => self.add_centered(new_text(&font, "Text"), (lw * 0.7).min(40.0), 7.0),
            Tool::Time => self.add_centered(new_time(&font), (lw * 0.7).min(32.0), 5.0),
            Tool::Qr => {
                let s = (lh * 0.6).min(20.0);
                self.add_centered(new_qr("https://www.example.com"), s, s);
            }
            Tool::Line => {
                let mut k = new_shape(ShapeKind::Line);
                if let Kind::Shape(s) = &mut k {
                    s.stroke_mm = 0.3;
                }
                self.add_centered(k, (lw * 0.7).min(40.0), 1.5);
            }
            Tool::Image => self.pick_new_image(),
            Tool::Icon | Tool::Shape | Tool::Frame | Tool::Barcode => self.chooser = Some(tool),
        }
    }

    fn pick_new_image(&mut self) {
        let picked = rfd::FileDialog::new()
            .set_title("Foto für das Etikett wählen")
            .add_filter("Bilder", &["png", "jpg", "jpeg", "bmp", "gif", "webp"])
            .pick_file();
        if let Some(p) = picked {
            let path = p.to_string_lossy().to_string();
            let lw = self.label.width_mm;
            let lh = self.label.height_mm;
            let (iw, ih) = self.rc.picture_size(&path).unwrap_or((1, 1));
            if iw <= 1 && ih <= 1 {
                self.status = "Dieses Bild konnte nicht gelesen werden".into();
                return;
            }
            let aspect = iw as f32 / ih as f32;
            let mut h = lh * 0.8;
            let mut w = h * aspect;
            if w > lw * 0.8 {
                w = lw * 0.8;
                h = w / aspect;
            }
            self.add_centered(new_image(&path), w, h);
            self.status = format!("Foto eingefügt: {}", p.display());
        }
    }

    fn apply(&mut self, action: Action) {
        let id = match self.selected {
            Some(i) => i,
            None => return,
        };
        match action {
            Action::None => {}
            Action::Delete => {
                self.label.elements.retain(|e| e.id != id);
                self.selected = None;
            }
            Action::Duplicate => {
                if let Some(el) = self.label.find(id).cloned() {
                    let nid = self.label.push(el.x + 2.0, el.y + 2.0, el.w, el.h, el.kind.clone());
                    if let Some(n) = self.label.find_mut(nid) {
                        n.rotation = el.rotation;
                    }
                    self.selected = Some(nid);
                }
            }
            Action::Front => {
                if let Some(pos) = self.label.elements.iter().position(|e| e.id == id) {
                    let el = self.label.elements.remove(pos);
                    self.label.elements.push(el);
                }
            }
            Action::Back => {
                if let Some(pos) = self.label.elements.iter().position(|e| e.id == id) {
                    let el = self.label.elements.remove(pos);
                    self.label.elements.insert(0, el);
                }
            }
            Action::PickImage => {
                let picked = rfd::FileDialog::new()
                    .set_title("Foto wählen")
                    .add_filter("Bilder", &["png", "jpg", "jpeg", "bmp", "gif", "webp"])
                    .pick_file();
                if let Some(p) = picked {
                    let path = p.to_string_lossy().to_string();
                    self.rc.reload(&path);
                    if let Some(el) = self.label.find_mut(id) {
                        if let Kind::Image(ip) = &mut el.kind {
                            ip.path = path;
                        }
                    }
                }
            }
            Action::LoadFont => {
                let picked = rfd::FileDialog::new()
                    .set_title("Schriftdatei wählen")
                    .add_filter("Schriften", &["ttf", "otf", "ttc"])
                    .pick_file();
                if let Some(p) = picked {
                    match self.rc.fonts.add_file(p) {
                        Some(name) => {
                            if let Some(el) = self.label.find_mut(id) {
                                match &mut el.kind {
                                    Kind::Text(t) => t.font = name.clone(),
                                    Kind::Time(t) => t.style.font = name.clone(),
                                    Kind::Barcode(b) => b.font = name.clone(),
                                    _ => {}
                                }
                            }
                            self.status = format!("Schrift geladen: {}", name);
                        }
                        None => self.status = "Diese Schriftdatei konnte nicht gelesen werden".into(),
                    }
                }
            }
        }
    }

    fn save(&mut self, ask: bool) {
        let path = if ask || self.file.is_none() {
            rfd::FileDialog::new()
                .set_title("Etikett speichern")
                .set_file_name(format!("{}.etikett", self.label.name))
                .add_filter("Etikett", &["etikett"])
                .save_file()
        } else {
            self.file.clone()
        };
        if let Some(p) = path {
            match serde_json::to_string_pretty(&self.label) {
                Ok(s) => match std::fs::write(&p, s) {
                    Ok(()) => {
                        self.status = format!("Gespeichert: {}", p.display());
                        self.file = Some(p);
                    }
                    Err(e) => self.status = format!("Speichern fehlgeschlagen: {}", e),
                },
                Err(e) => self.status = e.to_string(),
            }
        }
    }

    fn open(&mut self) {
        let picked = rfd::FileDialog::new().set_title("Etikett öffnen").add_filter("Etikett", &["etikett", "json"]).pick_file();
        if let Some(p) = picked {
            match load_file(&p) {
                Ok(l) => {
                    self.set_label(l);
                    self.status = format!("Geöffnet: {}", p.display());
                    self.file = Some(p);
                }
                Err(e) => self.status = e,
            }
        }
    }

    fn export(&mut self) {
        let dpmm = self.export_dpi as f32 / 25.4;
        let picked = rfd::FileDialog::new()
            .set_title("Als Bild exportieren")
            .set_file_name(format!("{}.png", self.label.name))
            .add_filter("PNG-Bild", &["png"])
            .save_file();
        if let Some(p) = picked {
            match render::export_png(&self.label, dpmm, self.export_mono, &mut self.rc, &p) {
                Ok(()) => self.status = format!("Exportiert: {}", p.display()),
                Err(e) => self.status = format!("Export fehlgeschlagen: {}", e),
            }
        }
    }

    fn print(&mut self) {
        let p = std::env::temp_dir().join("etiketten-studio-druck.png");
        match render::export_png(&self.label, 300.0 / 25.4, self.export_mono, &mut self.rc, &p) {
            Ok(()) => {
                #[cfg(windows)]
                let r = std::process::Command::new("powershell")
                    .arg("-NoProfile")
                    .arg("-Command")
                    .arg(format!("Start-Process -FilePath '{}' -Verb Print", p.display()))
                    .spawn();
                #[cfg(not(windows))]
                let r = std::process::Command::new("xdg-open").arg(&p).spawn();
                self.status = match r {
                    Ok(_) => "Druckdialog wird geöffnet…".into(),
                    Err(e) => format!("Drucken nicht möglich: {}", e),
                };
            }
            Err(e) => self.status = format!("Drucken nicht möglich: {}", e),
        }
    }

    fn shortcuts(&mut self, ctx: &egui::Context) {
        if ctx.wants_keyboard_input() {
            return;
        }
        let (del, undo, redo, dup, save, l, r, u, d, shift) = ctx.input(|i| {
            let cmd = i.modifiers.command;
            (
                i.key_pressed(egui::Key::Delete),
                cmd && !i.modifiers.shift && i.key_pressed(egui::Key::Z),
                cmd && (i.key_pressed(egui::Key::Y) || (i.modifiers.shift && i.key_pressed(egui::Key::Z))),
                cmd && i.key_pressed(egui::Key::D),
                cmd && i.key_pressed(egui::Key::S),
                i.key_pressed(egui::Key::ArrowLeft),
                i.key_pressed(egui::Key::ArrowRight),
                i.key_pressed(egui::Key::ArrowUp),
                i.key_pressed(egui::Key::ArrowDown),
                i.modifiers.shift,
            )
        });
        if undo {
            self.do_undo();
        }
        if redo {
            self.do_redo();
        }
        if save {
            self.save(false);
        }
        if del {
            self.apply(Action::Delete);
        }
        if dup {
            self.apply(Action::Duplicate);
        }
        let step = if shift { 2.0 } else { 0.5 };
        if let Some(id) = self.selected {
            if let Some(el) = self.label.find_mut(id) {
                if l {
                    el.x -= step;
                }
                if r {
                    el.x += step;
                }
                if u {
                    el.y -= step;
                }
                if d {
                    el.y += step;
                }
            }
        }
    }

    fn top_bar(&mut self, ui: &mut egui::Ui) {
        ui.horizontal(|ui| {
            ui.add_space(4.0);
            ui.label(RichText::new("Etiketten-Studio").size(18.0).strong().color(ACCENT));
            ui.add_space(12.0);
            if ui.button("Neu").clicked() {
                let mut l = Label::empty(self.label.width_mm, self.label.height_mm);
                l.name = "Neues Etikett".into();
                self.set_label(l);
                self.file = None;
            }
            ui.menu_button("Vorlagen", |ui| {
                for t in TEMPLATES {
                    if ui.button(t).clicked() {
                        let l = template(t, &self.default_font);
                        self.set_label(l);
                        self.file = None;
                        ui.close_menu();
                    }
                }
            });
            if ui.button("Öffnen…").clicked() {
                self.open();
            }
            if ui.button("Speichern").clicked() {
                self.save(false);
            }
            if ui.button("Speichern unter…").clicked() {
                self.save(true);
            }
            ui.separator();
            if ui.add_enabled(!self.undo.is_empty(), egui::Button::new("Rückgängig")).clicked() {
                self.do_undo();
            }
            if ui.add_enabled(!self.redo.is_empty(), egui::Button::new("Wiederholen")).clicked() {
                self.do_redo();
            }
            ui.separator();
            if ui.button("Als Bild exportieren…").clicked() {
                self.export();
            }
            if ui.add(egui::Button::new(RichText::new("Drucken…").color(Color32::WHITE)).fill(ACCENT)).clicked() {
                self.print();
            }
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.toggle_value(&mut self.mono, "Druckansicht (Schwarz-Weiß)")
                    .on_hover_text("Zeigt das Etikett so, wie ein Thermodrucker es druckt (203 dpi, nur Schwarz und Weiß)");
            });
        });
    }

    fn left_panel(&mut self, ui: &mut egui::Ui) {
        ui.add_space(6.0);
        ui.label(RichText::new("Hinzufügen").strong().size(15.0));
        ui.add_space(4.0);
        let mut clicked: Option<Tool> = None;
        egui::Grid::new("tools").spacing(vec2(8.0, 8.0)).show(ui, |ui| {
            for (n, t) in Tool::ALL.iter().enumerate() {
                let sel = self.chooser == Some(*t);
                if tile(ui, vec2(92.0, 70.0), sel, Some(t.name()), |p, r| paint_tool(p, r, *t)).clicked() {
                    clicked = Some(*t);
                }
                if (n + 1) % 2 == 0 {
                    ui.end_row();
                }
            }
        });
        if let Some(t) = clicked {
            self.add_tool(t);
        }
        ui.add_space(10.0);
        ui.label(RichText::new("Ebenen").strong().size(15.0));
        ui.label(RichText::new("oben = vorne").size(12.0).color(TEXT_DIM));
        egui::ScrollArea::vertical().id_salt("layers").show(ui, |ui| {
            let mut pick = None;
            for el in self.label.elements.iter().rev() {
                let sel = self.selected == Some(el.id);
                let text = format!("{}  ·  {}", el.kind.name(), summary(el));
                if ui.add_sized([ui.available_width(), 24.0], egui::SelectableLabel::new(sel, text)).clicked() {
                    pick = Some(el.id);
                }
            }
            if let Some(id) = pick {
                self.selected = Some(id);
            }
        });
    }

    fn label_panel(&mut self, ui: &mut egui::Ui) {
        ui.add_space(6.0);
        ui.heading("Etikett");
        ui.add_space(4.0);
        ui.horizontal(|ui| {
            ui.label("Name");
            ui.add(egui::TextEdit::singleline(&mut self.label.name).desired_width(f32::INFINITY));
        });
        let (ow, oh) = (self.label.width_mm, self.label.height_mm);
        section(ui, "Größe");
        ui.horizontal_wrapped(|ui| {
            for (w, h) in LABEL_PRESETS {
                let sel = (self.label.width_mm - w).abs() < 0.01 && (self.label.height_mm - h).abs() < 0.01;
                if ui.selectable_label(sel, format!("{} × {}", fmt_mm(w), fmt_mm(h))).clicked() {
                    self.label.width_mm = w;
                    self.label.height_mm = h;
                }
            }
        });
        ui.horizontal(|ui| {
            ui.label("Breite");
            mm_value(ui, &mut self.label.width_mm, 5.0, 300.0);
            ui.label("Höhe");
            mm_value(ui, &mut self.label.height_mm, 5.0, 300.0);
        });
        if ui.button("Hochformat ↔ Querformat").clicked() {
            std::mem::swap(&mut self.label.width_mm, &mut self.label.height_mm);
        }
        if (ow, oh) != (self.label.width_mm, self.label.height_mm) {
            // Frames that covered the whole label follow the new size.
            let (nw, nh) = (self.label.width_mm, self.label.height_mm);
            for el in &mut self.label.elements {
                if let Kind::Frame(_) = el.kind {
                    if el.x.abs() < 0.01 && el.y.abs() < 0.01 && (el.w - ow).abs() < 0.05 && (el.h - oh).abs() < 0.05 {
                        el.w = nw;
                        el.h = nh;
                    }
                }
            }
            self.auto_zoom = true;
        }
        section(ui, "Export und Druck");
        ui.horizontal(|ui| {
            ui.label("Auflösung");
            ui.selectable_value(&mut self.export_dpi, 203, "203 dpi");
            ui.selectable_value(&mut self.export_dpi, 300, "300 dpi");
        });
        ui.checkbox(&mut self.export_mono, "Reines Schwarz-Weiß (wie Thermodrucker)");
        ui.add_space(14.0);
        egui::Frame::none().fill(ACCENT_SOFT).rounding(egui::Rounding::same(8.0)).inner_margin(egui::Margin::same(10.0)).show(ui, |ui| {
            ui.label(RichText::new("So geht's").strong());
            ui.label("• Links ein Element anklicken – es erscheint in der Mitte.");
            ui.label("• Elemente mit der Maus verschieben, am blauen Punkt die Größe ändern (mit Umschalt: Seitenverhältnis behalten).");
            ui.label("• Pfeiltasten verschieben, Entf löscht, Strg+D dupliziert, Strg+Z macht rückgängig.");
            ui.label("• Strg + Mausrad zoomt.");
        });
        ui.add_space(8.0);
        ui.label(RichText::new(format!("{} Elemente", self.label.elements.len())).color(TEXT_DIM));
    }

    fn right_panel(&mut self, ui: &mut egui::Ui) {
        egui::ScrollArea::vertical().id_salt("props").show(ui, |ui| {
            let names = self.rc.fonts.names.clone();
            let (lw, lh) = (self.label.width_mm, self.label.height_mm);
            let mut action = None;
            if let Some(id) = self.selected {
                if let Some(el) = self.label.elements.iter_mut().find(|e| e.id == id) {
                    ui.add_space(6.0);
                    ui.horizontal(|ui| {
                        ui.heading(el.kind.name());
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            if ui.button("×").on_hover_text("Auswahl aufheben").clicked() {
                                action = Some(Action::None);
                            }
                        });
                    });
                    let a = element_panel(ui, el, &names, &mut self.rc, lw, lh, &self.thumbs);
                    if !matches!(a, Action::None) {
                        action = Some(a);
                    } else if action.is_some() {
                        // close button pressed
                        self.selected = None;
                        action = None;
                    }
                } else {
                    self.selected = None;
                }
            }
            if let Some(a) = action {
                self.apply(a);
            }
            if self.selected.is_none() {
                self.label_panel(ui);
            }
        });
    }

    fn chooser_window(&mut self, ctx: &egui::Context) {
        let tool = match self.chooser {
            Some(t) => t,
            None => return,
        };
        let title = match tool {
            Tool::Icon => "Icon wählen",
            Tool::Shape => "Form wählen",
            Tool::Frame => "Rahmen wählen",
            Tool::Barcode => "Barcode-Art wählen",
            _ => "Wählen",
        };
        let mut open = true;
        let mut picked: Option<(Kind, f32, f32, bool)> = None;
        let lw = self.label.width_mm;
        let lh = self.label.height_mm;
        let font = self.default_font.clone();
        let thumbs = &self.thumbs;
        egui::Window::new(title)
            .collapsible(false)
            .resizable(false)
            .open(&mut open)
            .anchor(Align2::CENTER_CENTER, vec2(0.0, 0.0))
            .show(ctx, |ui| match tool {
                Tool::Icon => {
                    egui::Grid::new("pick_icons").spacing(vec2(8.0, 8.0)).show(ui, |ui| {
                        for (n, k) in IconKind::ALL.iter().enumerate() {
                            let key = format!("icon:{:?}", k);
                            if tile(ui, vec2(70.0, 70.0), false, Some(k.name()), |p, r| paint_thumb(p, r, thumbs.get(&key))).clicked() {
                                let s = (lh * 0.4).clamp(4.0, 14.0);
                                picked = Some((new_icon(*k), s, s, false));
                            }
                            if (n + 1) % 5 == 0 {
                                ui.end_row();
                            }
                        }
                    });
                }
                Tool::Shape => {
                    egui::Grid::new("pick_shapes").spacing(vec2(8.0, 8.0)).show(ui, |ui| {
                        for k in ShapeKind::ALL {
                            let key = format!("shape:{:?}", k);
                            if tile(ui, vec2(96.0, 80.0), false, Some(k.name().split(' ').next().unwrap_or("")), |p, r| paint_thumb(p, r, thumbs.get(&key)))
                                .on_hover_text(k.name())
                                .clicked()
                            {
                                let (w, h) = if k == ShapeKind::Line { ((lw * 0.7).min(40.0), 1.5) } else { ((lh * 0.6).min(18.0), (lh * 0.45).min(12.0)) };
                                picked = Some((new_shape(k), w, h, false));
                            }
                        }
                    });
                }
                Tool::Frame => {
                    egui::Grid::new("pick_frames").spacing(vec2(8.0, 8.0)).show(ui, |ui| {
                        for (n, k) in FrameStyle::ALL.iter().enumerate() {
                            let key = format!("frame:{:?}", k);
                            if tile(ui, vec2(110.0, 90.0), false, Some(k.name()), |p, r| paint_thumb(p, r, thumbs.get(&key))).clicked() {
                                picked = Some((new_frame(*k), lw, lh, true));
                            }
                            if (n + 1) % 4 == 0 {
                                ui.end_row();
                            }
                        }
                    });
                }
                Tool::Barcode => {
                    for f in BarFormat::ALL {
                        let resp = ui.add_sized([300.0, 34.0], egui::Button::new(RichText::new(f.name()).strong()));
                        ui.label(RichText::new(f.hint()).size(12.0).color(TEXT_DIM));
                        if resp.clicked() {
                            picked = Some((new_barcode(&font, f), (lw * 0.7).min(40.0), (lh * 0.5).clamp(6.0, 16.0), false));
                        }
                    }
                }
                _ => {}
            });
        if let Some((kind, w, h, to_back)) = picked {
            if to_back {
                let id = self.label.push(0.0, 0.0, w, h, kind);
                if let Some(el) = self.label.elements.pop() {
                    self.label.elements.insert(0, el);
                }
                self.selected = Some(id);
            } else {
                self.add_centered(kind, w, h);
            }
            self.chooser = None;
        } else if !open {
            self.chooser = None;
        }
    }

    fn canvas(&mut self, ui: &mut egui::Ui) {
        let rect = ui.available_rect_before_wrap();
        let resp = ui.allocate_rect(rect, Sense::click_and_drag());
        let ctx = ui.ctx().clone();
        let ppp = ctx.pixels_per_point();
        let lw = self.label.width_mm.max(1.0);
        let lh = self.label.height_mm.max(1.0);
        if self.auto_zoom {
            let z = ((rect.width() - 80.0) / lw).min((rect.height() - 90.0) / lh);
            self.zoom = z.clamp(1.0, 60.0);
        }
        if resp.hovered() {
            let zd = ui.input(|i| i.zoom_delta());
            if (zd - 1.0).abs() > 0.001 {
                self.zoom = (self.zoom * zd).clamp(1.0, 60.0);
                self.auto_zoom = false;
            }
        }
        let z = self.zoom;
        let lrect = Rect::from_center_size(rect.center() - vec2(0.0, 10.0), vec2(lw * z, lh * z));
        let ppm = if self.mono { PRINT_DPMM } else { (z * ppp).clamp(4.0, 24.0) };
        self.ensure_texture(&ctx, ppm);

        let to_mm = |p: Pos2| pos2((p.x - lrect.min.x) / z, (p.y - lrect.min.y) / z);
        let to_screen = |p: Pos2| pos2(lrect.min.x + p.x * z, lrect.min.y + p.y * z);

        // ---- interaction
        if resp.drag_started() {
            if let Some(sp) = resp.interact_pointer_pos() {
                let pm = to_mm(sp);
                let mut started = false;
                if let Some(id) = self.selected {
                    if let Some(el) = self.label.find(id) {
                        let hs = to_screen(from_local(el, el.w, el.h));
                        if hs.distance(sp) < 12.0 {
                            self.drag = Some(Drag { id, mode: DragMode::Resize, start: pm, orig: (el.x, el.y, el.w, el.h), aspect: el.w / el.h.max(0.01) });
                            started = true;
                        }
                    }
                }
                if !started {
                    match hit(&self.label, pm) {
                        Some(id) => {
                            if let Some(el) = self.label.find(id) {
                                self.drag = Some(Drag { id, mode: DragMode::Move, start: pm, orig: (el.x, el.y, el.w, el.h), aspect: el.w / el.h.max(0.01) });
                            }
                            self.selected = Some(id);
                        }
                        None => {
                            self.selected = None;
                            self.drag = None;
                        }
                    }
                }
            }
        }
        self.guides = (false, false);
        if resp.dragged() {
            if let (Some(d), Some(sp)) = (self.drag, resp.interact_pointer_pos()) {
                let pm = to_mm(sp);
                let shift = ui.input(|i| i.modifiers.shift);
                let mut guides = (false, false);
                if let Some(el) = self.label.find_mut(d.id) {
                    let (ox, oy, ow, oh) = d.orig;
                    match d.mode {
                        DragMode::Move => {
                            let mut nx = ((ox + pm.x - d.start.x) * 10.0).round() / 10.0;
                            let mut ny = ((oy + pm.y - d.start.y) * 10.0).round() / 10.0;
                            if ((nx + el.w / 2.0) - lw / 2.0).abs() < 0.7 {
                                nx = (lw - el.w) / 2.0;
                                guides.0 = true;
                            }
                            if ((ny + el.h / 2.0) - lh / 2.0).abs() < 0.7 {
                                ny = (lh - el.h) / 2.0;
                                guides.1 = true;
                            }
                            el.x = nx;
                            el.y = ny;
                        }
                        DragMode::Resize => {
                            let (s, c) = el.rotation.to_radians().sin_cos();
                            let wx = pm.x - d.start.x;
                            let wy = pm.y - d.start.y;
                            let lx = wx * c + wy * s;
                            let ly = -wx * s + wy * c;
                            let mut nw = (ow + lx).max(1.0);
                            let mut nh = (oh + ly).max(0.3);
                            let keep = shift || matches!(el.kind, Kind::Qr(_) | Kind::Icon(_));
                            if keep {
                                let a = d.aspect.max(0.01);
                                if nw / a > nh {
                                    nh = nw / a;
                                } else {
                                    nw = nh * a;
                                }
                            }
                            nw = (nw * 10.0).round() / 10.0;
                            nh = (nh * 10.0).round() / 10.0;
                            // keep the opposite corner where it was
                            let px = ox + ow / 2.0 + (-ow / 2.0) * c - (-oh / 2.0) * s;
                            let py = oy + oh / 2.0 + (-ow / 2.0) * s + (-oh / 2.0) * c;
                            el.x = px - nw / 2.0 - ((-nw / 2.0) * c - (-nh / 2.0) * s);
                            el.y = py - nh / 2.0 - ((-nw / 2.0) * s + (-nh / 2.0) * c);
                            el.w = nw;
                            el.h = nh;
                        }
                    }
                }
                self.guides = guides;
            }
        }
        if resp.drag_stopped() {
            self.drag = None;
        }
        if resp.clicked() {
            if let Some(sp) = resp.interact_pointer_pos() {
                self.selected = hit(&self.label, to_mm(sp));
            }
        }
        if let Some(hp) = resp.hover_pos() {
            let mut cursor = None;
            if let Some(id) = self.selected {
                if let Some(el) = self.label.find(id) {
                    if to_screen(from_local(el, el.w, el.h)).distance(hp) < 12.0 {
                        cursor = Some(egui::CursorIcon::ResizeNwSe);
                    }
                }
            }
            if cursor.is_none() && hit(&self.label, to_mm(hp)).is_some() {
                cursor = Some(if self.drag.is_some() { egui::CursorIcon::Grabbing } else { egui::CursorIcon::Grab });
            }
            if let Some(c) = cursor {
                ctx.set_cursor_icon(c);
            }
        }

        // ---- drawing
        let painter = ui.painter_at(rect);
        painter.rect_filled(rect, 0.0, CANVAS_BG);
        painter.rect_filled(lrect.translate(vec2(0.0, 4.0)).expand(3.0), 9.0, Color32::from_black_alpha(14));
        painter.rect_filled(lrect.translate(vec2(0.0, 1.5)).expand(1.0), 5.0, Color32::from_black_alpha(22));
        if let Some(t) = &self.tex {
            painter.image(t.id(), lrect, Rect::from_min_max(pos2(0.0, 0.0), pos2(1.0, 1.0)), Color32::WHITE);
        }
        painter.rect_stroke(lrect, 1.0, Stroke::new(1.0f32, Color32::from_gray(185)));
        painter.text(
            pos2(lrect.center().x, lrect.bottom() + 18.0),
            Align2::CENTER_CENTER,
            format!("{}  ·  {} × {} mm", self.label.name, fmt_mm(lw), fmt_mm(lh)),
            FontId::proportional(13.0),
            TEXT_DIM,
        );
        if self.guides.0 {
            painter.line_segment([to_screen(pos2(lw / 2.0, 0.0)), to_screen(pos2(lw / 2.0, lh))], Stroke::new(1.0f32, GUIDE));
        }
        if self.guides.1 {
            painter.line_segment([to_screen(pos2(0.0, lh / 2.0)), to_screen(pos2(lw, lh / 2.0))], Stroke::new(1.0f32, GUIDE));
        }
        if let Some(hp) = resp.hover_pos() {
            if let Some(hid) = hit(&self.label, to_mm(hp)) {
                if Some(hid) != self.selected {
                    if let Some(el) = self.label.find(hid) {
                        let pts: Vec<Pos2> = [(0.0, 0.0), (el.w, 0.0), (el.w, el.h), (0.0, el.h)]
                            .iter()
                            .map(|(x, y)| to_screen(from_local(el, *x, *y)))
                            .collect();
                        painter.add(egui::Shape::closed_line(pts, Stroke::new(1.0f32, Color32::from_rgba_unmultiplied(0x1f, 0x7a, 0xe0, 110))));
                    }
                }
            }
        }
        if let Some(id) = self.selected {
            if let Some(el) = self.label.find(id) {
                let pts: Vec<Pos2> = [(0.0, 0.0), (el.w, 0.0), (el.w, el.h), (0.0, el.h)]
                    .iter()
                    .map(|(x, y)| to_screen(from_local(el, *x, *y)))
                    .collect();
                painter.add(egui::Shape::closed_line(pts.clone(), Stroke::new(1.5f32, ACCENT)));
                for p in &pts[..3] {
                    painter.circle_filled(*p, 2.5, ACCENT);
                }
                painter.circle(pts[2], 6.5, Color32::WHITE, Stroke::new(2.0f32, ACCENT));
            }
        }
    }

    fn screenshot_logic(&mut self, ctx: &egui::Context) {
        let path = match &self.shot {
            Some(p) => p.clone(),
            None => return,
        };
        self.frames += 1;
        ctx.request_repaint();
        if self.frames >= 120 && !self.shot_sent {
            ctx.send_viewport_cmd(egui::ViewportCommand::Screenshot);
            self.shot_sent = true;
        }
        let shots: Vec<std::sync::Arc<egui::ColorImage>> = ctx.input(|i| {
            i.raw
                .events
                .iter()
                .filter_map(|e| if let egui::Event::Screenshot { image, .. } = e { Some(image.clone()) } else { None })
                .collect()
        });
        for img in shots {
            let mut data = Vec::with_capacity(img.pixels.len() * 4);
            for c in &img.pixels {
                data.extend_from_slice(&c.to_srgba_unmultiplied());
            }
            if let Some(parent) = path.parent() {
                let _ = std::fs::create_dir_all(parent);
            }
            if let Some(buf) = image::RgbaImage::from_raw(img.size[0] as u32, img.size[1] as u32, data) {
                let _ = buf.save(&path);
            }
            ctx.send_viewport_cmd(egui::ViewportCommand::Close);
        }
        if self.frames > 900 {
            ctx.send_viewport_cmd(egui::ViewportCommand::Close);
        }
    }
}

impl eframe::App for App {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.shortcuts(ctx);

        egui::TopBottomPanel::top("top")
            .frame(egui::Frame::none().fill(Color32::WHITE).inner_margin(egui::Margin::symmetric(10.0, 8.0)).stroke(Stroke::new(1.0f32, Color32::from_gray(225))))
            .show(ctx, |ui| self.top_bar(ui));

        egui::TopBottomPanel::bottom("bottom")
            .frame(egui::Frame::none().fill(Color32::WHITE).inner_margin(egui::Margin::symmetric(12.0, 6.0)).stroke(Stroke::new(1.0f32, Color32::from_gray(225))))
            .show(ctx, |ui| {
                ui.horizontal(|ui| {
                    ui.label(RichText::new(&self.status).color(TEXT_DIM));
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui.button("Einpassen").clicked() {
                            self.auto_zoom = true;
                        }
                        let pct = self.zoom / (96.0 / 25.4) * 100.0;
                        ui.label(format!("{:.0} %", pct));
                        if ui.add(egui::Slider::new(&mut self.zoom, 1.0..=60.0).show_value(false)).changed() {
                            self.auto_zoom = false;
                        }
                        ui.label("Zoom");
                    });
                });
            });

        egui::SidePanel::left("left")
            .resizable(false)
            .exact_width(212.0)
            .frame(egui::Frame::none().fill(Color32::from_rgb(0xf7, 0xf8, 0xfa)).inner_margin(egui::Margin::same(10.0)))
            .show(ctx, |ui| self.left_panel(ui));

        egui::SidePanel::right("right")
            .resizable(false)
            .exact_width(330.0)
            .frame(egui::Frame::none().fill(Color32::from_rgb(0xfb, 0xfc, 0xfd)).inner_margin(egui::Margin::same(12.0)))
            .show(ctx, |ui| self.right_panel(ui));

        egui::CentralPanel::default().frame(egui::Frame::none().fill(CANVAS_BG)).show(ctx, |ui| self.canvas(ui));

        self.chooser_window(ctx);
        self.commit_undo(ctx);
        self.screenshot_logic(ctx);
        if self.has_live_time() {
            ctx.request_repaint_after(std::time::Duration::from_secs(1));
        }
    }
}
