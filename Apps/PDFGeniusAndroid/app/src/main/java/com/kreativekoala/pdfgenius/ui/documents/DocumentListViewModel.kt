package com.kreativekoala.pdfgenius.ui.documents

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kreativekoala.pdfgenius.data.PdfDocumentRepository
import com.kreativekoala.pdfgenius.data.model.PdfDocument
import com.kreativekoala.pdfgenius.data.model.SourceTool
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.kreativekoala.pdfgenius.tools.PdfFileImporter
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * Mirrors iOS `PDFDocumentListViewModel`: on import, copy the picked file into
 * app-private storage (here: filesDir/pdfs/) so it survives after the picker's
 * Uri permission grant ends, matching iOS's copy-into-Documents/PDFs approach.
 */
@HiltViewModel
class DocumentListViewModel @Inject constructor(
    private val repository: PdfDocumentRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val documents: StateFlow<List<PdfDocument>> = repository.observeDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun clearError() { _error.value = null }

    /** True while a picked PDF is being copied in, so the screen shows progress instead of nothing. */
    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    /** Copies the picked PDF into the library; calls [onImported] with the new row. */
    fun importPdf(uri: Uri, onImported: (PdfDocument) -> Unit = {}) {
        viewModelScope.launch {
            _importing.value = true
            val file = try {
                PdfFileImporter.copyUriToWorkingFile(context, uri, subDir = "pdfs")
            } finally {
                _importing.value = false
            }
            if (file == null) {
                _error.value = "Couldn't open that file. Choose a PDF that isn't password-protected."
                return@launch
            }
            val doc = PdfDocument(
                title = file.nameWithoutExtension,
                filePath = file.absolutePath,
                pageCount = PdfFileImporter.countPdfPages(file),
                fileSizeBytes = file.length(),
                createdAtEpochMillis = System.currentTimeMillis(),
                sourceTool = SourceTool.IMPORTED,
            )
            repository.save(doc)
            com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_IMPORTED)
            onImported(doc)
        }
    }

    fun delete(document: PdfDocument) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { File(document.filePath).delete() }
            repository.delete(document)
        }
    }
}
