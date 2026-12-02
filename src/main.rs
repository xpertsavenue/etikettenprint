#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod app;
mod barcode;
mod fonts;
mod icons;
mod imageproc;
mod model;
mod render;

use eframe::egui;
use std::path::PathBuf;

fn main() -> Result<(), eframe::Error> {
    let args: Vec<String> = std::env::args().collect();
    let mut shot: Option<PathBuf> = None;
    let mut open: Option<PathBuf> = None;
    let mut i = 1;
    while i < args.len() {
        if args[i] == "--screenshot" && i + 1 < args.len() {
            shot = Some(PathBuf::from(&args[i + 1]));
            i += 2;
        } else {
            open = Some(PathBuf::from(&args[i]));
            i += 1;
        }
    }

    let mut viewport = egui::ViewportBuilder::default()
        .with_title("Etiketten-Studio")
        .with_inner_size([1320.0, 820.0])
        .with_min_inner_size([980.0, 620.0]);
    if shot.is_some() {
        viewport = viewport.with_active(false);
        #[cfg(windows)]
        {
            viewport = viewport.with_window_level(egui::WindowLevel::AlwaysOnBottom);
        }
    }

    #[allow(unused_mut)]
    let mut options = eframe::NativeOptions { viewport, ..Default::default() };

    #[cfg(target_os = "macos")]
    if shot.is_some() {
        options.event_loop_builder = Some(Box::new(|builder| {
            use winit::platform::macos::EventLoopBuilderExtMacOS;
            builder.with_activate_ignoring_other_apps(false);
        }));
    }

    eframe::run_native(
        "Etiketten-Studio",
        options,
        Box::new(move |cc| Ok(Box::new(app::App::new(cc, shot, open)))),
    )
}
