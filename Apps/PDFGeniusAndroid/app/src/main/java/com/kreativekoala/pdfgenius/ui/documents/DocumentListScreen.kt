package com.kreativekoala.pdfgenius.ui.documents

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import com.kreativekoala.pdfgenius.ui.Notice
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.kreativekoala.pdfgenius.data.model.SourceTool
import com.kreativekoala.pdfgenius.ui.viewer.sharePdf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kreativekoala.pdfgenius.data.model.PdfDocument

/** Mirrors iOS DocumentListView: PDF library home screen, import via file picker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentListScreen(
    onOpen: (String) -> Unit,
    incomingPdf: Uri? = null,
    onIncomingHandled: () -> Unit = {},
    viewModel: DocumentListViewModel = hiltViewModel(),
) {
    val documents by viewModel.documents.collectAsState()
    val error by viewModel.error.collectAsState()
    val importing by viewModel.importing.collectAsState()
    val context = LocalContext.current

    // A PDF opened from another app ("Open with PDFGenius"): add it to the library and show it.
    LaunchedEffect(incomingPdf) {
        if (incomingPdf != null) {
            viewModel.importPdf(incomingPdf) { doc -> onOpen(doc.id) }
            onIncomingHandled()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri -> uri?.let(viewModel::importPdf) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Documents") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { Notice.launch(context, importLauncher, "application/pdf") }) {
                Icon(Icons.Default.Add, contentDescription = "Import PDF")
            }
        },
    ) { padding ->
        error?.let { msg ->
            AlertDialog(
                onDismissRequest = viewModel::clearError,
                confirmButton = { TextButton(onClick = viewModel::clearError) { Text("OK") } },
                text = { Text(msg) },
            )
        }
        if (importing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(padding))
        }
        if (documents.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No documents yet — tap + to import a PDF")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(documents, key = { it.id }) { doc ->
                    DocumentRow(doc, onClick = { onOpen(doc.id) }, onDelete = { viewModel.delete(doc) })
                }
            }
        }
    }
}

@Composable
private fun DocumentRow(document: PdfDocument, onClick: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    Card(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp).clickable(onClick = onClick)) {
        ListItem(
            headlineContent = { Text(document.title) },
            supportingContent = {
                val label = when (document.sourceTool) {
                    SourceTool.MERGED -> "Merged · "
                    SourceTool.SPLIT -> "Split · "
                    SourceTool.COMPRESSED -> "Compressed · "
                    else -> ""
                }
                Text("$label${document.pageCount} ${if (document.pageCount == 1) "page" else "pages"} · ${Formatter.formatShortFileSize(context, document.fileSizeBytes)}")
            },
            leadingContent = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
            trailingContent = {
                Row {
                    IconButton(onClick = { sharePdf(context, document) }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                    }
                }
            },
        )
    }
}
