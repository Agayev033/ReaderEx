import Foundation
import SwiftUI
import UIKit

struct BookRecord: Codable, Identifiable, Hashable {
    var id: String
    var title: String
    var author: String
    var format: String
    var fileName: String
    var addedAt: Date
    var lastOpenedAt: Date
    var chapterIndex: Int
    var progress: Double
    var bookmarked: Bool
    var wordCount: Int

    var progressPercent: Int { Int((progress * 100).rounded()) }
}

struct Annotation: Codable, Identifiable, Hashable {
    var id: String
    var bookId: String
    var chapterIndex: Int
    var quote: String
    var note: String
    var color: String
    var createdAt: Date
}

struct ReadingSettings: Codable, Hashable {
    var fontSize: Double = 19
    var lineSpacing: Double = 1.45
    var margin: Double = 20
    var theme: ThemeName = .paper
    var wpm: Int = 220
    var ttsRate: Double = 0.48
    var fontFamily: String = "serif"
    var bionicReading: Bool = false
    var writingDirection: String = "ltr"
    var textAlign: String = "left"

    enum CodingKeys: String, CodingKey {
        case fontSize, lineSpacing, margin, theme, wpm, ttsRate
        case fontFamily, bionicReading, writingDirection, textAlign
    }

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        fontSize = try c.decodeIfPresent(Double.self, forKey: .fontSize) ?? 19
        lineSpacing = try c.decodeIfPresent(Double.self, forKey: .lineSpacing) ?? 1.45
        margin = try c.decodeIfPresent(Double.self, forKey: .margin) ?? 20
        theme = try c.decodeIfPresent(ThemeName.self, forKey: .theme) ?? .paper
        wpm = try c.decodeIfPresent(Int.self, forKey: .wpm) ?? 220
        ttsRate = try c.decodeIfPresent(Double.self, forKey: .ttsRate) ?? 0.48
        fontFamily = try c.decodeIfPresent(String.self, forKey: .fontFamily) ?? "serif"
        bionicReading = try c.decodeIfPresent(Bool.self, forKey: .bionicReading) ?? false
        writingDirection = try c.decodeIfPresent(String.self, forKey: .writingDirection) ?? "ltr"
        textAlign = try c.decodeIfPresent(String.self, forKey: .textAlign) ?? "left"
    }

    func font(_ size: CGFloat, weight: Font.Weight = .regular) -> Font {
        switch fontFamily {
        case "mono": return .system(size: size, weight: weight, design: .monospaced)
        case "rounded": return .system(size: size, weight: weight, design: .rounded)
        case "sans": return .system(size: size, weight: weight, design: .default)
        default: return Font.custom("Georgia", size: size).weight(weight)
        }
    }

    var alignment: TextAlignment {
        switch textAlign {
        case "center": return .center
        case "justify": return .justified
        default: return .leading
        }
    }

    /// Bolds the leading ~40% of each word to support fast fixation (Bionic Reading).
    func bionicAttributed(_ text: String, size: CGFloat, color: UIColor) -> NSAttributedString {
        let paragraph = NSMutableParagraphStyle()
        paragraph.lineSpacing = size * CGFloat(lineSpacing - 1.0)
        switch textAlign {
        case "center": paragraph.alignment = .center
        case "justify": paragraph.alignment = .justified
        case "right": paragraph.alignment = .right
        default: paragraph.alignment = .left
        }
        if writingDirection == "rtl" {
            paragraph.baseWritingDirection = .rightToLeft
        } else if writingDirection == "ttb" {
            paragraph.baseWritingDirection = .leftToRight
        }

        let baseFont: UIFont
        let boldFont: UIFont
        switch fontFamily {
        case "mono":
            baseFont = UIFont.monospacedSystemFont(ofSize: size, weight: .regular)
            boldFont = UIFont.monospacedSystemFont(ofSize: size, weight: .bold)
        case "rounded":
            baseFont = UIFont.systemFont(ofSize: size, weight: .regular)
            boldFont = UIFont.systemFont(ofSize: size, weight: .bold)
        case "sans":
            baseFont = UIFont.systemFont(ofSize: size, weight: .regular)
            boldFont = UIFont.systemFont(ofSize: size, weight: .bold)
        default:
            baseFont = UIFont(name: "Georgia", size: size) ?? UIFont.systemFont(ofSize: size)
            let descriptor = baseFont.fontDescriptor
            boldFont = UIFont(descriptor: descriptor.withSymbolicTraits(.traitBold) ?? descriptor, size: size)
        }

        let result = NSMutableAttributedString(string: text, attributes: [
            .font: baseFont,
            .foregroundColor: color,
            .paragraphStyle: paragraph
        ])
        guard bionicReading else { return result }
        let ns = text as NSString
        ns.enumerateSubstrings(in: NSRange(location: 0, length: ns.length), options: [.byWords]) { substring, range, _, _ in
            guard let word = substring, word.count >= 3 else { return }
            let prefix = max(1, Int(ceil(Double(word.count) * 0.4)))
            let boldRange = NSRange(location: range.location, length: min(prefix, range.length))
            result.addAttribute(.font, value: boldFont, range: boldRange)
        }
        return result
    }

    enum ThemeName: String, Codable, CaseIterable, Identifiable {
        case paper, sepia, night, black
        var id: String { rawValue }
        var title: String {
            switch self { case .paper: return "Paper"; case .sepia: return "Sepia"; case .night: return "Night"; case .black: return "Black" }
        }
        var background: Color {
            switch self {
            case .paper: return Color(red: 0.98, green: 0.96, blue: 0.92)
            case .sepia: return Color(red: 0.96, green: 0.91, blue: 0.82)
            case .night: return Color(red: 0.11, green: 0.13, blue: 0.16)
            case .black: return Color.black
            }
        }
        var text: Color {
            switch self {
            case .paper: return Color(red: 0.16, green: 0.14, blue: 0.12)
            case .sepia: return Color(red: 0.24, green: 0.18, blue: 0.12)
            case .night: return Color(red: 0.90, green: 0.88, blue: 0.84)
            case .black: return Color(red: 0.86, green: 0.86, blue: 0.84)
            }
        }
        var accent: Color {
            switch self {
            case .paper: return Color(red: 0.62, green: 0.35, blue: 0.20)
            case .sepia: return Color(red: 0.55, green: 0.33, blue: 0.16)
            case .night: return Color(red: 0.93, green: 0.72, blue: 0.52)
            case .black: return Color(red: 0.93, green: 0.72, blue: 0.52)
            }
        }
    }
}

struct LibraryState: Codable {
    var books: [BookRecord] = []
    var annotations: [Annotation] = []
    var settings: ReadingSettings = ReadingSettings()
    var vocab: [VocabCard] = []
    var translations: [TranslationRecord] = []
    var providers: [ProviderConfig] = []
    var chats: [ChatMessage] = []
    var sessions: [ReadingSession] = []
    var privacyEvents: [PrivacyEvent] = []
    var consentGranted: [String] = []
    var dailyGoalMinutes: Int = 30

    enum CodingKeys: String, CodingKey {
        case books, annotations, settings, vocab, translations, providers
        case chats, sessions, privacyEvents, consentGranted, dailyGoalMinutes
    }

    init() {}

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        books = try c.decodeIfPresent([BookRecord].self, forKey: .books) ?? []
        annotations = try c.decodeIfPresent([Annotation].self, forKey: .annotations) ?? []
        settings = try c.decodeIfPresent(ReadingSettings.self, forKey: .settings) ?? ReadingSettings()
        vocab = try c.decodeIfPresent([VocabCard].self, forKey: .vocab) ?? []
        translations = try c.decodeIfPresent([TranslationRecord].self, forKey: .translations) ?? []
        providers = try c.decodeIfPresent([ProviderConfig].self, forKey: .providers) ?? []
        chats = try c.decodeIfPresent([ChatMessage].self, forKey: .chats) ?? []
        sessions = try c.decodeIfPresent([ReadingSession].self, forKey: .sessions) ?? []
        privacyEvents = try c.decodeIfPresent([PrivacyEvent].self, forKey: .privacyEvents) ?? []
        consentGranted = try c.decodeIfPresent([String].self, forKey: .consentGranted) ?? []
        dailyGoalMinutes = try c.decodeIfPresent(Int.self, forKey: .dailyGoalMinutes) ?? 30
    }
}

final class LibraryStore: ObservableObject {
    @Published var state = LibraryState()
    @Published var notice: String?
    @Published var noticeIsError = false

    static let shared = LibraryStore()
    private let fm = FileManager.default

    private init() { load() }

    var books: [BookRecord] {
        get { state.books }
        set { state.books = newValue; save() }
    }
    var settings: ReadingSettings {
        get { state.settings }
        set { state.settings = newValue; save() }
    }

    func notify(_ message: String, error: Bool = false) {
        notice = message
        noticeIsError = error
    }

    func rootURL() -> URL {
        let base = fm.urls(for: .documentDirectory, in: .userDomainMask).first!
        let root = base.appendingPathComponent("ReaderEX", isDirectory: true)
        try? fm.createDirectory(at: root, withIntermediateDirectories: true)
        try? fm.createDirectory(at: root.appendingPathComponent("Books", isDirectory: true), withIntermediateDirectories: true)
        return root
    }

    func booksURL() -> URL { rootURL().appendingPathComponent("Books", isDirectory: true) }
    func libraryURL() -> URL { rootURL().appendingPathComponent("library.json") }

    func load() {
        let url = libraryURL()
        guard let data = try? Data(contentsOf: url) else { return }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        if let decoded = try? decoder.decode(LibraryState.self, from: data) {
            state = decoded
        }
        migrateDefaults()
    }

    func migrateProvidersIfNeeded() {
        if state.providers.isEmpty { state.providers = LibraryStore.defaultProviders() }
    }

    func save() {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        encoder.dateEncodingStrategy = .iso8601
        guard let data = try? encoder.encode(state) else { return }
        try? data.write(to: libraryURL(), options: .atomic)
    }

    func bookURL(_ book: BookRecord) -> URL { booksURL().appendingPathComponent(book.fileName) }

    func importBook(from sourceURL: URL) {
        let scoped = sourceURL.startAccessingSecurityScopedResource()
        defer { if scoped { sourceURL.stopAccessingSecurityScopedResource() } }
        do {
            let data = try Data(contentsOf: sourceURL)
            let sha = simpleHash(data)
            if let existing = state.books.first(where: { $0.id == sha }) {
                notify("Already in library: \(existing.title)")
                return
            }
            let ext = sourceURL.pathExtension.isEmpty ? "txt" : sourceURL.pathExtension.lowercased()
            let fileName = "\(sha).\(ext)"
            let dest = booksURL().appendingPathComponent(fileName)
            try data.write(to: dest, options: .atomic)
            let parsed = BookParser.parse(url: dest, fallbackTitle: sourceURL.deletingPathExtension().lastPathComponent)
            let record = BookRecord(
                id: sha,
                title: parsed.title,
                author: parsed.author,
                format: parsed.format,
                fileName: fileName,
                addedAt: Date(),
                lastOpenedAt: Date(),
                chapterIndex: 0,
                progress: 0,
                bookmarked: false,
                wordCount: parsed.chapters.reduce(0) { $0 + $1.wordCount }
            )
            state.books.insert(record, at: 0)
            save()
            notify("Imported \(parsed.title)")
        } catch {
            notify("Import failed: \(error.localizedDescription)", error: true)
        }
    }

    func delete(_ book: BookRecord) {
        try? fm.removeItem(at: bookURL(book))
        state.books.removeAll { $0.id == book.id }
        state.annotations.removeAll { $0.bookId == book.id }
        save()
    }

    func toggleBookmark(_ book: BookRecord) {
        guard let i = state.books.firstIndex(where: { $0.id == book.id }) else { return }
        state.books[i].bookmarked.toggle()
        save()
    }

    func updateProgress(bookId: String, chapter: Int, progress: Double) {
        guard let i = state.books.firstIndex(where: { $0.id == bookId }) else { return }
        state.books[i].chapterIndex = chapter
        state.books[i].progress = max(0, min(1, progress))
        state.books[i].lastOpenedAt = Date()
        save()
    }

    func annotations(for bookId: String) -> [Annotation] {
        state.annotations.filter { $0.bookId == bookId }.sorted { $0.createdAt > $1.createdAt }
    }

    func addAnnotation(_ annotation: Annotation) {
        state.annotations.insert(annotation, at: 0)
        save()
    }

    func deleteAnnotation(_ annotation: Annotation) {
        state.annotations.removeAll { $0.id == annotation.id }
        save()
    }

    func exportNotesMarkdown(bookId: String) -> String {
        let title = state.books.first(where: { $0.id == bookId })?.title ?? "Book"
        var out = "# Notes — \(title)\n\n"
        for a in annotations(for: bookId) {
            out += "> \(a.quote)\n\n"
            if !a.note.isEmpty { out += "\(a.note)\n\n" }
            out += "_Chapter \(a.chapterIndex + 1)_\n\n---\n\n"
        }
        return out
    }

    private func simpleHash(_ data: Data) -> String {
        // FNV-1a 64-bit doubled for stable id; not cryptographic, just dedup key.
        var h1: UInt64 = 1469598103934665603
        var h2: UInt64 = 1099511628211
        for b in data {
            h1 ^= UInt64(b); h1 &*= 1099511628211
            h2 &+= UInt64(b); h2 &*= 1469598103934665603
        }
        let size = UInt64(data.count)
        return String(format: "%016llx%016llx%016llx", h1, h2, size)
    }
}
