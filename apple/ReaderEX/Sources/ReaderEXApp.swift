import SwiftUI

@main
struct ReaderEXApp: App {
    @StateObject private var store = LibraryStore.shared

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(store)
        }
    }
}
