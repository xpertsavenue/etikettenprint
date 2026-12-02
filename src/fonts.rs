//! Fonts: the system's installed fonts (by name, with bold/italic files when
//! present), fonts the person loads from a file, and a built-in fallback.

use ab_glyph::FontArc;
use std::collections::HashMap;
use std::path::PathBuf;

pub const BUILTIN: &str = "Standard";

struct Family {
    regular: PathBuf,
    bold: Option<PathBuf>,
    italic: Option<PathBuf>,
    bold_italic: Option<PathBuf>,
}

pub struct FontLib {
    pub names: Vec<String>,
    families: HashMap<String, Family>,
    loaded: HashMap<PathBuf, Option<FontArc>>,
    fallback: FontArc,
}

/// Well-known families: (name, regular, bold, italic, bold italic).
const KNOWN: [(&str, &str, &str, &str, &str); 22] = [
    ("Arial", "arial.ttf", "arialbd.ttf", "ariali.ttf", "arialbi.ttf"),
    ("Arial Black", "ariblk.ttf", "", "", ""),
    ("Bahnschrift", "bahnschrift.ttf", "", "", ""),
    ("Calibri", "calibri.ttf", "calibrib.ttf", "calibrii.ttf", "calibriz.ttf"),
    ("Candara", "candara.ttf", "candarab.ttf", "candarai.ttf", "candaraz.ttf"),
    ("Comic Sans MS", "comic.ttf", "comicbd.ttf", "comici.ttf", "comicz.ttf"),
    ("Consolas", "consola.ttf", "consolab.ttf", "consolai.ttf", "consolaz.ttf"),
    ("Constantia", "constan.ttf", "constanb.ttf", "constani.ttf", "constanz.ttf"),
    ("Corbel", "corbel.ttf", "corbelb.ttf", "corbeli.ttf", "corbelz.ttf"),
    ("Courier New", "cour.ttf", "courbd.ttf", "couri.ttf", "courbi.ttf"),
    ("Franklin Gothic", "framd.ttf", "", "framdit.ttf", ""),
    ("Gabriola", "Gabriola.ttf", "", "", ""),
    ("Georgia", "georgia.ttf", "georgiab.ttf", "georgiai.ttf", "georgiaz.ttf"),
    ("Impact", "impact.ttf", "", "", ""),
    ("Ink Free", "Inkfree.ttf", "", "", ""),
    ("Lucida Console", "lucon.ttf", "", "", ""),
    ("Segoe Print", "segoepr.ttf", "segoeprb.ttf", "", ""),
    ("Segoe Script", "segoesc.ttf", "segoescb.ttf", "", ""),
    ("Segoe UI", "segoeui.ttf", "segoeuib.ttf", "segoeuii.ttf", "segoeuiz.ttf"),
    ("Tahoma", "tahoma.ttf", "tahomabd.ttf", "", ""),
    ("Times New Roman", "times.ttf", "timesbd.ttf", "timesi.ttf", "timesbi.ttf"),
    ("Verdana", "verdana.ttf", "verdanab.ttf", "verdanai.ttf", "verdanaz.ttf"),
];

fn font_dirs() -> Vec<PathBuf> {
    let mut dirs = Vec::new();
    if let Ok(windir) = std::env::var("WINDIR") {
        dirs.push(PathBuf::from(windir).join("Fonts"));
    } else {
        dirs.push(PathBuf::from("C:\\Windows\\Fonts"));
    }
    if let Ok(local) = std::env::var("LOCALAPPDATA") {
        dirs.push(PathBuf::from(local).join("Microsoft").join("Windows").join("Fonts"));
    }
    dirs.push(PathBuf::from("/System/Library/Fonts/Supplemental"));
    dirs.push(PathBuf::from("/Library/Fonts"));
    dirs.push(PathBuf::from("/usr/share/fonts/truetype/msttcorefonts"));
    dirs
}

fn find_file(dirs: &[PathBuf], name: &str) -> Option<PathBuf> {
    if name.is_empty() {
        return None;
    }
    for d in dirs {
        let p = d.join(name);
        if p.is_file() {
            return Some(p);
        }
        // Case-insensitive try (Linux/macOS folders).
        let lower = d.join(name.to_lowercase());
        if lower.is_file() {
            return Some(lower);
        }
    }
    None
}

impl FontLib {
    pub fn new() -> Self {
        let defs = eframe::egui::FontDefinitions::default();
        let bytes: Vec<u8> = defs
            .font_data
            .get("Ubuntu-Light")
            .or_else(|| defs.font_data.values().next())
            .map(|fd| fd.font.to_vec())
            .unwrap_or_default();
        let fallback = FontArc::try_from_vec(bytes).expect("built-in font");

        let dirs = font_dirs();
        let mut families = HashMap::new();
        let mut names = Vec::new();
        for (name, r, b, i, bi) in KNOWN.iter() {
            if let Some(regular) = find_file(&dirs, r) {
                families.insert(
                    name.to_string(),
                    Family {
                        regular,
                        bold: find_file(&dirs, b),
                        italic: find_file(&dirs, i),
                        bold_italic: find_file(&dirs, bi),
                    },
                );
                names.push(name.to_string());
            }
        }
        names.push(BUILTIN.to_string());
        FontLib { names, families, loaded: HashMap::new(), fallback }
    }

    /// The font new elements start with.
    pub fn default_name(&self) -> String {
        if self.families.contains_key("Arial") {
            "Arial".into()
        } else {
            self.names.first().cloned().unwrap_or_else(|| BUILTIN.to_string())
        }
    }

    /// Add a font file the person picked; returns its name.
    pub fn add_file(&mut self, path: PathBuf) -> Option<String> {
        let data = std::fs::read(&path).ok()?;
        let font = FontArc::try_from_vec(data).ok()?;
        let name = path.file_stem()?.to_string_lossy().to_string();
        self.loaded.insert(path.clone(), Some(font));
        self.families.insert(name.clone(), Family { regular: path, bold: None, italic: None, bold_italic: None });
        if !self.names.contains(&name) {
            let at = self.names.len().saturating_sub(1);
            self.names.insert(at, name.clone());
        }
        Some(name)
    }

    fn load(&mut self, path: &PathBuf) -> Option<FontArc> {
        if let Some(f) = self.loaded.get(path) {
            return f.clone();
        }
        let f = std::fs::read(path).ok().and_then(|d| FontArc::try_from_vec(d).ok());
        self.loaded.insert(path.clone(), f.clone());
        f
    }

    /// Returns the font plus whether bold / italic must be simulated.
    pub fn get(&mut self, name: &str, bold: bool, italic: bool) -> (FontArc, bool, bool) {
        let fam = match self.families.get(name) {
            Some(f) => f,
            None => return (self.fallback.clone(), bold, italic),
        };
        let regular = fam.regular.clone();
        let wanted: Option<PathBuf> = match (bold, italic) {
            (true, true) => fam.bold_italic.clone(),
            (true, false) => fam.bold.clone(),
            (false, true) => fam.italic.clone(),
            (false, false) => None,
        };
        // Partial matches: bold+italic falls back to bold with fake italic.
        let bold_only = fam.bold.clone();
        if let Some(p) = wanted {
            if let Some(f) = self.load(&p) {
                return (f, false, false);
            }
        }
        if bold && italic {
            if let Some(p) = bold_only {
                if let Some(f) = self.load(&p) {
                    return (f, false, true);
                }
            }
        }
        match self.load(&regular) {
            Some(f) => (f, bold, italic),
            None => (self.fallback.clone(), bold, italic),
        }
    }
}
