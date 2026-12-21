//! EPUB 3 package manifest (`content.opf`, `nav.xhtml`, `container.xml`) builders with strict XML escaping.

use serde::{Deserialize, Serialize};

/// Minimal chapter descriptor for generating EPUB 3 archives.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct EpubChapterInput {
    /// Zero-based chapter index.
    pub index: usize,
    /// Display chapter title.
    pub title: String,
    /// Plain text paragraphs separated by blank lines.
    pub body_text: String,
}

/// Escapes XML/XHTML special characters.
pub fn escape_xml(input: &str) -> String {
    input
        .replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&#39;")
}

/// Generates the standard `META-INF/container.xml` locating `OEBPS/content.opf`.
pub fn build_container_xml() -> &'static str {
    concat!(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n",
        "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">\n",
        "  <rootfiles>\n",
        "    <rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/>\n",
        "  </rootfiles>\n",
        "</container>\n"
    )
}

/// Builds a valid EPUB 3 `OEBPS/content.opf` package manifest.
pub fn build_content_opf(
    uid: &str,
    title: &str,
    author: &str,
    lang: &str,
    chapters: &[EpubChapterInput],
) -> String {
    let mut manifest = String::from(
        "    <item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n",
    );
    let mut spine = String::new();
    for (i, _) in chapters.iter().enumerate() {
        let num = i + 1;
        manifest.push_str(&format!(
            "    <item id=\"ch_{num}\" href=\"chapter_{num:03}.xhtml\" media-type=\"application/xhtml+xml\"/>\n"
        ));
        spine.push_str(&format!("    <itemref idref=\"ch_{num}\"/>\n"));
    }
    let author_xml = if author.trim().is_empty() {
        String::new()
    } else {
        format!("    <dc:creator>{}</dc:creator>\n", escape_xml(author))
    };
    format!(
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\
<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"uid\">\n\
  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n\
    <dc:identifier id=\"uid\">{}</dc:identifier>\n\
    <dc:title>{}</dc:title>\n\
{author_xml}    <dc:language>{}</dc:language>\n\
  </metadata>\n\
  <manifest>\n\
{manifest}  </manifest>\n\
  <spine>\n\
{spine}  </spine>\n\
</package>\n",
        escape_xml(uid),
        escape_xml(title),
        escape_xml(lang),
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_escaped_opf_manifest() {
        let chapters = vec![EpubChapterInput {
            index: 0,
            title: "One & Two".to_string(),
            body_text: "Text <safe>".to_string(),
        }];
        let opf = build_content_opf("urn:uuid:123", "A <B>", "Auth", "az", &chapters);
        assert!(opf.contains("A &lt;B&gt;"));
        assert!(opf.contains("chapter_001.xhtml"));
        assert!(opf.contains("<dc:language>az</dc:language>"));
    }
}
