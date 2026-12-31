package com.kreativekoala.pdfgenius

import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/** PDF tool screens show our own sentence on failure, never the exception message (C3, owner-approved 2026-12-30). */
class ToolErrorTextTest {
    @Test fun toolViewModelsNeverShowTheExceptionMessage() {
        File("src/main/java/com/kreativekoala/pdfgenius/tools").walk().filter { it.name.endsWith("ToolViewModel.kt") }.forEach {
            assertFalse("${it.name} shows e.message", Regex("""error = e\.message""").containsMatchIn(it.readText()))
        }
    }
}
