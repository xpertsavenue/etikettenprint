//! Own vector icons, drawn in a unit square (0..1) and scaled to the box.

use crate::model::IconKind;
use tiny_skia::{FillRule, LineCap, LineJoin, Paint, Path, PathBuilder, Pixmap, Stroke, Transform};

enum Part {
    Fill(Path),
    Line(Path, f32),
    Erase(Path),
}

fn poly(pts: &[(f32, f32)]) -> Option<Path> {
    let mut pb = PathBuilder::new();
    let (x0, y0) = pts[0];
    pb.move_to(x0, y0);
    for (x, y) in &pts[1..] {
        pb.line_to(*x, *y);
    }
    pb.close();
    pb.finish()
}

fn polyline(pts: &[(f32, f32)]) -> Option<Path> {
    let mut pb = PathBuilder::new();
    let (x0, y0) = pts[0];
    pb.move_to(x0, y0);
    for (x, y) in &pts[1..] {
        pb.line_to(*x, *y);
    }
    pb.finish()
}

fn circle(cx: f32, cy: f32, r: f32) -> Option<Path> {
    PathBuilder::from_circle(cx, cy, r)
}

fn star_pts(cx: f32, cy: f32, ro: f32, ri: f32, n: usize) -> Vec<(f32, f32)> {
    let mut v = Vec::new();
    for i in 0..n * 2 {
        let r = if i % 2 == 0 { ro } else { ri };
        let a = -std::f32::consts::FRAC_PI_2 + i as f32 * std::f32::consts::PI / n as f32;
        v.push((cx + r * a.cos(), cy + r * a.sin()));
    }
    v
}

fn parts(icon: IconKind) -> Vec<Part> {
    let mut p: Vec<Part> = Vec::new();
    let mut fill = |o: Option<Path>| {
        if let Some(path) = o {
            p.push(Part::Fill(path));
        }
    };
    match icon {
        IconKind::Heart => {
            let mut pb = PathBuilder::new();
            pb.move_to(0.5, 0.9);
            pb.cubic_to(0.15, 0.65, 0.02, 0.45, 0.06, 0.28);
            pb.cubic_to(0.1, 0.1, 0.38, 0.04, 0.5, 0.26);
            pb.cubic_to(0.62, 0.04, 0.9, 0.1, 0.94, 0.28);
            pb.cubic_to(0.98, 0.45, 0.85, 0.65, 0.5, 0.9);
            pb.close();
            fill(pb.finish());
        }
        IconKind::Star => fill(poly(&star_pts(0.5, 0.54, 0.48, 0.2, 5))),
        IconKind::House => {
            fill(poly(&[(0.5, 0.06), (0.95, 0.48), (0.82, 0.48), (0.82, 0.94), (0.18, 0.94), (0.18, 0.48), (0.05, 0.48)]));
        }
        IconKind::Bolt => fill(poly(&[(0.58, 0.02), (0.18, 0.56), (0.46, 0.56), (0.38, 0.98), (0.82, 0.4), (0.53, 0.4)])),
        IconKind::Arrow => fill(poly(&[(0.05, 0.38), (0.55, 0.38), (0.55, 0.15), (0.95, 0.5), (0.55, 0.85), (0.55, 0.62), (0.05, 0.62)])),
        IconKind::Drop => {
            let mut pb = PathBuilder::new();
            pb.move_to(0.5, 0.04);
            pb.cubic_to(0.36, 0.3, 0.18, 0.48, 0.18, 0.64);
            pb.cubic_to(0.18, 0.84, 0.33, 0.96, 0.5, 0.96);
            pb.cubic_to(0.67, 0.96, 0.82, 0.84, 0.82, 0.64);
            pb.cubic_to(0.82, 0.48, 0.64, 0.3, 0.5, 0.04);
            pb.close();
            fill(pb.finish());
        }
        IconKind::Pin => {
            let mut pb = PathBuilder::new();
            pb.move_to(0.5, 0.97);
            pb.cubic_to(0.36, 0.75, 0.16, 0.6, 0.16, 0.38);
            pb.cubic_to(0.16, 0.18, 0.31, 0.04, 0.5, 0.04);
            pb.cubic_to(0.69, 0.04, 0.84, 0.18, 0.84, 0.38);
            pb.cubic_to(0.84, 0.6, 0.64, 0.75, 0.5, 0.97);
            pb.close();
            fill(pb.finish());
        }
        IconKind::Cloud => {
            fill(circle(0.32, 0.58, 0.2));
            fill(circle(0.55, 0.45, 0.25));
            fill(circle(0.76, 0.6, 0.18));
            let mut pb = PathBuilder::new();
            if let Some(r) = tiny_skia::Rect::from_ltrb(0.3, 0.6, 0.78, 0.78) {
                pb.push_rect(r);
            }
            fill(pb.finish());
        }
        IconKind::Moon => fill(circle(0.48, 0.5, 0.42)),
        IconKind::Sun => fill(circle(0.5, 0.5, 0.22)),
        IconKind::Leaf => {
            let mut pb = PathBuilder::new();
            pb.move_to(0.12, 0.88);
            pb.cubic_to(0.08, 0.4, 0.4, 0.1, 0.92, 0.08);
            pb.cubic_to(0.9, 0.6, 0.6, 0.92, 0.12, 0.88);
            pb.close();
            fill(pb.finish());
        }
        IconKind::Note => {
            let mut pb = PathBuilder::new();
            if let Some(r) = tiny_skia::Rect::from_xywh(0.13, 0.62, 0.36, 0.28) {
                pb.push_oval(r);
            }
            fill(pb.finish());
            fill(poly(&[(0.42, 0.74), (0.42, 0.06), (0.5, 0.06), (0.5, 0.74)]));
            let mut pb = PathBuilder::new();
            pb.move_to(0.5, 0.06);
            pb.cubic_to(0.62, 0.16, 0.86, 0.22, 0.82, 0.48);
            pb.cubic_to(0.76, 0.32, 0.62, 0.3, 0.5, 0.28);
            pb.close();
            fill(pb.finish());
        }
        IconKind::Phone => {
            let mut pb = PathBuilder::new();
            pb.move_to(0.2, 0.08);
            pb.line_to(0.36, 0.08);
            pb.line_to(0.44, 0.3);
            pb.line_to(0.34, 0.4);
            pb.cubic_to(0.42, 0.56, 0.48, 0.62, 0.62, 0.68);
            pb.line_to(0.72, 0.58);
            pb.line_to(0.92, 0.66);
            pb.line_to(0.92, 0.82);
            pb.cubic_to(0.9, 0.9, 0.84, 0.94, 0.76, 0.92);
            pb.cubic_to(0.42, 0.86, 0.14, 0.58, 0.08, 0.24);
            pb.cubic_to(0.06, 0.16, 0.12, 0.1, 0.2, 0.08);
            pb.close();
            fill(pb.finish());
        }
        _ => {}
    }
    // Parts with holes, strokes or erasing.
    match icon {
        IconKind::House => {
            if let Some(path) = poly(&[(0.41, 0.62), (0.59, 0.62), (0.59, 0.94), (0.41, 0.94)]) {
                p.push(Part::Erase(path));
            }
        }
        IconKind::Moon => {
            if let Some(path) = circle(0.68, 0.36, 0.36) {
                p.push(Part::Erase(path));
            }
        }
        IconKind::Pin => {
            if let Some(path) = circle(0.5, 0.37, 0.13) {
                p.push(Part::Erase(path));
            }
        }
        IconKind::Leaf => {
            if let Some(path) = polyline(&[(0.14, 0.86), (0.7, 0.3)]) {
                p.push(Part::Erase(stroke_to_fill(path, 0.04)));
            }
        }
        IconKind::Sun => {
            for i in 0..8 {
                let a = i as f32 * std::f32::consts::FRAC_PI_4;
                let (s, c) = a.sin_cos();
                if let Some(path) = polyline(&[(0.5 + c * 0.32, 0.5 + s * 0.32), (0.5 + c * 0.46, 0.5 + s * 0.46)]) {
                    p.push(Part::Line(path, 0.08));
                }
            }
        }
        IconKind::Check => {
            if let Some(path) = polyline(&[(0.1, 0.52), (0.38, 0.8), (0.9, 0.2)]) {
                p.push(Part::Line(path, 0.14));
            }
        }
        IconKind::Cross => {
            if let Some(path) = polyline(&[(0.15, 0.15), (0.85, 0.85)]) {
                p.push(Part::Line(path, 0.14));
            }
            if let Some(path) = polyline(&[(0.85, 0.15), (0.15, 0.85)]) {
                p.push(Part::Line(path, 0.14));
            }
        }
        IconKind::Warning => {
            if let Some(path) = poly(&[(0.5, 0.08), (0.95, 0.9), (0.05, 0.9)]) {
                p.push(Part::Fill(path));
            }
            if let Some(path) = poly(&[(0.46, 0.34), (0.54, 0.34), (0.53, 0.64), (0.47, 0.64)]) {
                p.push(Part::Erase(path));
            }
            if let Some(path) = circle(0.5, 0.76, 0.05) {
                p.push(Part::Erase(path));
            }
        }
        IconKind::Clock => {
            if let Some(path) = circle(0.5, 0.5, 0.42) {
                p.push(Part::Line(path, 0.09));
            }
            if let Some(path) = polyline(&[(0.5, 0.22), (0.5, 0.5), (0.7, 0.62)]) {
                p.push(Part::Line(path, 0.08));
            }
        }
        IconKind::Mail => {
            if let Some(path) = poly(&[(0.06, 0.2), (0.94, 0.2), (0.94, 0.8), (0.06, 0.8)]) {
                p.push(Part::Line(path, 0.08));
            }
            if let Some(path) = polyline(&[(0.08, 0.24), (0.5, 0.56), (0.92, 0.24)]) {
                p.push(Part::Line(path, 0.07));
            }
        }
        IconKind::Snow => {
            for i in 0..3 {
                let a = i as f32 * std::f32::consts::PI / 3.0 + std::f32::consts::FRAC_PI_2;
                let (s, c) = a.sin_cos();
                if let Some(path) = polyline(&[(0.5 - c * 0.44, 0.5 - s * 0.44), (0.5 + c * 0.44, 0.5 + s * 0.44)]) {
                    p.push(Part::Line(path, 0.07));
                }
                for dir in [-1.0f32, 1.0] {
                    let tipx = 0.5 + dir * c * 0.3;
                    let tipy = 0.5 + dir * s * 0.3;
                    let ex = 0.5 + dir * c * 0.42;
                    let ey = 0.5 + dir * s * 0.42;
                    // small V branches
                    let nx = -s * 0.1;
                    let ny = c * 0.1;
                    if let Some(path) = polyline(&[(tipx + nx, tipy + ny), (ex, ey), (tipx - nx, tipy - ny)]) {
                        p.push(Part::Line(path, 0.06));
                    }
                }
            }
        }
        IconKind::Cart => {
            if let Some(path) = polyline(&[(0.04, 0.14), (0.2, 0.14), (0.32, 0.66), (0.82, 0.66), (0.92, 0.3), (0.25, 0.3)]) {
                p.push(Part::Line(path, 0.08));
            }
            if let Some(path) = circle(0.38, 0.84, 0.08) {
                p.push(Part::Fill(path));
            }
            if let Some(path) = circle(0.76, 0.84, 0.08) {
                p.push(Part::Fill(path));
            }
        }
        _ => {}
    }
    p
}

fn stroke_to_fill(path: Path, width: f32) -> Path {
    let mut s = Stroke::default();
    s.width = width;
    s.line_cap = LineCap::Round;
    path.stroke(&s, 1.0).unwrap_or(path)
}

/// Draws the icon centred in the pixmap, black on transparent.
pub fn draw_icon(pm: &mut Pixmap, icon: IconKind, outline: bool) {
    let w = pm.width() as f32;
    let h = pm.height() as f32;
    let s = w.min(h);
    let ts = Transform::from_row(s, 0.0, 0.0, s, (w - s) / 2.0, (h - s) / 2.0);
    let mut ink = Paint::default();
    ink.set_color_rgba8(0, 0, 0, 255);
    ink.anti_alias = true;
    let mut erase = Paint::default();
    erase.set_color_rgba8(0, 0, 0, 255);
    erase.anti_alias = true;
    erase.blend_mode = tiny_skia::BlendMode::Clear;

    for part in parts(icon) {
        match part {
            Part::Fill(path) => {
                if outline {
                    let mut st = Stroke::default();
                    st.width = 0.07;
                    st.line_join = LineJoin::Round;
                    pm.stroke_path(&path, &ink, &st, ts, None);
                } else {
                    pm.fill_path(&path, &ink, FillRule::Winding, ts, None);
                }
            }
            Part::Line(path, wid) => {
                let mut st = Stroke::default();
                st.width = wid;
                st.line_cap = LineCap::Round;
                st.line_join = LineJoin::Round;
                pm.stroke_path(&path, &ink, &st, ts, None);
            }
            Part::Erase(path) => {
                if !outline {
                    pm.fill_path(&path, &erase, FillRule::Winding, ts, None);
                } else {
                    let mut st = Stroke::default();
                    st.width = 0.05;
                    pm.stroke_path(&path, &ink, &st, ts, None);
                }
            }
        }
    }
}
