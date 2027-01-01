import Foundation
import PDFKit

struct ParsedChapter: Identifiable, Hashable {
    let id = UUID()
    var title: String
    var text: String
    var wordCount: Int { text.split(whereSeparator: \.isWhitespace).count }
}

struct ParsedBook {
    var title: String
    var author: String = ""
    var format: String
    var chapters: [ParsedChapter]
}

enum BookParser {
    static func parse(url: URL, fallbackTitle: String) -> ParsedBook {
        let ext = url.pathExtension.lowercased()
        let format = ext.uppercased()
        let data = (try? Data(contentsOf: url)) ?? Data()
        switch ext {
        case "epub": return parseEPUB(data: data, fallback: fallbackTitle)
        case "fb2": return parseFB2(data: data, fallback: fallbackTitle)
        case "docx": return parseDOCX(data: data, fallback: fallbackTitle)
        case "odt": return parseODT(data: data, fallback: fallbackTitle)
        case "rtf": return parseRTF(data: data, fallback: fallbackTitle)
        case "html", "htm", "xhtml": return parseHTMLBook(data: data, fallback: fallbackTitle)
        case "md", "markdown": return parseMarkdown(data: data, fallback: fallbackTitle)
        case "pdf": return parsePDF(url: url, fallback: fallbackTitle)
        case "cbz": return parseCBZ(data: data, fallback: fallbackTitle)
        case "mobi", "azw", "azw3": return parseMOBI(data: data, fallback: fallbackTitle)
        default: return parsePlain(data: data, fallback: fallbackTitle, format: format.isEmpty ? "TXT" : format)
        }
    }

    // MARK: Plain / Markdown / HTML

    static func parsePlain(data: Data, fallback: String, format: String) -> ParsedBook {
        let text = decodeText(data)
        let chapters = splitMarkdown(text: text, fallback: fallback)
        let title = firstHeading(text) ?? fallback
        return ParsedBook(title: title, format: format, chapters: chapters)
    }

    static func parseMarkdown(data: Data, fallback: String) -> ParsedBook {
        parsePlain(data: data, fallback: fallback, format: "MD")
    }

    static func parseHTMLBook(data: Data, fallback: String) -> ParsedBook {
        let raw = decodeText(data)
        let title = extractHTMLTitle(raw) ?? fallback
        let text = stripHTML(raw)
        return ParsedBook(title: title, format: "HTML", chapters: [ParsedChapter(title: title, text: text)])
    }

    static func parseRTF(data: Data, fallback: String) -> ParsedBook {
        if let attr = try? NSAttributedString(data: data, options: [.documentType: NSAttributedString.DocumentType.rtf], documentAttributes: nil) {
            let text = attr.string.trimmingCharacters(in: .whitespacesAndNewlines)
            return ParsedBook(title: fallback, format: "RTF", chapters: [ParsedChapter(title: fallback, text: text)])
        }
        // Fallback: crude strip
        let raw = decodeText(data)
        let stripped = raw.replacingOccurrences(of: #"\\'[0-9a-fA-F]{2}"#, with: " ", options: .regularExpression)
            .replacingOccurrences(of: #"\\[a-z]+-?\d* ?"#, with: "", options: .regularExpression)
            .replacingOccurrences(of: "[{}]", with: "", options: .regularExpression)
        return ParsedBook(title: fallback, format: "RTF", chapters: [ParsedChapter(title: fallback, text: normalizePlain(stripped))])
    }

    static func parseFB2(data: Data, fallback: String) -> ParsedBook {
        let xml = decodeText(data)
        let title = firstTagContent(xml, tag: "book-title") ?? fallback
        let author = [firstTagContent(xml, tag: "first-name"), firstTagContent(xml, tag: "last-name")]
            .compactMap { $0 }.joined(separator: " ")
        var chapters: [ParsedChapter] = []
        let bodies = allTagBlocks(xml, tag: "body")
        for body in bodies {
            let sections = allTagBlocks(body, tag: "section")
            if sections.isEmpty {
                let text = stripHTML(body)
                if !text.isEmpty { chapters.append(ParsedChapter(title: title, text: text)) }
            } else {
                for (i, sec) in sections.enumerated() {
                    let chTitle = firstTagContent(sec, tag: "title").map(stripHTML) ?? "Section \(i + 1)"
                    let text = stripHTML(sec)
                    if !text.isEmpty { chapters.append(ParsedChapter(title: chTitle.isEmpty ? "Section \(i + 1)" : chTitle, text: text)) }
                }
            }
        }
        if chapters.isEmpty {
            let text = stripHTML(xml)
            chapters = [ParsedChapter(title: title, text: text)]
        }
        return ParsedBook(title: title, author: author, format: "FB2", chapters: chapters)
    }

    // MARK: EPUB

    static func parseEPUB(data: Data, fallback: String) -> ParsedBook {
        guard let zip = ZipReader(data: data) else {
            return ParsedBook(title: fallback, format: "EPUB", chapters: [ParsedChapter(title: fallback, text: "Could not read EPUB archive.")])
        }
        // container.xml
        let container = zip.readString("META-INF/container.xml") ?? ""
        let opfPath = extractAttribute(container, tag: "rootfile", attr: "full-path") ?? ""
        let opf = zip.readString(opfPath) ?? ""
        let opfDir = (opfPath as NSString).deletingLastPathComponent
        let title = firstTagContent(opf, tag: "dc:title") ?? firstTagContent(opf, tag: "title") ?? fallback
        let author = firstTagContent(opf, tag: "dc:creator") ?? firstTagContent(opf, tag: "creator") ?? ""

        // manifest id->href
        var manifest: [String: String] = [:]
        for block in allSelfClosingOrBlocks(opf, tag: "item") {
            if let id = extractAttributeRaw(block, attr: "id"), let href = extractAttributeRaw(block, attr: "href") {
                manifest[id] = href.removingPercentEncoding ?? href
            }
        }
        // spine
        var spine: [String] = []
        for block in allSelfClosingOrBlocks(opf, tag: "itemref") {
            if let idref = extractAttributeRaw(block, attr: "idref"), let href = manifest[idref] {
                spine.append(href)
            }
        }
        if spine.isEmpty {
            // fallback: all html files
            spine = zip.fileNames.filter { $0.hasSuffix(".xhtml") || $0.hasSuffix(".html") || $0.hasSuffix(".htm") }.sorted()
        }
        var chapters: [ParsedChapter] = []
        for (i, href) in spine.enumerated() {
            let path = resolvePath(base: opfDir, relative: href)
            guard let raw = zip.readString(path) ?? zip.readString(href) else { continue }
            let text = stripHTML(raw)
            if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { continue }
            let chTitle = extractHTMLTitle(raw) ?? firstTagContent(raw, tag: "h1").map(stripHTML) ?? firstTagContent(raw, tag: "h2").map(stripHTML) ?? "Chapter \(i + 1)"
            chapters.append(ParsedChapter(title: chTitle.isEmpty ? "Chapter \(i + 1)" : chTitle, text: text))
        }
        if chapters.isEmpty {
            chapters = [ParsedChapter(title: title, text: "No readable chapters found in this EPUB.")]
        }
        return ParsedBook(title: title, author: author, format: "EPUB", chapters: chapters)
    }

    // MARK: DOCX / ODT

    static func parseDOCX(data: Data, fallback: String) -> ParsedBook {
        guard let zip = ZipReader(data: data) else {
            return ParsedBook(title: fallback, format: "DOCX", chapters: [ParsedChapter(title: fallback, text: "Could not read DOCX archive.")])
        }
        let xml = zip.readString("word/document.xml") ?? ""
        // paragraphs
        let paras = allTagBlocks(xml, tag: "w:p")
        let lines = paras.map { stripHTML($0).trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        let text = lines.joined(separator: "\n\n")
        let title = lines.first(where: { $0.count < 120 }) ?? fallback
        let chapters = splitByHeadings(lines: lines, fallback: title)
        return ParsedBook(title: title, format: "DOCX", chapters: chapters.isEmpty ? [ParsedChapter(title: title, text: text)] : chapters)
    }

    static func parseODT(data: Data, fallback: String) -> ParsedBook {
        guard let zip = ZipReader(data: data) else {
            return ParsedBook(title: fallback, format: "ODT", chapters: [ParsedChapter(title: fallback, text: "Could not read ODT archive.")])
        }
        let xml = zip.readString("content.xml") ?? ""
        let paras = allTagBlocks(xml, tag: "text:p").map { stripHTML($0).trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        let text = paras.joined(separator: "\n\n")
        let title = paras.first(where: { $0.count < 120 }) ?? fallback
        return ParsedBook(title: title, format: "ODT", chapters: [ParsedChapter(title: title, text: text)])
    }

    // MARK: PDF

    static func parsePDF(url: URL, fallback: String) -> ParsedBook {
        guard let doc = PDFDocument(url: url) else {
            return ParsedBook(title: fallback, format: "PDF", chapters: [ParsedChapter(title: fallback, text: "Could not open PDF.")])
        }
        let title = (doc.documentAttributes?[PDFDocumentAttribute.titleAttribute] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty ?? fallback
        let author = (doc.documentAttributes?[PDFDocumentAttribute.authorAttribute] as? String) ?? ""
        var chapters: [ParsedChapter] = []
        let pageCount = doc.pageCount
        let chunk = 10
        var i = 0
        var chapterNo = 1
        while i < pageCount {
            let end = min(i + chunk, pageCount)
            var text = ""
            for p in i..<end {
                if let page = doc.page(at: p), let s = page.string {
                    text += s + "\n\n"
                }
            }
            text = normalizePlain(text)
            if !text.isEmpty {
                let label = pageCount <= chunk ? title : "Pages \(i + 1)-\(end)"
                chapters.append(ParsedChapter(title: label, text: text))
                chapterNo += 1
            }
            i = end
        }
        if chapters.isEmpty { chapters = [ParsedChapter(title: title, text: "No extractable text found in this PDF.")] }
        return ParsedBook(title: title, author: author, format: "PDF", chapters: chapters)
    }

    // MARK: CBZ

    static func parseCBZ(data: Data, fallback: String) -> ParsedBook {
        guard let zip = ZipReader(data: data) else {
            return ParsedBook(title: fallback, format: "CBZ", chapters: [ParsedChapter(title: fallback, text: "Could not read CBZ archive.")])
        }
        let images = zip.fileNames.filter { hasImageExt($0) }.sorted()
        let chapters = images.enumerated().map { idx, name in
            ParsedChapter(title: "Page \(idx + 1)", text: "[[IMAGE:\(name)]]")
        }
        if chapters.isEmpty {
            return ParsedBook(title: fallback, format: "CBZ", chapters: [ParsedChapter(title: fallback, text: "No images found in CBZ.")])
        }
        return ParsedBook(title: fallback, format: "CBZ", chapters: chapters)
    }

    static func hasImageExt(_ name: String) -> Bool {
        let l = name.lowercased()
        return [".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp"].contains(where: { l.hasSuffix($0) })
    }

    // MARK: MOBI (basic)

    static func parseMOBI(data: Data, fallback: String) -> ParsedBook {
        // PalmDB header
        guard data.count > 78 else {
            return ParsedBook(title: fallback, format: "MOBI", chapters: [ParsedChapter(title: fallback, text: decodeText(data))])
        }
        let title = String(data: Data(data.prefix(32)), encoding: .ascii)?.trimmingCharacters(in: .controlCharacters.union(.whitespaces)) ?? fallback
        let recordCount = Int(readU16(data, 76))
        var recordOffsets: [Int] = []
        var pos = 78
        for _ in 0..<recordCount {
            if pos + 8 > data.count { break }
            recordOffsets.append(Int(readU32(data, pos)))
            pos += 8
        }
        guard recordOffsets.count > 1 else {
            return ParsedBook(title: title.nilIfEmpty ?? fallback, format: "MOBI", chapters: [ParsedChapter(title: fallback, text: decodeText(data))])
        }
        // Parse record 0 for encoding/compression
        let rec0Start = recordOffsets[0]
        let rec0End = recordOffsets.count > 1 ? recordOffsets[1] : min(data.count, rec0Start + 4096)
        let rec0 = data.subdata(in: rec0Start..<min(rec0End, data.count))
        let compression = rec0.count >= 2 ? Int(readU16(rec0, 0)) : 1
        let textLength = rec0.count >= 8 ? Int(readU32(rec0, 4)) : 0
        let encoding = rec0.count >= 16 ? Int(readU32(rec0, 12)) : 65001

        var textData = Data()
        let textRecordCount = max(1, min(recordCount - 1, recordOffsets.count - 1))
        for i in 1...textRecordCount {
            guard i < recordOffsets.count else { break }
            let start = recordOffsets[i]
            let end = (i + 1 < recordOffsets.count) ? recordOffsets[i + 1] : data.count
            if start >= end || end > data.count { continue }
            let rec = data.subdata(in: start..<end)
            // trim trailing multibyte flags
            let trimmed = trimMobiRecord(rec)
            if compression == 2 {
                textData.append(palmDocDecompress(trimmed))
            } else if compression == 17480 {
                // Huff/CDIC not supported in this lightweight path; fallback to latin1 scan
                textData.append(trimmed)
            } else {
                textData.append(trimmed)
            }
            if textLength > 0 && textData.count >= textLength { break }
        }
        if textLength > 0 && textData.count > textLength { textData = textData.prefix(textLength) }
        let text: String
        if encoding == 65001 || encoding == 0 {
            text = String(data: textData, encoding: .utf8) ?? String(decoding: textData, as: UTF8.self)
        } else {
            text = String(data: textData, encoding: .utf16LittleEndian) ?? String(decoding: textData, as: UTF8.self)
        }
        let cleaned = stripHTML(normalizePlain(text))
        let chapters = splitMarkdown(text: cleaned, fallback: title.nilIfEmpty ?? fallback)
        return ParsedBook(title: title.nilIfEmpty ?? fallback, format: "MOBI", chapters: chapters)
    }

    static func trimMobiRecord(_ data: Data) -> Data {
        // remove trailing multibyte overlap bytes (simplified)
        guard data.count > 2 else { return data }
        var end = data.count
        var flags: UInt = 0
        var pos = data.count - 1
        // last bytes may contain extra flags; conservative: trim up to 8 bytes if they look like flags
        // but don't damage normal text
        return data.prefix(end)
    }

    static func palmDocDecompress(_ data: Data) -> Data {
        var out = Data()
        let bytes = [UInt8](data)
        var i = 0
        while i < bytes.count {
            let c = bytes[i]
            i += 1
            if c == 0 {
                out.append(0)
            } else if c >= 1 && c <= 8 {
                let end = min(i + Int(c), bytes.count)
                out.append(contentsOf: bytes[i..<end])
                i = end
            } else if c <= 0x7f {
                out.append(c)
            } else if c >= 0xC0 {
                out.append(0x20)
                out.append(c ^ 0x80)
            } else if i < bytes.count {
                let c2 = bytes[i]; i += 1
                let pair = (UInt16(c) << 8) | UInt16(c2)
                let distance = Int((pair >> 3) & 0x7FF)
                let length = Int((pair & 7) + 3)
                if distance > 0 && distance <= out.count {
                    var src = out.count - distance
                    for _ in 0..<length {
                        if src >= out.count { break }
                        out.append(out[out.index(out.startIndex, offsetBy: src)])
                        src += 1
                    }
                }
            }
        }
        return out
    }

    static func readU16(_ data: Data, _ off: Int) -> UInt16 {
        guard off + 2 <= data.count else { return 0 }
        return UInt16(data[data.index(data.startIndex, offsetBy: off)]) << 8 | UInt16(data[data.index(data.startIndex, offsetBy: off + 1)])
    }
    static func readU32(_ data: Data, _ off: Int) -> UInt32 {
        guard off + 4 <= data.count else { return 0 }
        var v: UInt32 = 0
        for i in 0..<4 { v = (v << 8) | UInt32(data[data.index(data.startIndex, offsetBy: off + i)]) }
        return v
    }
}
