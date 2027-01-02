//! egui views: library shelf, reader surface, navigation panels, and style studio.

use crate::{
    design,
    html::{parse_html, span_text, InlineStyle},
    model::{Annotation, LibraryData},
    parser, ReaderApp, Screen, ShelfFilter, SidePanel, SortOrder, APP_NAME,
};
use eframe::egui;
use egui::{Color32, RichText, Stroke, Vec2};
use reader_core::{compute_progress, LayoutMode, ThemePreset};
use stats_core::{calculate_streak_days, estimate_remaining_minutes, SessionSample};

const PAGE_WIDTH: f32 = 740.0;

impl ReaderApp {
    pub(crate) fn draw_library(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        egui::TopBottomPanel::top("library_header").show(ctx, |ui| {
            ui.add_space(10.0);
            ui.horizontal(|ui| {
                ui.label(RichText::new(APP_NAME).size(21.0).strong().color(p.accent));
                ui.label(
                    RichText::new("· Personal reading sanctuary")
                        .size(12.0)
                        .color(p.muted),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("＋ Import book").clicked() {
                        self.import_dialog();
                    }
                    if ui.button("Import folder").clicked() {
                        self.import_folder_dialog();
                    }
                    if ui.button("Restore library").clicked() {
                        if let Some(path) = rfd::FileDialog::new()
                            .add_filter("JSON", &["json"])
                            .pick_file()
                        {
                            if let Ok(raw) = std::fs::read_to_string(&path) {
                                match serde_json::from_str::<LibraryData>(&raw) {
                                    Ok(restored) => {
                                        self.library = restored;
                                        self.save();
                                        self.notify("Library restored", false);
                                    }
                                    Err(e) => {
                                        self.notify(format!("Invalid library backup: {e}"), true)
                                    }
                                }
                            }
                        }
                    }
                });
            });
            ui.horizontal_wrapped(|ui| {
                for (label, target) in [
                    ("Library", crate::Screen::Library),
                    ("Translator", crate::Screen::Translator),
                    ("AI Studio", crate::Screen::AiStudio),
                    ("Vocabulary", crate::Screen::Vocabulary),
                    ("Stats", crate::Screen::Stats),
                    ("Settings", crate::Screen::Settings),
                    ("OPDS", crate::Screen::Opds),
                ] {
                    let active = self.screen == target;
                    let btn =
                        egui::Button::new(egui::RichText::new(label).size(12.0).color(if active {
                            p.card
                        } else {
                            p.muted
                        }))
                        .fill(if active { p.accent } else { p.card })
                        .stroke(egui::Stroke::new(
                            1.0_f32,
                            if active { p.accent } else { p.hairline },
                        ));
                    if ui.add(btn).clicked() {
                        self.screen = target;
                    }
                }
            });
            ui.add_space(10.0);
        });

        egui::CentralPanel::default().show(ctx, |ui| {
            let day = (crate::model::now_ms() / 86_400_000) as i64;
            let sessions: Vec<SessionSample> = self
                .library
                .sessions
                .iter()
                .map(|s| SessionSample {
                    day_epoch: s.day_epoch,
                    duration_seconds: s.duration_seconds,
                })
                .collect();
            let streak = calculate_streak_days(&sessions, day);
            let book_count = self.library.books.len();
            let note_count = self.library.annotations.len();
            let total_words: u64 = self.library.books.iter().map(|b| b.word_count).sum();

            ui.add_space(8.0);
            ui.horizontal(|ui| {
                ui.label(RichText::new("Your Library").size(24.0).strong());
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.label(
                        RichText::new(format!(
                            "🔥 {streak}-day streak   ·   {book_count} books   ·   {note_count} notes   ·   {} words",
                            format_number(total_words)
                        ))
                        .size(12.0)
                        .color(p.muted),
                    );
                });
            });
            ui.add_space(8.0);

            ui.horizontal(|ui| {
                for (label, shelf) in [
                    ("All books", ShelfFilter::All),
                    ("Favorites", ShelfFilter::Favorites),
                    ("In progress", ShelfFilter::InProgress),
                ] {
                    ui.selectable_value(&mut self.shelf_filter, shelf, label);
                }
                ui.separator();
                ui.add(
                    egui::TextEdit::singleline(&mut self.library_query)
                        .hint_text("Search library…")
                        .desired_width(240.0),
                );
                ui.separator();
                ui.label("Sort");
                for (label, order) in [
                    ("Recent", SortOrder::Recent),
                    ("Title", SortOrder::Title),
                    ("Author", SortOrder::Author),
                    ("Progress", SortOrder::Progress),
                ] {
                    ui.selectable_value(&mut self.sort, order, label);
                }
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("🔒 Encrypted backup…").clicked() {
                        self.show_encrypted_backup = true;
                    }
                    if ui.button("Export library JSON").clicked() {
                        if let Some(path) = rfd::FileDialog::new()
                            .set_file_name("readerex-library.json")
                            .add_filter("JSON", &["json"])
                            .save_file()
                        {
                            match serde_json::to_string_pretty(&self.library)
                                .map_err(|e| e.to_string())
                                .and_then(|s| std::fs::write(&path, s).map_err(|e| e.to_string()))
                            {
                                Ok(()) => self.notify("Library backup exported", false),
                                Err(e) => self.notify(format!("Export failed: {e}"), true),
                            }
                        }
                    }
                });
            });
            ui.add_space(6.0);
            ui.separator();
            ui.add_space(10.0);

            let q = self.library_query.trim().to_ascii_lowercase();
            let shelf = self.shelf_filter;
            let mut books: Vec<_> = self
                .library
                .books
                .iter()
                .filter(|b| match shelf {
                    ShelfFilter::All => true,
                    ShelfFilter::Favorites => b.bookmarked,
                    ShelfFilter::InProgress => b.progress() > 0.0 && b.progress() < 0.999,
                })
                .filter(|b| {
                    q.is_empty()
                        || b.title.to_ascii_lowercase().contains(&q)
                        || b.author.to_ascii_lowercase().contains(&q)
                        || b.format.to_ascii_lowercase().contains(&q)
                })
                .cloned()
                .collect();
            match self.sort {
                SortOrder::Recent => books.sort_by_key(|a| std::cmp::Reverse(a.last_opened_ms)),
                SortOrder::Title => books.sort_by_key(|a| a.title.to_ascii_lowercase()),
                SortOrder::Author => books.sort_by_key(|a| a.author.to_ascii_lowercase()),
                SortOrder::Progress => books.sort_by(|a, b| b.progress().total_cmp(&a.progress())),
            }

            if books.is_empty() {
                ui.add_space(60.0);
                ui.vertical_centered(|ui| {
                    ui.label(RichText::new("Your shelf is quiet").size(22.0).strong());
                    ui.add_space(8.0);
                    ui.label(
                        RichText::new(
                            "Import EPUB, PDF, CBZ, MOBI, AZW3, FB2, DjVu, DOCX, ODT, RTF, TXT, Markdown, or HTML.\n\
                             Everything stays on this device — no account, no telemetry.",
                        )
                        .size(13.0)
                        .color(p.muted),
                    );
                    ui.add_space(16.0);
                    if ui.button("Import your first book").clicked() {
                        self.import_dialog();
                    }
                });
                return;
            }

            egui::ScrollArea::vertical().show(ui, |ui| {
                let available = ui.available_width();
                let card_w = ((available - 24.0) / 3.0).max(230.0);
                let mut col = 0;
                ui.horizontal_wrapped(|ui| {
                    ui.spacing_mut().item_spacing = Vec2::splat(12.0);
                    for book in &books {
                        let (rect, _) = ui.allocate_exact_size(Vec2::new(card_w, 166.0), egui::Sense::hover());
                        ui.painter().rect_filled(rect, egui::CornerRadius::same(10), p.card);
                        ui.painter().rect_stroke(rect, egui::CornerRadius::same(10), Stroke::new(1.0_f32, p.hairline), egui::StrokeKind::Inside);
                        let inner = rect.shrink(12.0);
                        let text_rect = egui::Rect::from_min_max(inner.min, egui::pos2(inner.max.x - 58.0, inner.max.y));
                        let cover_rect = egui::Rect::from_min_max(egui::pos2(inner.max.x - 50.0, inner.min.y), inner.max);
                        let mut cover_ui = ui.new_child(egui::UiBuilder::new().max_rect(cover_rect).layout(egui::Layout::top_down(egui::Align::LEFT)));
                        design::book_cover(&mut cover_ui, design::CoverSpec {
                            title: &book.title, author: &book.author, format: &book.format,
                            accent_hex: None, size: Vec2::new(50.0, 74.0), interactive: false,
                        });
                        let mut child = ui.new_child(egui::UiBuilder::new().max_rect(text_rect).layout(egui::Layout::top_down(egui::Align::LEFT)));
                        child.horizontal(|child| {
                            child.label(RichText::new(&book.format).size(10.0).strong().color(p.accent));
                            if book.bookmarked {
                                child.label(RichText::new("★").size(13.0).color(p.warm));
                            }
                            child.with_layout(egui::Layout::right_to_left(egui::Align::Center), |child| {
                                if child.small_button("⋯").clicked() {
                                    self.confirm_delete = Some(book.id.clone());
                                }
                            });
                        });
                        child.add_space(2.0);
                        child.add(egui::Label::new(RichText::new(&book.title).size(15.0).strong().color(p.text)).wrap());
                        if !book.author.is_empty() {
                            child.label(RichText::new(&book.author).size(12.0).color(p.muted));
                        }
                        child.add_space(2.0);
                        let progress = compute_progress(book.chapter_index.min(book.chapter_count.saturating_sub(1)), book.chapter_count.max(1), 0.0);
                        design::progress_bar(&mut child, progress, p, 5.0);
                        child.add_space(4.0);
                        child.label(
                            RichText::new(format!(
                                "{} chapters · {} words · {}",
                                book.chapter_count,
                                format_number(book.word_count),
                                (progress * 100.0).round() as u32,
                            ))
                            .size(10.0)
                            .color(p.muted),
                        );
                        child.add_space(4.0);
                        child.horizontal(|child| {
                            if child.button(RichText::new("Read").strong()).clicked() {
                                self.open_book(&book.id);
                            }
                            let notes = self.library.annotations_for(&book.id).len();
                            if notes > 0 {
                                child.label(RichText::new(format!("{notes} notes")).size(10.0).color(p.warm));
                            }
                        });
                        col += 1;
                        let _ = col;
                    }
                });
                ui.add_space(20.0);
            });
        });
    }

    pub(crate) fn draw_reader(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        let typography = self.library.settings.typography.clone();
        let Some(doc) = self.doc.clone() else {
            self.screen = Screen::Library;
            return;
        };
        let chapter_index = self.chapter_index.min(doc.chapters.len().saturating_sub(1));
        let chapter = &doc.chapters[chapter_index];
        let book_id = self.active_book_id.clone().unwrap_or_default();
        let bookmarked = self
            .library
            .find_by_id(&book_id)
            .is_some_and(|b| b.bookmarked);

        // Top toolbar
        egui::TopBottomPanel::top("reader_toolbar").show(ctx, |ui| {
            ui.add_space(6.0);
            ui.horizontal(|ui| {
                if ui.button("← Library").clicked() {
                    self.close_book();
                    return;
                }
                ui.separator();
                if ui.button("☰ Contents").clicked() {
                    self.side_panel = if self.side_panel == SidePanel::Toc {
                        SidePanel::None
                    } else {
                        SidePanel::Toc
                    };
                }
                if ui.button("⌕ Search").clicked() {
                    self.side_panel = if self.side_panel == SidePanel::Search {
                        SidePanel::None
                    } else {
                        SidePanel::Search
                    };
                }
                if ui.button("✎ Notes").clicked() {
                    self.side_panel = if self.side_panel == SidePanel::Notes {
                        SidePanel::None
                    } else {
                        SidePanel::Notes
                    };
                }
                if ui.button("Aa Style").clicked() {
                    self.show_style = !self.show_style;
                }
                if ui.button(if bookmarked { "★" } else { "☆" }).clicked() {
                    if let Some(b) = self.library.books.iter_mut().find(|b| b.id == book_id) {
                        b.bookmarked = !b.bookmarked;
                        self.save();
                    }
                }
                if ui
                    .button(if self.speech.speaking {
                        "■ Stop"
                    } else {
                        "◖ Read aloud"
                    })
                    .clicked()
                {
                    if self.speech.speaking {
                        self.speech.stop();
                    } else {
                        let text = format!("{}. {}", chapter.title, chapter.plain);
                        match self.speech.speak(&text, self.library.settings.tts_rate) {
                            Ok(()) => self.notify("Reading aloud with system voice", false),
                            Err(e) => self.notify(e, true),
                        }
                    }
                }
                if ui.button("◉ Dictionary").clicked() {
                    self.show_dictionary = !self.show_dictionary;
                    if self.show_dictionary && self.dict_word.is_empty() {
                        self.dict_word = self
                            .current_quote()
                            .split_whitespace()
                            .next()
                            .unwrap_or("")
                            .trim_matches(|c: char| !c.is_alphabetic())
                            .to_owned();
                    }
                }
                if ui.button("⇄ Sync progress").clicked() {
                    let sync = self.library.settings.sync.clone();
                    if sync.koreader_url.trim().is_empty() {
                        self.notify(
                            "Configure a KOReader sync URL in Settings → Sync first",
                            true,
                        );
                    } else {
                        let prog = self.overall_progress();
                        match crate::services::koreader_sync(&sync, &doc.title, prog) {
                            Ok(_) => self.notify("Progress synced to KOReader endpoint", false),
                            Err(e) => self.notify(e, true),
                        }
                    }
                }
                if ui.button("◧ Quote PNG").clicked() {
                    let quote = self.current_quote();
                    if quote.is_empty() {
                        self.notify("Select text in the book or add a note first", true);
                    } else {
                        let accent = format!(
                            "#{:02x}{:02x}{:02x}",
                            p.accent.r(),
                            p.accent.g(),
                            p.accent.b()
                        );
                        match crate::services::render_quote_card(&quote, &doc.title, &accent) {
                            Ok(png) => {
                                if let Some(path) = rfd::FileDialog::new()
                                    .set_file_name("readerex-quote.png")
                                    .add_filter("PNG", &["png"])
                                    .save_file()
                                {
                                    match std::fs::write(&path, png) {
                                        Ok(()) => self.notify("Quote card saved as PNG", false),
                                        Err(e) => self.notify(format!("Save failed: {e}"), true),
                                    }
                                }
                            }
                            Err(e) => self.notify(e, true),
                        }
                    }
                }
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.add(
                        egui::Label::new(RichText::new(&doc.title).strong().color(p.text))
                            .truncate(),
                    );
                    ui.label(
                        RichText::new(format!("  ·  {}", doc.format))
                            .size(11.0)
                            .color(p.muted),
                    );
                    let next_theme = match typography.theme {
                        ThemePreset::Paper => "Sepia",
                        ThemePreset::Sepia => "Night",
                        ThemePreset::Night => "Amoled",
                        ThemePreset::Amoled => "E-Ink",
                        ThemePreset::EInk => "Paper",
                    };
                    if ui.button(format!("◐ {next_theme}")).clicked() {
                        self.library.settings.typography.theme = match typography.theme {
                            ThemePreset::Paper => ThemePreset::Sepia,
                            ThemePreset::Sepia => ThemePreset::Night,
                            ThemePreset::Night => ThemePreset::Amoled,
                            ThemePreset::Amoled => ThemePreset::EInk,
                            ThemePreset::EInk => ThemePreset::Paper,
                        };
                        self.save();
                    }
                });
            });
            ui.add_space(6.0);
        });

        // Side panel
        if self.side_panel != SidePanel::None {
            egui::SidePanel::left("reader_side_panel")
                .resizable(true)
                .default_width(300.0)
                .min_width(220.0)
                .show(ctx, |ui| {
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        for (label, panel) in [
                            ("Contents", SidePanel::Toc),
                            ("Search", SidePanel::Search),
                            ("Notes", SidePanel::Notes),
                        ] {
                            ui.selectable_value(&mut self.side_panel, panel, label);
                        }
                    });
                    ui.separator();
                    match self.side_panel {
                        SidePanel::Toc => {
                            egui::ScrollArea::vertical().show(ui, |ui| {
                                for (idx, ch) in doc.chapters.iter().enumerate() {
                                    let is_current = idx == chapter_index;
                                    let label = RichText::new(&ch.title).color(if is_current { p.accent } else { p.text }).strong();
                                    if ui.add_sized([ui.available_width(), 28.0], egui::Button::new(label)).clicked() {
                                        self.set_chapter(idx);
                                    }
                                }
                            });
                        }
                        SidePanel::Search => {
                            ui.add_space(4.0);
                            let response = ui.add(
                                egui::TextEdit::singleline(&mut self.search_query)
                                    .id(egui::Id::new("desktop_search_box"))
                                    .hint_text("Find in book…")
                                    .desired_width(f32::INFINITY),
                            );
                            if response.changed() {
                                self.run_search();
                            }
                            if ui.button("Search").clicked() {
                                self.run_search();
                            }
                            ui.separator();
                            let results = self.search_results.clone();
                            egui::ScrollArea::vertical().show(ui, |ui| {
                                for (ci, heading, snippet) in &results {
                                    ui.group(|ui| {
                                        ui.label(RichText::new(heading).strong().color(p.accent).size(12.0));
                                        ui.add(egui::Label::new(RichText::new(snippet).size(11.0).color(p.muted)).wrap());
                                        if ui.small_button("Go to chapter").clicked() {
                                            let needle = self.search_query.clone();
                                            self.jump_to_paragraph(*ci, &needle);
                                        }
                                    });
                                    ui.add_space(4.0);
                                }
                                if !self.search_query.trim().is_empty() && self.search_results.is_empty() {
                                    ui.label(RichText::new("No matches").color(p.muted));
                                }
                            });
                        }
                        SidePanel::Notes => {
                            if ui.button("＋ Add highlight / note").clicked() {
                                self.note_dialog = Some(crate::NoteDraft {
                                    quote: self.current_quote(),
                                    note: String::new(),
                                    style: "Highlight".to_owned(),
                                    color: "amber".to_owned(),
                                });
                            }
                            ui.horizontal(|ui| {
                                if ui.button("Export .md").clicked() {
                                    export_notes(&self.library, &book_id, false);
                                }
                                if ui.button("Export .json").clicked() {
                                    export_notes(&self.library, &book_id, true);
                                }
                            });
                            ui.separator();
                            egui::ScrollArea::vertical().show(ui, |ui| {
                                let notes: Vec<Annotation> = self.library.annotations_for(&book_id).into_iter().cloned().collect();
                                if notes.is_empty() {
                                    ui.add(egui::Label::new(RichText::new("No notes yet. Select text while reading and add a highlight.").color(p.muted)).wrap());
                                }
                                for a in notes {
                                    ui.group(|ui| {
                                        ui.horizontal(|ui| {
                                            ui.label(RichText::new(format!("{} · {}", a.style, a.color)).size(10.0).strong().color(p.warm));
                                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                                if ui.small_button("✕").clicked() {
                                                    self.library.annotations.retain(|x| x.id != a.id);
                                                    self.save();
                                                }
                                            });
                                        });
                                        ui.add(egui::Label::new(RichText::new(format!("“{}”", a.quote)).size(11.0).italics()).wrap());
                                        if !a.note.is_empty() {
                                            ui.add(egui::Label::new(RichText::new(&a.note).size(11.0).color(p.text)).wrap());
                                        }
                                        if ui.small_button(format!("Go to chapter {}", a.chapter_index + 1)).clicked() {
                                            self.set_chapter(a.chapter_index);
                                        }
                                        if ui.small_button("Quote PNG").clicked() {
                                            let accent = format!("#{:02x}{:02x}{:02x}", p.accent.r(), p.accent.g(), p.accent.b());
                                            match crate::services::render_quote_card(&a.quote, &doc.title, &accent) {
                                                Ok(png) => {
                                                    if let Some(path) = rfd::FileDialog::new().set_file_name("readerex-quote.png").add_filter("PNG", &["png"]).save_file() {
                                                        match std::fs::write(&path, png) {
                                                            Ok(()) => self.notify("Quote card saved as PNG", false),
                                                            Err(e) => self.notify(format!("Save failed: {e}"), true),
                                                        }
                                                    }
                                                }
                                                Err(e) => self.notify(e, true),
                                            }
                                        }
                                    });
                                    ui.add_space(5.0);
                                }
                            });
                        }
                        SidePanel::None => {}
                    }
                });
        }

        // Style studio
        if self.show_style {
            egui::Window::new("Reading style")
                .collapsible(false)
                .resizable(false)
                .default_width(380.0)
                .anchor(egui::Align2::RIGHT_TOP, Vec2::new(-16.0, 54.0))
                .show(ctx, |ui| {
                    ui.label("Theme");
                    ui.horizontal_wrapped(|ui| {
                        for (name, theme) in [
                            ("Paper", ThemePreset::Paper),
                            ("Sepia", ThemePreset::Sepia),
                            ("Night", ThemePreset::Night),
                            ("Amoled", ThemePreset::Amoled),
                            ("E-Ink", ThemePreset::EInk),
                        ] {
                            ui.selectable_value(
                                &mut self.library.settings.typography.theme,
                                theme,
                                name,
                            );
                        }
                    });
                    ui.separator();
                    ui.horizontal(|ui| {
                        ui.label("Font size");
                        ui.add(egui::Slider::new(
                            &mut self.library.settings.typography.font_size,
                            12..=36,
                        ));
                    });
                    ui.horizontal(|ui| {
                        ui.label("Line height");
                        ui.add(egui::Slider::new(
                            &mut self.library.settings.typography.line_height,
                            1.2..=2.4,
                        ));
                    });
                    ui.horizontal(|ui| {
                        ui.label("Margin");
                        ui.add(egui::Slider::new(
                            &mut self.library.settings.typography.horizontal_margin,
                            8..=120,
                        ));
                    });
                    ui.separator();
                    ui.horizontal(|ui| {
                        ui.selectable_value(
                            &mut self.library.settings.typography.layout,
                            LayoutMode::ContinuousScroll,
                            "Continuous scroll",
                        );
                        ui.selectable_value(
                            &mut self.library.settings.typography.layout,
                            LayoutMode::Paginated,
                            "Paginated",
                        );
                    });
                    ui.checkbox(
                        &mut self.library.settings.typography.reading_ruler_enabled,
                        "Reading ruler",
                    );
                    ui.checkbox(
                        &mut self.library.settings.typography.bionic_reading_enabled,
                        "Bionic reading",
                    );
                    ui.horizontal(|ui| {
                        ui.label("Font");
                        ui.selectable_value(
                            &mut self.library.settings.font_family,
                            "Serif".into(),
                            "Serif",
                        );
                        ui.selectable_value(
                            &mut self.library.settings.font_family,
                            "Sans".into(),
                            "Sans",
                        );
                    });
                    ui.horizontal(|ui| {
                        ui.label("Direction");
                        ui.selectable_value(
                            &mut self.library.settings.writing_direction,
                            "LTR".into(),
                            "LTR",
                        );
                        ui.selectable_value(
                            &mut self.library.settings.writing_direction,
                            "RTL".into(),
                            "RTL",
                        );
                    });
                    ui.checkbox(
                        &mut self.library.settings.custom_reader_theme_enabled,
                        "Use custom reader colors",
                    );
                    if self.library.settings.custom_reader_theme_enabled {
                        ui.horizontal(|ui| {
                            ui.label("Background");
                            ui.text_edit_singleline(
                                &mut self.library.settings.custom_reader_theme.bg,
                            );
                        });
                        ui.horizontal(|ui| {
                            ui.label("Text");
                            ui.text_edit_singleline(
                                &mut self.library.settings.custom_reader_theme.fg,
                            );
                        });
                        ui.horizontal(|ui| {
                            ui.label("Accent");
                            ui.text_edit_singleline(
                                &mut self.library.settings.custom_reader_theme.accent,
                            );
                        });
                    }
                    ui.separator();
                    ui.horizontal(|ui| {
                        ui.label("Reading speed (WPM)");
                        ui.add(
                            egui::DragValue::new(&mut self.library.settings.wpm).range(80..=600),
                        );
                    });
                    ui.horizontal(|ui| {
                        ui.label("TTS rate");
                        ui.add(egui::Slider::new(
                            &mut self.library.settings.tts_rate,
                            0.5..=2.5,
                        ));
                    });
                    ui.label(
                        RichText::new(format!(
                            "Voice: {}",
                            self.speech.available.as_deref().unwrap_or("none available")
                        ))
                        .size(11.0)
                        .color(p.muted),
                    );
                    if ui.button("Done").clicked() {
                        self.show_style = false;
                    }
                    self.save();
                });
        }

        // Reading surface
        let progress = self.overall_progress();
        let remaining =
            estimate_remaining_minutes(doc.total_words(), progress, self.library.settings.wpm);
        let p = self.palette();

        egui::TopBottomPanel::bottom("reader_footer").show(ctx, |ui| {
            ui.add_space(6.0);
            ui.horizontal(|ui| {
                if ui.button("◀ Prev chapter").clicked() {
                    self.prev_chapter();
                }
                let mut frac = self.scroll_fraction;
                if ui
                    .add_sized(
                        [200.0, 18.0],
                        egui::Slider::new(&mut frac, 0.0..=1.0).show_value(false),
                    )
                    .changed()
                {
                    self.scroll_fraction = frac;
                    self.pending_scroll = Some(frac);
                    self.persist_position();
                }
                if ui.button("Next chapter ▶").clicked() {
                    self.next_chapter();
                }
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if let Some(mins) = remaining {
                        ui.label(
                            RichText::new(format!("~{mins} min left"))
                                .size(11.0)
                                .color(p.muted),
                        );
                    }
                    ui.add(
                        egui::Label::new(
                            RichText::new(format!(
                                "{}% · Chapter {}/{} · {}",
                                (progress * 100.0).round() as u32,
                                chapter_index + 1,
                                doc.chapters.len(),
                                chapter.title
                            ))
                            .size(11.0)
                            .color(p.muted),
                        )
                        .truncate(),
                    );
                });
            });
            ui.add_space(6.0);
        });

        egui::CentralPanel::default()
            .frame(egui::Frame::default().fill(p.bg))
            .show(ctx, |ui| {
                let rect = ui.available_rect_before_wrap();
                let margin = typography.horizontal_margin as f32;
                let center_w = (PAGE_WIDTH).min(rect.width() - margin * 2.0).max(240.0);
                let offset_x = (rect.width() - center_w) / 2.0;

                ui.horizontal(|ui| {
                    ui.add_space(offset_x);
                    ui.vertical(|ui| {
                        ui.set_width(center_w);
                        ui.add_space(24.0);
                        ui.label(RichText::new(&doc.title).size(12.0).color(p.muted));
                        ui.add_space(10.0);

                        if let Some(image) = &chapter.page_image {
                            // Full-page image (CBZ / scanned PDF).
                            let key = format!("page-{}-{}", book_id, chapter_index);
                            if let Some(tex) = self.texture(ctx, &key, image) {
                                let max_w = center_w;
                                let scale = (max_w / tex.size()[0] as f32).min(1.0);
                                let size = Vec2::new(
                                    tex.size()[0] as f32 * scale,
                                    tex.size()[1] as f32 * scale,
                                );
                                egui::ScrollArea::vertical().id_salt("page_surface").show(
                                    ui,
                                    |ui| {
                                        ui.image((tex.id(), size));
                                    },
                                );
                            }
                        } else {
                            let blocks = parse_html(&chapter.html);
                            let font_size = typography.font_size as f32;
                            let line_height = typography.line_height;
                            let is_paginated = typography.layout == LayoutMode::Paginated;
                            let page_lines = ((rect.height() - 110.0) / (font_size * line_height))
                                .max(6.0) as usize;
                            let pages = if is_paginated {
                                paginate_all(&blocks.blocks, page_lines)
                            } else {
                                Vec::new()
                            };
                            if is_paginated {
                                self.page_index =
                                    self.page_index.min(pages.len().saturating_sub(1));
                                ui.horizontal(|ui| {
                                    if ui.small_button("◀ Page").clicked() {
                                        self.page_index = self.page_index.saturating_sub(1);
                                    }
                                    ui.label(
                                        RichText::new(format!(
                                            "Page {} / {}",
                                            self.page_index + 1,
                                            pages.len().max(1)
                                        ))
                                        .size(11.0)
                                        .color(p.muted),
                                    );
                                    if ui.small_button("Page ▶").clicked() {
                                        self.page_index = (self.page_index + 1)
                                            .min(pages.len().saturating_sub(1));
                                    }
                                });
                            }
                            let visible_blocks = if is_paginated {
                                pages.get(self.page_index).cloned().unwrap_or_default()
                            } else {
                                blocks.blocks.clone()
                            };
                            let scroll_id =
                                egui::Id::new(("reader_scroll", &book_id, chapter_index));
                            let scrollable = (self.content_height - self.viewport_height).max(0.0);
                            let target_offset = if scrollable > 1.0 {
                                self.pending_scroll.take().map(|f| f * scrollable)
                            } else {
                                None
                            };
                            let mut area = egui::ScrollArea::vertical().id_salt(scroll_id);
                            if let Some(off) = target_offset {
                                area = area.vertical_scroll_offset(off);
                            }
                            let prose_font =
                                crate::design::font_for(&self.library.settings.font_family);
                            let rtl = self
                                .library
                                .settings
                                .writing_direction
                                .eq_ignore_ascii_case("RTL");
                            let out = area.show(ui, |ui| {
                                ui.set_width(center_w);
                                draw_blocks(
                                    ui,
                                    &visible_blocks,
                                    &chapter.images,
                                    font_size,
                                    line_height,
                                    typography.reading_ruler_enabled,
                                    typography.bionic_reading_enabled,
                                    prose_font,
                                    rtl,
                                    self,
                                );
                            });
                            let max_scroll =
                                (out.content_size.y - out.inner_rect.height()).max(0.0);
                            self.content_height = out.content_size.y;
                            self.viewport_height = out.inner_rect.height();
                            let frac = if max_scroll > 1.0 {
                                (out.state.offset.y / max_scroll).clamp(0.0, 1.0)
                            } else {
                                0.0
                            };
                            if (frac - self.scroll_fraction).abs() > 0.001 {
                                self.scroll_fraction = frac;
                                self.persist_position();
                            }
                        }
                        ui.add_space(30.0);
                        ui.horizontal(|ui| {
                            if ui.button("◀ Previous chapter").clicked() {
                                self.prev_chapter();
                            }
                            ui.with_layout(
                                egui::Layout::right_to_left(egui::Align::Center),
                                |ui| {
                                    if ui.button("Next chapter ▶").clicked() {
                                        self.next_chapter();
                                    }
                                },
                            );
                        });
                        ui.add_space(20.0);
                    });
                });

                if self.show_dictionary {
                    egui::Window::new("Dictionary")
                        .collapsible(false)
                        .resizable(true)
                        .default_width(420.0)
                        .default_height(360.0)
                        .show(ctx, |ui| {
                            ui.horizontal(|ui| {
                                ui.add(
                                    egui::TextEdit::singleline(&mut self.dict_word)
                                        .hint_text("Word to look up…")
                                        .desired_width(230.0),
                                );
                                if ui.button("Look up").clicked() {
                                    let word = self.dict_word.trim().to_owned();
                                    if !word.is_empty() {
                                        if !self.library.settings.consent_granted.iter().any(|c| c == "wiktionary") {
                                            self.dict_result = "Wiktionary lookup sends the word to Wikimedia. Grant consent below to proceed.".into();
                                        } else {
                                            match crate::services::lookup_wiktionary(
                                                &word,
                                                &self.library.settings.language,
                                            ) {
                                                Ok(meaning) => {
                                                    self.dict_result = meaning;
                                                    self.notify("Definition loaded", false);
                                                }
                                                Err(e) => {
                                                    self.dict_result = e;
                                                }
                                            }
                                        }
                                    }
                                }
                                if ui.button("Close").clicked() {
                                    self.show_dictionary = false;
                                }
                            });
                            if !self
                                .library
                                .settings
                                .consent_granted
                                .iter()
                                .any(|c| c == "wiktionary")
                            {
                                ui.label(
                                    RichText::new("Dictionary queries leave this device (Wikimedia).")
                                        .size(11.0)
                                        .color(p.warm),
                                );
                                if ui.button("Grant Wiktionary consent").clicked() {
                                    if !self.library.settings.consent_granted.iter().any(|c| c == "wiktionary") {
                                        self.library.settings.consent_granted.push("wiktionary".into());
                                    }
                                    self.library.record_outbound("wiktionary", "consent", 0, false);
                                    self.save();
                                    self.notify("Wiktionary consent granted", false);
                                }
                            }
                            ui.separator();
                            egui::ScrollArea::vertical().show(ui, |ui| {
                                ui.add(
                                    egui::Label::new(
                                        RichText::new(&self.dict_result).size(12.5).color(p.text),
                                    )
                                    .wrap(),
                                );
                            });
                            if !self.dict_result.is_empty()
                                && !self.dict_result.starts_with("GET failed:")
                                && !self.dict_result.starts_with("No Wiktionary")
                                && !self.dict_result.starts_with("Wiktionary lookup sends")
                                && ui.button("＋ Add to vocabulary").clicked()
                            {
                                let meaning = self.dict_result.chars().take(240).collect();
                                self.library.vocab.push(crate::model::VocabCard::new(
                                    self.dict_word.clone(),
                                    meaning,
                                    doc.title.clone(),
                                ));
                                self.save();
                                self.notify("Saved to vocabulary", false);
                            }
                        });
                }

                if typography.reading_ruler_enabled && chapter.page_image.is_none() {
                    let pointer_y = ctx.input(|i| i.pointer.hover_pos().map(|pos| pos.y));
                    let y = pointer_y.unwrap_or(rect.center().y);
                    if y >= rect.top() && y <= rect.bottom() {
                        let band = egui::Rect::from_min_max(
                            egui::pos2(rect.left(), y - 18.0),
                            egui::pos2(rect.right(), y + 18.0),
                        );
                        ctx.layer_painter(egui::LayerId::new(
                            egui::Order::Foreground,
                            egui::Id::new("reading_ruler"),
                        ))
                        .rect_filled(
                            band,
                            0.0,
                            egui::Color32::from_black_alpha(26),
                        );
                    }
                }
            });
    }
}

fn paginate_all(blocks: &[crate::html::Block], page_lines: usize) -> Vec<Vec<crate::html::Block>> {
    use crate::html::Block;
    let mut pages: Vec<Vec<Block>> = Vec::new();
    let mut current: Vec<Block> = Vec::new();
    let mut lines = 0usize;
    for b in blocks {
        let cost = match b {
            Block::Image { .. } => 8,
            Block::Divider => 1,
            Block::Heading(_, spans) => (span_text(spans).len() / 45 + 2).max(2),
            _ => (span_text(spans_of(b)).len() / 72 + 1).max(1),
        };
        if !current.is_empty() && lines + cost > page_lines {
            pages.push(std::mem::take(&mut current));
            lines = 0;
        }
        current.push(b.clone());
        lines += cost;
    }
    if !current.is_empty() {
        pages.push(current);
    }
    if pages.is_empty() {
        pages.push(Vec::new());
    }
    pages
}

fn spans_of(block: &crate::html::Block) -> &[crate::html::Span] {
    match block {
        crate::html::Block::Heading(_, s)
        | crate::html::Block::Paragraph(s)
        | crate::html::Block::Quote(s)
        | crate::html::Block::ListItem { spans: s, .. } => s,
        _ => &[],
    }
}

fn prose_layout<R>(ui: &mut egui::Ui, rtl: bool, f: impl FnOnce(&mut egui::Ui) -> R) -> R {
    if rtl {
        ui.with_layout(egui::Layout::right_to_left(egui::Align::TOP), f)
            .inner
    } else {
        ui.with_layout(egui::Layout::left_to_right(egui::Align::TOP), f)
            .inner
    }
}

#[allow(clippy::too_many_arguments)]
fn draw_blocks(
    ui: &mut egui::Ui,
    blocks: &[crate::html::Block],
    images: &std::collections::HashMap<String, parser::ImageData>,
    font_size: f32,
    line_height: f32,
    _ruler: bool,
    bionic: bool,
    font: egui::FontFamily,
    rtl: bool,
    app: &mut ReaderApp,
) {
    use crate::html::Block;
    let p = app.palette();
    let ctx = ui.ctx().clone();
    for block in blocks {
        match block {
            Block::Heading(level, spans) => {
                let size = font_size
                    + match level {
                        1 => 10.0,
                        2 => 6.0,
                        3 => 3.0,
                        _ => 1.0,
                    };
                ui.add_space(10.0);
                prose_layout(ui, rtl, |ui| {
                    draw_spans(
                        ui,
                        spans,
                        size,
                        bionic,
                        p.text,
                        p.accent,
                        p,
                        &ctx,
                        font.clone(),
                        rtl,
                    );
                });
                ui.add_space(4.0);
            }
            Block::Paragraph(spans) => {
                ui.add_space(font_size * (line_height - 1.0) * 0.5);
                prose_layout(ui, rtl, |ui| {
                    draw_spans(
                        ui,
                        spans,
                        font_size,
                        bionic,
                        p.text,
                        p.accent,
                        p,
                        &ctx,
                        font.clone(),
                        rtl,
                    );
                });
            }
            Block::Quote(spans) => {
                ui.add_space(8.0);
                let quote = crate::html::span_text(spans);
                let rect = ui.available_rect_before_wrap();
                ui.painter().rect_filled(
                    egui::Rect::from_min_size(
                        rect.min,
                        Vec2::new(3.0, font_size * line_height * 2.0),
                    ),
                    egui::CornerRadius::same(1),
                    p.warm,
                );
                ui.indent("quote_indent", |ui| {
                    prose_layout(ui, rtl, |ui| {
                        ui.add(
                            egui::Label::new(
                                RichText::new(quote)
                                    .font(egui::FontId::new(font_size, font.clone()))
                                    .size(font_size)
                                    .color(p.muted)
                                    .italics(),
                            )
                            .wrap(),
                        );
                    });
                });
            }
            Block::ListItem {
                ordered,
                depth,
                spans,
            } => {
                ui.indent(format!("list_{depth}"), |ui| {
                    prose_layout(ui, rtl, |ui| {
                        ui.label(RichText::new(if *ordered { "• " } else { "– " }).color(p.accent));
                        draw_spans(
                            ui,
                            spans,
                            font_size,
                            bionic,
                            p.text,
                            p.accent,
                            p,
                            &ctx,
                            font.clone(),
                            rtl,
                        );
                    });
                });
            }
            Block::Image { src, alt } => {
                if let Some(data) = images.get(src) {
                    let key = format!("img-{src}");
                    if let Some(tex) = app.texture(&ctx, &key, data) {
                        let scale = (ui.available_width() / tex.size()[0] as f32).min(1.0);
                        ui.image((
                            tex.id(),
                            Vec2::new(tex.size()[0] as f32 * scale, tex.size()[1] as f32 * scale),
                        ));
                    }
                } else if !alt.is_empty() {
                    ui.label(
                        RichText::new(format!("[Image: {alt}]"))
                            .size(11.0)
                            .color(p.muted),
                    );
                }
            }
            Block::Divider => {
                ui.add_space(12.0);
                ui.separator();
                ui.add_space(12.0);
            }
        }
    }
}

#[allow(clippy::too_many_arguments)]
fn draw_spans(
    ui: &mut egui::Ui,
    spans: &[crate::html::Span],
    size: f32,
    bionic: bool,
    text_color: Color32,
    accent: Color32,
    p: crate::Palette,
    ctx: &egui::Context,
    font: egui::FontFamily,
    rtl: bool,
) {
    for span in spans {
        if let Some(InlineStyle::Link(url)) = span
            .styles
            .iter()
            .find(|s| matches!(s, InlineStyle::Link(_)))
        {
            if prose_layout(ui, rtl, |ui| {
                ui.link(
                    RichText::new(&span.text)
                        .font(egui::FontId::new(size, font.clone()))
                        .size(size)
                        .color(accent)
                        .underline(),
                )
                .clicked()
            }) && (url.starts_with("http://") || url.starts_with("https://"))
            {
                let _ = open::that(url);
            }
            continue;
        }
        let mut rich = RichText::new(&span.text)
            .font(egui::FontId::new(size, font.clone()))
            .size(size)
            .color(text_color);
        let any_style = !span.styles.is_empty();
        for style in &span.styles {
            match style {
                InlineStyle::Bold => rich = rich.strong(),
                InlineStyle::Italic => rich = rich.italics(),
                InlineStyle::Underline => rich = rich.underline(),
                InlineStyle::Code => rich = rich.color(accent).background_color(p.surface),
                InlineStyle::Link(_) => {}
            }
        }
        if bionic && !any_style {
            prose_layout(ui, rtl, |ui| {
                for word in span.text.split_inclusive(char::is_whitespace) {
                    let chars: Vec<char> = word.chars().collect();
                    let bold_end = chars.len().div_ceil(2).max(1).min(chars.len());
                    let bold: String = chars[..bold_end].iter().collect();
                    let rest: String = chars[bold_end..].iter().collect();
                    if !bold.is_empty() {
                        ui.label(
                            RichText::new(bold)
                                .font(egui::FontId::new(size, font.clone()))
                                .size(size)
                                .strong()
                                .color(text_color),
                        );
                    }
                    if !rest.is_empty() {
                        ui.label(
                            RichText::new(rest)
                                .font(egui::FontId::new(size, font.clone()))
                                .size(size)
                                .color(text_color),
                        );
                    }
                }
            });
        } else {
            prose_layout(ui, rtl, |ui| {
                ui.label(rich);
            });
        }
    }
    let _ = ctx;
}

fn format_number(n: u64) -> String {
    let s = n.to_string();
    let bytes = s.as_bytes();
    let mut out = String::with_capacity(s.len() + s.len() / 3);
    for (idx, b) in bytes.iter().enumerate() {
        if idx > 0 && (bytes.len() - idx) % 3 == 0 {
            out.push(',');
        }
        out.push(*b as char);
    }
    out
}

fn export_notes(library: &LibraryData, book_id: &str, json: bool) {
    let Some(path) = rfd::FileDialog::new()
        .set_file_name(if json {
            "readerex-notes.json"
        } else {
            "readerex-notes.md"
        })
        .save_file()
    else {
        return;
    };
    let content = if json {
        library.export_annotations_json(book_id)
    } else {
        library.export_annotations_markdown(book_id)
    };
    match std::fs::write(&path, content) {
        Ok(()) => {}
        Err(e) => eprintln!("Could not export notes: {e}"),
    }
}
