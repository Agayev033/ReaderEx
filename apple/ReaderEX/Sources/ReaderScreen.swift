import SwiftUI
import AVFoundation
import UIKit

struct ReaderScreen: View {
    @EnvironmentObject private var store: LibraryStore
    let bookId: String

    @State private var book: ParsedBook?
    @State private var chapterIndex: Int = 0
    @State private var showTOC = false
    @State private var showSearch = false
    @State private var showNotes = false
    @State private var showStyle = false
    @State private var searchQuery = ""
    @State private var searchResults: [(index: Int, title: String, snippet: String)] = []
    @State private var noteDraft = ""
    @State private var quoteDraft = ""
    @State private var speaker = SpeechSpeaker()

    private var record: BookRecord? { store.state.books.first(where: { $0.id == bookId }) }
    private var theme: ReadingSettings.ThemeName { store.state.settings.theme }

    var body: some View {
        Group {
            if let book = book {
                readerBody(book)
            } else {
                VStack(spacing: 12) {
                    ProgressView()
                    Text("Opening book…").foregroundColor(.secondary)
                }
                .onAppear(perform: loadBook)
            }
        }
        .navigationBarTitle(Text(record?.title ?? "Reader"), displayMode: .inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack(spacing: 14) {
                    Button(action: { showSearch = true }) { Image(systemName: "magnifyingglass") }
                    Button(action: { showTOC = true }) { Image(systemName: "list.bullet") }
                    Button(action: { showNotes = true }) { Image(systemName: "note.text") }
                    Button(action: { showStyle = true }) { Image(systemName: "textformat.size") }
                }
            }
        }
        .sheet(isPresented: $showTOC) { tocSheet }
        .sheet(isPresented: $showSearch) { searchSheet }
        .sheet(isPresented: $showNotes) { notesSheet }
        .sheet(isPresented: $showStyle) { SettingsView().environmentObject(store) }
        .onDisappear { speaker.stop() }
    }

    private func readerBody(_ book: ParsedBook) -> some View {
        let chapter = book.chapters[min(chapterIndex, book.chapters.count - 1)]
        let progress = overallProgress(book: book)
        let remaining = ReaderBridge.remainingMinutes(words: book.chapters.reduce(0) { $0 + $1.wordCount }, progress: Float(progress), wpm: store.state.settings.wpm)

        return VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text(chapter.title)
                        .font(.system(size: CGFloat(store.state.settings.fontSize) + 6, weight: .bold))
                        .foregroundColor(theme.text)
                        .padding(.top, 8)

                    if book.format == "CBZ" {
                        CBZChapterView(bookId: bookId, chapter: chapter)
                            .environmentObject(store)
                    } else {
                        Text(chapter.text)
                            .font(.system(size: CGFloat(store.state.settings.fontSize)))
                            .lineSpacing(CGFloat(store.state.settings.fontSize) * (CGFloat(store.state.settings.lineSpacing) - 1.0))
                            .foregroundColor(theme.text)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }

                    HStack {
                        Button(action: previousChapter) {
                            Label("Previous", systemImage: "chevron.left")
                        }
                        .disabled(chapterIndex == 0)
                        Spacer()
                        Text("Chapter \(chapterIndex + 1) / \(book.chapters.count)")
                            .font(.footnote)
                            .foregroundColor(theme.text.opacity(0.7))
                        Spacer()
                        Button(action: nextChapter) {
                            HStack(spacing: 4) { Text("Next"); Image(systemName: "chevron.right") }
                        }
                        .disabled(chapterIndex >= book.chapters.count - 1)
                    }
                    .padding(.top, 12)
                }
                .padding(.horizontal, CGFloat(store.state.settings.margin))
                .padding(.bottom, 32)
            }
            .background(theme.background)

            VStack(spacing: 6) {
                ProgressView(value: max(0, min(1, progress)))
                    .accentColor(theme.accent)
                HStack {
                    Text("\(Int((progress * 100).rounded()))%")
                    Spacer()
                    Text("~\(remaining) min left")
                    Spacer()
                    Button(action: toggleSpeech) {
                        Image(systemName: speaker.isSpeaking ? "stop.fill" : "speaker.wave.2.fill")
                    }
                }
                .font(.caption)
                .foregroundColor(.secondary)
            }
            .padding(.horizontal)
            .padding(.vertical, 8)
            .background(Color(.systemBackground))
        }
        .background(theme.background)
    }

    private var tocSheet: some View {
        NavigationView {
            List {
                if let book = book {
                    ForEach(Array(book.chapters.enumerated()), id: \.offset) { idx, ch in
                        Button(action: {
                            chapterIndex = idx
                            persistProgress()
                            showTOC = false
                        }) {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(ch.title).foregroundColor(.primary)
                                    Text("\(ch.wordCount) words").font(.caption).foregroundColor(.secondary)
                                }
                                Spacer()
                                if idx == chapterIndex { Image(systemName: "checkmark").foregroundColor(.accentColor) }
                            }
                        }
                    }
                }
            }
            .navigationBarTitle("Contents", displayMode: .inline)
            .toolbar { ToolbarItem(placement: .navigationBarLeading) { Button("Done") { showTOC = false } } }
        }
    }

    private var searchSheet: some View {
        NavigationView {
            VStack {
                HStack {
                    TextField("Search in book", text: $searchQuery, onCommit: runSearch)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    Button("Search", action: runSearch)
                }
                .padding()
                List {
                    ForEach(Array(searchResults.enumerated()), id: \.offset) { _, item in
                        Button(action: {
                            chapterIndex = item.index
                            persistProgress()
                            showSearch = false
                        }) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(item.title).font(.headline)
                                Text(item.snippet).font(.caption).foregroundColor(.secondary).lineLimit(3)
                            }
                        }
                    }
                    if searchResults.isEmpty && !searchQuery.trimmingCharacters(in: .whitespaces).isEmpty {
                        Text("No matches").foregroundColor(.secondary)
                    }
                }
            }
            .navigationBarTitle("Search", displayMode: .inline)
            .toolbar { ToolbarItem(placement: .navigationBarLeading) { Button("Done") { showSearch = false } } }
        }
    }

    private var notesSheet: some View {
        NavigationView {
            VStack {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Add note for current chapter").font(.headline)
                    TextField("Quote / highlight", text: $quoteDraft)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    TextField("Your note (optional)", text: $noteDraft)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    Button("Save note") { saveNote() }
                        .disabled(quoteDraft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                .padding()

                List {
                    let notes = store.annotations(for: bookId)
                    if notes.isEmpty {
                        Text("No notes yet.").foregroundColor(.secondary)
                    }
                    ForEach(notes) { note in
                        VStack(alignment: .leading, spacing: 4) {
                            Text("“\(note.quote)”").font(.subheadline)
                            if !note.note.isEmpty { Text(note.note).font(.caption).foregroundColor(.secondary) }
                            HStack {
                                Text("Chapter \(note.chapterIndex + 1)").font(.caption2).foregroundColor(.secondary)
                                Spacer()
                                Button("Go") {
                                    chapterIndex = min(note.chapterIndex, (book?.chapters.count ?? 1) - 1)
                                    persistProgress()
                                    showNotes = false
                                }.font(.caption)
                            }
                        }
                    }
                    .onDelete { offsets in
                        let notes = store.annotations(for: bookId)
                        offsets.map { notes[$0] }.forEach { store.deleteAnnotation($0) }
                    }
                }
            }
            .navigationBarTitle("Notes", displayMode: .inline)
            .toolbar { ToolbarItem(placement: .navigationBarLeading) { Button("Done") { showNotes = false } } }
        }
    }

    private func loadBook() {
        guard let record = record else { return }
        let url = store.bookURL(record)
        let parsed = BookParser.parse(url: url, fallbackTitle: record.title)
        self.book = parsed
        self.chapterIndex = min(record.chapterIndex, max(0, parsed.chapters.count - 1))
        store.updateProgress(bookId: bookId, chapter: chapterIndex, progress: overallProgress(book: parsed))
    }

    private func overallProgress(book: ParsedBook) -> Double {
        let total = max(1, book.chapters.count)
        let frac = total <= 1 ? 1.0 : Double(chapterIndex) / Double(total - 1)
        return Double(ReaderBridge.progress(current: Int32(chapterIndex), total: Int32(total), fraction: Float(frac)))
    }

    private func persistProgress() {
        guard let book = book else { return }
        store.updateProgress(bookId: bookId, chapter: chapterIndex, progress: overallProgress(book: book))
    }

    private func nextChapter() {
        guard let book = book else { return }
        if chapterIndex < book.chapters.count - 1 { chapterIndex += 1; persistProgress() }
    }
    private func previousChapter() {
        if chapterIndex > 0 { chapterIndex -= 1; persistProgress() }
    }

    private func runSearch() {
        guard let book = book else { return }
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard q.count >= 2 else { searchResults = []; return }
        var out: [(index: Int, title: String, snippet: String)] = []
        for (i, ch) in book.chapters.enumerated() {
            let lower = ch.text.lowercased()
            if let range = lower.range(of: q) {
                let pos = lower.distance(from: lower.startIndex, to: range.lowerBound)
                let start = max(0, pos - 50)
                let end = min(ch.text.count, pos + q.count + 90)
                let sIdx = ch.text.index(ch.text.startIndex, offsetBy: start)
                let eIdx = ch.text.index(ch.text.startIndex, offsetBy: end)
                let snippet = String(ch.text[sIdx..<eIdx]).replacingOccurrences(of: "\n", with: " ")
                let count = lower.components(separatedBy: q).count - 1
                out.append((index: i, title: "\(ch.title) · \(count) match(es)", snippet: snippet))
            }
        }
        searchResults = out
    }

    private func saveNote() {
        let quote = quoteDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !quote.isEmpty else { return }
        let note = Annotation(id: UUID().uuidString, bookId: bookId, chapterIndex: chapterIndex, quote: quote, note: noteDraft.trimmingCharacters(in: .whitespacesAndNewlines), color: "amber", createdAt: Date())
        store.addAnnotation(note)
        quoteDraft = ""
        noteDraft = ""
    }

    private func toggleSpeech() {
        guard let book = book else { return }
        if speaker.isSpeaking { speaker.stop(); return }
        let chapter = book.chapters[min(chapterIndex, book.chapters.count - 1)]
        speaker.speak("\(chapter.title). \(chapter.text)", rate: Float(store.state.settings.ttsRate))
    }
}

final class SpeechSpeaker: NSObject, ObservableObject, AVSpeechSynthesizerDelegate {
    private let synth = AVSpeechSynthesizer()
    @Published var isSpeaking = false

    override init() {
        super.init()
        synth.delegate = self
    }

    func speak(_ text: String, rate: Float) {
        stop()
        let utterance = AVSpeechUtterance(string: String(text.prefix(20000)))
        utterance.rate = max(AVSpeechUtteranceMinimumSpeechRate, min(AVSpeechUtteranceMaximumSpeechRate, rate))
        utterance.voice = AVSpeechSynthesisVoice(language: AVSpeechSynthesisVoice.currentLanguageCode())
        isSpeaking = true
        synth.speak(utterance)
    }

    func stop() {
        if synth.isSpeaking {
            synth.stopSpeaking(at: .immediate)
        }
        isSpeaking = false
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { self.isSpeaking = false }
    }
    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { self.isSpeaking = false }
    }
}

struct CBZChapterView: View {
    @EnvironmentObject private var store: LibraryStore
    let bookId: String
    let chapter: ParsedChapter

    var body: some View {
        if let record = store.state.books.first(where: { $0.id == bookId }) {
            let url = store.bookURL(record)
            if let data = try? Data(contentsOf: url), let zip = ZipReader(data: data) {
                let name = chapter.text.replacingOccurrences(of: "[[IMAGE:]]", with: "")
                    .replacingOccurrences(of: "[[IMAGE:", with: "").replacingOccurrences(of: "]]", with: "")
                if let imgData = zip.readData(name), let ui = UIImage(data: imgData) {
                    Image(uiImage: ui)
                        .resizable()
                        .scaledToFit()
                        .frame(maxWidth: .infinity)
                } else {
                    Text("Unable to render image page \(name)").foregroundColor(.secondary)
                }
            } else {
                Text("Unable to open CBZ").foregroundColor(.secondary)
            }
        }
    }
}
