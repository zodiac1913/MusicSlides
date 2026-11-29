package com.lyricslides.service

import org.junit.jupiter.api.Test
import java.awt.Font
import java.awt.image.BufferedImage
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SlideTextLayoutTest {
    @Test
    fun `groups at most five source lines without changing their order or wording`() {
        val sourceLines = (1..12).map { "Lyric line $it" }

        val groups = SlideGenerator().parseLyricsIntoSlides(sourceLines.joinToString("\n"))

        assertTrue(groups.all { it.size <= 5 })
        assertEquals(sourceLines, groups.flatten())
    }

    @Test
    fun `wraps a long line only when it allows a larger font within five visible lines`() {
        val sourceLines = listOf(
            "A short lyric",
            "A very long lyric line that needs enough room to stretch across the center of the slide and still be easy to read",
            "Another short line",
            "The final line"
        )
        val bounds = SlideTextLayout.lyricsBounds(90)
        val preserved = SlideTextLayout.fit(sourceLines, bounds, "Arial", maxVisibleLines = 4, allowWrapping = false)
        val fitted = SlideTextLayout.fit(sourceLines, bounds, "Arial")
        val graphics = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics()

        try {
            graphics.font = Font("Arial", Font.BOLD, fitted.fontSize)
            val metrics = graphics.fontMetrics
            assertTrue(fitted.lines.size <= 5)
            assertTrue(fitted.lines.size > sourceLines.size)
            assertTrue(fitted.fontSize > preserved.fontSize)
            assertTrue(fitted.lines.all { metrics.stringWidth(it) <= bounds.width })
            assertTrue(metrics.height * fitted.lines.size <= bounds.height)
            assertEquals(
                sourceLines.joinToString(" ").replace(Regex("\\s+"), " "),
                fitted.lines.joinToString(" ").replace(Regex("\\s+"), " ")
            )
        } finally {
            graphics.dispose()
        }
    }
}