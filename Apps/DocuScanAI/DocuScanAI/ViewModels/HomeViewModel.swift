import SwiftUI
import Combine

/// View model for home screen
@MainActor
class HomeViewModel: ObservableObject {
    
    // Documents live in AppState; the methods below operate on that array.
    @Published var folders: [DocumentFolder] = []
    @Published var newFolderName = ""
    @Published var isLoading = false

    func createFolder() {
        guard !newFolderName.isEmpty else { return }
        let folder = DocumentFolder(name: newFolderName)
        folders.append(folder)
        newFolderName = ""
    }
    
    /// Removes `toDelete` from `documents` by id, so offsets from a filtered list are safe.
    func deleteDocuments(_ toDelete: [ScannedDocument], from documents: inout [ScannedDocument]) {
        let ids = Set(toDelete.map(\.id))
        documents.removeAll { ids.contains($0.id) }
    }

    func deleteFolders(at offsets: IndexSet) {
        folders.remove(atOffsets: offsets)
    }

    func sortByDate(_ documents: inout [ScannedDocument]) {
        documents.sort { $0.createdAt > $1.createdAt }
    }

    func sortByName(_ documents: inout [ScannedDocument]) {
        documents.sort { $0.title < $1.title }
    }
    
    func moveDocument(_ document: ScannedDocument, to folder: DocumentFolder) {
        // Move document to folder
    }
}
