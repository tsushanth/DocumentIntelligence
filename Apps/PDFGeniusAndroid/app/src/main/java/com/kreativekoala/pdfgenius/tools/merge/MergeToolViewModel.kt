package com.kreativekoala.pdfgenius.tools.merge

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

data class MergeUiState(
    val selectedFiles: List<File> = emptyList(),
    val isMerging: Boolean = false,
    val success: Boolean = false,
    val savedDocumentId: String? = null,
    val error: String? = null,
    /** Picked PDFs are being copied in. */
    val isLoadingFile: Boolean = false,
)

@HiltViewModel
class MergeToolViewModel @Inject constructor(
    private val engine: PdfToolsEngine,
    private val repository: PdfDocumentRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(MergeUiState())
    val state: StateFlow<MergeUiState> = _state.asStateFlow()

    fun addFiles(uris: List<Uri>) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingFile = true) }
            val copied = try { uris.mapNotNull { PdfFileImporter.copyUriToWorkingFile(context, it) } } finally { _state.update { it.copy(isLoadingFile = false) } }
            val failed = uris.size - copied.size
            _state.update {
                it.copy(
                    selectedFiles = it.selectedFiles + copied,
                    error = if (failed > 0) "$failed file(s) couldn't be opened. Choose PDFs that aren't password-protected." else null,
                )
            }
        }
    }

    fun removeFile(file: File) {
        _state.update { it.copy(selectedFiles = it.selectedFiles - file) }
    }

    fun merge() {
        val files = _state.value.selectedFiles
        if (files.size < 2) return
        _state.update { it.copy(isMerging = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val outDir = File(context.filesDir, "pdfs").apply { mkdirs() }
                val outFile = File(outDir, "${PdfFileImporter.outputName("Merged")}.pdf")
                val output = engine.merge(files, outFile)
                val doc = PdfDocument(
                        title = outFile.nameWithoutExtension,
                        filePath = outFile.absolutePath,
                        pageCount = PdfFileImporter.countPdfPages(outFile),
                        fileSizeBytes = outFile.length(),
                        createdAtEpochMillis = System.currentTimeMillis(),
                        sourceTool = SourceTool.MERGED,
                    )
                repository.save(doc)
                if (output.keptText) Trail.ok(Trail.MERGE, Trail.since(startedNs)) else Trail.ok(Trail.MERGE, Trail.since(startedNs), "raster_fallback")
                _state.update { it.copy(isMerging = false, success = true, savedDocumentId = doc.id) }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_MERGE, e)
                Trail.failed(Trail.MERGE, Trail.since(startedNs), e)
                _state.update { it.copy(isMerging = false, error = com.kreativekoala.pdfgenius.tools.PdfToolException.message(context, e, R.string.tool_err_merge)) }
            }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
}
