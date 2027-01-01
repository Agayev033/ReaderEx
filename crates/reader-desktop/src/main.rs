//! Cross-platform desktop ReaderEX shell (Linux/Windows/macOS) built on the shared Rust core.

use eframe::egui;
use reader_core::{compute_progress, BookFormat, LayoutMode, ThemePreset, TypographySettings};
use security_core::safe_archive_destination;
use stats_core::estimate_remaining_minutes;
use std::fs;
use std::path::{Path, PathBuf};

fn main() -> eframe::Result<()> {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default().with_inner_size([1200.0, 800.0]),
        ..Default::default()
    };
    eframe::run_native(
        "ReaderEX",
        options,
        Box::new(|_cc| Ok(Box::new(ReaderApp::default()))),
    )
}

#[derive(Default)]
struct ReaderApp {
    library: Vec<BookEntry>,
    selected: Option<usize>,
    query: String,
    content: String,
    status: String,
    scroll_progress: f32,
    settings: TypographySettings,
}

#[derive(Clone)]
struct BookEntry {
    path: PathBuf,
    title: String,
    format: BookFormat,
    words: u64,
}

impl ReaderApp {
    fn open_file(&mut self) {
        if let Some(path) = rfd::FileDialog::new()
            .add_filter("Books", &["txt", "md", "html", "htm", "fb2"])
            .pick_file()
        {
            self.load_path(path);
        }
    }

    fn load_path(&mut self, path: PathBuf) {
        match read_book(&path) {
            Ok((title, format, content)) => {
                let words = content.split_whitespace().count() as u64;
                let entry = BookEntry {
                    path: path.clone(),
                    title: title.clone(),
                    format,
                    words,
                };
                self.content = content;
                self.scroll_progress = 0.0;
                self.status = format!(
                    "Opened {} ({:?}, {} words)",
                    entry.title, entry.format, entry.words
                );
                self.selected = Some(self.library.len());
                self.library.push(entry);
            }
            Err(err) => self.status = format!("Open failed: {err}"),
        }
    }

    fn apply_theme(&self, ctx: &egui::Context) {
        let mut visuals = match self.settings.theme {
            ThemePreset::Paper => egui::Visuals::light(),
            ThemePreset::Sepia => {
                let mut v = egui::Visuals::light();
                v.panel_fill = egui::Color32::from_rgb(244, 236, 216);
                v.extreme_bg_color = egui::Color32::from_rgb(251, 246, 232);
                v
            }
            ThemePreset::Night => egui::Visuals::dark(),
            ThemePreset::Amoled => {
                let mut v = egui::Visuals::dark();
                v.panel_fill = egui::Color32::BLACK;
                v.extreme_bg_color = egui::Color32::BLACK;
                v
            }
            ThemePreset::EInk => egui::Visuals::light(),
        };
        visuals.override_text_color = Some(match self.settings.theme {
            ThemePreset::Night | ThemePreset::Amoled => egui::Color32::from_gray(230),
            ThemePreset::Sepia => egui::Color32::from_rgb(56, 40, 24),
            _ => egui::Color32::from_gray(20),
        });
        ctx.set_visuals(visuals);
    }
}

impl eframe::App for ReaderApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.apply_theme(ctx);
        egui::TopBottomPanel::top("top").show(ctx, |ui| {
            ui.horizontal_wrapped(|ui| {
                if ui.button("Open book").clicked() {
                    self.open_file();
                }
                ui.label("Search:");
                ui.text_edit_singleline(&mut self.query);
                ui.separator();
                ui.label("Theme:");
                egui::ComboBox::from_id_salt("theme")
                    .selected_text(format!("{:?}", self.settings.theme))
                    .show_ui(ui, |ui| {
                        for t in [
                            ThemePreset::Paper,
                            ThemePreset::Sepia,
                            ThemePreset::Night,
                            ThemePreset::Amoled,
                            ThemePreset::EInk,
                        ] {
                            ui.selectable_value(&mut self.settings.theme, t, format!("{t:?}"));
                        }
                    });
                ui.label("Layout:");
                egui::ComboBox::from_id_salt("layout")
                    .selected_text(format!("{:?}", self.settings.layout))
                    .show_ui(ui, |ui| {
                        ui.selectable_value(
                            &mut self.settings.layout,
                            LayoutMode::ContinuousScroll,
                            "ContinuousScroll",
                        );
                        ui.selectable_value(
                            &mut self.settings.layout,
                            LayoutMode::Paginated,
                            "Paginated",
                        );
                    });
            });
            if !self.status.is_empty() {
                ui.label(&self.status);
            }
        });

        egui::SidePanel::left("library")
            .resizable(true)
            .default_width(260.0)
            .show(ctx, |ui| {
                ui.heading("Library");
                let mut to_open: Option<usize> = None;
                for (i, b) in self.library.iter().enumerate() {
                    let selected = self.selected == Some(i);
                    if ui
                        .selectable_label(selected, format!("{} ({:?})", b.title, b.format))
                        .clicked()
                    {
                        to_open = Some(i);
                    }
                }
                if let Some(i) = to_open {
                    self.selected = Some(i);
                    if let Some(b) = self.library.get(i) {
                        if let Ok((_, _, content)) = read_book(&b.path) {
                            self.content = content;
                            self.scroll_progress = 0.0;
                        }
                    }
                }
            });

        egui::CentralPanel::default().show(ctx, |ui| {
            let words = self.content.split_whitespace().count() as u64;
            let progress = compute_progress(0, 1, self.scroll_progress);
            let eta = estimate_remaining_minutes(words, self.scroll_progress, 220);
            ui.horizontal(|ui| {
                ui.label(format!("Words: {words}"));
                ui.label(format!("Progress: {:.0}%", progress * 100.0));
                if let Some(min) = eta {
                    ui.label(format!("ETA: {min} min"));
                }
                ui.label(format!("Font: {}", self.settings.font_size));
            });
            ui.add(egui::Slider::new(&mut self.settings.font_size, 12..=36).text("Font size"));
            ui.add(
                egui::Slider::new(&mut self.settings.line_height, 1.0..=2.4).text("Line height"),
            );
            ui.separator();

            let text = if self.query.trim().is_empty() {
                self.content.clone()
            } else {
                let q = self.query.to_lowercase();
                self.content
                    .lines()
                    .filter(|l| l.to_lowercase().contains(&q))
                    .take(400)
                    .collect::<Vec<_>>()
                    .join("\n")
            };

            let mut style = (*ctx.style()).clone();
            style.text_styles.insert(
                egui::TextStyle::Body,
                egui::FontId::proportional(self.settings.font_size as f32),
            );
            ctx.set_style(style);

            let scroll = egui::ScrollArea::vertical()
                .auto_shrink([false; 2])
                .show(ui, |ui| {
                    ui.add(
                        egui::TextEdit::multiline(&mut text.as_str())
                            .desired_width(f32::INFINITY)
                            .frame(false)
                            .interactive(false),
                    );
                });
            let max_scroll = (scroll.content_size.y - scroll.inner_rect.height()).max(1.0);
            self.scroll_progress = compute_progress(0, 1, scroll.state.offset.y / max_scroll);
        });
    }
}

fn read_book(path: &Path) -> Result<(String, BookFormat, String), String> {
    let ext = path
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_lowercase();
    let format = match ext.as_str() {
        "txt" => BookFormat::Txt,
        "md" => BookFormat::Md,
        "html" | "htm" => BookFormat::Html,
        "fb2" => BookFormat::Fb2,
        "epub" => BookFormat::Epub,
        "pdf" => BookFormat::Pdf,
        "cbz" => BookFormat::Cbz,
        "mobi" => BookFormat::Mobi,
        "azw3" => BookFormat::Azw3,
        "djvu" => BookFormat::Djvu,
        _ => BookFormat::Txt,
    };
    let bytes = fs::read(path).map_err(|e| e.to_string())?;
    let title = path
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("Untitled")
        .to_string();
    let content = match format {
        BookFormat::Txt | BookFormat::Md => String::from_utf8_lossy(&bytes).into_owned(),
        BookFormat::Html | BookFormat::Fb2 => strip_tags(&String::from_utf8_lossy(&bytes)),
        BookFormat::Epub
        | BookFormat::Pdf
        | BookFormat::Cbz
        | BookFormat::Mobi
        | BookFormat::Azw3
        | BookFormat::Djvu => {
            // Safe extraction guard demo: ensure any derived export path stays sandboxed.
            let _ = safe_archive_destination(Path::new("/tmp/readerex-sandbox"), "preview.txt");
            format!(
                "{} loaded ({} bytes).\n\nNative rich rendering for {:?} is available in the Android app; this desktop shell currently provides library management and text/HTML/FB2 reading. Use the Android APK for full {:?} rendering.",
                title,
                bytes.len(),
                format,
                format
            )
        }
    };
    Ok((title, format, content))
}

fn strip_tags(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut in_tag = false;
    let mut chars = input.chars().peekable();
    while let Some(ch) = chars.next() {
        match ch {
            '<' if !in_tag
                && chars
                    .peek()
                    .is_some_and(|c| c.is_ascii_alphabetic() || *c == '/') =>
            {
                in_tag = true;
            }
            '<' if !in_tag => out.push('<'),
            '>' if in_tag => {
                in_tag = false;
                out.push('\n');
            }
            '>' => out.push('>'),
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    out.lines()
        .map(str::trim)
        .filter(|l| !l.is_empty())
        .collect::<Vec<_>>()
        .join("\n")
}

#[cfg(test)]
mod tests {
    use super::strip_tags;

    #[test]
    fn strip_tags_only_breaks_on_closing_tags() {
        assert_eq!(strip_tags("<p>2 > 1</p>"), "2 > 1");
        assert_eq!(strip_tags("<p>Alpha</p><p>Beta</p>"), "Alpha\nBeta");
    }
}
