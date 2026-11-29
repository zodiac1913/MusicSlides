package com.lyricslides.service

import java.awt.Font
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.image.BufferedImage

internal data class FittedLyrics(
    val lines: List<String>,
    val fontSize: Int
)

internal object SlideTextLayout {
    fun lyricsBounds(scrimPercent: Int): Rectangle {
        val coverage = scrimPercent.coerceIn(0, 100)
        val scrimWidth = SlideGenerator.SLIDE_WIDTH * coverage / 100
        val scrimHeight = SlideGenerator.SLIDE_HEIGHT * coverage / 100
        val bounds = if (coverage == 0) {
            Rectangle(0, 0, SlideGenerator.SLIDE_WIDTH, SlideGenerator.SLIDE_HEIGHT)
        } else {
            Rectangle(
                (SlideGenerator.SLIDE_WIDTH - scrimWidth) / 2,
                (SlideGenerator.SLIDE_HEIGHT - scrimHeight) / 2,
                scrimWidth,
                scrimHeight
            )
        }
        val padding = minOf(SlideGenerator.PADDING, minOf(bounds.width, bounds.height) / 10)
        return Rectangle(
            bounds.x + padding,
            bounds.y + padding,
            (bounds.width - padding * 2).coerceAtLeast(1),
            (bounds.height - padding * 2).coerceAtLeast(1)
        )
    }

    fun fit(
        sourceLines: List<String>,
        bounds: Rectangle,
        fontFamily: String,
        graphics: Graphics2D? = null,
        maxVisibleLines: Int = SlideGenerator.MAX_LINES_PER_SLIDE,
        allowWrapping: Boolean = true
    ): FittedLyrics {
        if (sourceLines.isEmpty()) return FittedLyrics(emptyList(), 1)

        val measurementGraphics = graphics ?: BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics()
        try {
            var low = 1
            var high = bounds.height
            var bestFit = FittedLyrics(sourceLines, 1)
            while (low <= high) {
                val fontSize = (low + high) / 2
                measurementGraphics.font = Font(fontFamily, Font.BOLD, fontSize)
                val metrics = measurementGraphics.fontMetrics
                val fittedLines = if (allowWrapping) {
                    wrapLines(sourceLines, bounds.width, maxVisibleLines, metrics::stringWidth)
                } else {
                    sourceLines.takeIf {
                        it.size <= maxVisibleLines && it.all { line -> metrics.stringWidth(line) <= bounds.width }
                    }
                }
                val fits = fittedLines != null && metrics.height * fittedLines.size <= bounds.height
                if (fits) {
                    bestFit = FittedLyrics(fittedLines!!, fontSize)
                    low = fontSize + 1
                } else {
                    high = fontSize - 1
                }
            }
            return bestFit
        } finally {
            if (graphics == null) measurementGraphics.dispose()
        }
    }

    private fun wrapLines(
        sourceLines: List<String>,
        maxWidth: Int,
        maxVisibleLines: Int,
        measureWidth: (String) -> Int
    ): List<String>? {
        val result = mutableListOf<String>()
        for (sourceLine in sourceLines) {
            val words = sourceLine.trim().split(Regex("\\s+"))
            var currentLine = ""
            for (word in words) {
                val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                if (measureWidth(candidate) <= maxWidth) {
                    currentLine = candidate
                } else {
                    if (currentLine.isEmpty() || result.size + 1 >= maxVisibleLines || measureWidth(word) > maxWidth) {
                        return null
                    }
                    result.add(currentLine)
                    currentLine = word
                }
            }
            result.add(currentLine)
            if (result.size > maxVisibleLines) return null
        }
        return result
    }
}