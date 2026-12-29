package com.kreativekoala.pdfgenius.ui.viewer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kreativekoala.pdfgenius.data.PdfDocumentRepository
import com.kreativekoala.pdfgenius.data.model.PdfDocument
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class ViewerUiState(
    val document: PdfDocument? = null,
    val pageSizes: List<Pair<Int, Int>> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class PdfViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: PdfDocumentRepository,
) : ViewModel() {

    private val documentId: String = checkNotNull(savedStateHandle["id"])
    private val _state = MutableStateFlow(ViewerUiState())
    val state: StateFlow<ViewerUiState> = _state

    // PdfRenderer is not thread-safe: one page open at a time, guarded by this lock.
    private val lock = Mutex()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    init {
        viewModelScope.launch {
            val doc = repository.get(documentId)
            if (doc == null) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_VIEW_FAIL_MISSING)
                _state.value = ViewerUiState(error = "This document is no longer in your library.")
                return@launch
            }
            try {
                val sizes = lock.withLock {
                    withContext(Dispatchers.IO) {
                        val fd = ParcelFileDescriptor.open(File(doc.filePath), ParcelFileDescriptor.MODE_READ_ONLY)
                        val r = PdfRenderer(fd)
                        pfd = fd
                        renderer = r
                        (0 until r.pageCount).map { i -> r.openPage(i).use { it.width to it.height } }
                    }
                }
                _state.value = if (sizes.isEmpty()) {
                    // Without this the viewer would spin forever on a PDF with no pages.
                    com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_VIEW_FAIL)
                    ViewerUiState(document = doc, error = com.kreativekoala.pdfgenius.ui.Notice.PDF_HAS_NO_PAGES)
                } else {
                    ViewerUiState(document = doc, pageSizes = sizes)
                }
            } catch (e: Exception) {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_VIEW_FAIL)
                _state.value = ViewerUiState(document = doc, error = "Couldn't open this PDF.")
            }
        }
    }

    /** The page as a bitmap, or null when it can't be drawn (the page then says so instead of staying blank). */
    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? = lock.withLock {
        withContext(Dispatchers.Default) {
            val r = renderer ?: return@withContext null
            try { r.openPage(index).use { page ->
                val w = widthPx.coerceIn(1, 2000)
                val h = (w.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                    Canvas(it).drawColor(Color.WHITE)
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            } } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // A damaged page or out of memory: counted once, shown as a message on the page.
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_VIEW_FAIL)
                null
            }
        }
    }

    override fun onCleared() {
        renderer?.close()
        pfd?.close()
    }
}

fun sharePdf(context: Context, document: PdfDocument) {
    val file = File(document.filePath)
    if (!file.exists()) {
        com.kreativekoala.pdfgenius.ui.Notice.failure(context, com.kreativekoala.pdfgenius.ui.Notice.FILE_MISSING)
        return
    }
    val uri = try {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (e: IllegalArgumentException) {
        com.kreativekoala.pdfgenius.ui.Notice.failure(context, com.kreativekoala.pdfgenius.ui.Notice.SHARE_FAILED)
        return
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    com.kreativekoala.pdfgenius.feedback.FeatureEvents.record(com.kreativekoala.pdfgenius.feedback.FeatureEvents.PDF_SHARED)
    com.kreativekoala.pdfgenius.ui.Notice.startActivity(context, Intent.createChooser(send, "Share ${document.title}"), com.kreativekoala.pdfgenius.ui.Notice.SHARE_FAILED)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(onBack: () -> Unit, viewModel: PdfViewerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.document?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    state.document?.let { doc ->
                        IconButton(onClick = { sharePdf(context, doc) }) {
                            Icon(Icons.Default.Share, contentDescription = "Share")
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.error != null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(state.error!!, color = MaterialTheme.colorScheme.error)
            }
            state.pageSizes.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> BoxWithConstraints(
                Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                val widthPx = with(LocalDensity.current) { (maxWidth - 16.dp).roundToPx() }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.pageSizes.size) { index ->
                        val (w, h) = state.pageSizes[index]
                        PdfPage(viewModel, index, widthPx, w.toFloat() / h.toFloat())
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPage(viewModel: PdfViewerViewModel, index: Int, widthPx: Int, aspect: Float) {
    var bitmap by remember(index, widthPx) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(index, widthPx) { mutableStateOf(false) }
    LaunchedEffect(index, widthPx) {
        bitmap = viewModel.renderPage(index, widthPx)
        failed = bitmap == null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .aspectRatio(aspect.coerceIn(0.1f, 10f))
            .background(androidx.compose.ui.graphics.Color.White),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text(com.kreativekoala.pdfgenius.ui.Notice.PAGE_RENDER_FAILED, color = MaterialTheme.colorScheme.error)
        }
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "Page ${index + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
