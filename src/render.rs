//! Draws a label into a pixel image at a chosen resolution (pixels per mm).
//! Everything is black ink on a white label, as on a thermal printer.

use crate::barcode;
use crate::fonts::FontLib;
use crate::icons;
use crate::imageproc;
use crate::model::*;
use ab_glyph::{point, Font, FontArc, GlyphId, PxScale, PxScaleFont, ScaleFont};
use chrono::{Datelike, Local, TimeZone};
use image::RgbaImage;
use std::collections::HashMap;
use tiny_skia::{
    Color, FillRule, FilterQuality, LineCap, LineJoin, Paint, PathBuilder, Pixmap, PixmapPaint,
    PremultipliedColorU8, Stroke, StrokeDash, Transform,
};

/// Printer resolution: 203 dpi = 8 dots per mm (estimated, typical for
/// the small thermal label printers this kind of app drives).
pub const PRINT_DPMM: f32 = 8.0;

#[derive(Clone)]
pub struct Ink {
    pub w: usize,
    pub h: usize,
    pub a: Vec<u8>,
}

impl Ink {
    pub fn new(w: usize, h: usize) -> Self {
        Ink { w, h, a: vec![0; w * h] }
    }
    pub fn plot(&mut self, x: i32, y: i32, v: u8) {
        if x < 0 || y < 0 || x as usize >= self.w || y as usize >= self.h {
            return;
        }
        let i = y as usize * self.w + x as usize;
        if v > self.a[i] {
            self.a[i] = v;
        }
    }
    pub fn fill_rect(&mut self, x0: f32, y0: f32, x1: f32, y1: f32) {
        let xa = x0.round().max(0.0) as usize;
        let xb = (x1.round().max(0.0) as usize).min(self.w);
        let ya = y0.round().max(0.0) as usize;
        let yb = (y1.round().max(0.0) as usize).min(self.h);
        for y in ya..yb {
            for x in xa..xb {
                self.a[y * self.w + x] = 255;
            }
        }
    }
    pub fn invert(&mut self) {
        for v in &mut self.a {
            *v = 255 - *v;
        }
    }
    pub fn from_pixmap(pm: &Pixmap) -> Ink {
        Ink { w: pm.width() as usize, h: pm.height() as usize, a: pm.pixels().iter().map(|p| p.alpha()).collect() }
    }
    pub fn to_pixmap(&self) -> Option<Pixmap> {
        let mut pm = Pixmap::new(self.w as u32, self.h as u32)?;
        for (p, a) in pm.pixels_mut().iter_mut().zip(self.a.iter()) {
            *p = PremultipliedColorU8::from_rgba(0, 0, 0, *a).unwrap_or(PremultipliedColorU8::TRANSPARENT);
        }
        Some(pm)
    }
}

pub struct RenderCtx {
    pub fonts: FontLib,
    sources: HashMap<String, Option<RgbaImage>>,
    processed: HashMap<String, Ink>,
    sample: RgbaImage,
}

impl RenderCtx {
    pub fn new() -> Self {
        RenderCtx { fonts: FontLib::new(), sources: HashMap::new(), processed: HashMap::new(), sample: imageproc::sample_picture() }
    }

    /// Forget a loaded picture so it is read again.
    pub fn reload(&mut self, path: &str) {
        self.sources.remove(path);
        self.processed.clear();
    }

    pub fn picture_size(&mut self, path: &str) -> Option<(u32, u32)> {
        self.source(path).map(|i| (i.width(), i.height()))
    }

    fn source(&mut self, path: &str) -> Option<&RgbaImage> {
        if path.is_empty() {
            return Some(&self.sample);
        }
        if !self.sources.contains_key(path) {
            let img = image::open(path).ok().map(|i| {
                let i = i.to_rgba8();
                // Keep big photos manageable.
                let max = 1600u32;
                if i.width() > max || i.height() > max {
                    let s = max as f32 / i.width().max(i.height()) as f32;
                    image::imageops::resize(
                        &i,
                        ((i.width() as f32 * s) as u32).max(1),
                        ((i.height() as f32 * s) as u32).max(1),
                        image::imageops::FilterType::Triangle,
                    )
                } else {
                    i
                }
            });
            self.sources.insert(path.to_string(), img);
        }
        self.sources.get(path).and_then(|o| o.as_ref())
    }
}

// ---------------------------------------------------------------- text

pub fn pt_to_px(pt: f32, ppm: f32) -> f32 {
    (pt * 25.4 / 72.0 * ppm).max(1.0)
}

fn measure(sf: &PxScaleFont<&FontArc>, s: &str, ls: f32) -> f32 {
    let mut w = 0.0;
    let mut prev: Option<GlyphId> = None;
    let mut n = 0;
    for c in s.chars() {
        let id = sf.glyph_id(c);
        if let Some(p) = prev {
            w += sf.kern(p, id);
        }
        w += sf.h_advance(id);
        n += 1;
        prev = Some(id);
    }
    if n > 1 {
        w += ls * (n - 1) as f32;
    }
    w
}

fn wrap(sf: &PxScaleFont<&FontArc>, text: &str, ls: f32, max_w: f32) -> Vec<String> {
    let mut lines = Vec::new();
    for para in text.split('\n') {
        if para.is_empty() {
            lines.push(String::new());
            continue;
        }
        let mut cur = String::new();
        for word in para.split(' ') {
            let cand = if cur.is_empty() { word.to_string() } else { format!("{} {}", cur, word) };
            if cur.is_empty() || measure(sf, &cand, ls) <= max_w {
                cur = cand;
            } else {
                lines.push(std::mem::take(&mut cur));
                cur = word.to_string();
            }
        }
        lines.push(cur);
    }
    lines
}

/// Height (mm) the text needs inside a box of the given width.
pub fn text_height_mm(t: &TextProps, text: &str, width_mm: f32, fonts: &mut FontLib) -> f32 {
    let ppm = PRINT_DPMM;
    let (font, _, _) = fonts.get(&t.font, t.bold, t.italic);
    let px = pt_to_px(t.size_pt, ppm);
    let sf = font.as_scaled(PxScale::from(px));
    let ls = t.letter_spacing * ppm;
    let lines = wrap(&sf, text, ls, width_mm * ppm);
    let line_h = (sf.height() + sf.line_gap()) * t.line_spacing.max(0.3);
    let total = line_h * (lines.len().max(1) as f32 - 1.0) + sf.height();
    total / ppm + 0.6
}

/// Draws text into the box (bx, by, bw, bh) of `ink`, centred vertically.
pub fn draw_text(ink: &mut Ink, bx: f32, by: f32, bw: f32, bh: f32, t: &TextProps, text: &str, ppm: f32, fonts: &mut FontLib) {
    let (font, fake_bold, fake_italic) = fonts.get(&t.font, t.bold, t.italic);
    let px = pt_to_px(t.size_pt, ppm);
    let scale = PxScale::from(px);
    let sf = font.as_scaled(scale);
    let ls = t.letter_spacing * ppm;
    let lines = wrap(&sf, text, ls, bw);
    let line_h = (sf.height() + sf.line_gap()) * t.line_spacing.max(0.3);
    let total = line_h * (lines.len().max(1) as f32 - 1.0) + sf.height();
    let top = by + (bh - total) / 2.0;
    let bold_px = if fake_bold { (px * 0.045).round().max(1.0) as i32 } else { 0 };
    let deco_h = (px * 0.06).max(1.0);

    for (i, line) in lines.iter().enumerate() {
        let lw = measure(&sf, line, ls) + bold_px as f32;
        let x0 = match t.align {
            Align::Left => bx,
            Align::Center => bx + (bw - lw) / 2.0,
            Align::Right => bx + bw - lw,
        };
        let baseline = top + i as f32 * line_h + sf.ascent();
        let mut x = x0;
        let mut prev: Option<GlyphId> = None;
        for c in line.chars() {
            let id = sf.glyph_id(c);
            if let Some(p) = prev {
                x += sf.kern(p, id);
            }
            let g = id.with_scale_and_position(scale, point(x, baseline));
            if let Some(og) = font.outline_glyph(g) {
                let b = og.px_bounds();
                let minx = b.min.x as i32;
                let miny = b.min.y as i32;
                og.draw(|gx, gy, cov| {
                    let yy = miny + gy as i32;
                    let shear = if fake_italic { ((baseline - yy as f32) * 0.2).round() as i32 } else { 0 };
                    let xx = minx + gx as i32 + shear;
                    let v = (cov.clamp(0.0, 1.0) * 255.0) as u8;
                    for d in 0..=bold_px {
                        ink.plot(xx + d, yy, v);
                    }
                });
            }
            x += sf.h_advance(id) + ls;
            prev = Some(id);
        }
        if t.underline && !line.is_empty() {
            let y = baseline + px * 0.1;
            ink.fill_rect(x0, y, x0 + lw, y + deco_h);
        }
        if t.strike && !line.is_empty() {
            let y = baseline - sf.ascent() * 0.33;
            ink.fill_rect(x0, y, x0 + lw, y + deco_h);
        }
    }
}

// ---------------------------------------------------------------- time

const WEEKDAYS: [&str; 7] = ["Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag"];
const MONTHS: [&str; 12] = [
    "Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember",
];

pub fn format_time(format: &str, live: bool, timestamp: i64, offset_days: i32) -> String {
    let base = if live {
        Local::now()
    } else {
        Local.timestamp_opt(timestamp, 0).single().unwrap_or_else(Local::now)
    };
    let dt = base + chrono::Duration::days(offset_days as i64);
    let f = format
        .replace("{WT}", WEEKDAYS[dt.weekday().num_days_from_monday() as usize])
        .replace("{MON}", MONTHS[dt.month0() as usize]);
    use std::fmt::Write;
    let mut s = String::new();
    if write!(s, "{}", dt.format(&f)).is_err() {
        return f;
    }
    s
}

pub fn time_text(t: &TimeProps) -> String {
    format!("{}{}", t.prefix, format_time(&t.format, t.live, t.timestamp, t.offset_days))
}

// ---------------------------------------------------------------- shapes

fn black() -> Paint<'static> {
    let mut p = Paint::default();
    p.set_color_rgba8(0, 0, 0, 255);
    p.anti_alias = true;
    p
}

fn stroke_for(width: f32, style: LineStyle) -> Stroke {
    let mut s = Stroke::default();
    s.width = width.max(1.0);
    s.line_join = LineJoin::Miter;
    match style {
        LineStyle::Solid => {}
        LineStyle::Dashed => {
            s.dash = StrokeDash::new(vec![s.width * 4.0, s.width * 2.5], 0.0);
        }
        LineStyle::Dotted => {
            s.line_cap = LineCap::Round;
            s.dash = StrokeDash::new(vec![0.01, s.width * 2.2], 0.0);
        }
    }
    s
}

fn push_round_rect(pb: &mut PathBuilder, x: f32, y: f32, w: f32, h: f32, r: f32) {
    let r = r.min(w / 2.0).min(h / 2.0).max(0.0);
    let k = 0.5523 * r;
    pb.move_to(x + r, y);
    pb.line_to(x + w - r, y);
    pb.cubic_to(x + w - r + k, y, x + w, y + r - k, x + w, y + r);
    pb.line_to(x + w, y + h - r);
    pb.cubic_to(x + w, y + h - r + k, x + w - r + k, y + h, x + w - r, y + h);
    pb.line_to(x + r, y + h);
    pb.cubic_to(x + r - k, y + h, x, y + h - r + k, x, y + h - r);
    pb.line_to(x, y + r);
    pb.cubic_to(x, y + r - k, x + r - k, y, x + r, y);
    pb.close();
}

fn draw_shape(pm: &mut Pixmap, s: &ShapeProps, ppm: f32) {
    let w = pm.width() as f32;
    let h = pm.height() as f32;
    let sw = (s.stroke_mm * ppm).max(1.0);
    let paint = black();
    let inset = if s.filled { 0.0 } else { sw / 2.0 };
    let mut pb = PathBuilder::new();
    match s.shape {
        ShapeKind::Rect => {
            if let Some(r) = tiny_skia::Rect::from_xywh(inset, inset, w - 2.0 * inset, h - 2.0 * inset) {
                pb.push_rect(r);
            }
        }
        ShapeKind::RoundRect => push_round_rect(&mut pb, inset, inset, w - 2.0 * inset, h - 2.0 * inset, s.corner_mm * ppm),
        ShapeKind::Ellipse => {
            if let Some(r) = tiny_skia::Rect::from_xywh(inset, inset, w - 2.0 * inset, h - 2.0 * inset) {
                pb.push_oval(r);
            }
        }
        ShapeKind::Triangle => {
            pb.move_to(w / 2.0, inset);
            pb.line_to(w - inset, h - inset);
            pb.line_to(inset, h - inset);
            pb.close();
        }
        ShapeKind::Line => {
            pb.move_to(0.0, h / 2.0);
            pb.line_to(w, h / 2.0);
        }
    }
    if let Some(path) = pb.finish() {
        if s.filled && s.shape != ShapeKind::Line {
            pm.fill_path(&path, &paint, FillRule::Winding, Transform::identity(), None);
        } else {
            let st = stroke_for(sw, s.style);
            pm.stroke_path(&path, &paint, &st, Transform::identity(), None);
        }
    }
}

fn draw_frame(pm: &mut Pixmap, f: &FrameProps, ppm: f32) {
    let w = pm.width() as f32;
    let h = pm.height() as f32;
    let sw = (f.stroke_mm * ppm).max(1.0);
    let paint = black();
    let m = w.min(h);
    let rect_path = |inset: f32, radius: f32| {
        let mut pb = PathBuilder::new();
        push_round_rect(&mut pb, inset, inset, w - 2.0 * inset, h - 2.0 * inset, radius);
        pb.finish()
    };
    let stroke = |pm: &mut Pixmap, path: Option<tiny_skia::Path>, st: &Stroke| {
        if let Some(p) = path {
            pm.stroke_path(&p, &paint, st, Transform::identity(), None);
        }
    };
    match f.style {
        FrameStyle::Single => stroke(pm, rect_path(sw / 2.0, 0.0), &stroke_for(sw, LineStyle::Solid)),
        FrameStyle::Double => {
            stroke(pm, rect_path(sw / 2.0, 0.0), &stroke_for(sw, LineStyle::Solid));
            let thin = (sw * 0.5).max(1.0);
            stroke(pm, rect_path(sw * 2.6, 0.0), &stroke_for(thin, LineStyle::Solid));
        }
        FrameStyle::Rounded => stroke(pm, rect_path(sw / 2.0, m * 0.14), &stroke_for(sw, LineStyle::Solid)),
        FrameStyle::Dashed => stroke(pm, rect_path(sw / 2.0, m * 0.06), &stroke_for(sw, LineStyle::Dashed)),
        FrameStyle::Dotted => stroke(pm, rect_path(sw, m * 0.06), &stroke_for(sw * 1.3, LineStyle::Dotted)),
        FrameStyle::Corners => {
            let l = m * 0.22;
            let i = sw / 2.0;
            let mut pb = PathBuilder::new();
            for (cx, cy, dx, dy) in [(i, i, 1.0, 1.0), (w - i, i, -1.0, 1.0), (w - i, h - i, -1.0, -1.0), (i, h - i, 1.0, -1.0)] {
                pb.move_to(cx + dx * l, cy);
                pb.line_to(cx, cy);
                pb.line_to(cx, cy + dy * l);
            }
            let mut st = stroke_for(sw * 1.4, LineStyle::Solid);
            st.line_cap = LineCap::Square;
            stroke(pm, pb.finish(), &st);
        }
        FrameStyle::Ornament => {
            let thin = (sw * 0.5).max(1.0);
            let d = m * 0.07;
            stroke(pm, rect_path(d, 0.0), &stroke_for(sw, LineStyle::Solid));
            stroke(pm, rect_path(d + sw * 2.2, 0.0), &stroke_for(thin, LineStyle::Solid));
            let mut pb = PathBuilder::new();
            for (cx, cy) in [(d, d), (w - d, d), (w - d, h - d), (d, h - d)] {
                let r = d * 0.95;
                pb.move_to(cx, cy - r);
                pb.line_to(cx + r, cy);
                pb.line_to(cx, cy + r);
                pb.line_to(cx - r, cy);
                pb.close();
            }
            if let Some(p) = pb.finish() {
                pm.fill_path(&p, &paint, FillRule::Winding, Transform::identity(), None);
            }
        }
        FrameStyle::Scallop => {
            let r = (m * 0.05).max(sw * 1.5);
            let inset = r + sw / 2.0;
            let mut pb = PathBuilder::new();
            let ix0 = inset;
            let iy0 = inset;
            let ix1 = w - inset;
            let iy1 = h - inset;
            let nx = ((ix1 - ix0) / (2.0 * r)).round().max(1.0) as usize;
            let ny = ((iy1 - iy0) / (2.0 * r)).round().max(1.0) as usize;
            let stepx = (ix1 - ix0) / nx as f32;
            let stepy = (iy1 - iy0) / ny as f32;
            let k = 0.75;
            pb.move_to(ix0, iy0);
            for i in 0..nx {
                let a = ix0 + i as f32 * stepx;
                pb.quad_to(a + stepx / 2.0, iy0 - stepx * k, a + stepx, iy0);
            }
            for i in 0..ny {
                let a = iy0 + i as f32 * stepy;
                pb.quad_to(ix1 + stepy * k, a + stepy / 2.0, ix1, a + stepy);
            }
            for i in 0..nx {
                let a = ix1 - i as f32 * stepx;
                pb.quad_to(a - stepx / 2.0, iy1 + stepx * k, a - stepx, iy1);
            }
            for i in 0..ny {
                let a = iy1 - i as f32 * stepy;
                pb.quad_to(ix0 - stepy * k, a - stepy / 2.0, ix0, a - stepy);
            }
            pb.close();
            let mut st = stroke_for(sw, LineStyle::Solid);
            st.line_join = LineJoin::Round;
            stroke(pm, pb.finish(), &st);
        }
    }
}

// ---------------------------------------------------------------- codes

fn draw_barcode(ink: &mut Ink, b: &BarcodeProps, ppm: f32, fonts: &mut FontLib) -> Result<(), String> {
    let code = barcode::encode(b.format, &b.data)?;
    let bw = ink.w as f32;
    let bh = ink.h as f32;
    let n = code.modules.len().max(1) as f32;
    let raw = bw / n;
    let mw = if raw >= 1.0 { raw.floor() } else { raw };
    let x0 = ((bw - mw * n) / 2.0).floor();
    let text_h = if b.text_pos == TextPos::None { 0.0 } else { pt_to_px(b.text_size_pt, ppm) * 1.25 };
    let (bar_top, bar_bot, text_top) = match b.text_pos {
        TextPos::None => (0.0, bh, 0.0),
        TextPos::Below => (0.0, (bh - text_h).max(bh * 0.3), (bh - text_h).max(bh * 0.3)),
        TextPos::Above => ((text_h).min(bh * 0.7), bh, 0.0),
    };
    let long_extra = if b.long_guards && b.text_pos == TextPos::Below { text_h * 0.5 } else { 0.0 };
    for (i, on) in code.modules.iter().enumerate() {
        if *on {
            let xa = x0 + i as f32 * mw;
            let bottom = if code.guard[i] { (bar_bot + long_extra).min(bh) } else { bar_bot };
            ink.fill_rect(xa, bar_top, xa + mw, bottom);
        }
    }
    if b.text_pos != TextPos::None {
        let mut t = TextProps::new("", &b.font);
        t.size_pt = b.text_size_pt;
        t.align = Align::Center;
        t.letter_spacing = 0.0;
        if b.long_guards && b.text_pos == TextPos::Below && !code.segments.is_empty() {
            for (s0, s1, txt) in &code.segments {
                let xa = x0 + *s0 as f32 * mw;
                let xb = x0 + *s1 as f32 * mw;
                draw_text(ink, xa, text_top, xb - xa, text_h, &t, txt, ppm, fonts);
            }
        } else {
            draw_text(ink, 0.0, text_top, bw, text_h, &t, &code.text, ppm, fonts);
        }
    }
    Ok(())
}

fn draw_qr(ink: &mut Ink, q: &QrProps) -> Result<(), String> {
    use qrcodegen::{QrCode, QrCodeEcc};
    let ecc = match q.ecc {
        Ecc::L => QrCodeEcc::Low,
        Ecc::M => QrCodeEcc::Medium,
        Ecc::Q => QrCodeEcc::Quartile,
        Ecc::H => QrCodeEcc::High,
    };
    if q.data.is_empty() {
        return Err("Bitte Inhalt eingeben".into());
    }
    let code = QrCode::encode_text(&q.data, ecc).map_err(|_| "Zu viel Text für einen QR-Code".to_string())?;
    let n = code.size() as f32;
    let side = (ink.w.min(ink.h)) as f32;
    let raw = side / n;
    let m = if raw >= 1.0 { raw.floor() } else { raw };
    let ox = ((ink.w as f32 - m * n) / 2.0).floor();
    let oy = ((ink.h as f32 - m * n) / 2.0).floor();
    for y in 0..code.size() {
        for x in 0..code.size() {
            if code.get_module(x, y) {
                let xa = ox + x as f32 * m;
                let ya = oy + y as f32 * m;
                ink.fill_rect(xa, ya, xa + m, ya + m);
            }
        }
    }
    Ok(())
}

fn draw_error(ink: &mut Ink) {
    // A crossed box shows that the content can't be encoded.
    let w = ink.w as f32;
    let h = ink.h as f32;
    let t = 1.0f32.max(w.min(h) * 0.03);
    ink.fill_rect(0.0, 0.0, w, t);
    ink.fill_rect(0.0, h - t, w, h);
    ink.fill_rect(0.0, 0.0, t, h);
    ink.fill_rect(w - t, 0.0, w, h);
    let steps = (w.max(h) * 2.0) as usize;
    for i in 0..steps {
        let f = i as f32 / steps as f32;
        let x = f * w;
        ink.plot(x as i32, (f * h) as i32, 255);
        ink.plot(x as i32, ((1.0 - f) * h) as i32, 255);
    }
}

// ---------------------------------------------------------------- elements

fn image_ink(rc: &mut RenderCtx, p: &ImageProps, w: usize, h: usize) -> Ink {
    let key = format!(
        "{}|{}x{}|{:?}|{}|{}|{}|{}|{}",
        p.path, w, h, p.mode, p.threshold, p.brightness, p.contrast, p.invert, p.keep_aspect
    );
    if let Some(ink) = rc.processed.get(&key) {
        return ink.clone();
    }
    let a = match rc.source(&p.path) {
        Some(src) => imageproc::process(src, w, h, p),
        None => {
            let mut ink = Ink::new(w, h);
            draw_error(&mut ink);
            ink.a
        }
    };
    let ink = Ink { w, h, a };
    if rc.processed.len() > 48 {
        rc.processed.clear();
    }
    rc.processed.insert(key, ink.clone());
    ink
}

/// The element alone, unrotated, `w*ppm` x `h*ppm` pixels.
pub fn render_element(el: &Element, ppm: f32, rc: &mut RenderCtx) -> Option<Ink> {
    let w = (el.w * ppm).round().max(1.0) as usize;
    let h = (el.h * ppm).round().max(1.0) as usize;
    if w > 8000 || h > 8000 {
        return None;
    }
    let mut ink = Ink::new(w, h);
    match &el.kind {
        Kind::Text(t) => {
            draw_text(&mut ink, 0.0, 0.0, w as f32, h as f32, t, &t.text, ppm, &mut rc.fonts);
            if t.invert {
                ink.invert();
            }
        }
        Kind::Time(t) => {
            let s = time_text(t);
            draw_text(&mut ink, 0.0, 0.0, w as f32, h as f32, &t.style, &s, ppm, &mut rc.fonts);
            if t.style.invert {
                ink.invert();
            }
        }
        Kind::Barcode(b) => {
            if draw_barcode(&mut ink, b, ppm, &mut rc.fonts).is_err() {
                ink = Ink::new(w, h);
                draw_error(&mut ink);
            }
        }
        Kind::Qr(q) => {
            if draw_qr(&mut ink, q).is_err() {
                ink = Ink::new(w, h);
                draw_error(&mut ink);
            }
        }
        Kind::Icon(i) => {
            let mut pm = Pixmap::new(w as u32, h as u32)?;
            icons::draw_icon(&mut pm, i.icon, i.outline);
            ink = Ink::from_pixmap(&pm);
        }
        Kind::Shape(s) => {
            let mut pm = Pixmap::new(w as u32, h as u32)?;
            draw_shape(&mut pm, s, ppm);
            ink = Ink::from_pixmap(&pm);
        }
        Kind::Frame(f) => {
            let mut pm = Pixmap::new(w as u32, h as u32)?;
            draw_frame(&mut pm, f, ppm);
            ink = Ink::from_pixmap(&pm);
        }
        Kind::Image(p) => {
            ink = image_ink(rc, p, w, h);
        }
    }
    Some(ink)
}

/// Problem with an element's content, to show in the side panel.
pub fn element_problem(el: &Element) -> Option<String> {
    match &el.kind {
        Kind::Barcode(b) => barcode::encode(b.format, &b.data).err(),
        Kind::Qr(q) => {
            if q.data.is_empty() {
                Some("Bitte Inhalt eingeben".into())
            } else {
                None
            }
        }
        _ => None,
    }
}

/// Whole label on white, `ppm` pixels per mm. With `mono` every pixel is
/// pure black or white, as the printer prints it (cut at 50 %).
pub fn render_label(label: &Label, ppm: f32, mono: bool, rc: &mut RenderCtx) -> Pixmap {
    let w = (label.width_mm * ppm).round().clamp(1.0, 12000.0) as u32;
    let h = (label.height_mm * ppm).round().clamp(1.0, 12000.0) as u32;
    let mut pm = Pixmap::new(w, h).unwrap_or_else(|| Pixmap::new(1, 1).expect("1x1"));
    pm.fill(Color::WHITE);
    for el in &label.elements {
        let ink = match render_element(el, ppm, rc) {
            Some(i) => i,
            None => continue,
        };
        let ep = match ink.to_pixmap() {
            Some(p) => p,
            None => continue,
        };
        let rot = el.rotation.rem_euclid(360.0);
        if rot == 0.0 {
            let x = (el.x * ppm).round() as i32;
            let y = (el.y * ppm).round() as i32;
            pm.draw_pixmap(x, y, ep.as_ref(), &PixmapPaint::default(), Transform::identity(), None);
        } else {
            let cx = (el.x + el.w / 2.0) * ppm;
            let cy = (el.y + el.h / 2.0) * ppm;
            let t = Transform::from_translate(cx, cy)
                .pre_concat(Transform::from_rotate(rot))
                .pre_concat(Transform::from_translate(-(ep.width() as f32) / 2.0, -(ep.height() as f32) / 2.0));
            let quality = if rot % 90.0 == 0.0 { FilterQuality::Nearest } else { FilterQuality::Bilinear };
            let paint = PixmapPaint { quality, ..PixmapPaint::default() };
            pm.draw_pixmap(0, 0, ep.as_ref(), &paint, t, None);
        }
    }
    if mono {
        // The printer step of the original (libXBitmap 0xdd44): grey, then
        // Stucki error diffusion, black where the grey value is 128 or less.
        let (w, h) = (pm.width() as usize, pm.height() as usize);
        let mut grey: Vec<u8> = pm
            .pixels()
            .iter()
            .map(|p| {
                let c = p.demultiply();
                ((c.red() as u32 * 4899 + c.green() as u32 * 9617 + c.blue() as u32 * 1868 + 8192) >> 14).min(255) as u8
            })
            .collect();
        let ink = imageproc::stucki_print(&mut grey, w, h);
        for (p, a) in pm.pixels_mut().iter_mut().zip(ink.iter()) {
            let v = 255 - *a;
            *p = PremultipliedColorU8::from_rgba(v, v, v, 255).unwrap_or(*p);
        }
    }
    pm
}

/// Saves the label as a PNG file.
pub fn export_png(label: &Label, ppm: f32, mono: bool, rc: &mut RenderCtx, path: &std::path::Path) -> Result<(), String> {
    let pm = render_label(label, ppm, mono, rc);
    let mut data = Vec::with_capacity(pm.data().len());
    for p in pm.pixels() {
        let c = p.demultiply();
        data.extend_from_slice(&[c.red(), c.green(), c.blue(), 255]);
    }
    let img = RgbaImage::from_raw(pm.width(), pm.height(), data).ok_or("Bildfehler")?;
    img.save(path).map_err(|e| e.to_string())
}
