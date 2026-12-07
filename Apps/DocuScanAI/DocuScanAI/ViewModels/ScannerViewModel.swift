import SwiftUI
import VisionKit
import PDFKit
import DocumentCore

/// View model for scanner functionality
@MainActor
class ScannerViewModel: ObservableObject {
    
    @Published var scannedImages: [UIImage] = []
    @Published var isScanning = false
    @Published var showScanner = false
    @Published var selectedFilter: ImageFilter = .color
    @Published var isProcessing = false
    @Published var showingSaveDialog = false
    @Published var documentTitle = ""
    @Published var generatedPDF: PDFDocument?
    @Published var saveError: String?

    private let pdfGenerator = PDFGenerator()
    /// Folder that contains "Scans". Defaults to the app's Documents directory.
    private let baseDirectory: URL?

    init(baseDirectory: URL? = nil) {
        self.baseDirectory = baseDirectory
    }

    enum ImageFilter: String, CaseIterable {
        case color = "Color"
        case blackAndWhite = "B&W"
        case grayscale = "Grayscale"
        
        var icon: String {
            switch self {
            case .color: return "paintpalette"
            case .blackAndWhite: return "circle.lefthalf.filled"
            case .grayscale: return "circle.grid.2x2"
            }
        }
    }
    
    var canSave: Bool {
        !scannedImages.isEmpty
    }
    
    var isSupported: Bool {
        VNDocumentCameraViewController.isSupported
    }
    
    func startScanning() {
        guard isSupported else { return }
        showScanner = true
        isScanning = true
    }
    
    func handleScanComplete(images: [UIImage]) {
        scannedImages.append(contentsOf: images)
        showScanner = false
        isScanning = false
    }
    
    func handleScanCancel() {
        showScanner = false
        isScanning = false
    }
    
    func applyFilter(_ filter: ImageFilter) {
        selectedFilter = filter
        // Apply filter to all images
        // Will integrate with ImageProcessor
    }
    
    func removeImage(at index: Int) {
        guard index < scannedImages.count else { return }
        scannedImages.remove(at: index)
    }
    
    func reorderImages(from source: IndexSet, to destination: Int) {
        scannedImages.move(fromOffsets: source, toOffset: destination)
    }
    
    func clearAll() {
        scannedImages.removeAll()
        generatedPDF = nil
        documentTitle = ""
    }
    
    func generatePDF() async {
        isProcessing = true
        generatedPDF = pdfGenerator.createPDF(from: scannedImages)
        isProcessing = false
        showingSaveDialog = true
    }

    /// Writes the scanned pages to Documents/Scans/<uuid>.pdf.
    /// On failure, sets `saveError` and keeps the scanned images.
    func saveDocument() async -> ScannedDocument? {
        guard !scannedImages.isEmpty else { return nil }

        isProcessing = true
        defer { isProcessing = false }

        do {
            // Regenerate if the pages changed since generatePDF() ran.
            let pdf: PDFDocument
            if let existing = generatedPDF, existing.pageCount == scannedImages.count {
                pdf = existing
            } else if let fresh = pdfGenerator.createPDF(from: scannedImages) {
                pdf = fresh
            } else {
                throw PDFGeneratorError.invalidImage
            }

            let folder = try scansDirectory()
            let fileURL = folder.appendingPathComponent("\(UUID().uuidString).pdf")
            try pdfGenerator.savePDF(pdf, to: fileURL)

            var document = ScannedDocument(
                title: documentTitle.isEmpty ? "Scan \(Date().formatted())" : documentTitle,
                pageCount: pdf.pageCount
            )
            document.fileURL = fileURL
            document.thumbnail = ImageProcessor().resize(scannedImages[0], maxDimension: 300)

            saveError = nil
            clearAll()
            return document
        } catch {
            saveError = error.localizedDescription
            return nil
        }
    }

    private func scansDirectory() throws -> URL {
        let base = try baseDirectory ?? FileManager.default.url(
            for: .documentDirectory, in: .userDomainMask, appropriateFor: nil, create: true
        )
        let folder = base.appendingPathComponent("Scans", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder
    }
}
