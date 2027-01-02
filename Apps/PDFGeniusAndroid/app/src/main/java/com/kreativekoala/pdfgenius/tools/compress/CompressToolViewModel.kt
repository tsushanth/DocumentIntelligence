package com.kreativekoala.pdfgenius.tools.compress

import com.kreativekoala.pdfgenius.feedback.Trail
import com.kreativekoala.pdfgenius.R

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kreativekoala.pdfgenius.data.PdfDocumentRepository
import com.kreativekoala.pdfgenius.data.model.PdfDocument
import com.kreativekoala.pdfgenius.data.model.SourceTool
import com.kreativekoala.pdfgenius.tools.PdfFileImporter
import com.kreativekoala.pdfgenius.tools.PdfToolsEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class CompressUiState(
    val sourceFile: File? = null,
    val quality: Int = 50,
    /** "Smallest file": render pages to pictures (text lost). Off by default, so text is kept. */
    val smallestFile: Boolean = false, // 1-100, matches iOS's 0.1-0.9 JPEG quality slider, scaled to Bitmap.compress's 1-100
    val isCompressing: Boolean = false,
    val result: PdfToolsEngine.CompressResult? = null,
    val outFile: File? = null,
    val success: Boolean = false,
    val savedDocumentId: String? = null,
    val error: String? = null,
    /** A picked PDF is being copied in. */
    val isLoadingFile: Boolean = false,
    /** The compressed copy is being saved to the library (a second tap is ignored while this shows). */
    val isSaving: Boolean = false,
)

@HiltViewModel
class CompressToolViewModel @Inject constructor(
    private val engine: PdfToolsEngine,
    private val repository: PdfDocumentRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(CompressUiState())
    val state: StateFlow<CompressUiState> = _state.asStateFlow()

    fun pickFile(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingFile = true, error = null) }
            val file = try { PdfFileImporter.copyUriToWorkingFile(context, uri) } finally { _state.update { it.copy(isLoadingFile = false) } }
            if (file == null) {
                _state.update { it.copy(error = "Couldn't open that file. Choose a PDF that isn't password-protected.") }
                return@launch
            }
            _state.update { it.copy(sourceFile = file, result = null) }
        }
    }

    fun setQuality(q: Int) = _state.update { it.copy(quality = q) }

    fun setSmallestFile(on: Boolean) {
        _state.value.outFile?.delete()
        _state.update { it.copy(smallestFile = on, result = null, outFile = null) }
    }

    fun resetResult() {
        _state.value.outFile?.delete()
        _state.update { it.copy(result = null, outFile = null) }
    }

    fun compress() {
        val file = _state.value.sourceFile ?: return
        _state.update { it.copy(isCompressing = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val outDir = File(context.filesDir, "tool_outputs").apply { mkdirs() }
                val outFile = File(outDir, "${file.nameWithoutExtension}_compressed.pdf")
                val result = engine.compress(file, _state.value.quality, outFile, keepText = !_state.value.smallestFile)
                if (result.keptText || _state.value.smallestFile) Trail.ok(Trail.COMPRESS, Trail.since(startedNs)) else Trail.ok(Trail.COMPRESS, Trail.since(startedNs), "raster_fallback")
                _state.update { it.copy(isCompressing = false, result = result, outFile = outFile) }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_COMPRESS, e)
                Trail.failed(Trail.COMPRESS, Trail.since(startedNs), e)
                _state.update { it.copy(isCompressing = false, error = com.kreativekoala.pdfgenius.tools.PdfToolException.message(context, e, R.string.tool_err_compress)) }
            }
        }
    }

    fun saveResult() {
        if (_state.value.isSaving) return
        val outFile = _state.value.outFile ?: run {
            _state.update { it.copy(error = "The compressed copy is gone. Tap Try Again to compress it again.", result = null) }
            return
        }
        val source = _state.value.sourceFile
        _state.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val pdfDir = File(context.filesDir, "pdfs").apply { mkdirs() }
                val name = "${PdfFileImporter.outputName("${source?.nameWithoutExtension ?: "Document"} compressed")}.pdf"
                val savedFile = File(pdfDir, name)
                withContext(Dispatchers.IO) { outFile.copyTo(savedFile, overwrite = true) }
                val doc = PdfDocument(
                        title = savedFile.nameWithoutExtension,
                        filePath = savedFile.absolutePath,
                        pageCount = PdfFileImporter.countPdfPages(savedFile),
                        fileSizeBytes = savedFile.length(),
                        createdAtEpochMillis = System.currentTimeMillis(),
                        sourceTool = SourceTool.COMPRESSED,
                    )
                repository.save(doc)
                Trail.ok(Trail.COMPRESS_SAVE, Trail.since(startedNs))
                _state.update { it.copy(isSaving = false, success = true, savedDocumentId = doc.id) }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_COMPRESS, e)
                Trail.failed(Trail.COMPRESS_SAVE, Trail.since(startedNs), e)
                _state.update { it.copy(isSaving = false, error = context.getString(R.string.tool_err_save_compressed)) }
            }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
}
