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
    
    /// Unfiltered scans, kept index-aligned with `scannedImages` so filters can be reversed.
    private var originalImages: [UIImage] = []
    private var filterTask: Task<Void, Never>?

    func handleScanComplete(images: [UIImage]) {
        originalImages.append(contentsOf: images)
        scannedImages.append(contentsOf: images)
        showScanner = false
        isScanning = false
        if selectedFilter != .color || filterTask != nil { refilter() }
    }

    func handleScanCancel() {
        showScanner = false
        isScanning = false
    }

    func applyFilter(_ filter: ImageFilter) {
        guard filter != selectedFilter else { return }
        selectedFilter = filter
        refilter()
    }

    /// Re-renders `scannedImages` from `originalImages` using the selected filter.
    private func refilter() {
        filterTask?.cancel()
        filterTask = nil
        let originals = originalImages
        let filterType: ImageProcessor.FilterType
        switch selectedFilter {
        case .color:
            // Color shows the original scan, never a re-filtered copy.
            scannedImages = originals
            isProcessing = false
            return
        case .blackAndWhite: filterType = .blackAndWhite
        case .grayscale: filterType = .grayscale
        }
        isProcessing = true
        filterTask = Task { [weak self] in
            let filtered = await Task.detached(priority: .userInitiated) {
                let processor = ImageProcessor()
                return originals.map { processor.applyFilter(filterType, to: $0) ?? $0 }
            }.value
            guard let self, !Task.isCancelled else { return }
            self.scannedImages = filtered
            self.isProcessing = false
            self.filterTask = nil
        }
    }

    func removeImage(at index: Int) {
        guard index < originalImages.count, index < scannedImages.count else { return }
        originalImages.remove(at: index)
        scannedImages.remove(at: index)
        if filterTask != nil { refilter() }
    }

    func reorderImages(from source: IndexSet, to destination: Int) {
        originalImages.move(fromOffsets: source, toOffset: destination)
        scannedImages.move(fromOffsets: source, toOffset: destination)
        if filterTask != nil { refilter() }
    }

    func clearAll() {
        filterTask?.cancel()
        filterTask = nil
        isProcessing = false
        originalImages.removeAll()
        scannedImages.removeAll()
        generatedPDF = nil
        documentTitle = ""
    }
    
    func generatePDF() async {
        isProcessing = true
        
        // Generate PDF from images
        // Will integrate with PDFGenerator
        
        isProcessing = false
        showingSaveDialog = true
    }
    
    func saveDocument() async -> ScannedDocument? {
        guard !scannedImages.isEmpty else { return nil }
        
        isProcessing = true
        defer { isProcessing = false }
        
        // Create and save document
        // Will integrate with DocumentStore
        
        let document = ScannedDocument(
            title: documentTitle.isEmpty ? "Scan \(Date().formatted())" : documentTitle,
            pageCount: scannedImages.count
        )
        
        clearAll()
        return document
    }
}
