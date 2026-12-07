import SwiftUI
import CoreGraphics
import DocumentCore

@MainActor
class AIInsightsViewModel: ObservableObject {

    static let notAvailableMessage = "Not available yet for this document"

    let document: ScannedDocument

    @Published var generatedTitle: String?
    @Published var summary: String?
    @Published var ocrText: String?
    @Published var extractedFields: ExtractedDocumentFields?
    @Published var question = ""
    @Published var answer: String?

    @Published var isGeneratingTitle = false
    @Published var isGeneratingSummary = false
    @Published var isExtractingText = false
    @Published var isExtractingFields = false
    @Published var isAskingQuestion = false

    @Published var titleError: String?
    @Published var summaryError: String?
    @Published var ocrError: String?
    @Published var fieldsError: String?
    @Published var answerError: String?
    @Published var ocrProgress: String?

    init(document: ScannedDocument) {
        self.document = document
    }

    // AI title, summary, fields and Q&A are not wired to a real backend yet.
    // Report that honestly instead of showing sample data.
    func generateTitle() async {
        titleError = Self.notAvailableMessage
    }

    func generateSummary() async {
        summaryError = Self.notAvailableMessage
    }

    func extractFields() async {
        fieldsError = Self.notAvailableMessage
    }

    func askQuestion() async {
        guard !question.isEmpty else { return }
        question = ""
        answerError = Self.notAvailableMessage
    }

    /// Runs on-device OCR over every page of the document's PDF file.
    func extractText() async {
        ocrError = nil
        guard let url = document.fileURL,
              let pdf = CGPDFDocument(url as CFURL),
              pdf.numberOfPages > 0 else {
            ocrError = Self.notAvailableMessage
            return
        }

        isExtractingText = true
        defer {
            isExtractingText = false
            ocrProgress = nil
        }

        let recognizer = TextRecognizer()
        var pageTexts: [String] = []
        do {
            for index in 1...pdf.numberOfPages {
                ocrProgress = "Page \(index) of \(pdf.numberOfPages)"
                guard let page = pdf.page(at: index) else { continue }
                let result = try await recognizer.recognizeText(in: page)
                pageTexts.append(result.fullText)
            }
        } catch {
            ocrError = error.localizedDescription
            return
        }

        let text = pageTexts.joined(separator: "\n\n").trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty {
            ocrError = "No text found in this document"
        } else {
            ocrText = text
        }
    }
}

struct ExtractedDocumentFields {
    let date: String?
    let vendor: String?
    let amount: String?
    let invoiceNumber: String?
}
