package com.kreativekoala.pdfgenius.tools.split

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
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class SplitUiState(
    val sourceFile: File? = null,
    val pageCount: Int = 0,
    val selectedPages: Set<Int> = emptySet(),
    val isSplitting: Boolean = false,
    val success: Boolean = false,
    val savedDocumentId: String? = null,
    val error: String? = null,
    /** A picked PDF is being copied in. */
    val isLoadingFile: Boolean = false,
)

@HiltViewModel
class SplitToolViewModel @Inject constructor(
    private val engine: PdfToolsEngine,
    private val repository: PdfDocumentRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(SplitUiState())
    val state: StateFlow<SplitUiState> = _state.asStateFlow()

    fun pickFile(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingFile = true, error = null) }
            val file = try { PdfFileImporter.copyUriToWorkingFile(context, uri) } finally { _state.update { it.copy(isLoadingFile = false) } }
            if (file == null) {
                _state.update { it.copy(error = "Couldn't open that file. Choose a PDF that isn't password-protected.") }
                return@launch
            }
            val pageCount = PdfFileImporter.countPdfPages(file)
            _state.update { it.copy(sourceFile = file, pageCount = pageCount, selectedPages = emptySet()) }
        }
    }

    fun togglePage(index: Int) {
        _state.update {
            val newSet = if (it.selectedPages.contains(index)) it.selectedPages - index else it.selectedPages + index
            it.copy(selectedPages = newSet)
        }
    }

    fun split() {
        val file = _state.value.sourceFile ?: return
        val pages = _state.value.selectedPages
        if (pages.isEmpty()) return
        _state.update { it.copy(isSplitting = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val outDir = File(context.filesDir, "pdfs").apply { mkdirs() }
                val outFile = File(outDir, "${PdfFileImporter.outputName("Split")}.pdf")
                val output = engine.split(file, pages.toList(), outFile)
                val doc = PdfDocument(
                        title = outFile.nameWithoutExtension,
                        filePath = outFile.absolutePath,
                        pageCount = PdfFileImporter.countPdfPages(outFile),
                        fileSizeBytes = outFile.length(),
                        createdAtEpochMillis = System.currentTimeMillis(),
                        sourceTool = SourceTool.SPLIT,
                    )
                repository.save(doc)
                if (output.keptText) Trail.ok(Trail.SPLIT, Trail.since(startedNs)) else Trail.ok(Trail.SPLIT, Trail.since(startedNs), "raster_fallback")
                _state.update { it.copy(isSplitting = false, success = true, savedDocumentId = doc.id) }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_SPLIT, e)
                Trail.failed(Trail.SPLIT, Trail.since(startedNs), e)
                _state.update { it.copy(isSplitting = false, error = com.kreativekoala.pdfgenius.tools.PdfToolException.message(context, e, R.string.tool_err_split)) }
            }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
}
