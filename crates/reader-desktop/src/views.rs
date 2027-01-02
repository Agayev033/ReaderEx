//! Extra parity screens: Translator, AI Studio, Vocabulary, Stats, Settings, OPDS.

use crate::{design, model, services, ReaderApp, Screen};
use eframe::egui;
use egui::{RichText, Vec2};
use model::{now_ms, VocabCard};
use stats_core::{calculate_streak_days, SessionSample};

impl ReaderApp {
    pub(crate) fn draw_translator(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        egui::TopBottomPanel::top("nav_tr").show(ctx, |ui| {
            self.draw_top_nav(ui, p);
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| {
                design::eyebrow(ui, "Translator", p);
                ui.label(RichText::new("Translate text with explicit consent").size(24.0).strong().color(p.text));
                ui.add_space(8.0);
                design::card(ui, p, p.card, p.hairline, 14.0, 14.0, |ui| {
                    ui.horizontal_wrapped(|ui| {
                        ui.label("Provider");
                        egui::ComboBox::from_id_salt("tr_provider").selected_text(&self.translator_provider).show_ui(ui, |ui| {
                            for prov in &self.library.settings.providers.clone() { ui.selectable_value(&mut self.translator_provider, prov.id.clone(), &prov.label); }
                        });
                        ui.label("From");
                        egui::ComboBox::from_id_salt("tr_src").selected_text(&self.source_lang).show_ui(ui, |ui| { for l in ["auto","en","ru","az","tr","de","fr","es","it","pt","zh","ja","ko","ar"] { ui.selectable_value(&mut self.source_lang, l.into(), l); } });
                        ui.label("To");
                        egui::ComboBox::from_id_salt("tr_tgt").selected_text(&self.target_lang).show_ui(ui, |ui| { for l in ["en","ru","az","tr","de","fr","es","it","pt","zh","ja","ko","ar"] { ui.selectable_value(&mut self.target_lang, l.into(), l); } });
                    });
                    ui.add_space(8.0);
                    ui.add(egui::TextEdit::multiline(&mut self.translator_input).hint_text("Paste or type text to translate…").desired_rows(6).desired_width(f32::INFINITY));
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        if design::primary_button(ui, "Translate", p) {
                            let text = self.translator_input.trim().to_owned();
                            if !text.is_empty() {
                                let provider = self.library.settings.providers.iter().find(|x| x.id == self.translator_provider).cloned().unwrap_or_default();
                                let is_local = services::is_local_endpoint(&provider.endpoint);
                                let allowed = is_local || self.library.settings.consent_granted.iter().any(|x| x==&provider.id);
                                if !allowed {
                                    self.notify("Provider requires explicit consent. Grant it in Settings → Privacy first.", true);
                                } else {
                                    match services::translate_text(&provider, &text, &self.source_lang, &self.target_lang) {
                                        Ok(out) => { self.translator_output = out.clone(); self.library.save_translation(text.clone(), out, self.source_lang.clone(), self.target_lang.clone(), provider.id.clone()); self.library.record_outbound(&provider.id, "translate", text.len() as u64, is_local); let _ = self.library.save(); self.notify("Translation saved", false); }
                                        Err(e) => self.notify(format!("Translation failed: {e}"), true),
                                    }
                                }
                            }
                        }
                        if design::ghost_button(ui, "Copy result", p) { ctx.copy_text(self.translator_output.clone()); self.notify("Copied", false); }
                    });
                    ui.add_space(8.0);
                    ui.add(egui::TextEdit::multiline(&mut self.translator_output).hint_text("Translation appears here").desired_rows(6).desired_width(f32::INFINITY));
                });
                ui.add_space(12.0);
                design::eyebrow(ui, "History", p);
                let mut history = self.library.translations.clone(); history.sort_by_key(|t| std::cmp::Reverse(t.created_at_ms)); history.truncate(20);
                for t in history {
                    design::card(ui, p, p.card, p.hairline, 10.0, 10.0, |ui| {
                        ui.label(RichText::new(format!("{} → {} · {}", t.source_lang, t.target_lang, t.provider)).size(10.0).color(p.muted));
                        ui.label(RichText::new(&t.input).size(12.0).color(p.text));
                        ui.label(RichText::new(&t.output).size(12.0).color(p.accent));
                    });
                    ui.add_space(6.0);
                }
            });
        });
    }

    pub(crate) fn draw_ai_studio(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        let book_id = self.active_book_id.clone().unwrap_or_default();
        let book_title = self
            .library
            .find_by_id(&book_id)
            .map(|b| b.title.clone())
            .unwrap_or_else(|| "No book open".into());
        egui::TopBottomPanel::top("nav_ai").show(ctx, |ui| {
            self.draw_top_nav(ui, p);
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            design::eyebrow(ui, "AI Studio", p);
            ui.label(RichText::new("Ask about the book you are reading").size(24.0).strong().color(p.text));
            ui.label(RichText::new(format!("Context: {book_title}")).size(11.0).color(p.muted));
            ui.horizontal(|ui| {
                ui.label("Provider");
                egui::ComboBox::from_id_salt("ai_provider").selected_text(&self.ai_provider).show_ui(ui, |ui| {
                    for prov in &self.library.settings.providers.clone() { ui.selectable_value(&mut self.ai_provider, prov.id.clone(), &prov.label); }
                });
            });
            ui.separator();
            egui::ScrollArea::vertical().max_height(ui.available_height()-120.0).show(ui, |ui| {
                let messages: Vec<_> = self.library.chat.iter().filter(|m| m.book_id == book_id).cloned().collect();
                if messages.is_empty() { ui.label(RichText::new("No conversation yet. Open a book and ask a question.").color(p.muted)); }
                for m in messages {
                    let is_user = m.role == "user";
                    design::card(ui, p, if is_user { p.accent_soft } else { p.card }, p.hairline, 10.0, 10.0, |ui| {
                        ui.label(RichText::new(if is_user { "You" } else { "ReaderEX" }).size(10.0).strong().color(p.accent));
                        ui.add(egui::Label::new(RichText::new(&m.content).size(12.5).color(p.text)).wrap());
                    });
                    ui.add_space(6.0);
                }
            });
            ui.separator();
            ui.horizontal(|ui| {
                ui.add(egui::TextEdit::singleline(&mut self.chat_input).hint_text("Ask about characters, themes, plot so far…").desired_width(ui.available_width()-90.0));
                if design::primary_button(ui, "Ask", p) {
                    let prompt = self.chat_input.trim().to_owned();
                    if prompt.is_empty() || book_id.is_empty() { self.notify("Open a book first so AI Studio has context", true); }
                    else {
                        let provider = self.library.settings.providers.iter().find(|x| x.id == self.ai_provider).cloned().unwrap_or_default();
                        let is_local = services::is_local_endpoint(&provider.endpoint);
                        let allowed = is_local || self.library.settings.consent_granted.iter().any(|x| x==&provider.id);
                        if !allowed { self.notify("Provider requires explicit consent. Grant it in Settings → Privacy first.", true); }
                        else {
                            let context = self.build_ai_context();
                            let system = "You are ReaderEX's reading assistant. Use the provided book context. Be concise and cite chapter titles when relevant. Never invent quotes.".to_owned();
                            let history = vec![("user".to_owned(), format!("{context}\n\n{prompt}"))];
                            match services::chat_completion(&provider, &system, &history) {
                                Ok(reply) => { self.library.append_chat(&book_id, "user", &prompt); self.library.append_chat(&book_id, "assistant", &reply); self.library.record_outbound(&provider.id, "ai_chat", prompt.len() as u64, is_local); let _ = self.library.save(); self.chat_input.clear(); }
                                Err(e) => self.notify(format!("AI failed: {e}"), true),
                            }
                        }
                    }
                }
            });
        });
    }

    pub(crate) fn build_ai_context(&self) -> String {
        let Some(doc) = &self.doc else {
            return String::new();
        };
        let chapter_index = self.chapter_index.min(doc.chapters.len().saturating_sub(1));
        let ch = &doc.chapters[chapter_index];
        format!(
            "Book: {}\nChapter: {}\nContent:\n{}",
            doc.title,
            ch.title,
            ch.plain.chars().take(6000).collect::<String>()
        )
    }

    pub(crate) fn draw_vocabulary(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        egui::TopBottomPanel::top("nav_vocab").show(ctx, |ui| {
            self.draw_top_nav(ui, p);
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            design::eyebrow(ui, "Vocabulary", p);
            ui.horizontal(|ui| {
                ui.label(
                    RichText::new("Words you keep")
                        .size(24.0)
                        .strong()
                        .color(p.text),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if design::ghost_button(ui, "Export TSV (Anki)", p) {
                        if let Some(path) = rfd::FileDialog::new()
                            .set_file_name("readerex-vocab.tsv")
                            .add_filter("TSV", &["tsv", "txt"])
                            .save_file()
                        {
                            let _ = std::fs::write(path, self.library.export_vocab_tsv());
                            self.notify("Vocabulary exported", false);
                        }
                    }
                });
            });
            let total = self.library.vocab.len();
            let due = self
                .library
                .vocab
                .iter()
                .filter(|c| c.due_at_ms <= now_ms())
                .count();
            let mastered = self.library.vocab.iter().filter(|c| c.mastered()).count();
            ui.horizontal(|ui| {
                for (l, v) in [
                    ("Total", total.to_string()),
                    ("Due now", due.to_string()),
                    ("Mastered", mastered.to_string()),
                ] {
                    ui.allocate_ui(Vec2::new(140.0, 64.0), |ui| {
                        design::metric_tile(ui, l, &v, p);
                    });
                    ui.add_space(8.0);
                }
            });
            ui.horizontal(|ui| {
                for (i, label) in ["Due cards", "All words", "Add word"].iter().enumerate() {
                    if design::chip(ui, label, self.vocab_tab == i, p) {
                        self.vocab_tab = i;
                    }
                }
                ui.add_space(10.0);
                ui.add(
                    egui::TextEdit::singleline(&mut self.vocab_query)
                        .hint_text("Search words…")
                        .desired_width(180.0),
                );
            });
            ui.separator();
            match self.vocab_tab {
                0 => self.draw_review(ui, p),
                1 => self.draw_vocab_list(ui, p),
                _ => self.draw_vocab_add(ui, p),
            }
        });
    }

    fn draw_review(&mut self, ui: &mut egui::Ui, p: crate::Palette) {
        let now = now_ms();
        let due: Vec<VocabCard> = self
            .library
            .vocab
            .iter()
            .filter(|c| c.due_at_ms <= now)
            .cloned()
            .collect();
        if due.is_empty() {
            design::card(ui, p, p.card, p.hairline, 24.0, 16.0, |ui| {
                ui.label(
                    RichText::new("All caught up")
                        .size(20.0)
                        .strong()
                        .color(p.accent),
                );
                ui.label(RichText::new("No cards are due now.").color(p.muted));
            });
            return;
        }
        let idx = self.review_index.min(due.len().saturating_sub(1));
        let card = due[idx].clone();
        design::card(ui, p, p.card, p.hairline, 20.0, 16.0, |ui| {
            ui.label(
                RichText::new(format!("Card {} of {}", idx + 1, due.len()))
                    .size(11.0)
                    .color(p.muted),
            );
            ui.label(RichText::new(&card.word).size(28.0).strong().color(p.text));
            ui.label(RichText::new(&card.book_title).size(11.0).color(p.muted));
            ui.add_space(10.0);
            if self.review_show_answer {
                ui.add(
                    egui::Label::new(RichText::new(&card.meaning).size(14.0).color(p.text)).wrap(),
                );
                ui.horizontal_wrapped(|ui| {
                    for (label, q) in [("Again", 1u8), ("Hard", 3u8), ("Good", 4u8), ("Easy", 5u8)]
                    {
                        if design::ghost_button(ui, label, p) {
                            if let Some(c) = self.library.vocab.iter_mut().find(|c| c.id == card.id)
                            {
                                c.review(q, now_ms());
                                let _ = self.library.save();
                            }
                            self.review_show_answer = false;
                        }
                    }
                });
            } else if design::primary_button(ui, "Show answer", p) {
                self.review_show_answer = true;
            }
        });
    }
    fn draw_vocab_list(&mut self, ui: &mut egui::Ui, p: crate::Palette) {
        let q = self.vocab_query.trim().to_ascii_lowercase();
        let mut items: Vec<VocabCard> = self
            .library
            .vocab
            .iter()
            .filter(|c| {
                q.is_empty()
                    || c.word.to_ascii_lowercase().contains(&q)
                    || c.meaning.to_ascii_lowercase().contains(&q)
            })
            .cloned()
            .collect();
        items.sort_by_key(|c| std::cmp::Reverse(c.created_at_ms));
        egui::ScrollArea::vertical().show(ui, |ui| {
            for card in items {
                design::card(ui, p, p.card, p.hairline, 10.0, 10.0, |ui| {
                    ui.horizontal(|ui| {
                        ui.label(RichText::new(&card.word).size(15.0).strong().color(p.text));
                        ui.label(
                            RichText::new(format!(
                                "· {}d · rep {}",
                                card.interval_days, card.repetitions
                            ))
                            .size(10.0)
                            .color(p.muted),
                        );
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            if design::icon_button(ui, "✕", "Delete", p, false) {
                                self.library.vocab.retain(|c| c.id != card.id);
                                let _ = self.library.save();
                            }
                        });
                    });
                    ui.add(
                        egui::Label::new(RichText::new(&card.meaning).size(12.0).color(p.muted))
                            .wrap(),
                    );
                });
                ui.add_space(6.0);
            }
        });
    }
    fn draw_vocab_add(&mut self, ui: &mut egui::Ui, p: crate::Palette) {
        let mut word = ui.data_mut(|d| {
            d.get_temp::<String>(egui::Id::new("vocab_new_word"))
                .unwrap_or_default()
        });
        let mut meaning = ui.data_mut(|d| {
            d.get_temp::<String>(egui::Id::new("vocab_new_meaning"))
                .unwrap_or_default()
        });
        design::card(ui, p, p.card, p.hairline, 14.0, 12.0, |ui| {
            ui.label(RichText::new("Add a word manually").strong().color(p.text));
            ui.horizontal(|ui| {
                ui.label("Word");
                ui.text_edit_singleline(&mut word);
            });
            ui.horizontal(|ui| {
                ui.label("Meaning");
                ui.text_edit_singleline(&mut meaning);
            });
            if design::primary_button(ui, "Save card", p) && !word.trim().is_empty() {
                self.library.vocab.push(VocabCard::new(
                    word.trim().to_owned(),
                    meaning.trim().to_owned(),
                    "Manual".into(),
                ));
                let _ = self.library.save();
                self.notify("Vocabulary card saved", false);
                word.clear();
                meaning.clear();
            }
        });
        ui.data_mut(|d| {
            d.insert_temp(egui::Id::new("vocab_new_word"), word);
            d.insert_temp(egui::Id::new("vocab_new_meaning"), meaning);
        });
    }

    pub(crate) fn draw_stats(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        egui::TopBottomPanel::top("nav_stats").show(ctx, |ui| {
            self.draw_top_nav(ui, p);
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            design::eyebrow(ui, "Reading Stats", p);
            ui.label(
                RichText::new("Your reading rhythm")
                    .size(24.0)
                    .strong()
                    .color(p.text),
            );
            let day = (now_ms() / 86_400_000) as i64;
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
            let total_seconds: u64 = self
                .library
                .sessions
                .iter()
                .map(|s| s.duration_seconds)
                .sum();
            let today = self
                .library
                .sessions
                .iter()
                .find(|s| s.day_epoch == day)
                .map(|s| s.duration_seconds)
                .unwrap_or(0);
            ui.horizontal(|ui| {
                for (l, v) in [
                    ("Streak", format!("{streak} days")),
                    ("Today", format!("{} min", today / 60)),
                    ("Total", format!("{} h", total_seconds / 3600)),
                    ("Books", self.library.books.len().to_string()),
                ] {
                    ui.allocate_ui(Vec2::new(150.0, 68.0), |ui| {
                        design::metric_tile(ui, l, &v, p);
                    });
                    ui.add_space(8.0);
                }
            });
            ui.add_space(12.0);
            design::eyebrow(ui, "Last 7 days", p);
            let max_day = self
                .library
                .sessions
                .iter()
                .rev()
                .take(7)
                .map(|s| s.duration_seconds)
                .max()
                .unwrap_or(1)
                .max(1);
            design::card(ui, p, p.card, p.hairline, 14.0, 12.0, |ui| {
                ui.horizontal(|ui| {
                    for i in 0..7 {
                        let d = day - (6 - i);
                        let secs = self
                            .library
                            .sessions
                            .iter()
                            .find(|s| s.day_epoch == d)
                            .map(|s| s.duration_seconds)
                            .unwrap_or(0);
                        let h = 20.0 + (secs as f32 / max_day as f32) * 120.0;
                        let (rect, _) =
                            ui.allocate_exact_size(Vec2::new(34.0, 150.0), egui::Sense::hover());
                        let bar = egui::Rect::from_min_max(
                            egui::pos2(rect.left() + 4.0, rect.bottom() - h),
                            egui::pos2(rect.right() - 4.0, rect.bottom() - 16.0),
                        );
                        ui.painter().rect_filled(bar, design::radius(6.0), p.accent);
                        ui.painter().text(
                            egui::pos2(rect.center().x, rect.bottom() - 8.0),
                            egui::Align2::CENTER_CENTER,
                            format!("{}m", secs / 60),
                            egui::FontId::proportional(9.0),
                            p.muted,
                        );
                    }
                });
            });
        });
    }

    pub(crate) fn draw_settings(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        egui::TopBottomPanel::top("nav_settings").show(ctx, |ui| {
            self.draw_top_nav(ui, p);
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| {
                design::eyebrow(ui, "Settings", p);
                ui.label(RichText::new("Make ReaderEX yours").size(24.0).strong().color(p.text));
                design::card(ui,p,p.card,p.hairline,14.0,14.0,|ui| {
                    ui.label(RichText::new("Reading").strong().color(p.text));
                    ui.horizontal(|ui| { ui.label("Daily goal (minutes)"); ui.add(egui::DragValue::new(&mut self.library.settings.daily_goal_minutes).range(5..=600)); });
                    ui.horizontal(|ui| { ui.label("Default WPM"); ui.add(egui::DragValue::new(&mut self.library.settings.wpm).range(80..=600)); });
                    ui.horizontal(|ui| { ui.label("TTS rate"); ui.add(egui::Slider::new(&mut self.library.settings.tts_rate, 0.5..=2.0)); });
                });
                ui.add_space(10.0);
                design::card(ui,p,p.card,p.hairline,14.0,14.0,|ui| {
                    ui.label(RichText::new("AI & Translation providers").strong().color(p.text));
                    ui.label(RichText::new("Local providers (Ollama) never leave your device. Cloud providers need explicit consent.").size(11.0).color(p.muted));
                    let mut providers = self.library.settings.providers.clone(); if providers.is_empty() { providers = model::default_providers(); }
                    for prov in &mut providers {
                        ui.separator();
                        ui.horizontal(|ui| { ui.checkbox(&mut prov.enabled, ""); ui.label(RichText::new(&prov.label).strong()); ui.label(RichText::new(&prov.kind).size(10.0).color(p.muted)); });
                        ui.horizontal(|ui| { ui.label("Endpoint"); ui.add(egui::TextEdit::singleline(&mut prov.endpoint).desired_width(420.0)); });
                        ui.horizontal(|ui| { ui.label("Model"); ui.add(egui::TextEdit::singleline(&mut prov.model).desired_width(220.0)); });
                        ui.horizontal(|ui| { ui.label("API key"); ui.add(egui::TextEdit::singleline(&mut prov.api_key).password(true).desired_width(280.0)); });
                    }
                    self.library.settings.providers = providers;
                });
                ui.add_space(10.0);
                design::card(ui,p,p.card,p.hairline,14.0,14.0,|ui| {
                    ui.label(RichText::new("Privacy & consent").strong().color(p.text));
                    ui.label(RichText::new("Granted provider consent (revoke any time):").size(11.0).color(p.muted));
                    let mut revoke: Option<String> = None;
                    for id in &self.library.settings.consent_granted.clone() { ui.horizontal(|ui| { ui.label(id); if design::ghost_button(ui,"Revoke",p){ revoke=Some(id.clone()); } }); }
                    if let Some(id)=revoke { self.library.settings.consent_granted.retain(|x| x!=&id); }
                    if design::ghost_button(ui, "Grant consent for selected translator provider", p) { let id=self.translator_provider.clone(); if !self.library.settings.consent_granted.iter().any(|x| x==&id) { self.library.settings.consent_granted.push(id); } }
                    if design::ghost_button(ui, "Grant consent for selected AI provider", p) { let id=self.ai_provider.clone(); if !self.library.settings.consent_granted.iter().any(|x| x==&id) { self.library.settings.consent_granted.push(id); } }
                    ui.horizontal_wrapped(|ui| {
                        for (key, label) in [("wiktionary", "Wiktionary dictionary"), ("opds", "OPDS catalogs")] {
                            let granted = self.library.settings.consent_granted.iter().any(|x| x == key);
                            if ui.selectable_label(granted, format!("{label}: {}", if granted { "allowed" } else { "blocked" })).clicked() {
                                if granted {
                                    self.library.settings.consent_granted.retain(|x| x != key);
                                } else {
                                    self.library.settings.consent_granted.push(key.into());
                                }
                            }
                        }
                    });
                    ui.label(RichText::new(format!("Outbound audit entries: {}", self.library.audit_log.len())).size(11.0).color(p.muted));
                    if design::ghost_button(ui,"Clear audit log",p){ self.library.audit_log.clear(); }
                });
                ui.add_space(10.0);
                design::card(ui,p,p.card,p.hairline,14.0,14.0,|ui| {
                    ui.label(RichText::new("Sync & Backup").strong().color(p.text));
                    let s = &mut self.library.settings.sync;
                    ui.horizontal(|ui| { ui.label("WebDAV URL"); ui.add(egui::TextEdit::singleline(&mut s.webdav_url).desired_width(380.0)); });
                    ui.horizontal(|ui| { ui.label("WebDAV user"); ui.add(egui::TextEdit::singleline(&mut s.webdav_user).desired_width(180.0)); ui.label("Password"); ui.add(egui::TextEdit::singleline(&mut s.webdav_password).password(true).desired_width(180.0)); });
                    ui.horizontal(|ui| { ui.label("KOReader URL"); ui.add(egui::TextEdit::singleline(&mut s.koreader_url).desired_width(380.0)); });
                    ui.horizontal(|ui| {
                        if design::ghost_button(ui, "Upload encrypted backup", p) {
                            let plain = serde_json::to_string_pretty(&self.library).unwrap_or_default();
                            match services::encrypt_backup(&plain, &self.library.settings.sync.webdav_password.clone(), "ReaderEX WebDAV") {
                                Ok(env) => match services::webdav_upload(&self.library.settings.sync, &env) { Ok(()) => self.notify("Encrypted backup uploaded", false), Err(e) => self.notify(e, true) },
                                Err(e) => self.notify(e, true),
                            }
                        }
                        if design::ghost_button(ui, "Download & restore backup", p) {
                            match services::webdav_download(&self.library.settings.sync).and_then(|raw| services::decrypt_backup(&raw, &self.library.settings.sync.webdav_password.clone())) {
                                Ok(json) => match serde_json::from_str::<model::LibraryData>(&json) { Ok(restored)=>{ self.library=restored; let _=self.library.save(); self.notify("Library restored", false); } Err(e)=> self.notify(format!("Invalid backup: {e}"), true) },
                                Err(e) => self.notify(e, true),
                            }
                        }
                    });
                });
                ui.add_space(10.0);
                if design::primary_button(ui, "Save settings", p) { let _ = self.library.save(); self.notify("Settings saved", false); }
            });
        });
    }

    fn opds_consented(&self) -> bool {
        self.library
            .settings
            .consent_granted
            .iter()
            .any(|c| c == "opds")
    }

    pub(crate) fn draw_opds(&mut self, ctx: &egui::Context) {
        let p = self.palette();
        egui::TopBottomPanel::top("nav_opds").show(ctx, |ui| {
            self.draw_top_nav(ui, p);
        });
        egui::CentralPanel::default().show(ctx, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| {
                design::eyebrow(ui, "OPDS Catalogs", p);
                ui.label(
                    RichText::new("Discover and download books")
                        .size(24.0)
                        .strong()
                        .color(p.text),
                );
                if !self.opds_consented() {
                    design::card(ui, p, p.surface, p.hairline, 10.0, 12.0, |ui| {
                        ui.label(RichText::new("Explicit consent required").strong().color(p.warm));
                        ui.label(
                            RichText::new("Browsing OPDS catalogs and downloading books sends requests to external catalog servers.")
                                .size(12.0)
                                .color(p.muted),
                        );
                        if design::primary_button(ui, "I consent to external OPDS catalogs", p) {
                            if !self.library.settings.consent_granted.iter().any(|c| c == "opds") {
                                self.library.settings.consent_granted.push("opds".into());
                            }
                            self.save();
                            self.notify("OPDS consent granted", false);
                        }
                    });
                    ui.add_space(10.0);
                }
                ui.horizontal(|ui| {
                    ui.add(
                        egui::TextEdit::singleline(&mut self.opds_url)
                            .hint_text("https://.../opds")
                            .desired_width(520.0),
                    );
                    if design::primary_button(ui, "Load catalog", p) && self.opds_consented() {
                        let url = self.opds_url.trim().to_owned();
                        self.library.record_outbound("opds", "catalog", url.len() as u64, false);
                        match services::http_get(&url) {
                            Ok(xml) => {
                                self.opds_entries = services::parse_opds_feed(&xml);
                                self.notify(
                                    format!("Loaded {} entries", self.opds_entries.len()),
                                    false,
                                );
                            }
                            Err(e) => self.notify(format!("OPDS: {e}"), true),
                        }
                    }
                });
                ui.horizontal_wrapped(|ui| {
                    for (name, url) in [
                        (
                            "Project Gutenberg",
                            "https://www.gutenberg.org/ebooks/search.opds/?query=*",
                        ),
                        ("Standard Ebooks", "https://standardebooks.org/feeds/opds"),
                        (
                            "Feedbooks",
                            "https://catalog.feedbooks.com/catalog/public_domain.atom",
                        ),
                    ] {
                        if design::chip(ui, name, false, p) && self.opds_consented() {
                            self.opds_url = url.into();
                            self.library.record_outbound("opds", "catalog", url.len() as u64, false);
                            match services::http_get(url) {
                                Ok(xml) => {
                                    self.opds_entries = services::parse_opds_feed(&xml);
                                    self.notify(
                                        format!("Loaded {} entries", self.opds_entries.len()),
                                        false,
                                    );
                                }
                                Err(e) => self.notify(format!("OPDS: {e}"), true),
                            }
                        }
                    }
                });
                ui.add_space(10.0);
                for entry in &self.opds_entries.clone() {
                    design::card(ui, p, p.card, p.hairline, 10.0, 12.0, |ui| {
                        ui.horizontal(|ui| {
                            ui.vertical(|ui| {
                                ui.set_width(ui.available_width() - 120.0);
                                ui.label(RichText::new(&entry.title).strong().color(p.text));
                                if !entry.author.is_empty() {
                                    ui.label(
                                        RichText::new(&entry.author).size(11.0).color(p.muted),
                                    );
                                }
                            });
                            ui.with_layout(
                                egui::Layout::right_to_left(egui::Align::Center),
                                |ui| {
                                    if let Some(url) = &entry.download_url {
                                        if design::primary_button(ui, "Download", p) && self.opds_consented() {
                                            self.library.record_outbound("opds", "download", url.len() as u64, false);
                                            match services::http_get_bytes(url, "", "") {
                                                Ok(bytes) => {
                                                    let ext = if bytes.starts_with(b"PK") {
                                                        "epub"
                                                    } else {
                                                        "txt"
                                                    };
                                                    let name = format!(
                                                        "{}.{}",
                                                        entry.title.replace(
                                                            |c: char| !c.is_ascii_alphanumeric()
                                                                && c != ' ',
                                                            "_"
                                                        ),
                                                        ext
                                                    );
                                                    if self.import_bytes(&name, &bytes) {
                                                        self.notify(
                                                            format!("Imported '{}'", entry.title),
                                                            false,
                                                        );
                                                    }
                                                }
                                                Err(e) => self
                                                    .notify(format!("Download failed: {e}"), true),
                                            }
                                        }
                                    } else if let Some(feed) = &entry.feed_url {
                                        if design::ghost_button(ui, "Open feed", p) && self.opds_consented() {
                                            self.opds_url = feed.clone();
                                            self.library.record_outbound("opds", "catalog", feed.len() as u64, false);
                                            match services::http_get(feed) {
                                                Ok(xml) => {
                                                    self.opds_entries =
                                                        services::parse_opds_feed(&xml);
                                                }
                                                Err(e) => self.notify(format!("OPDS: {e}"), true),
                                            }
                                        }
                                    }
                                },
                            );
                        });
                    });
                    ui.add_space(6.0);
                }
            });
        });
    }

    pub(crate) fn draw_top_nav(&mut self, ui: &mut egui::Ui, p: crate::Palette) {
        ui.add_space(8.0);
        ui.horizontal_wrapped(|ui| {
            ui.label(
                RichText::new("ReaderEX")
                    .size(18.0)
                    .strong()
                    .color(p.accent),
            );
            for (label, target) in [
                ("Library", Screen::Library),
                ("Translator", Screen::Translator),
                ("AI Studio", Screen::AiStudio),
                ("Vocabulary", Screen::Vocabulary),
                ("Stats", Screen::Stats),
                ("Settings", Screen::Settings),
                ("OPDS", Screen::Opds),
            ] {
                if design::chip(ui, label, self.screen == target, p) {
                    self.screen = target;
                }
            }
            if design::ghost_button(ui, "＋ Import", p) {
                self.import_dialog();
            }
        });
        ui.add_space(8.0);
    }
}
