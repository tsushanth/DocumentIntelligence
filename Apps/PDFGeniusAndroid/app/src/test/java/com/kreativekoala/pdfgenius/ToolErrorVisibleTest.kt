package com.kreativekoala.pdfgenius

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A tool screen's error is drawn before its full-height empty-state box; drawn after it, the message lands off-screen and
 * the tap looks like it did nothing (found on the Pixel 9 check of 1.0.16: a damaged PDF picked in Merge showed nothing).
 */
class ToolErrorVisibleTest {
    @Test fun errorComesBeforeTheFullHeightBox() {
        val screens = File("src/main/java/com/kreativekoala/pdfgenius/tools").walk().filter { it.name.endsWith("ToolScreen.kt") }.toList()
        assertTrue(screens.size >= 5)
        screens.forEach {
            val s = it.readText()
            val err = s.indexOf("state.error?.let")
            val box = s.indexOf("Modifier.fillMaxSize(), contentAlignment")
            if (err >= 0 && box >= 0) assertTrue("${it.name}: error is drawn after the full-height box", err < box)
        }
    }
}
