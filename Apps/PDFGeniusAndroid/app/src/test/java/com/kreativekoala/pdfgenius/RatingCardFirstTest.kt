package com.kreativekoala.pdfgenius

import com.kreativekoala.ratingkit.RatingPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RatingCardFirstTest {
    private val now = 1_800_000_000_000L

    @Test fun cardIsAskedOnTheFirstToolSuccessOnDayZero() {
        val state = RatingPolicy.State(firstOpenAt = now, moments = 1)
        assertEquals(RatingPolicy.Decision.Ask, RatingPolicy.decide(state, now, PDFGeniusApplication.RATING_CONFIG, RatingPolicy.Trigger.MOMENT))
    }

    @Test fun enjoyIsNeverOfferedBeforeTheCard() {
        assertFalse(EnjoyPrompt.mayOffer(cardAskedOnce = false))
        assertTrue(EnjoyPrompt.mayOffer(cardAskedOnce = true))
    }

    /** Wiring guard: every tool success feeds RatingKit, and each Enjoy placement asks RatingKit first. */
    @Test fun successesFeedTheCardAndTheCardIsAskedBeforeEnjoy() {
        val enjoy = File("src/main/java/com/kreativekoala/pdfgenius/EnjoyPrompt.kt").readText()
        assertTrue(enjoy.contains("RatingKit.recordSuccess(context)"))
        val nav = File("src/main/java/com/kreativekoala/pdfgenius/ui/nav/PDFGeniusNavHost.kt").readText()
        var from = 0
        var placements = 0
        while (true) {
            val i = nav.indexOf("EnjoyPrompt.maybeShow(", from)
            if (i < 0) break
            val ask = nav.lastIndexOf("RatingKit.askIfPending(", i)
            val prevEffect = nav.lastIndexOf("LaunchedEffect(", i)
            assertTrue("askIfPending must come before Enjoy in the same effect", ask > prevEffect)
            placements++
            from = i + 1
        }
        assertEquals(2, placements)
    }
}
