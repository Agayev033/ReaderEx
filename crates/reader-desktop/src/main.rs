//! ReaderEX desktop shell — full-featured cross-platform reader built on the shared Rust core.

mod design;
mod html;
mod model;
mod parser;
mod services;
mod tts;
mod ui;
mod views;

use eframe::egui;
use egui::{Color32, RichText, Stroke, TextureHandle, Vec2};
use model::{Annotation, BookRecord, LibraryData};
use reader_core::{compute_progress, LayoutMode, ThemePreset};
use std::collections::HashMap;
use std::fs;
use std::path::{Path, PathBuf};
use std::time::Instant;
use tts::SpeechEngine;

const APP_NAME: &str = "ReaderEX";

fn main() -> eframe::Result<()> {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([1280.0, 840.0])
            .with_min_inner_size([720.0, 520.0])
            .with_title(APP_NAME),
        ..Default::default()
    };
    eframe::run_native(
        APP_NAME,
        options,
        Box::new(|cc| {
            configure_fonts(&cc.egui_ctx);
            Ok(Box::new(ReaderApp::new(cc)))
        }),
    )
}

fn configure_fonts(ctx: &egui::Context) {
    design::configure_fonts(ctx);
    ctx.set_pixels_per_point(1.0);
}

/// Calm editorial palette derived from the Android `ui/theme/Color.kt` theme.
#[derive(Debug, Clone, Copy)]
struct Palette {
    bg: Color32,
    surface: Color32,
    card: Color32,
    text: Color32,
    muted: Color32,
    hairline: Color32,
    accent: Color32,
    accent_soft: Color32,
    warm: Color32,
}

impl Palette {
    fn from_theme(theme: ThemePreset) -> Self {
        match theme {
            ThemePreset::Paper => Self {
                bg: hex(0xFAF6EE),
                surface: hex(0xF3ECE0),
                card: hex(0xFFFDF9),
                text: hex(0x1C1B17),
                muted: hex(0x5D594F),
                hairline: hex(0xE3DAC9),
                accent: hex(0x1B4D43),
                accent_soft: hex(0xD6ECE6),
                warm: hex(0xB85A35),
            },
            ThemePreset::Sepia => Self {
                bg: hex(0xF4E7D3),
                surface: hex(0xEAD9BE),
                card: hex(0xF9F0E1),
                text: hex(0x3B2A1A),
                muted: hex(0x7B6047),
                hairline: hex(0xDAC6A7),
                accent: hex(0x8A4B26),
                accent_soft: hex(0xEAD4BC),
                warm: hex(0xA9562E),
            },
            ThemePreset::Night => Self {
                bg: hex(0x121514),
                surface: hex(0x1A1E1C),
                card: hex(0x222724),
                text: hex(0xEDE8DD),
                muted: hex(0xA9A295),
                hairline: hex(0x313734),
                accent: hex(0x6FC2B0),
                accent_soft: hex(0x173A33),
                warm: hex(0xE7A281),
            },
            ThemePreset::Amoled => Self {
                bg: Color32::BLACK,
                surface: hex(0x0C0C0C),
                card: hex(0x141414),
                text: hex(0xE8E4DA),
                muted: hex(0x9A9387),
                hairline: hex(0x282828),
                accent: hex(0x6FC2B0),
                accent_soft: hex(0x12312B),
                warm: hex(0xE7A281),
            },
            ThemePreset::EInk => Self {
                bg: Color32::WHITE,
                surface: hex(0xF5F5F5),
                card: Color32::WHITE,
                text: Color32::BLACK,
                muted: hex(0x444444),
                hairline: hex(0xBBBBBB),
                accent: Color32::BLACK,
                accent_soft: hex(0xE5E5E5),
                warm: hex(0x333333),
            },
        }
    }
}

fn hex(rgb: u32) -> Color32 {
    Color32::from_rgb((rgb >> 16) as u8, (rgb >> 8) as u8, rgb as u8)
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Screen {
    Library,
    Reader,
    Translator,
    AiStudio,
    Vocabulary,
    Stats,
    Settings,
    Opds,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum SidePanel {
    Toc,
    Search,
    Notes,
    None,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum SortOrder {
    Recent,
    Title,
    Author,
    Progress,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum ShelfFilter {
    All,
    Favorites,
    InProgress,
}

#[derive(Debug, Clone)]
struct Toast {
    message: String,
    is_error: bool,
    at: Instant,
}

struct ReaderApp {
    library: LibraryData,
    screen: Screen,
    side_panel: SidePanel,
    sort: SortOrder,
    library_query: String,
    shelf_filter: ShelfFilter,
    active_book_id: Option<String>,
    chapter_index: usize,
    scroll_fraction: f32,
    page_index: usize,
    doc: Option<parser::ParsedDocument>,
    textures: HashMap<String, TextureHandle>,
    speech: SpeechEngine,
    search_query: String,
    search_results: Vec<(usize, String, String)>,
    toast: Option<Toast>,
    note_dialog: Option<NoteDraft>,
    confirm_delete: Option<String>,
    show_style: bool,
    last_tick: Instant,
    save_timer: Instant,
    content_height: f32,
    viewport_height: f32,
    pending_scroll: Option<f32>,
    opds_url: String,
    opds_entries: Vec<services::OpdsEntry>,
    translator_input: String,
    translator_output: String,
    source_lang: String,
    target_lang: String,
    translator_provider: String,
    chat_input: String,
    ai_provider: String,
    vocab_query: String,
    vocab_tab: usize,
    show_dictionary: bool,
    dict_word: String,
    dict_result: String,
    review_index: usize,
    review_show_answer: bool,
    show_encrypted_backup: bool,
    backup_passphrase: String,
}

#[derive(Debug, Clone)]
struct NoteDraft {
    quote: String,
    note: String,
    style: String,
    color: String,
}

impl ReaderApp {
    fn new(_cc: &eframe::CreationContext<'_>) -> Self {
        let library = LibraryData::load();
        Self {
            library,
            screen: Screen::Library,
            side_panel: SidePanel::Toc,
            sort: SortOrder::Recent,
            library_query: String::new(),
            shelf_filter: ShelfFilter::All,
            active_book_id: None,
            chapter_index: 0,
            scroll_fraction: 0.0,
            page_index: 0,
            doc: None,
            textures: HashMap::new(),
            speech: SpeechEngine::detect(),
            search_query: String::new(),
            search_results: Vec::new(),
            toast: None,
            note_dialog: None,
            confirm_delete: None,
            show_style: false,
            last_tick: Instant::now(),
            save_timer: Instant::now(),
            content_height: 0.0,
            viewport_height: 0.0,
            pending_scroll: None,
            opds_url: "https://www.gutenberg.org/ebooks/search.opds/?query=*".into(),
            opds_entries: Vec::new(),
            translator_input: String::new(),
            translator_output: String::new(),
            source_lang: "auto".into(),
            target_lang: "en".into(),
            translator_provider: "deepl".into(),
            chat_input: String::new(),
            ai_provider: "ollama-local".into(),
            vocab_query: String::new(),
            vocab_tab: 0,
            show_dictionary: false,
            dict_word: String::new(),
            dict_result: String::new(),
            review_index: 0,
            review_show_answer: false,
            show_encrypted_backup: false,
            backup_passphrase: String::new(),
        }
    }

    fn palette(&self) -> Palette {
        let mut p = Palette::from_theme(self.library.settings.typography.theme);
        if self.library.settings.custom_reader_theme_enabled {
            let (bg, fg, accent) =
                services::theme_custom_rgb(&self.library.settings.custom_reader_theme);
            p.bg = Color32::from_rgb(bg.0, bg.1, bg.2);
            p.text = Color32::from_rgb(fg.0, fg.1, fg.2);
            p.accent = Color32::from_rgb(accent.0, accent.1, accent.2);
            p.card = p.bg;
            p.surface = Color32::from_rgb(
                bg.0.saturating_sub(6),
                bg.1.saturating_sub(6),
                bg.2.saturating_sub(6),
            );
        }
        p
    }

    fn notify(&mut self, message: impl Into<String>, is_error: bool) {
        self.toast = Some(Toast {
            message: message.into(),
            is_error,
            at: Instant::now(),
        });
    }

    fn save(&mut self) {
        self.library.version = 1;
        if let Err(e) = self.library.save() {
            self.notify(format!("Could not save library: {e}"), true);
        }
    }

    fn books_dir() -> PathBuf {
        LibraryData::storage_path()
            .parent()
            .unwrap_or(Path::new("."))
            .join("books")
    }

    /// Imports one book file: dedups by SHA-256, copies into the library folder, and parses it.
    /// Returns `true` when a new book was added.
    fn import_file(&mut self, path: &Path) -> bool {
        let Some(file_name) = path.file_name().and_then(|s| s.to_str()) else {
            return false;
        };
        let format = parser::detect_format(path);
        let sha = match parser::sha256_file(path) {
            Ok(s) => s,
            Err(e) => {
                self.notify(format!("Failed to read {file_name}: {e}"), true);
                return false;
            }
        };
        if let Some(existing) = self.library.find_by_sha256(&sha) {
            self.notify(
                format!(
                    "'{file_name}' is already in your library as '{}'.",
                    existing.title
                ),
                false,
            );
            return false;
        }
        let doc = match parser::parse_document(path) {
            Ok(d) => d,
            Err(e) => {
                self.notify(format!("Cannot parse {file_name}: {e}"), true);
                return false;
            }
        };
        let id = model::make_id();
        let ext = path
            .extension()
            .and_then(|e| e.to_str())
            .unwrap_or("txt")
            .to_ascii_lowercase();
        let target = Self::books_dir().join(format!("{id}.{ext}"));
        if let Err(e) = fs::create_dir_all(Self::books_dir()).and_then(|_| fs::copy(path, &target))
        {
            self.notify(format!("Could not copy book into library: {e}"), true);
            return false;
        }
        let now = model::now_ms();
        let record = BookRecord {
            id,
            title: doc.title.clone(),
            author: doc.author.clone(),
            format: format.clone(),
            file_path: target.to_string_lossy().into_owned(),
            file_size: fs::metadata(path).map(|m| m.len()).unwrap_or(0),
            sha256: sha,
            added_at_ms: now,
            last_opened_ms: now,
            chapter_count: doc.chapters.len(),
            word_count: doc.total_words(),
            chapter_index: 0,
            scroll_fraction: 0.0,
            shelf: "All".to_owned(),
            bookmarked: false,
        };
        self.notify(
            format!(
                "Imported '{}' ({}, {} chapters)",
                doc.title,
                format,
                doc.chapters.len()
            ),
            false,
        );
        self.library.books.insert(0, record);
        self.save();
        true
    }

    fn import_bytes(&mut self, name: &str, bytes: &[u8]) -> bool {
        let ext = name
            .rsplit('.')
            .next()
            .unwrap_or("txt")
            .to_ascii_lowercase();
        let safe: String = name
            .chars()
            .map(|c| {
                if c.is_ascii_alphanumeric() || c == '-' || c == '_' || c == ' ' || c == '.' {
                    c
                } else {
                    '_'
                }
            })
            .collect();
        let tmp =
            std::env::temp_dir().join(format!("readerex-import-{}-{}", model::now_ms(), safe));
        if let Err(e) = fs::write(&tmp, bytes) {
            self.notify(format!("Failed to save download: {e}"), true);
            return false;
        }
        let ok = self.import_file(&tmp);
        let _ = fs::remove_file(&tmp);
        // fix extension if needed
        if ok {
            // ensure format recorded uses actual ext
            if let Some(last) = self.library.books.first_mut() {
                if last.format == "TXT" && ext != "txt" {
                    last.format = ext.to_uppercase();
                    let _ = self.library.save();
                }
            }
        }
        ok
    }

    fn import_dialog(&mut self) {
        if let Some(paths) = rfd::FileDialog::new()
            .add_filter(
                "Books",
                &[
                    "epub", "pdf", "fb2", "cbz", "cbr", "mobi", "azw3", "azw", "djvu", "djv",
                    "docx", "odt", "rtf", "txt", "md", "html", "htm", "xhtml",
                ],
            )
            .pick_files()
        {
            for path in paths {
                self.import_file(&path);
            }
        }
    }

    fn import_folder_dialog(&mut self) {
        if let Some(dir) = rfd::FileDialog::new().pick_folder() {
            let mut count = 0;
            if let Ok(entries) = fs::read_dir(&dir) {
                for entry in entries.flatten() {
                    let path = entry.path();
                    if path.is_file()
                        && !path
                            .file_name()
                            .and_then(|s| s.to_str())
                            .is_some_and(|n| n.starts_with('.'))
                        && self.import_file(&path)
                    {
                        count += 1;
                    }
                }
            }
            self.notify(format!("Imported {count} new book(s) from folder"), false);
        }
    }

    fn open_book(&mut self, book_id: &str) {
        let Some(book) = self.library.find_by_id(book_id).cloned() else {
            return;
        };
        match parser::parse_document(Path::new(&book.file_path)) {
            Ok(doc) => {
                self.active_book_id = Some(book_id.to_owned());
                self.chapter_index = book.chapter_index.min(doc.chapters.len().saturating_sub(1));
                self.scroll_fraction = book.scroll_fraction.clamp(0.0, 1.0);
                self.page_index = 0;
                self.content_height = 0.0;
                self.viewport_height = 0.0;
                self.textures.clear();
                self.doc = Some(doc);
                self.screen = Screen::Reader;
                self.side_panel = SidePanel::Toc;
                self.pending_scroll = Some(self.scroll_fraction);
                self.search_results.clear();
                if let Some(b) = self.library.books.iter_mut().find(|b| b.id == book_id) {
                    b.last_opened_ms = model::now_ms();
                }
                self.save();
            }
            Err(e) => self.notify(format!("Could not open '{}': {e}", book.title), true),
        }
    }

    fn close_book(&mut self) {
        self.persist_position();
        self.speech.stop();
        self.screen = Screen::Library;
        self.doc = None;
        self.active_book_id = None;
        self.save();
    }

    fn persist_position(&mut self) {
        if let Some(id) = &self.active_book_id {
            if let Some(book) = self.library.books.iter_mut().find(|b| &b.id == id) {
                book.chapter_index = self.chapter_index;
                book.scroll_fraction = self.scroll_fraction.clamp(0.0, 1.0);
                book.last_opened_ms = model::now_ms();
            }
        }
    }

    fn set_chapter(&mut self, index: usize) {
        let Some(doc) = &self.doc else { return };
        if index >= doc.chapters.len() {
            return;
        }
        self.persist_position();
        self.chapter_index = index;
        self.scroll_fraction = 0.0;
        self.page_index = 0;
        self.content_height = 0.0;
        self.pending_scroll = Some(0.0);
        self.speech.stop();
        self.persist_position();
    }

    fn next_chapter(&mut self) {
        self.set_chapter(self.chapter_index + 1);
    }

    fn prev_chapter(&mut self) {
        self.set_chapter(self.chapter_index.saturating_sub(1));
    }

    fn overall_progress(&self) -> f32 {
        let Some(doc) = &self.doc else { return 0.0 };
        if doc.chapters.len() <= 1 {
            return self.scroll_fraction.clamp(0.0, 1.0);
        }
        compute_progress(self.chapter_index, doc.chapters.len(), self.scroll_fraction)
    }

    fn run_search(&mut self) {
        let Some(doc) = &self.doc else { return };
        let q = self.search_query.trim().to_ascii_lowercase();
        self.search_results.clear();
        if q.len() < 2 {
            return;
        }
        for (ci, chapter) in doc.chapters.iter().enumerate() {
            let plain = &chapter.plain;
            let lower = plain.to_ascii_lowercase();
            let count = lower.matches(&q).count();
            if let Some(at) = lower.find(&q) {
                let start = plain.floor_char_boundary(at.saturating_sub(60));
                let end = plain.ceil_char_boundary((at + q.len() + 120).min(plain.len()));
                let snippet = plain[start..end]
                    .split_whitespace()
                    .collect::<Vec<_>>()
                    .join(" ");
                self.search_results.push((
                    ci,
                    format!(
                        "{} · {count} match{}",
                        chapter.title,
                        if count == 1 { "" } else { "es" }
                    ),
                    snippet,
                ));
            }
        }
    }

    fn jump_to_paragraph(&mut self, chapter: usize, needle: &str) {
        self.set_chapter(chapter);
        let Some(doc) = &self.doc else { return };
        if let Some(ch) = doc.chapters.get(chapter) {
            let lines: Vec<&str> = ch.plain.lines().collect();
            let idx = lines
                .iter()
                .position(|l| {
                    l.to_ascii_lowercase()
                        .contains(&needle.to_ascii_lowercase())
                })
                .unwrap_or(0);
            self.pending_scroll = Some((idx as f32 / lines.len().max(1) as f32).clamp(0.0, 1.0));
        }
    }

    fn current_quote(&self) -> String {
        let Some(doc) = &self.doc else {
            return String::new();
        };
        let Some(ch) = doc.chapters.get(self.chapter_index) else {
            return String::new();
        };
        let paras: Vec<&str> = ch
            .plain
            .split("\n\n")
            .filter(|p| !p.trim().is_empty())
            .collect();
        if paras.is_empty() {
            return ch.title.clone();
        }
        let idx = ((self.scroll_fraction * paras.len() as f32) as usize).min(paras.len() - 1);
        paras[idx].chars().take(320).collect()
    }

    fn apply_visuals(&self, ctx: &egui::Context) {
        let p = self.palette();
        let mut visuals = egui::Visuals::light();
        visuals.override_text_color = Some(p.text);
        visuals.panel_fill = p.bg;
        visuals.window_fill = p.card;
        visuals.extreme_bg_color = p.surface;
        visuals.faint_bg_color = p.hairline;
        visuals.code_bg_color = p.surface;
        visuals.selection = egui::style::Selection {
            bg_fill: p.accent_soft,
            stroke: Stroke::NONE,
        };
        visuals.hyperlink_color = p.accent;
        visuals.widgets.noninteractive.bg_fill = p.surface;
        visuals.widgets.noninteractive.fg_stroke = Stroke::new(1.0_f32, p.muted);
        visuals.widgets.inactive.bg_fill = p.card;
        visuals.widgets.inactive.fg_stroke = Stroke::new(1.0_f32, p.text);
        visuals.widgets.hovered.bg_fill = p.accent_soft;
        visuals.widgets.hovered.fg_stroke = Stroke::new(1.0_f32, p.accent);
        visuals.widgets.active.bg_fill = p.accent;
        visuals.widgets.active.fg_stroke = Stroke::new(1.0_f32, p.bg);
        visuals.widgets.open.bg_fill = p.accent_soft;
        ctx.set_visuals(visuals);
    }

    fn texture(
        &mut self,
        ctx: &egui::Context,
        key: &str,
        data: &parser::ImageData,
    ) -> Option<TextureHandle> {
        if let Some(tex) = self.textures.get(key) {
            return Some(tex.clone());
        }
        let size = [data.width as usize, data.height as usize];
        let pixels: Vec<egui::Color32> = data
            .rgba
            .as_chunks::<4>()
            .0
            .iter()
            .map(|c| Color32::from_rgba_unmultiplied(c[0], c[1], c[2], c[3]))
            .collect();
        let image = egui::ColorImage { size, pixels };
        let tex = ctx.load_texture(key.to_owned(), image, egui::TextureOptions::LINEAR);
        self.textures.insert(key.to_owned(), tex.clone());
        Some(tex)
    }
}

impl eframe::App for ReaderApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.apply_visuals(ctx);
        self.speech.poll();
        let elapsed = self.last_tick.elapsed().as_secs();
        self.last_tick = Instant::now();
        if self.screen == Screen::Reader {
            self.library.record_reading_seconds(elapsed);
            if self.save_timer.elapsed().as_secs() >= 15 {
                self.persist_position();
                self.save();
                self.save_timer = Instant::now();
            }
        }
        self.handle_shortcuts(ctx);

        match self.screen {
            Screen::Library => self.draw_library(ctx),
            Screen::Reader => self.draw_reader(ctx),
            Screen::Translator => self.draw_translator(ctx),
            Screen::AiStudio => self.draw_ai_studio(ctx),
            Screen::Vocabulary => self.draw_vocabulary(ctx),
            Screen::Stats => self.draw_stats(ctx),
            Screen::Settings => self.draw_settings(ctx),
            Screen::Opds => self.draw_opds(ctx),
        }
        self.draw_overlays(ctx);
    }
}

impl ReaderApp {
    fn handle_shortcuts(&mut self, ctx: &egui::Context) {
        let wants_open = ctx.input(|i| i.modifiers.command && i.key_pressed(egui::Key::O));
        if wants_open {
            self.import_dialog();
        }
        if self.screen != Screen::Reader {
            return;
        }
        if ctx.input(|i| i.modifiers.command && i.key_pressed(egui::Key::F)) {
            self.side_panel = SidePanel::Search;
            ctx.memory_mut(|m| m.request_focus(egui::Id::new("desktop_search_box")));
        }
        let typing = ctx.memory(|m| m.focused().is_some());
        if !typing && !ctx.input(|i| i.modifiers.command) {
            if ctx.input(|i| i.key_pressed(egui::Key::ArrowRight)) {
                if self.library.settings.typography.layout == LayoutMode::Paginated {
                    self.page_index = self.page_index.saturating_add(1);
                } else {
                    self.next_chapter();
                }
            }
            if ctx.input(|i| i.key_pressed(egui::Key::ArrowLeft)) {
                if self.library.settings.typography.layout == LayoutMode::Paginated {
                    self.page_index = self.page_index.saturating_sub(1);
                } else {
                    self.prev_chapter();
                }
            }
        }
        if ctx.input(|i| i.key_pressed(egui::Key::Escape)) {
            if self.note_dialog.is_some() {
                self.note_dialog = None;
            } else if self.show_style {
                self.show_style = false;
            } else if self.side_panel != SidePanel::None {
                self.side_panel = SidePanel::None;
            }
        }
        if !typing
            && ctx.input(|i| {
                i.modifiers.command
                    && (i.key_pressed(egui::Key::Equals) || i.key_pressed(egui::Key::Plus))
            })
        {
            self.library.settings.typography.font_size = self
                .library
                .settings
                .typography
                .font_size
                .saturating_add(2)
                .min(36);
            self.save();
        }
        if !typing && ctx.input(|i| i.modifiers.command && i.key_pressed(egui::Key::Minus)) {
            self.library.settings.typography.font_size = self
                .library
                .settings
                .typography
                .font_size
                .saturating_sub(2)
                .max(12);
            self.save();
        }
    }

    fn draw_overlays(&mut self, ctx: &egui::Context) {
        if let Some(toast) = &self.toast {
            if toast.at.elapsed().as_secs() > 6 {
                self.toast = None;
                return;
            }
            let p = self.palette();
            egui::TopBottomPanel::bottom("toast_panel").show(ctx, |ui| {
                ui.add_space(6.0);
                let color = if toast.is_error { p.warm } else { p.accent };
                ui.horizontal(|ui| {
                    ui.colored_label(
                        color,
                        RichText::new(if toast.is_error { "✕ " } else { "✓ " }).strong(),
                    );
                    ui.label(&toast.message);
                });
                ui.add_space(6.0);
            });
        }
        if let Some(book_id) = self.confirm_delete.clone() {
            let title = self
                .library
                .find_by_id(&book_id)
                .map(|b| b.title.clone())
                .unwrap_or_default();
            egui::Window::new("Remove book")
                .collapsible(false)
                .resizable(false)
                .anchor(egui::Align2::CENTER_CENTER, Vec2::ZERO)
                .show(ctx, |ui| {
                    ui.label(format!("Remove '{title}' and its notes from your library? The source file is not deleted."));
                    ui.add_space(10.0);
                    ui.horizontal(|ui| {
                        if ui.button("Remove").clicked() {
                            if let Some(book) = self.library.books.iter().find(|b| b.id == book_id) {
                                let _ = fs::remove_file(&book.file_path);
                            }
                            self.library.books.retain(|b| b.id != book_id);
                            self.library.annotations.retain(|a| a.book_id != book_id);
                            self.save();
                            self.confirm_delete = None;
                        }
                        if ui.button("Cancel").clicked() {
                            self.confirm_delete = None;
                        }
                    });
                });
        }
        if let Some(mut draft) = self.note_dialog.take() {
            let book_id = self.active_book_id.clone().unwrap_or_default();
            egui::Window::new("Add highlight or note")
                .collapsible(false)
                .resizable(false)
                .default_width(480.0)
                .anchor(egui::Align2::CENTER_CENTER, Vec2::ZERO)
                .show(ctx, |ui| {
                    ui.label("Quote");
                    ui.add(
                        egui::TextEdit::multiline(&mut draft.quote)
                            .desired_rows(3)
                            .desired_width(f32::INFINITY),
                    );
                    ui.add_space(6.0);
                    ui.label("Note (optional)");
                    ui.add(
                        egui::TextEdit::multiline(&mut draft.note)
                            .desired_rows(2)
                            .desired_width(f32::INFINITY),
                    );
                    ui.add_space(6.0);
                    ui.horizontal(|ui| {
                        ui.label("Style");
                        for style in ["Highlight", "Underline", "Note", "Bookmark"] {
                            ui.selectable_value(&mut draft.style, style.to_owned(), style);
                        }
                    });
                    ui.horizontal(|ui| {
                        ui.label("Color");
                        for color in ["amber", "teal", "rose", "ink"] {
                            ui.selectable_value(&mut draft.color, color.to_owned(), color);
                        }
                    });
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        let save = ui.button("Save").clicked();
                        let cancel = ui.button("Cancel").clicked();
                        if save {
                            if !draft.quote.trim().is_empty() {
                                self.library.annotations.push(Annotation {
                                    id: model::make_id(),
                                    book_id,
                                    chapter_index: self.chapter_index,
                                    quote: draft.quote.trim().to_owned(),
                                    note: draft.note.trim().to_owned(),
                                    style: draft.style.clone(),
                                    color: draft.color.clone(),
                                    created_at_ms: model::now_ms(),
                                });
                                self.save();
                                self.note_dialog = None;
                            } else {
                                self.notify("Enter a quote before saving a note.", true);
                                self.note_dialog = Some(draft);
                            }
                        } else if cancel {
                            self.note_dialog = None;
                        } else {
                            self.note_dialog = Some(draft);
                        }
                    });
                });
        }
        if self.show_encrypted_backup {
            let mut close = false;
            let mut export = false;
            let mut import = false;
            egui::Window::new("Encrypted library backup")
                .collapsible(false)
                .resizable(false)
                .default_width(460.0)
                .anchor(egui::Align2::CENTER_CENTER, Vec2::ZERO)
                .show(ctx, |ui| {
                    ui.label("Protect your entire library with Argon2id + AES-256-GCM. Keep your passphrase safe — without it the backup cannot be restored.");
                    ui.add_space(6.0);
                    ui.label("Passphrase");
                    ui.add(
                        egui::TextEdit::singleline(&mut self.backup_passphrase)
                            .password(true)
                            .desired_width(f32::INFINITY),
                    );
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        export = ui.button("Export encrypted…").clicked();
                        import = ui.button("Restore encrypted…").clicked();
                        close = ui.button("Close").clicked();
                    });
                });
            if export {
                if self.backup_passphrase.trim().is_empty() {
                    self.notify("Enter a passphrase first.", true);
                } else if let Some(path) = rfd::FileDialog::new()
                    .set_file_name("readerex-backup.enc.json")
                    .add_filter("ReaderEX backup", &["json"])
                    .save_file()
                {
                    let res = serde_json::to_string_pretty(&self.library)
                        .map_err(|e| e.to_string())
                        .and_then(|plain| {
                            services::encrypt_backup(
                                &plain,
                                &self.backup_passphrase,
                                "ReaderEX desktop",
                            )
                        })
                        .and_then(|env| fs::write(&path, env).map_err(|e| e.to_string()));
                    match res {
                        Ok(()) => {
                            self.notify("Encrypted backup saved", false);
                            self.backup_passphrase.clear();
                            close = true;
                        }
                        Err(e) => self.notify(format!("Backup failed: {e}"), true),
                    }
                }
            }
            if import {
                if self.backup_passphrase.trim().is_empty() {
                    self.notify("Enter a passphrase first.", true);
                } else if let Some(path) = rfd::FileDialog::new()
                    .add_filter("ReaderEX backup", &["json"])
                    .pick_file()
                {
                    let res = fs::read_to_string(&path)
                        .map_err(|e| e.to_string())
                        .and_then(|raw| services::decrypt_backup(&raw, &self.backup_passphrase))
                        .and_then(|plain| {
                            serde_json::from_str::<LibraryData>(&plain).map_err(|e| e.to_string())
                        });
                    match res {
                        Ok(restored) => {
                            self.library = restored;
                            let _ = self.library.save();
                            self.notify("Encrypted library restored", false);
                            self.backup_passphrase.clear();
                            close = true;
                        }
                        Err(e) => self.notify(format!("Restore failed: {e}"), true),
                    }
                }
            }
            if close {
                self.show_encrypted_backup = false;
            }
        }
    }
}
