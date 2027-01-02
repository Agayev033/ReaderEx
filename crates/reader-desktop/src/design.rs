//! Warm Editorial Sanctuary design system for the native desktop shell.

use crate::Palette;
use eframe::egui;
use egui::{Color32, CornerRadius, FontFamily, RichText, Stroke, Vec2};
use std::sync::Arc;

pub fn prose_font() -> FontFamily {
    FontFamily::Name(Arc::from("Reader Serif"))
}

pub fn sans_font() -> FontFamily {
    FontFamily::Name(Arc::from("Reader Sans"))
}

pub fn font_for(name: &str) -> FontFamily {
    match name.to_ascii_lowercase().as_str() {
        "sans" | "sans-serif" | "rounded" => sans_font(),
        "mono" | "monospace" => FontFamily::Monospace,
        _ => prose_font(),
    }
}

pub fn configure_fonts(ctx: &egui::Context) {
    let mut fonts = egui::FontDefinitions::default();
    install_family(&mut fonts, "Reader Serif", &serif_candidates());
    install_family(&mut fonts, "Reader Sans", &sans_candidates());
    ctx.set_fonts(fonts);
}

fn install_family(fonts: &mut egui::FontDefinitions, family: &str, candidates: &[String]) {
    for (i, path) in candidates.iter().enumerate() {
        if let Ok(bytes) = std::fs::read(path) {
            let key = format!("{}-{i}", family.to_ascii_lowercase().replace(' ', "-"));
            fonts
                .font_data
                .insert(key.clone(), Arc::new(egui::FontData::from_owned(bytes)));
            fonts
                .families
                .insert(FontFamily::Name(Arc::from(family)), vec![key]);
            break;
        }
    }
}

fn sans_candidates() -> Vec<String> {
    #[cfg(target_os = "windows")]
    {
        return vec![
            "C:\\Windows\\Fonts\\segoeui.ttf".into(),
            "C:\\Windows\\Fonts\\arial.ttf".into(),
        ];
    }
    #[cfg(target_os = "macos")]
    {
        return vec![
            "/System/Library/Fonts/Helvetica.ttc".into(),
            "/System/Library/Fonts/Avenir.ttc".into(),
        ];
    }
    #[cfg(not(any(target_os = "windows", target_os = "macos")))]
    {
        let mut out = vec![
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf".into(),
            "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf".into(),
        ];
        if let Ok(entries) = std::fs::read_dir("/usr/share/fonts") {
            for e in entries.flatten() {
                if let Ok(sub) = std::fs::read_dir(e.path()) {
                    for f in sub.flatten() {
                        let p = f.path();
                        let name = p
                            .file_name()
                            .and_then(|s| s.to_str())
                            .unwrap_or("")
                            .to_ascii_lowercase();
                        if (name.contains("sans")
                            || name.contains("inter")
                            || name.contains("roboto"))
                            && matches!(
                                p.extension().and_then(|e| e.to_str()),
                                Some("ttf") | Some("otf")
                            )
                        {
                            out.push(p.to_string_lossy().into_owned());
                        }
                    }
                }
            }
        }
        out
    }
}

fn serif_candidates() -> Vec<String> {
    #[cfg(target_os = "windows")]
    {
        return vec![
            "C:\\Windows\\Fonts\\georgia.ttf".into(),
            "C:\\Windows\\Fonts\\times.ttf".into(),
            "C:\\Windows\\Fonts\\cambria.ttc".into(),
        ];
    }
    #[cfg(target_os = "macos")]
    {
        return vec![
            "/System/Library/Fonts/Supplemental/Georgia.ttf".into(),
            "/System/Library/Fonts/Supplemental/Times New Roman.ttf".into(),
            "/System/Library/Fonts/New York.ttc".into(),
        ];
    }
    #[cfg(not(any(target_os = "windows", target_os = "macos")))]
    {
        let mut out = vec![
            "/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf".into(),
            "/usr/share/fonts/truetype/liberation/LiberationSerif-Regular.ttf".into(),
            "/usr/share/fonts/truetype/noto/NotoSerif-Regular.ttf".into(),
        ];
        if let Ok(entries) = std::fs::read_dir("/usr/share/fonts") {
            for e in entries.flatten() {
                if let Ok(sub) = std::fs::read_dir(e.path()) {
                    for f in sub.flatten() {
                        let p = f.path();
                        let name = p
                            .file_name()
                            .and_then(|s| s.to_str())
                            .unwrap_or("")
                            .to_ascii_lowercase();
                        if name.contains("serif")
                            && matches!(
                                p.extension().and_then(|e| e.to_str()),
                                Some("ttf") | Some("otf")
                            )
                        {
                            out.push(p.to_string_lossy().into_owned());
                        }
                    }
                }
            }
        }
        out
    }
}

pub fn radius(r: f32) -> CornerRadius {
    CornerRadius::same(r as u8)
}

pub fn card<R>(
    ui: &mut egui::Ui,
    _p: Palette,
    fill: Color32,
    border: Color32,
    padding: f32,
    rounding: f32,
    content: impl FnOnce(&mut egui::Ui) -> R,
) -> R {
    egui::Frame::new()
        .fill(fill)
        .stroke(Stroke::new(1.0f32, border))
        .corner_radius(radius(rounding))
        .inner_margin(egui::Margin::same(padding as i8))
        .show(ui, content)
        .inner
}

pub fn chip(ui: &mut egui::Ui, label: &str, active: bool, p: Palette) -> bool {
    let (fill, text, border) = if active {
        (p.accent, p.card, p.accent)
    } else {
        (p.card, p.muted, p.hairline)
    };
    let btn = egui::Button::new(RichText::new(label).size(12.0).color(text))
        .fill(fill)
        .stroke(Stroke::new(1.0f32, border))
        .corner_radius(radius(14.0));
    ui.add(btn).clicked()
}

pub fn primary_button(ui: &mut egui::Ui, label: &str, p: Palette) -> bool {
    ui.add(
        egui::Button::new(RichText::new(label).size(13.0).color(Color32::WHITE))
            .fill(p.accent)
            .stroke(Stroke::NONE)
            .corner_radius(radius(10.0))
            .min_size(Vec2::new(0.0, 30.0)),
    )
    .clicked()
}
pub fn ghost_button(ui: &mut egui::Ui, label: &str, p: Palette) -> bool {
    ui.add(
        egui::Button::new(RichText::new(label).size(12.5).color(p.accent))
            .fill(Color32::TRANSPARENT)
            .stroke(Stroke::new(1.0f32, p.hairline))
            .corner_radius(radius(10.0)),
    )
    .clicked()
}
pub fn icon_button(ui: &mut egui::Ui, icon: &str, tip: &str, p: Palette, active: bool) -> bool {
    let (fill, fg) = if active {
        (p.accent_soft, p.accent)
    } else {
        (Color32::TRANSPARENT, p.muted)
    };
    ui.add(
        egui::Button::new(RichText::new(icon).size(14.0).color(fg))
            .fill(fill)
            .stroke(Stroke::new(
                1.0f32,
                if active {
                    p.accent
                } else {
                    Color32::TRANSPARENT
                },
            ))
            .corner_radius(radius(8.0))
            .min_size(Vec2::new(28.0, 28.0)),
    )
    .on_hover_text(tip)
    .clicked()
}
pub fn progress_bar(ui: &mut egui::Ui, fraction: f32, p: Palette, height: f32) {
    let (rect, _) = ui.allocate_exact_size(
        Vec2::new(ui.available_width(), height),
        egui::Sense::hover(),
    );
    ui.painter()
        .rect_filled(rect, radius(height / 2.0), p.hairline);
    let fill = egui::Rect::from_min_size(
        rect.min,
        Vec2::new(rect.width() * fraction.clamp(0.0, 1.0), height),
    );
    if fill.width() > 1.0 {
        ui.painter()
            .rect_filled(fill, radius(height / 2.0), p.accent);
    }
}
pub fn eyebrow(ui: &mut egui::Ui, label: &str, p: Palette) {
    ui.horizontal(|ui| {
        let (r, _) = ui.allocate_exact_size(Vec2::new(8.0, 8.0), egui::Sense::hover());
        ui.painter().circle_filled(r.center(), 3.0, p.warm);
        ui.label(
            RichText::new(label.to_uppercase())
                .size(10.0)
                .strong()
                .color(p.muted),
        );
    });
}
pub fn metric_tile(ui: &mut egui::Ui, label: &str, value: &str, p: Palette) {
    card(ui, p, p.card, p.hairline, 10.0, 14.0, |ui| {
        ui.label(RichText::new(value).size(20.0).strong().color(p.accent));
        ui.label(RichText::new(label).size(10.5).color(p.muted));
    });
}
fn parse_hex(s: &str) -> Option<(u8, u8, u8)> {
    let s = s.trim().trim_start_matches('#');
    if s.len() != 6 {
        return None;
    }
    Some((
        u8::from_str_radix(&s[0..2], 16).ok()?,
        u8::from_str_radix(&s[2..4], 16).ok()?,
        u8::from_str_radix(&s[4..6], 16).ok()?,
    ))
}
pub fn cover_colors(title: &str) -> (Color32, Color32, Color32) {
    let hash = title
        .bytes()
        .fold(0u32, |a, b| a.wrapping_mul(31).wrapping_add(b as u32));
    let palettes = [
        ((27u8, 77u8, 67u8), (58u8, 122u8, 106u8)),
        ((122u8, 74u8, 46u8), (184u8, 122u8, 74u8)),
        ((74u8, 63u8, 107u8), (122u8, 106u8, 160u8)),
        ((107u8, 58u8, 58u8), (160u8, 90u8, 82u8)),
        ((44u8, 74u8, 107u8), (82u8, 122u8, 160u8)),
    ];
    let p = palettes[(hash as usize) % palettes.len()];
    (
        Color32::from_rgb(p.0 .0, p.0 .1, p.0 .2),
        Color32::from_rgb(p.1 .0, p.1 .1, p.1 .2),
        Color32::from_rgb(253, 246, 235),
    )
}

pub struct CoverSpec<'a> {
    pub title: &'a str,
    pub author: &'a str,
    pub format: &'a str,
    pub accent_hex: Option<&'a str>,
    pub size: Vec2,
    pub interactive: bool,
}

pub fn book_cover(ui: &mut egui::Ui, spec: CoverSpec<'_>) -> egui::Response {
    let (c1, c2, fg) = match spec.accent_hex.and_then(parse_hex) {
        Some(a) => (
            Color32::from_rgb(a.0, a.1, a.2),
            Color32::from_rgb(
                (a.0 as u16 * 3 / 4) as u8,
                (a.1 as u16 * 3 / 4) as u8,
                (a.2 as u16 * 3 / 4) as u8,
            ),
            Color32::from_rgb(253, 246, 235),
        ),
        None => cover_colors(spec.title),
    };
    let sense = if spec.interactive {
        egui::Sense::click()
    } else {
        egui::Sense::hover()
    };
    let (rect, resp) = ui.allocate_exact_size(spec.size, sense);
    ui.painter().rect_filled(rect, radius(10.0), c1);
    ui.painter().rect_filled(
        egui::Rect::from_min_max(
            egui::pos2(rect.left() + rect.width() * 0.55, rect.top()),
            rect.max,
        ),
        radius(10.0),
        c2,
    );
    ui.painter().rect_stroke(
        rect,
        radius(10.0),
        Stroke::new(1.0f32, Color32::from_white_alpha(35)),
        egui::StrokeKind::Inside,
    );
    let pad = 8.0;
    ui.painter().text(
        egui::pos2(rect.left() + pad, rect.top() + pad + 2.0),
        egui::Align2::LEFT_TOP,
        spec.format.to_uppercase(),
        egui::FontId::proportional(9.0),
        Color32::from_white_alpha(180),
    );
    ui.painter().text(
        egui::pos2(rect.left() + pad, rect.top() + 28.0),
        egui::Align2::LEFT_TOP,
        spec.title.chars().take(48).collect::<String>(),
        egui::FontId::new(13.0, prose_font()),
        fg,
    );
    if !spec.author.is_empty() {
        ui.painter().text(
            egui::pos2(rect.left() + pad, rect.bottom() - 22.0),
            egui::Align2::LEFT_TOP,
            spec.author.chars().take(28).collect::<String>(),
            egui::FontId::proportional(9.5),
            Color32::from_white_alpha(190),
        );
    }
    resp
}
