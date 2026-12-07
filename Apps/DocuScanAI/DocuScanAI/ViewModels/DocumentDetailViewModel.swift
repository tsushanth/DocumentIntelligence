import SwiftUI
import PDFKit

@MainActor
class DocumentDetailViewModel: ObservableObject {
    
    let document: ScannedDocument
    @Published var pdfDocument: PDFDocument?
    @Published var isLoading = false
    @Published var loadError: String?
    @Published var ocrText: String?
    @Published var aiSummary: String?
    
    init(document: ScannedDocument) {
        self.document = document
        loadDocument()
    }
    
    func loadDocument() {
        loadError = nil
        guard let url = document.fileURL else {
            pdfDocument = nil
            loadError = "This document's file could not be opened."
            return
        }
        isLoading = true
        Task {
            let loaded = await Task.detached(priority: .userInitiated) {
                PDFDocument(url: url)
            }.value
            pdfDocument = loaded
            loadError = loaded == nil ? "This document's file could not be opened." : nil
            isLoading = false
        }
    }
    
    func renameDocument() {
        // Show rename dialog
    }
    
    func deleteDocument() {
        // Delete from storage
    }
    
    func extractText() async {
        // Use OCR to extract text
        // Will integrate with TextRecognizer
    }
    
    func generateSummary() async {
        // Use AI to generate summary
        // Will integrate with DocumentAnalyzer
    }
}
