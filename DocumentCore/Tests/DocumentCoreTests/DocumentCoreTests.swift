import XCTest
import PDFKit
import UIKit
@testable import DocumentCore

final class DocumentCoreTests: XCTestCase {
    func testExample() throws {
        // Placeholder test
        XCTAssertTrue(true)
    }

    func testSavePDFWritesOnePagePerImage() throws {
        let images = [UIColor.red, .blue].map { color in
            UIGraphicsImageRenderer(size: CGSize(width: 100, height: 140)).image { ctx in
                color.setFill()
                ctx.fill(CGRect(x: 0, y: 0, width: 100, height: 140))
            }
        }
        let generator = PDFGenerator()
        let pdf = try XCTUnwrap(generator.createPDF(from: images))

        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(UUID().uuidString).pdf")
        defer { try? FileManager.default.removeItem(at: url) }
        try generator.savePDF(pdf, to: url)

        XCTAssertTrue(FileManager.default.fileExists(atPath: url.path))
        XCTAssertEqual(PDFDocument(url: url)?.pageCount, 2)
    }
}
