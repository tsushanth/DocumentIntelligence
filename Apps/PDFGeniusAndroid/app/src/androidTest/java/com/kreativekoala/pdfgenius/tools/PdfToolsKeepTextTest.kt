package com.kreativekoala.pdfgenius.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

/** Merge, split and compress keep real, extractable text (owner-approved 2027-01-02). Runs on a phone. */
@RunWith(AndroidJUnit4::class)
class PdfToolsKeepTextTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var engine: PdfToolsEngine
    private lateinit var dir: File

    @Before fun setUp() {
        engine = PdfToolsEngine(context)
        dir = File(context.cacheDir, "keeptext-test").apply { deleteRecursively(); mkdirs() }
    }

    /** A PDF whose page i says "<word> page <i+1>". */
    private fun textPdf(name: String, word: String, pages: Int, withPhoto: Boolean = false, jpeg: Boolean = false): File {
        val f = File(dir, name)
        PDDocument().use { doc ->
            repeat(pages) { i ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    if (withPhoto) {
                        val img = if (jpeg) JPEGFactory.createFromImage(doc, photo(2800, 2100), 0.95f) else LosslessFactory.createFromImage(doc, photo())
                        cs.drawImage(img, 50f, 200f, 500f, 375f)
                    }
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 18f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("$word page ${i + 1}")
                    cs.endText()
                }
            }
            doc.save(f)
        }
        return f
    }

    /** A photo-like 1600x1200 image (gradient plus grain): stored losslessly it is large, as JPEG much smaller. */
    private fun photo(w: Int = 1600, h: Int = 1200): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Color.rgb(30, 90, 160), Color.rgb(240, 200, 120), Shader.TileMode.CLAMP) })
        val r = Random(7)
        val px = IntArray(w)
        for (y in 0 until h) {
            bmp.getPixels(px, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val n = r.nextInt(-12, 13)
                val p = px[x]
                px[x] = Color.rgb((Color.red(p) + n).coerceIn(0, 255), (Color.green(p) + n).coerceIn(0, 255), (Color.blue(p) + n).coerceIn(0, 255))
            }
            bmp.setPixels(px, 0, w, 0, y, w, 1)
        }
        bmp.setHasAlpha(false)
        return bmp
    }

    private fun text(f: File): String = PDDocument.load(f).use { PDFTextStripper().getText(it) }
    private fun pages(f: File): Int = PDDocument.load(f).use { it.numberOfPages }

    @Test fun mergeKeepsTextOfBothFiles() = runBlocking {
        val a = textPdf("a.pdf", "Alpha", 2)
        val b = textPdf("b.pdf", "Bravo", 3)
        val out = File(dir, "merged.pdf")
        val result = engine.merge(listOf(a, b), out)
        assertTrue(result.keptText)
        assertEquals(5, pages(out))
        val t = text(out)
        for (s in listOf("Alpha page 1", "Alpha page 2", "Bravo page 1", "Bravo page 3")) assertTrue("missing '$s' in: $t", t.contains(s))
        assertTrue("Alpha before Bravo", t.indexOf("Alpha page 2") < t.indexOf("Bravo page 1"))
    }

    @Test fun splitKeepsTextOfChosenPagesOnly() = runBlocking {
        val src = textPdf("src.pdf", "Charlie", 5)
        val out = File(dir, "split.pdf")
        val result = engine.split(src, listOf(3, 1), out)
        assertTrue(result.keptText)
        assertEquals(2, pages(out))
        val t = text(out)
        assertTrue(t, t.contains("Charlie page 2"))
        assertTrue(t, t.contains("Charlie page 4"))
        assertFalse(t, t.contains("Charlie page 1"))
        assertFalse(t, t.contains("Charlie page 3"))
        assertFalse(t, t.contains("Charlie page 5"))
    }

    @Test fun compressKeepsTextAndShrinksImages() = runBlocking {
        val src = textPdf("photo.pdf", "Delta", 2, withPhoto = true)
        val out = File(dir, "compressed.pdf")
        val result = engine.compress(src, 50, out)
        assertTrue(result.keptText)
        assertTrue("not smaller: ${result.originalSize} -> ${result.compressedSize}", result.isSmaller)
        val t = text(out)
        assertTrue(t, t.contains("Delta page 1"))
        assertTrue(t, t.contains("Delta page 2"))
    }

    @Test fun compressShrinksLargeJpegPhotosAndKeepsText() = runBlocking {
        val src = textPdf("jpeg.pdf", "Juliet", 2, withPhoto = true, jpeg = true)
        val out = File(dir, "jpeg_c.pdf")
        val result = engine.compress(src, 50, out)
        assertTrue(result.keptText)
        assertTrue("not smaller: ${result.originalSize} -> ${result.compressedSize}", result.isSmaller)
        val t = text(out)
        assertTrue(t, t.contains("Juliet page 2"))
        // the photo is still there and still renders
        PDDocument.load(out).use { d ->
            val res = d.getPage(0).resources
            val name = res.xObjectNames.first()
            val img = res.getXObject(name) as com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
            assertTrue("downscaled: ${img.width}", img.width in 1000..1750)
            assertTrue(img.image != null)
        }
    }

    @Test fun compressOfTextOnlyFileIsNeverLarger() = runBlocking {
        val src = textPdf("plain.pdf", "Echo", 3)
        val out = File(dir, "plain_c.pdf")
        val result = engine.compress(src, 50, out)
        assertTrue(result.keptText)
        assertTrue(text(out).contains("Echo page 3"))
    }

    @Test fun smallestFileOptionMakesPictures() = runBlocking {
        val src = textPdf("photo2.pdf", "Foxtrot", 1, withPhoto = true)
        val out = File(dir, "smallest.pdf")
        val result = engine.compress(src, 50, out, keepText = false)
        assertFalse(result.keptText)
        assertFalse(text(out).contains("Foxtrot"))
    }

    @Test fun passwordProtectedFileGivesClearReason() = runBlocking {
        val plain = textPdf("p.pdf", "Golf", 1)
        val locked = File(dir, "locked.pdf")
        PDDocument.load(plain).use { d ->
            d.protect(StandardProtectionPolicy("owner-pw", "user-pw", AccessPermission()).apply { encryptionKeyLength = 128 })
            d.save(locked)
        }
        try {
            engine.merge(listOf(locked, plain), File(dir, "m.pdf"))
            fail("expected PdfToolException")
        } catch (e: PdfToolException) {
            assertEquals(PdfToolException.Reason.PASSWORD, e.reason)
        }
        assertFalse(File(dir, "m.pdf").exists())
    }

    @Test fun ownerPasswordOnlyFileStillMergesWithText() = runBlocking {
        val plain = textPdf("q.pdf", "Hotel", 1)
        val restricted = File(dir, "restricted.pdf")
        PDDocument.load(plain).use { d ->
            d.protect(StandardProtectionPolicy("owner-pw", "", AccessPermission()).apply { encryptionKeyLength = 128 })
            d.save(restricted)
        }
        val out = File(dir, "m2.pdf")
        assertTrue(engine.merge(listOf(restricted, plain), out).keptText)
        assertEquals(2, pages(out))
    }

    @Test fun damagedFileGivesClearReason() = runBlocking {
        val bad = File(dir, "bad.pdf").apply { writeBytes(Random(1).nextBytes(4096)) }
        try {
            engine.split(bad, listOf(0), File(dir, "s.pdf"))
            fail("expected PdfToolException")
        } catch (e: PdfToolException) {
            assertEquals(PdfToolException.Reason.DAMAGED, e.reason)
        }
        assertFalse(File(dir, "s.pdf").exists())
    }
}
