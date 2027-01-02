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
    @State private var showTools = false
    @State private var searchQuery = ""
    @State private var searchResults: [(index: Int, title: String, snippet: String)] = []
    @State private var noteDraft = ""
    @State private var quoteDraft = ""
    @State private var speaker = SpeechSpeaker()
    @State private var shareItems: [Any] = []
    @State private var showShare = false
    private let minuteTimer = Timer.publish(every: 60, on: .main, in: .common).autoconnect()

    private var record: BookRecord? { store.state.books.first(where: { $0.id == bookId }) }
    private var theme: ReadingSettings.ThemeName { store.state.settings.theme }
    private var settings: ReadingSettings { store.state.settings }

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
                HStack(spacing: 12) {
                    Button(action: toggleFavorite) {
                        Image(systemName: record?.bookmarked == true ? "star.fill" : "star")
                            .foregroundColor(record?.bookmarked == true ? ReaderPalette.gold : .primary)
                    }
                    Button(action: { showTools = true }) { Image(systemName: "sparkles") }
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
        .sheet(isPresented: $showStyle) { styleSheet }
        .sheet(isPresented: $showTools) { readerToolsSheet }
        .sheet(isPresented: $showShare) { ShareSheet(items: shareItems) }
        .onReceive(minuteTimer) { _ in
            store.recordReadingSession(minutes: 1, words: store.state.settings.wpm)
        }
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
                        .font(settings.font(CGFloat(settings.fontSize) + 6, weight: .bold))
                        .foregroundColor(theme.text)
                        .multilineTextAlignment(settings.alignment)
                        .padding(.top, 8)

                    if book.format == "CBZ" {
                        CBZChapterView(bookId: bookId, chapter: chapter)
                            .environmentObject(store)
                    } else if settings.writingDirection == "ttb" {
                        ScrollView(.horizontal, showsIndicators: true) {
                            ProseTextView(text: styledText(chapter.text))
                                .frame(width: UIScreen.main.bounds.width - CGFloat(settings.margin) * 2,
                                       height: 620)
                        }
                    } else {
                        ProseTextView(text: styledText(chapter.text))
                            .frame(maxWidth: .infinity)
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
                .padding(.horizontal, CGFloat(settings.margin))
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
                    Button(action: {
                        let text = chapter.title + "\n\n" + String(chapter.text.prefix(400))
                        shareItems = [text]
                        showShare = true
                    }) {
                        Image(systemName: "square.and.arrow.up")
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

    private func styledText(_ text: String) -> NSAttributedString {
        let uiColor: UIColor
        switch theme {
        case .paper: uiColor = UIColor(red: 0.11, green: 0.106, blue: 0.09, alpha: 1)
        case .sepia: uiColor = UIColor(red: 0.24, green: 0.18, blue: 0.12, alpha: 1)
        case .night: uiColor = UIColor(red: 0.90, green: 0.88, blue: 0.84, alpha: 1)
        case .black: uiColor = UIColor(red: 0.86, green: 0.86, blue: 0.84, alpha: 1)
        }
        return settings.bionicAttributed(text, size: CGFloat(settings.fontSize), color: uiColor)
    }

    private func toggleFavorite() {
        guard let record = record else { return }
        store.toggleBookmark(record)
        store.notify(record.bookmarked ? "Removed from favorites" : "Added to favorites")
    }

    private var styleSheet: some View {
        NavigationView {
            SettingsView().environmentObject(store)
        }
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
                                if idx == chapterIndex { Image(systemName: "checkmark").foregroundColor(ReaderPalette.forest) }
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
                        .foregroundColor(ReaderPalette.forest)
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
                                Text(item.title).font(.headline).foregroundColor(ReaderPalette.ink)
                                Text(item.snippet).font(.caption).foregroundColor(ReaderPalette.muted).lineLimit(3)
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
                    Text("Add note for current chapter").font(.headline).foregroundColor(ReaderPalette.forest)
                    TextField("Quote / highlight", text: $quoteDraft)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    TextField("Your note (optional)", text: $noteDraft)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                    Button("Save note") { saveNote() }
                        .disabled(quoteDraft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        .padding(.horizontal, 14).padding(.vertical, 7)
                        .background(ReaderPalette.forest).foregroundColor(.white).cornerRadius(8)
                }
                .padding()

                List {
                    let notes = store.annotations(for: bookId)
                    if notes.isEmpty {
                        Text("No notes yet.").foregroundColor(.secondary)
                    }
                    ForEach(notes) { note in
                        VStack(alignment: .leading, spacing: 4) {
                            Text("“\(note.quote)”").font(.subheadline).foregroundColor(ReaderPalette.ink)
                            if !note.note.isEmpty { Text(note.note).font(.caption).foregroundColor(ReaderPalette.muted) }
                            HStack {
                                Text("Chapter \(note.chapterIndex + 1)").font(.caption2).foregroundColor(ReaderPalette.muted)
                                Spacer()
                                Button("Go") {
                                    chapterIndex = min(note.chapterIndex, (book?.chapters.count ?? 1) - 1)
                                    persistProgress()
                                    showNotes = false
                                }.font(.caption).foregroundColor(ReaderPalette.forest)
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

    private var readerToolsSheet: some View {
        ReaderToolsView(bookId: bookId, chapterIndex: chapterIndex,
                        chapterTitle: book?.chapters[min(chapterIndex, max(0, (book?.chapters.count ?? 1) - 1))].title ?? "",
                        excerpt: currentExcerpt)
    }

    private var currentExcerpt: String {
        guard let book = book, !book.chapters.isEmpty else { return "" }
        let chapter = book.chapters[min(chapterIndex, book.chapters.count - 1)]
        return String(chapter.text.prefix(1600))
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
        let inner: Float = (total == 1 || chapterIndex >= total - 1) ? 1.0 : 0.0
        return Double(ReaderBridge.progress(current: chapterIndex, total: total, fraction: inner))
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

// MARK: - Attributed prose view (bionic reading, font family, alignment, RTL)

struct ProseTextView: UIViewRepresentable {
    let text: NSAttributedString

    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
        view.isEditable = false
        view.isSelectable = true
        view.dataDetectorTypes = [.link]
        view.backgroundColor = .clear
        view.textContainerInset = .zero
        view.textContainer.lineFragmentPadding = 0
        view.attributedText = text
        return view
    }

    func updateUIView(_ uiView: UITextView, context: Context) {
        uiView.attributedText = text
    }
}

// MARK: - CBZ page rendering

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

// MARK: - Reader tools (dictionary, translator, AI, quote, stats)

struct ReaderToolsView: View {
    @EnvironmentObject private var store: LibraryStore
    @Environment(\.presentationMode) private var presentationMode
    let bookId: String
    let chapterIndex: Int
    let chapterTitle: String
    let excerpt: String

    @State private var lookupWord = ""
    @State private var definition = ""
    @State private var translated = ""
    @State private var aiReply = ""
    @State private var aiPrompt = "Summarize the key ideas of this chapter."
    @State private var busy: String?
    @State private var shareItems: [Any] = []
    @State private var showShare = false

    private var busyFlag: Bool { busy != nil }
    private var selectedAiProvider: ProviderConfig? {
        store.state.providers.first(where: { $0.id == "ollama-local" && $0.enabled })
            ?? store.state.providers.first(where: { $0.kind == "openai-compatible" && $0.enabled })
    }

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("READER TOOLS").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
                    Text(chapterTitle).font(.title3.weight(.bold)).foregroundColor(ReaderPalette.ink)

                    toolCard("Dictionary", icon: "book") {
                        HStack {
                            TextField("Look up a word", text: $lookupWord)
                                .textFieldStyle(RoundedBorderTextFieldStyle())
                            Button("Look up") { lookup() }.disabled(lookupWord.trimmingCharacters(in: .whitespaces).isEmpty || busyFlag)
                        }
                        if !store.hasConsent("wiktionary") {
                            Text("Dictionary queries leave this device (Wikimedia).")
                                .font(.caption2).foregroundColor(ReaderPalette.terracotta)
                            Button("Grant Wiktionary consent") { store.grantConsent("wiktionary") }
                                .font(.caption).foregroundColor(ReaderPalette.forest)
                                .buttonStyle(PlainButtonStyle())
                        }
                        if !definition.isEmpty {
                            Text(definition).font(.footnote).foregroundColor(ReaderPalette.ink).padding(.top, 4)
                            HStack {
                                Button("Save to vocabulary") {
                                    store.addVocab(word: lookupWord, meaning: String(definition.prefix(300)), bookTitle: chapterTitle)
                                    store.notify("Saved to vocabulary")
                                }
                                .font(.caption).foregroundColor(ReaderPalette.forest)
                                Spacer()
                                Button("Copy") { UIPasteboard.general.string = definition }.font(.caption)
                            }
                        }
                    }

                    toolCard("Translate this chapter", icon: "globe") {
                        Text(String(excerpt.prefix(240)) + (excerpt.count > 240 ? "…" : ""))
                            .font(.caption).foregroundColor(ReaderPalette.muted).lineLimit(3)
                        HStack {
                            Button("Translate excerpt") { translateExcerpt() }
                                .disabled(busyFlag || excerpt.isEmpty)
                                .font(.caption.weight(.bold)).padding(.horizontal, 12).padding(.vertical, 6)
                                .background(ReaderPalette.forest).foregroundColor(.white).cornerRadius(8)
                            if let p = selectedAiProvider, !p.isLocal && !store.state.consentGranted.contains(p.id) {
                                Button("Grant consent for \(p.label)") {
                                    store.state.consentGranted.append(p.id)
                                    store.save()
                                }
                                .font(.caption2)
                            }
                            Spacer()
                        }
                        if !translated.isEmpty {
                            Text(translated).font(.footnote).foregroundColor(ReaderPalette.ink)
                            Button("Copy translation") { UIPasteboard.general.string = translated }.font(.caption)
                        }
                    }

                    toolCard("AI reading assistant", icon: "sparkles") {
                        TextField("Question about this chapter", text: $aiPrompt)
                            .textFieldStyle(RoundedBorderTextFieldStyle())
                        Button("Ask \(selectedAiProvider?.label ?? "AI")") { askAI() }
                            .disabled(busyFlag || excerpt.isEmpty)
                            .font(.caption.weight(.bold)).padding(.horizontal, 12).padding(.vertical, 6)
                            .background(ReaderPalette.terracotta).foregroundColor(.white).cornerRadius(8)
                        if !aiReply.isEmpty {
                            Text(aiReply).font(.footnote).foregroundColor(ReaderPalette.ink)
                            Button("Copy answer") { UIPasteboard.general.string = aiReply }.font(.caption)
                        }
                    }

                    toolCard("Share & reading log", icon: "square.and.arrow.up") {
                        HStack(spacing: 10) {
                            Button("Share excerpt") {
                                shareItems = ["“\(String(excerpt.prefix(500)))”\n— \(chapterTitle) (ReaderEX)"]
                                showShare = true
                            }
                            .font(.caption).padding(.horizontal, 10).padding(.vertical, 6)
                            .background(ReaderPalette.ivory).foregroundColor(ReaderPalette.forest).cornerRadius(8)
                            Button("Log 15 min") {
                                store.recordReadingSession(minutes: 15, words: 15 * store.state.settings.wpm)
                                store.notify("Reading session logged")
                            }
                            .font(.caption).padding(.horizontal, 10).padding(.vertical, 6)
                            .background(ReaderPalette.ivory).foregroundColor(ReaderPalette.forest).cornerRadius(8)
                        }
                        Text("Streak: \(store.readingStreak()) days · \(store.state.vocab.count) vocabulary cards")
                            .font(.caption2).foregroundColor(ReaderPalette.muted)
                    }

                    if let task = busy {
                        HStack { ProgressView(); Text("\(task)…").font(.caption).foregroundColor(ReaderPalette.muted) }
                    }
                }
                .padding()
            }
            .background(ReaderPalette.linen)
            .navigationBarTitle("Reading Tools", displayMode: .inline)
            .toolbar { ToolbarItem(placement: .navigationBarTrailing) { Button("Done") { presentationMode.wrappedValue.dismiss() } } }
        }
        .sheet(isPresented: $showShare) { ShareSheet(items: shareItems) }
    }

    @ViewBuilder
    private func toolCard<Content: View>(_ title: String, icon: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: icon).foregroundColor(ReaderPalette.forest)
                Text(title.uppercased()).font(.caption.weight(.bold)).foregroundColor(ReaderPalette.terracotta)
            }
            content()
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(ReaderPalette.ivory)
        .cornerRadius(12)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(ReaderPalette.hairline, lineWidth: 1))
    }

    private func lookup() {
        let word = lookupWord.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !word.isEmpty else { return }
        guard store.hasConsent("wiktionary") else {
            store.notify("Grant Wiktionary dictionary consent in Settings first.", error: true)
            return
        }
        store.recordOutbound(provider: "wiktionary", task: "dictionary", bytesSent: word.utf8.count)
        busy = "Looking up word"
        ReaderHTTP.wiktionary(word: word, language: "en") { result in
            DispatchQueue.main.async {
                busy = nil
                switch result {
                case .failure(let err): store.notify("Lookup failed: \(err.localizedDescription)", error: true)
                case .success(let text): definition = text
                }
            }
        }
    }

    private func translateExcerpt() {
        guard let provider = store.state.providers.first(where: { $0.enabled && ($0.kind == "deepl" || $0.kind == "openai-compatible") }) else {
            store.notify("Enable a translation provider in Settings.", error: true)
            return
        }
        if !provider.isLocal && !store.state.consentGranted.contains(provider.id) {
            store.notify("Grant consent for \(provider.label) in Settings first.", error: true)
            return
        }
        busy = "Translating"
        ReaderHTTP.translate(provider: provider, text: String(excerpt.prefix(1400)), source: "auto", target: "en") { result in
            DispatchQueue.main.async {
                busy = nil
                switch result {
                case .failure(let err): store.notify("Translation failed: \(err.localizedDescription)", error: true)
                case .success(let text):
                    translated = text
                    store.saveTranslation(String(excerpt.prefix(80)), output: text, source: "auto", target: "en", provider: provider.id)
                    store.recordOutbound(provider: provider.id, task: "translate", bytesSent: excerpt.utf8.count)
                }
            }
        }
    }

    private func askAI() {
        guard let provider = selectedAiProvider else {
            store.notify("Enable an AI provider in Settings.", error: true)
            return
        }
        if !provider.isLocal && !store.state.consentGranted.contains(provider.id) {
            store.notify("Grant consent for \(provider.label) in Settings first.", error: true)
            return
        }
        busy = "Thinking"
        let prompt = "Chapter: \(chapterTitle)\nBook context:\n\(String(excerpt.prefix(6000)))\n\nQuestion: \(aiPrompt)"
        ReaderHTTP.chat(provider: provider, system: "You are ReaderEX's reading assistant. Be concise; do not invent quotes.", prompt: prompt) { result in
            DispatchQueue.main.async {
                busy = nil
                switch result {
                case .failure(let err): store.notify("AI failed: \(err.localizedDescription)", error: true)
                case .success(let text):
                    aiReply = text
                    store.appendChat(bookId: bookId, role: "user", content: aiPrompt)
                    store.appendChat(bookId: bookId, role: "assistant", content: text)
                    store.recordOutbound(provider: provider.id, task: "ai_chat", bytesSent: prompt.utf8.count)
                }
            }
        }
    }
}

final class SpeechSpeaker: NSObject, ObservableObject, AVSpeechSynthesizerDelegate, @unchecked Sendable {
    private let synth = AVSpeechSynthesizer()
    @Published var isSpeaking = false

    override init() {
        super.init()
        synth.delegate = self
    }

    func speak(_ text: String, rate: Float) {
        let utterance = AVSpeechUtterance(string: text)
        utterance.rate = rate
        utterance.voice = AVSpeechSynthesisVoice(language: nil)
        isSpeaking = true
        synth.speak(utterance)
    }

    func stop() {
        synth.stopSpeaking(at: .immediate)
        isSpeaking = false
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        isSpeaking = false
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        isSpeaking = false
    }
}
