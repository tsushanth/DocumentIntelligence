import XCTest
import UIKit
@testable import DocumentCore

final class TextRecognizerPDFTests: XCTestCase {

    /// Builds a small in-memory fixture PDF with one line of large text per page.
    private func makeFixturePDF(pages: [String]) throws -> CGPDFDocument {
        let bounds = CGRect(x: 0, y: 0, width: 612, height: 792)
        let data = UIGraphicsPDFRenderer(bounds: bounds).pdfData { context in
            for text in pages {
                context.beginPage()
                (text as NSString).draw(
                    at: CGPoint(x: 72, y: 72),
                    withAttributes: [.font: UIFont.boldSystemFont(ofSize: 48)]
                )
            }
        }
        let provider = try XCTUnwrap(CGDataProvider(data: data as CFData))
        return try XCTUnwrap(CGPDFDocument(provider))
    }

    @MainActor
    func testRecognizesTextOnEveryPageAndReportsProgress() async throws {
        let pdf = try makeFixturePDF(pages: ["INVOICE 4821", "TOTAL 99"])
        var progressCalls: [String] = []

        let text = try await TextRecognizer().recognizeText(in: pdf) { page, pageCount in
            progressCalls.append("\(page)/\(pageCount)")
        }

        XCTAssertTrue(text.contains("INVOICE"), "OCR text was: \(text)")
        XCTAssertTrue(text.contains("4821"), "OCR text was: \(text)")
        XCTAssertTrue(text.contains("TOTAL"), "OCR text was: \(text)")
        XCTAssertEqual(progressCalls, ["1/2", "2/2"])
    }

    func testBlankPageYieldsEmptyText() async throws {
        let pdf = try makeFixturePDF(pages: [""])

        let text = try await TextRecognizer().recognizeText(in: pdf)

        XCTAssertEqual(text, "")
    }
}
