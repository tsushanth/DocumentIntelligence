package com.kreativekoala.pdfgenius.ui.nav

import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kreativekoala.pdfgenius.EnjoyPrompt
import com.kreativekoala.pdfgenius.feedback.FeatureEvents
import com.kreativekoala.pdfgenius.tools.compress.CompressToolScreen
import com.kreativekoala.pdfgenius.tools.convert.ConvertToolScreen
import com.kreativekoala.pdfgenius.tools.merge.MergeToolScreen
import com.kreativekoala.pdfgenius.tools.ocr.OcrToolScreen
import com.kreativekoala.pdfgenius.tools.password.PasswordToolScreen
import com.kreativekoala.pdfgenius.tools.split.SplitToolScreen
import com.kreativekoala.pdfgenius.ui.documents.DocumentListScreen
import com.kreativekoala.pdfgenius.ui.settings.PDFSettingsScreen
import com.kreativekoala.pdfgenius.ui.viewer.PdfViewerScreen
import com.kreativekoala.pdfgenius.ui.tools.PDFToolsScreen
import com.kreativekoala.pdfgenius.ui.tools.ToolRoute
import com.kreativekoala.ratingkit.RatingKit
import com.kreativekoala.update.InAppUpdate
import kotlinx.coroutines.delay

/** Mirrors iOS PDFContentView's 3-tab TabView (Documents / Tools / Settings). */
private sealed class Tab(val route: String, val label: String) {
    data object Documents : Tab("documents", "Documents")
    data object Tools : Tab("tools", "Tools")
    data object Settings : Tab("settings", "Settings")
}

private val TABS = listOf(Tab.Documents, Tab.Tools, Tab.Settings)

@Composable
fun PDFGeniusNavHost(incomingPdf: Uri? = null, onIncomingHandled: () -> Unit = {}) {
    val navController = rememberNavController()
    // After a tool saves a new PDF, show it in place of the tool screen.
    val appContext = LocalContext.current.applicationContext
    fun openSaved(id: String, toolRoute: String) {
        // A tool saved a new PDF: a success for Google's review card (asked once that PDF is on screen) and for "Enjoying PDFGenius?".
        EnjoyPrompt.recordToolSuccess(appContext, offerInViewer = true)
        FeatureEvents.record("tool_finished_" + toolRoute.removePrefix("tool_"))
        navController.navigate("viewer/$id") { popUpTo(toolRoute) { inclusive = true } }
    }

    Scaffold(
        // Each screen's own Scaffold/TopAppBar handles the status bar inset; the outer
        // one only needs to leave room for the bottom bar.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                val currentEntry by navController.currentBackStackEntryAsState()
                val currentDestination = currentEntry?.destination

                TABS.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                // Always land on the tab's root screen, not a tool or viewer left open.
                                popUpTo(navController.graph.findStartDestination().id)
                                launchSingleTop = true
                            }
                        },
                        icon = {
                            Icon(
                                when (tab) {
                                    Tab.Documents -> Icons.Default.Description
                                    Tab.Tools -> Icons.Default.Handyman
                                    Tab.Settings -> Icons.Default.Settings
                                },
                                contentDescription = tab.label,
                            )
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Documents.route,
            modifier = Modifier.padding(padding).consumeWindowInsets(WindowInsets.navigationBars),
        ) {
            composable(Tab.Documents.route) {
                val activity = LocalContext.current as? Activity
                LaunchedEffect(Unit) {
                    delay(1500)
                    // Google's review card first, if a tool success is waiting (e.g. a convert); WhatsNew and Enjoy stay away after an ask.
                    activity?.let { RatingKit.askIfPending(it) }
                    // Play's update dialog after a finished tool, otherwise WhatsNew's card (RatingKit-Android :update shows it).
                    (activity as? androidx.activity.ComponentActivity)?.let { InAppUpdate.onHomeResumed(it) }
                    // Fix notice card, after the other prompts; never in a session where one of them showed (the kit enforces it).
                    activity?.let { com.kreativekoala.notices.Notices.maybeShow(it) }
                    // "Enjoying PDFGenius?" on the document list, after the WhatsNew moment (never both in one session).
                    delay(EnjoyPrompt.SHOW_DELAY_MS)
                    activity?.let { EnjoyPrompt.maybeShow(it, EnjoyPrompt.PLACEMENT_DOCUMENTS) }
                }
                // Leaving home cancels this visit's pending WhatsNew card / Play prompt, so neither lands on the next screen.
                androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.kreativekoala.update.InAppUpdate.onHomeLeft() } }
                DocumentListScreen(
                    onOpen = { id -> navController.navigate("viewer/$id") },
                    incomingPdf = incomingPdf,
                    onIncomingHandled = onIncomingHandled,
                )
            }
            composable("viewer/{id}") {
                val activity = LocalContext.current as? Activity
                LaunchedEffect(Unit) {
                    FeatureEvents.record(FeatureEvents.PDF_VIEWED)
                    // Only when this viewer shows a PDF a tool just saved, never for a document opened from the list.
                    if (!EnjoyPrompt.takeViewerOffer()) return@LaunchedEffect
                    delay(1500)
                    // Google's review card before Enjoying?: in a session where RatingKit asks, Enjoy does not show.
                    activity?.let { RatingKit.askIfPending(it) }
                    delay(EnjoyPrompt.SHOW_DELAY_MS)
                    activity?.let { EnjoyPrompt.maybeShow(it, EnjoyPrompt.PLACEMENT_AFTER_TOOL_SAVE) }
                }
                PdfViewerScreen(onBack = { navController.popBackStack() })
            }
            composable(Tab.Tools.route) { PDFToolsScreen(navController) }
            composable(Tab.Settings.route) { PDFSettingsScreen() }

            // Full-screen tool flows, mirroring iOS presenting each tool as a sheet.
            composable(ToolRoute.MERGE) {
                MergeToolScreen(onDone = { navController.popBackStack() }, onSaved = { id -> openSaved(id, ToolRoute.MERGE) })
            }
            composable(ToolRoute.SPLIT) {
                SplitToolScreen(onDone = { navController.popBackStack() }, onSaved = { id -> openSaved(id, ToolRoute.SPLIT) })
            }
            composable(ToolRoute.COMPRESS) {
                CompressToolScreen(onDone = { navController.popBackStack() }, onSaved = { id -> openSaved(id, ToolRoute.COMPRESS) })
            }
            composable(ToolRoute.CONVERT) {
                ConvertToolScreen(
                    onDone = { navController.popBackStack() },
                    onConverted = {
                        EnjoyPrompt.recordToolSuccess(appContext, offerInViewer = false)
                        FeatureEvents.record(FeatureEvents.TOOL_FINISHED_CONVERT)
                    },
                )
            }
            composable(ToolRoute.PASSWORD) { PasswordToolScreen(onDone = { navController.popBackStack() }) }
            composable(ToolRoute.OCR) {
                val activity = LocalContext.current as? Activity
                var extracted by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
                LaunchedEffect(extracted) {
                    // Only once OCR has produced text, on the result screen (never while it works or over the paywall).
                    if (extracted == 0) return@LaunchedEffect
                    FeatureEvents.record(FeatureEvents.TOOL_FINISHED_OCR)
                    delay(1500)
                    // Google's review card before Enjoying?: in a session where RatingKit asks, Enjoy does not show.
                    activity?.let { RatingKit.askIfPending(it) }
                    delay(EnjoyPrompt.SHOW_DELAY_MS)
                    activity?.let { EnjoyPrompt.maybeShow(it, EnjoyPrompt.PLACEMENT_AFTER_OCR) }
                }
                OcrToolScreen(
                    onDone = { navController.popBackStack() },
                    onExtracted = { EnjoyPrompt.recordOcrSuccess(appContext); extracted++ },
                )
            }
        }
    }
}
