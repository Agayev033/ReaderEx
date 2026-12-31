//! Reading engine state, typography presets, themes, and layout models shared across platforms.
//! Strictly independent of AI crates so offline reading builds stay minimal.

use serde::{Deserialize, Serialize};

/// Built-in high-contrast reading theme presets.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum ThemePreset {
    /// Warm ivory paper.
    Paper,
    /// Soft sepia tone.
    Sepia,
    /// Low-glare night mode.
    Night,
    /// True black OLED mode.
    Amoled,
    /// Crisp black-on-white e-paper mode.
    EInk,
}

/// Supported document formats across shared reader engines.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum BookFormat {
    /// EPUB 2/3 reflowable container.
    Epub,
    /// Portable Document Format.
    Pdf,
    /// FictionBook 2 XML.
    Fb2,
    /// Comic Book ZIP archive.
    Cbz,
    /// Mobipocket / PalmDOC e-book.
    Mobi,
    /// Kindle KF8 / AZW3 e-book.
    Azw3,
    /// DjVu document.
    Djvu,
    /// Plain text.
    Txt,
    /// Markdown document.
    Md,
    /// Standalone HTML document.
    Html,
}

/// Reading flow mode.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
pub enum LayoutMode {
    /// Vertical continuous chapter scrolling.
    ContinuousScroll,
    /// CSS/viewport horizontal column pagination.
    Paginated,
}

/// Persistent typography and spacing preferences.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct TypographySettings {
    /// Font size in logical pixels/sp.
    pub font_size: u16,
    /// Line height multiplier (e.g., 1.65).
    pub line_height: f32,
    /// Horizontal viewport margin in logical pixels.
    pub horizontal_margin: u16,
    /// Active theme preset.
    pub theme: ThemePreset,
    /// Active layout mode.
    pub layout: LayoutMode,
    /// Enables the movable reading ruler band.
    pub reading_ruler_enabled: bool,
    /// Enables Bionic leading-stem emphasis.
    pub bionic_reading_enabled: bool,
}

impl Default for TypographySettings {
    fn default() -> Self {
        Self {
            font_size: 18,
            line_height: 1.65,
            horizontal_margin: 24,
            theme: ThemePreset::Paper,
            layout: LayoutMode::ContinuousScroll,
            reading_ruler_enabled: false,
            bionic_reading_enabled: false,
        }
    }
}

/// Normalized reading position anchored independently of viewport width.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ReadingPosition {
    /// Zero-based spine/chapter index.
    pub chapter_index: usize,
    /// Normalized scroll fraction within the active chapter (`0.0..=1.0`).
    pub scroll_fraction: f32,
    /// Optional EPUB CFI anchor string.
    pub epub_cfi: Option<String>,
}

/// Computes overall book progress clamped to `0.0..=1.0`.
pub fn compute_progress(current_index: usize, total_units: usize, inner_fraction: f32) -> f32 {
    if total_units == 0 {
        return 0.0;
    }
    let clamped_inner = inner_fraction.clamp(0.0, 1.0);
    let raw = (current_index as f32 + clamped_inner) / (total_units as f32);
    raw.clamp(0.0, 1.0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn computes_clamped_progress() {
        assert_eq!(compute_progress(0, 0, 0.5), 0.0);
        assert!((compute_progress(1, 4, 0.5) - 0.375).abs() < 1e-4);
        assert_eq!(compute_progress(10, 4, 1.0), 1.0);
    }
}
