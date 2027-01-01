package com.kreativekoala.pdfgenius.tools.convert

import com.kreativekoala.pdfgenius.feedback.Trail
import com.kreativekoala.pdfgenius.R

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

data class ConvertUiState(
    val sourceFile: File? = null,
    val isConverting: Boolean = false,
    val convertedImages: List<File> = emptyList(),
    val selectedIndices: Set<Int> = emptySet(),
    val savedCount: Int = 0,
    val success: Boolean = false,
    val error: String? = null,
    /** A picked PDF is being copied in. */
    val isLoadingFile: Boolean = false,
    /** Selected images are being written to the gallery. */
    val isSaving: Boolean = false,
)

@HiltViewModel
class ConvertToolViewModel @Inject constructor(
    private val engine: PdfToolsEngine,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(ConvertUiState())
    val state: StateFlow<ConvertUiState> = _state.asStateFlow()

    fun pickFile(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingFile = true, error = null) }
            val file = try { PdfFileImporter.copyUriToWorkingFile(context, uri) } finally { _state.update { it.copy(isLoadingFile = false) } }
            if (file == null) {
                _state.update { it.copy(error = "Couldn't open that file. Choose a PDF that isn't password-protected.") }
                return@launch
            }
            _state.update { it.copy(sourceFile = file, convertedImages = emptyList()) }
        }
    }

    fun convert() {
        val file = _state.value.sourceFile ?: return
        _state.update { it.copy(isConverting = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val outDir = File(context.cacheDir, "converted_images")
                val images = engine.convertToImages(file, outDir)
                if (images.isEmpty()) com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_CONVERT)
                if (images.isEmpty()) Trail.failed(Trail.CONVERT, Trail.since(startedNs), "no_pages") else Trail.ok(Trail.CONVERT, Trail.since(startedNs))
                _state.update {
                    it.copy(
                        isConverting = false, convertedImages = images, selectedIndices = images.indices.toSet(),
                        error = convertResultError(images.size),
                    )
                }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_CONVERT, e)
                Trail.failed(Trail.CONVERT, Trail.since(startedNs), e)
                _state.update { it.copy(isConverting = false, error = context.getString(R.string.tool_err_convert)) }
            }
        }
    }

    fun toggleSelected(index: Int) {
        _state.update {
            val newSet = if (it.selectedIndices.contains(index)) it.selectedIndices - index else it.selectedIndices + index
            it.copy(selectedIndices = newSet)
        }
    }

    fun selectAll() = _state.update { it.copy(selectedIndices = it.convertedImages.indices.toSet()) }
    fun deselectAll() = _state.update { it.copy(selectedIndices = emptySet()) }

    /**
     * Saves the selected PNGs to the public Pictures/PDFGenius gallery collection via
     * MediaStore -- no storage permission needed on API 29+ (this app's minSdk is 26,
     * so on 26-28 we fall back to the app's own external files dir, which needs no
     * permission but isn't gallery-visible; that's a real Android platform constraint,
     * not a shortcut).
     */
    fun saveSelected() {
        val images = _state.value.selectedIndices.sorted().mapNotNull { _state.value.convertedImages.getOrNull(it) }
        if (images.isEmpty() || _state.value.isSaving) return
        _state.update { it.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            val startedNs = System.nanoTime()
            try {
                val saved = withContext(Dispatchers.IO) { saveToGallery(images) }
                if (saved == 0) com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_CONVERT)
                if (saved == 0) Trail.failed(Trail.CONVERT_SAVE, Trail.since(startedNs), "none_saved") else Trail.ok(Trail.CONVERT_SAVE, Trail.since(startedNs))
                _state.update { it.copy(isSaving = false, savedCount = saved, success = saved > 0, error = saveResultError(saved)) }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.recordFailure(com.kreativekoala.pdfgenius.feedback.FeatureEvents.TOOL_FAILED_CONVERT, e)
                Trail.failed(Trail.CONVERT_SAVE, Trail.since(startedNs), e)
                _state.update { it.copy(isSaving = false, error = context.getString(R.string.tool_err_save_images)) }
            }
        }
    }

    private fun saveToGallery(images: List<File>): Int {
        var saved = 0
        for (img in images) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, img.name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PDFGenius")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                uri?.let {
                    context.contentResolver.openOutputStream(it)?.use { out -> img.inputStream().use { input -> input.copyTo(out) } }
                    saved++
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.apply { mkdirs() }
                if (dir != null) {
                    img.copyTo(File(dir, img.name), overwrite = true)
                    saved++
                }
            }
        }
        return saved
    }

    fun clearError() = _state.update { it.copy(error = null) }
}

/** The message for a convert that produced [pageCount] images: an empty result must not look like nothing happened. */
internal fun convertResultError(pageCount: Int): String? =
    if (pageCount == 0) com.kreativekoala.pdfgenius.ui.Notice.NO_PAGES_CONVERTED else null

/** The message after saving to the gallery wrote [saved] images: zero is a failure, not a silent stay on the screen. */
internal fun saveResultError(saved: Int): String? =
    if (saved == 0) com.kreativekoala.pdfgenius.ui.Notice.NOTHING_SAVED else null

/** Confirmation after [saved] images were written; Android 9 and older keep them in the app's own Pictures folder. */
internal fun savedMessage(saved: Int, sdk: Int): String {
    val what = if (saved == 1) "1 image" else "$saved images"
    return if (sdk >= 29) "Saved $what to Pictures/PDFGenius" else "Saved $what to PDFGenius's Pictures folder"
}
