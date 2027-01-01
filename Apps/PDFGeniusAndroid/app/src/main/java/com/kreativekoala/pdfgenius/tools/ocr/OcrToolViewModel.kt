package com.kreativekoala.pdfgenius.tools.ocr

import com.kreativekoala.pdfgenius.feedback.Trail
import com.kreativekoala.pdfgenius.R

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kreativekoala.pdfgenius.tools.PdfFileImporter
import com.kreativekoala.pdfgenius.tools.PdfToolsEngine
import com.kreativekoala.pdfgenius.billing.BillingManager
import com.kreativekoala.pdfgenius.billing.OcrQuota
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class OcrUiState(
    val sourceFile: File? = null,
    val isExtracting: Boolean = false,
    val extractedText: String = "",
    val error: String? = null,
    /** A picked PDF is being copied in. */
    val isLoadingFile: Boolean = false,
    val showPaywall: Boolean = false,
)

@HiltViewModel
class OcrToolViewModel @Inject constructor(
    private val engine: PdfToolsEngine,
    val billing: BillingManager,
    private val quota: OcrQuota,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrUiState())
    val state: StateFlow<OcrUiState> = _state.asStateFlow()

    fun pickFile(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingFile = true, error = null) }
            val file = try { PdfFileImporter.copyUriToWorkingFile(context, uri) } finally { _state.update { it.copy(isLoadingFile = false) } }
            if (file == null) {
                _state.update { it.copy(error = "Couldn't open that file. Choose a PDF that isn't password-protected.") }
                return@launch
            }
            _state.update { it.copy(sourceFile = file, extractedText = "") }
        }
    }

    /** Free OCR extractions left this month, or null for Pro (unlimited). */
    fun freeRemaining(): Int? = if (billing.isPro.value) null else quota.remaining()

    fun extract() {
        val file = _state.value.sourceFile ?: return
        if (!billing.isPro.value && quota.remaining() <= 0) {
            _state.update { it.copy(showPaywall = true) }
            return
        }
        _state.update { it.copy(isExtracting = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val text = engine.extractText(file)
                if (!billing.isPro.value) quota.recordUse()
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordOcrResult(text)
                if (com.kreativekoala.pdfgenius.feedback.FeatureEvents.ocrFoundText(text)) Trail.ok(Trail.OCR, Trail.since(startedNs))
                else Trail.failed(Trail.OCR, Trail.since(startedNs), "no_text")
                _state.update { it.copy(isExtracting = false, extractedText = text) }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_OCR, e)
                Trail.failed(Trail.OCR, Trail.since(startedNs), e)
                _state.update { it.copy(isExtracting = false, error = context.getString(R.string.tool_err_ocr)) }
            }
        }
    }

    fun dismissPaywall() = _state.update { it.copy(showPaywall = false) }

    fun clearError() = _state.update { it.copy(error = null) }
}
