import XCTest
@testable import DocumentCore

final class DocumentCoreTests: XCTestCase {
    func testExample() throws {
        // Placeholder test
        XCTAssertTrue(true)
    }

    /// Switching to B&W and back to Color must be reversible: filtering produces a
    /// desaturated copy and leaves the original (what Color shows) untouched.
    func testBlackAndWhiteFilterIsReversibleFromOriginal() throws {
        let original = UIGraphicsImageRenderer(size: CGSize(width: 4, height: 4)).image { ctx in
            UIColor.red.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 4, height: 4))
        }
        let filtered = try XCTUnwrap(ImageProcessor().applyFilter(.blackAndWhite, to: original))

        let f = try XCTUnwrap(rgb(of: filtered))
        XCTAssertEqual(f.r, f.g, accuracy: 2)
        XCTAssertEqual(f.g, f.b, accuracy: 2)

        let o = try XCTUnwrap(rgb(of: original))
        XCTAssertGreaterThan(o.r, 200)
        XCTAssertLessThan(o.g, 50)
    }

    private func rgb(of image: UIImage) -> (r: Double, g: Double, b: Double)? {
        guard let cgImage = image.cgImage else { return nil }
        var pixel = [UInt8](repeating: 0, count: 4)
        guard let context = CGContext(
            data: &pixel, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else { return nil }
        context.draw(cgImage, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        return (Double(pixel[0]), Double(pixel[1]), Double(pixel[2]))
    }
}
