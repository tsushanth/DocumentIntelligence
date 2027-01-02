package com.kreativekoala.pdfgenius.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.io.IOException
import java.util.IdentityHashMap

/**
 * Merge, split and compress that keep each page's own content (text, vector graphics, fonts, links) by copying
 * page objects with PDFBox instead of rendering pages to pictures. Text stays selectable and searchable.
 *
 * Every function throws on a file PDFBox cannot read; [PdfToolsEngine] decides what to do then (a clear message for a
 * password, the old picture path for a file PDFBox cannot parse). The output file is deleted on any failure.
 */
object TextPdf {

    /** Up to 48 MB of a document in memory, the rest in temp files under java.io.tmpdir (the app's cache dir). */
    private fun memory(): MemoryUsageSetting = MemoryUsageSetting.setupMixed(48L * 1024 * 1024)

    private fun load(file: File): PDDocument = PDDocument.load(file, "", memory())

    /** A loaded document that was encrypted with only an owner password must drop that to be saved as a new file. */
    private fun PDDocument.readyToSave(): PDDocument = apply { if (isEncrypted) isAllSecurityToBeRemoved = true }

    private inline fun writing(outFile: File, block: () -> Unit) {
        try {
            block()
            if (!outFile.exists() || outFile.length() == 0L) throw IOException("empty output")
        } catch (t: Throwable) {
            outFile.delete()
            throw t
        }
    }

    /** All pages of [sources], in order, into [outFile]. */
    fun merge(sources: List<File>, outFile: File) = writing(outFile) {
        val docs = ArrayList<PDDocument>(sources.size)
        try {
            PDDocument(memory()).use { dest ->
                val merger = PDFMergerUtility()
                for (f in sources) {
                    val src = load(f).readyToSave()
                    docs += src
                    merger.appendDocument(dest, src)
                }
                if (dest.numberOfPages == 0) throw IOException("no pages")
                dest.save(outFile)
            }
        } finally {
            docs.forEach { runCatching { it.close() } }
        }
    }

    /** The zero-based [pageIndices] of [source], in document order, into [outFile]. */
    fun split(source: File, pageIndices: Collection<Int>, outFile: File) = writing(outFile) {
        val wanted = pageIndices.toSet()
        load(source).readyToSave().use { src ->
            // Splitter copies each page with its inherited resources and drops links to pages left behind, so the new
            // file does not drag the whole source along. We keep one output document and skip unwanted pages.
            val splitter = object : Splitter() {
                private var index = -1
                override fun splitAtPage(pageNumber: Int) = false
                override fun processPage(page: PDPage) {
                    index++
                    if (index in wanted) super.processPage(page)
                }
            }
            splitter.setMemoryUsageSetting(memory())
            val parts = splitter.split(src)
            try {
                val out = parts.firstOrNull() ?: throw IOException("no pages")
                if (out.numberOfPages == 0) throw IOException("no pages")
                out.save(outFile)
            } finally {
                parts.forEach { runCatching { it.close() } }
            }
        }
    }

    /**
     * Compress without touching text: large embedded photos are scaled down and re-saved as JPEG at [quality] (1-100),
     * uncompressed streams get Flate compression, and objects nothing points to are left out when saving.
     * An image is only replaced when the new copy is smaller.
     */
    fun compressKeepingText(source: File, quality: Int, outFile: File) = writing(outFile) {
        val q = quality.coerceIn(1, 100)
        // Longest side an embedded image may keep: 1150 px at quality 10, 1750 at 50, 2350 at 90.
        val maxSide = 1000 + q * 15
        load(source).readyToSave().use { doc ->
            val replaced = IdentityHashMap<COSStream, PDImageXObject?>()
            val visitedForms = IdentityHashMap<COSStream, Boolean>()
            for (page in doc.pages) {
                page.resources?.let { shrinkImages(doc, it, q, maxSide, replaced, visitedForms) }
            }
            flateUncompressedStreams(doc)
            doc.save(outFile)
        }
    }

    private fun shrinkImages(
        doc: PDDocument,
        res: PDResources,
        quality: Int,
        maxSide: Int,
        replaced: IdentityHashMap<COSStream, PDImageXObject?>,
        visitedForms: IdentityHashMap<COSStream, Boolean>,
    ) {
        for (name in res.xObjectNames.toList()) {
            val xo = try { res.getXObject(name) } catch (_: IOException) { null } ?: continue
            when (xo) {
                is PDFormXObject -> {
                    if (visitedForms.put(xo.cosObject, true) == null) {
                        xo.resources?.let { shrinkImages(doc, it, quality, maxSide, replaced, visitedForms) }
                    }
                }
                is PDImageXObject -> {
                    val key = xo.cosObject
                    val newImage = if (replaced.containsKey(key)) replaced[key] else smaller(doc, xo, quality, maxSide).also { replaced[key] = it }
                    if (newImage != null) res.put(name, newImage)
                }
            }
        }
    }

    /**
     * The image's colour model when we can decode it faithfully: 3 (RGB) or 1 (gray), else null. PDFBox-Android maps every
     * colour space it does not support (CMYK, ICC, Indexed, Lab, ...) to RGB without saying so, so read the raw entry here.
     */
    private fun components(img: PDImageXObject): Int? {
        val cs = img.cosObject.getDictionaryObject(COSName.COLORSPACE)
        return when {
            cs == COSName.DEVICERGB -> 3
            cs == COSName.DEVICEGRAY -> 1
            cs is COSArray && cs.size() == 2 && cs.getObject(0) == COSName.ICCBASED -> {
                val n = (cs.getObject(1) as? COSStream)?.getInt(COSName.N, -1) ?: -1
                if (n == 1 || n == 3) n else null
            }
            else -> null
        }
    }

    /** The image's only filter, or null when it has none or several. */
    private fun soleFilter(cos: COSStream): COSName? = when (val f = cos.filters) {
        is COSName -> f
        is COSArray -> if (f.size() == 1) f.getObject(0) as? COSName else null
        else -> null
    }

    /** A smaller JPEG copy of [img], or null when it should stay as it is. */
    private fun smaller(doc: PDDocument, img: PDImageXObject, quality: Int, maxSide: Int): PDImageXObject? {
        try {
            val cos = img.cosObject
            if (img.isStencil || img.bitsPerComponent != 8) return null
            // Masks, transparency and decode tweaks would be lost in a JPEG; leave those images alone.
            if (cos.containsKey(COSName.SMASK) || cos.containsKey(COSName.MASK) || cos.containsKey(COSName.DECODE)) return null
            components(img) ?: return null
            val w = img.width
            val h = img.height
            if (w <= 0 || h <= 0 || w.toLong() * h < 40_000) return null // small images are not worth it
            val oldLength = cos.length
            val longSide = maxOf(w, h)
            val filter = soleFilter(cos)
            var bmp: Bitmap = when {
                filter == COSName.DCT_DECODE -> {
                    // A JPEG already: decode the original bytes ourselves, at a power-of-two sample size.
                    var sample = 1
                    while (longSide / (sample * 2) >= maxSide) sample *= 2
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    cos.createRawInputStream().use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
                }
                // PDFBox decodes raw samples itself; it reads ICC-based ones as RGB, so only plain RGB / gray go this way.
                (filter == COSName.FLATE_DECODE || filter == null) &&
                    cos.getDictionaryObject(COSName.COLORSPACE).let { it == COSName.DEVICERGB || it == COSName.DEVICEGRAY } ->
                    img.getImage(null, maxOf(1, longSide / maxSide)) ?: return null
                else -> return null // JPEG 2000, CCITT, JBIG2, LZW...: leave as is
            }
            try {
                val bl = maxOf(bmp.width, bmp.height)
                if (bl > maxSide) {
                    val s = maxSide.toFloat() / bl
                    val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
                    if (scaled !== bmp) { bmp.recycle(); bmp = scaled }
                }
                if (bmp.hasAlpha()) bmp.setHasAlpha(false) // opaque image: no soft mask in the JPEG copy
                // JPEGFactory always writes RGB; a gray original only changes if that still comes out smaller.
                val jpeg = JPEGFactory.createFromImage(doc, bmp, quality / 100f)
                return if (jpeg.cosObject.length in 1 until oldLength) jpeg else null
            } finally {
                bmp.recycle()
            }
        } catch (_: IOException) {
            return null
        } catch (_: RuntimeException) {
            return null
        } catch (_: OutOfMemoryError) {
            return null
        }
    }

    /** Lossless: streams stored with no filter at all get Flate compression. */
    private fun flateUncompressedStreams(doc: PDDocument) {
        for (obj in doc.document.objects) {
            val s = obj.getObject() as? COSStream ?: continue
            if (s.filters != null) continue
            if (COSName.METADATA == s.getCOSName(COSName.TYPE)) continue
            if (s.length < 512) continue
            try {
                val data = s.createInputStream().use { it.readBytes() }
                s.createOutputStream(COSName.FLATE_DECODE).use { it.write(data) }
            } catch (_: IOException) {
                // leave this stream as it was
            }
        }
    }
}
