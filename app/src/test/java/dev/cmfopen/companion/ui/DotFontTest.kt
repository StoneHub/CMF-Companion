package dev.cmfopen.companion.ui

import dev.cmfopen.companion.WatchManager.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

class DotFontTest {
    /** The app's dot-matrix face is the README banner's: "CMF COMPANION" must land on the same dots. */
    @Test
    fun matchesTheReadmeBanner() {
        val svg = File(System.getProperty("banner") ?: "../.github/assets/banner-dark.svg").readText()
        // The banner's letters are r=4.6 dots on a 14-unit grid whose first dot is at (55, 55).
        val banner = Regex("""<circle cx="([\d.]+)" cy="([\d.]+)" r="4\.6"""").findAll(svg).map {
            val (cx, cy) = it.destructured
            DotFont.Dot(((cx.toDouble() - 55) / 14).roundToInt(), ((cy.toDouble() - 55) / 14).roundToInt())
        }.toSet()
        assertTrue("no letter dots found in the banner", banner.size > 100)
        assertEquals(banner, DotFont.layout("CMF COMPANION").dots.toSet())
    }

    @Test
    fun glyphsAreSevenRowsAndAtMostFiveWide() {
        DotFont.glyphs.forEach { (c, rows) ->
            assertEquals("rows of '$c'", DotFont.ROWS, rows.size)
            assertTrue("width of '$c'", rows.all { it.length == rows[0].length } && rows[0].length in 1..5)
            assertTrue("'$c' uses only # and .", rows.all { row -> row.all { it == '#' || it == '.' } })
        }
    }

    @Test
    fun everyScreenTitleAndReadingHasGlyphs() {
        val titles = Tab.entries.map { it.label } + Route.entries.map { it.title } + listOf("CMF COMPANION", "0123456789%", "--", "72°", "01")
        titles.forEach { t ->
            t.forEach { c -> assertTrue("no glyph for '$c' in \"$t\"", c.uppercaseChar() in DotFont.glyphs) }
        }
    }

    @Test
    fun layoutIsCaseBlindAndSpacesGlyphsByOneColumn() {
        assertEquals(DotFont.layout("WATCH").dots, DotFont.layout("watch").dots)
        assertEquals(5, DotFont.layout("A").columns)
        assertEquals(5 + 1 + 3, DotFont.layout("AI").columns)
        assertEquals(0, DotFont.layout("").columns)
        // A character the face lacks takes a blank's width and lights nothing.
        assertEquals(3, DotFont.layout("~").columns)
        assertTrue(DotFont.layout("~").dots.isEmpty())
    }
}

class DashboardLogicTest {
    @Test
    fun temperatureConvertsOnlyForFahrenheit() {
        assertEquals(22, temperature(22, fahrenheit = false))
        assertEquals(72, temperature(22, fahrenheit = true))
        assertEquals(32, temperature(0, fahrenheit = true))
        assertEquals(-40, temperature(-40, fahrenheit = true))
    }

    /** The accent dot is solid only for a live link and blinks only while a connection is being made. */
    @Test
    fun linkDotFollowsThePhase() {
        assertEquals(Link.LIVE, linkOf(Phase.CONNECTED))
        assertEquals(setOf(Phase.CONNECTING, Phase.PAIRING, Phase.AWAITING_ACCEPT), Phase.entries.filter { linkOf(it) == Link.BUSY }.toSet())
        assertEquals(setOf(Phase.IDLE, Phase.WAITING_RETRY, Phase.NEEDS_PAIRING), Phase.entries.filter { linkOf(it) == Link.OFF }.toSet())
    }
}
