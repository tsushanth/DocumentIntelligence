package com.kreativekoala.pdfgenius.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController

/** Route constants for the per-tool full-screen flows launched from the tool grid. */
object ToolRoute {
    const val MERGE = "tool_merge"
    const val SPLIT = "tool_split"
    const val COMPRESS = "tool_compress"
    const val CONVERT = "tool_convert"
    const val PASSWORD = "tool_password"
    const val OCR = "tool_ocr"
}

/**
 * Mirrors iOS PDFToolsView's 6-tool grid (Merge, Split, Compress, Convert,
 * Password, OCR). Merge/Split/Compress/Convert/OCR are real, working
 * implementations (see com.kreativekoala.pdfgenius.tools.*); Password is a clearly
 * labeled "Coming soon" flow since it needs encryption support Android's built-in
 * PDF APIs don't provide.
 */
data class PdfTool(val label: String, val caption: String, val route: String, val icon: ImageVector)

// Every tool is free. OCR alone has a monthly free allowance (see OcrQuota); Pro lifts it.
private val TOOLS = listOf(
    PdfTool("Merge", "Combine PDFs", ToolRoute.MERGE, Icons.Default.CallMerge),
    PdfTool("Split", "Pick pages", ToolRoute.SPLIT, Icons.Default.ContentCut),
    PdfTool("Compress", "Shrink file size", ToolRoute.COMPRESS, Icons.Default.Compress),
    PdfTool("Convert", "Pages to images", ToolRoute.CONVERT, Icons.Default.Image),
    PdfTool("OCR", "Extract text", ToolRoute.OCR, Icons.Default.TextFields),
    PdfTool("Password", "Coming soon", ToolRoute.PASSWORD, Icons.Default.Lock),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PDFToolsScreen(navController: NavController) {
    Scaffold(topBar = { TopAppBar(title = { Text("Tools") }) }) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp),
        ) {
            items(TOOLS) { tool -> ToolCard(tool, onClick = {
                com.kreativekoala.pdfgenius.feedback.FeatureEvents.record("tool_opened_" + tool.route.removePrefix("tool_"))
                navController.navigate(tool.route)
            }) }
        }
    }
}

@Composable
private fun ToolCard(tool: PdfTool, onClick: () -> Unit) {
    Card(modifier = Modifier.padding(8.dp).fillMaxSize().clickable(onClick = onClick)) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(tool.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Text(tool.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            Text(tool.caption, style = MaterialTheme.typography.bodySmall)
        }
    }
}
