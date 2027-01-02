import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct ContentView: View {
    @EnvironmentObject private var store: LibraryStore
    @State private var selectedBookId: String?
    @State private var query = ""
    @State private var shelf: Shelf = .all
    @State private var sort: SortOrder = .recent
    @State private var importing = false
    @State private var showSettings = false
    @State private var showTools = false

    enum Shelf: String, CaseIterable, Identifiable {
        case all = "All"
        case favorites = "Favorites"
        case reading = "Reading"
        var id: String { rawValue }
    }
    enum SortOrder: String, CaseIterable, Identifiable {
        case recent = "Recent"
        case title = "Title"
        case author = "Author"
        case progress = "Progress"
        var id: String { rawValue }
    }

    private var filtered: [BookRecord] {
        var books = store.state.books
        switch shelf {
        case .all: break
        case .favorites: books = books.filter { $0.bookmarked }
        case .reading: books = books.filter { $0.progress > 0 && $0.progress < 0.999 }
        }
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !q.isEmpty {
            books = books.filter { $0.title.lowercased().contains(q) || $0.author.lowercased().contains(q) || $0.format.lowercased().contains(q) }
        }
        switch sort {
        case .recent: books.sort { $0.lastOpenedAt > $1.lastOpenedAt }
        case .title: books.sort { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case .author: books.sort { $0.author.localizedCaseInsensitiveCompare($1.author) == .orderedAscending }
        case .progress: books.sort { $0.progress > $1.progress }
        }
        return books
    }

    var body: some View {
        NavigationView {
            libraryView
            welcomeView
        }
        .navigationViewStyle(StackNavigationViewStyle())
        .sheet(isPresented: $showSettings) {
            SettingsView().environmentObject(store)
        }
        .sheet(isPresented: $showTools) {
            ToolsView().environmentObject(store)
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: allowedTypes, allowsMultipleSelection: true) { result in
            handleImport(result)
        }
    }

    private var libraryView: some View {
        VStack(spacing: 0) {
            if let notice = store.notice {
                HStack {
                    Image(systemName: store.noticeIsError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                        .foregroundColor(store.noticeIsError ? ReaderPalette.terracotta : ReaderPalette.forest)
                    Text(notice).font(.footnote).foregroundColor(ReaderPalette.ink)
                    Spacer()
                    Button("Dismiss") { store.notice = nil }.font(.footnote).foregroundColor(ReaderPalette.forest)
                }
                .padding(.horizontal)
                .padding(.vertical, 8)
                .background(ReaderPalette.linen)
            }

            headerBanner

            Picker("Shelf", selection: $shelf) {
                ForEach(Shelf.allCases) { s in Text(s.rawValue).tag(s) }
            }
            .pickerStyle(SegmentedPickerStyle())
            .padding(.horizontal)
            .padding(.top, 8)
            .accentColor(ReaderPalette.forest)

            HStack {
                Image(systemName: "magnifyingglass").foregroundColor(ReaderPalette.muted)
                TextField("Search title, author, format", text: $query)
                    .textFieldStyle(PlainTextFieldStyle())
                    .foregroundColor(ReaderPalette.ink)
                if !query.isEmpty {
                    Button(action: { query = "" }) { Image(systemName: "xmark.circle.fill").foregroundColor(ReaderPalette.muted) }
                }
            }
            .padding(10)
            .background(ReaderPalette.ivory)
            .cornerRadius(10)
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(ReaderPalette.hairline, lineWidth: 1))
            .padding(.horizontal)
            .padding(.top, 8)

            if filtered.isEmpty {
                Spacer()
                VStack(spacing: 12) {
                    Image(systemName: "books.vertical").font(.system(size: 44)).foregroundColor(ReaderPalette.gold)
                    Text("Your library is empty").font(.headline).foregroundColor(ReaderPalette.ink)
                    Text("Import EPUB, PDF, FB2, MOBI, DOCX, TXT, MD, HTML, CBZ, RTF or ODT files. Everything stays on this device.")
                        .font(.subheadline)
                        .foregroundColor(ReaderPalette.muted)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal)
                    Button(action: { importing = true }) {
                        Label("Import a book", systemImage: "plus")
                            .font(.subheadline.weight(.bold))
                            .padding(.horizontal, 18).padding(.vertical, 10)
                    }
                    .background(ReaderPalette.forest)
                    .foregroundColor(.white)
                    .cornerRadius(10)
                    .padding(.top, 4)
                }
                Spacer()
            } else {
                List {
                    ForEach(filtered) { book in
                        NavigationLink(destination: ReaderScreen(bookId: book.id).environmentObject(store)) {
                            BookRow(book: book)
                        }
                        .contextMenu {
                            Button(action: { store.toggleBookmark(book) }) {
                                Label(book.bookmarked ? "Remove favorite" : "Favorite", systemImage: book.bookmarked ? "star.slash" : "star")
                            }
                            Button(role: .destructive, action: { store.delete(book) }) {
                                Label("Delete", systemImage: "trash")
                            }
                        }
                    }
                    .onDelete { offsets in
                        let items = offsets.map { filtered[$0] }
                        items.forEach { store.delete($0) }
                    }
                }
                .listStyle(InsetGroupedListStyle())
            }
        }
        .background(ReaderPalette.linen)
        .navigationTitle("ReaderEX")
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button(action: { showSettings = true }) { Image(systemName: "gearshape") }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                HStack(spacing: 14) {
                    Button(action: { showTools = true }) { Image(systemName: "sparkles.rectangle.stack") }
                    Menu {
                        Picker("Sort", selection: $sort) {
                            ForEach(SortOrder.allCases) { s in Text(s.rawValue).tag(s) }
                        }
                    } label: {
                        Image(systemName: "arrow.up.arrow.down")
                    }
                    Button(action: { importing = true }) { Image(systemName: "plus") }
                }
            }
        }
    }

    private var headerBanner: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text("A QUIET PLACE TO READ")
                    .font(.caption2).weight(.bold)
                    .tracking(1.4)
                    .foregroundColor(ReaderPalette.terracotta)
                Text("\(store.state.books.count) books · \(store.readingStreak()) day streak")
                    .font(.subheadline)
                    .foregroundColor(ReaderPalette.ink)
            }
            Spacer()
            Button(action: { showTools = true }) {
                HStack(spacing: 4) {
                    Image(systemName: "sparkles")
                    Text("Tools")
                }
                .font(.caption.weight(.bold))
                .padding(.horizontal, 10).padding(.vertical, 6)
                .background(ReaderPalette.forest)
                .foregroundColor(.white)
                .cornerRadius(8)
            }
        }
        .padding(.horizontal)
        .padding(.top, 10)
    }

    private var welcomeView: some View {
        VStack(spacing: 14) {
            Image(systemName: "book.closed").font(.system(size: 52)).foregroundColor(ReaderPalette.forest)
            Text("ReaderEX").font(.title2).weight(.bold).foregroundColor(ReaderPalette.ink)
            Text("Rust core v\(ReaderBridge.coreVersion)")
                .font(.footnote)
                .foregroundColor(ReaderPalette.muted)
            Text("Import a book to start reading.")
                .foregroundColor(ReaderPalette.muted)
        }
        .padding()
        .background(ReaderPalette.linen)
    }

    private var allowedTypes: [UTType] {
        var types: [UTType] = [.plainText, .html, .xml, .pdf, .rtf]
        if let epub = UTType(filenameExtension: "epub") { types.append(epub) } else { types.append(.data) }
        if let md = UTType(filenameExtension: "md") { types.append(md) }
        if let fb2 = UTType(filenameExtension: "fb2") { types.append(fb2) }
        if let mobi = UTType(filenameExtension: "mobi") { types.append(mobi) }
        if let azw3 = UTType(filenameExtension: "azw3") { types.append(azw3) }
        if let azw = UTType(filenameExtension: "azw") { types.append(azw) }
        if let cbz = UTType(filenameExtension: "cbz") { types.append(cbz) }
        if let docx = UTType(filenameExtension: "docx") { types.append(docx) }
        if let odt = UTType(filenameExtension: "odt") { types.append(odt) }
        types.append(.data)
        return types
    }

    private func handleImport(_ result: Result<[URL], Error>) {
        switch result {
        case .failure(let err):
            store.notify("Import failed: \(err.localizedDescription)", error: true)
        case .success(let urls):
            for url in urls { store.importBook(from: url) }
        }
    }
}

struct BookRow: View {
    let book: BookRecord
    private let formats = ["EPUB": ReaderPalette.forest, "PDF": ReaderPalette.terracotta,
                           "CBZ": ReaderPalette.gold, "MOBI": Color(red: 0.31, green: 0.35, blue: 0.45)]

    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 8)
                    .fill(formats[book.format.uppercased()] ?? ReaderPalette.forest)
                VStack(spacing: 2) {
                    Text(String(book.format.prefix(4)).uppercased())
                        .font(.caption2).weight(.bold).foregroundColor(.white)
                    Rectangle().fill(Color.white.opacity(0.35)).frame(width: 20, height: 1)
                }
            }
            .frame(width: 44, height: 58)
            .shadow(color: Color.black.opacity(0.08), radius: 3, y: 2)

            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(book.title).font(.headline).foregroundColor(ReaderPalette.ink).lineLimit(2)
                    if book.bookmarked {
                        Image(systemName: "star.fill").foregroundColor(ReaderPalette.gold).font(.caption)
                    }
                }
                if !book.author.isEmpty {
                    Text(book.author).font(.subheadline).foregroundColor(ReaderPalette.muted).lineLimit(1)
                }
                HStack(spacing: 8) {
                    Text(book.format).font(.caption).foregroundColor(ReaderPalette.muted)
                    if book.wordCount > 0 {
                        Text("~\(max(1, book.wordCount / max(1, storeSharedWpm))) min")
                            .font(.caption).foregroundColor(ReaderPalette.muted)
                    }
                    Spacer()
                    Text("\(book.progressPercent)%").font(.caption.weight(.bold)).foregroundColor(ReaderPalette.forest)
                }
                ProgressView(value: max(0, min(1, book.progress)))
                    .accentColor(ReaderPalette.terracotta)
            }
        }
        .padding(.vertical, 4)
    }

    private var storeSharedWpm: Int { LibraryStore.shared.state.settings.wpm }
}
