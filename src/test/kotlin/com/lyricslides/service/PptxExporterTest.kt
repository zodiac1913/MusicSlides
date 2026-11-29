package com.lyricslides.service

import com.lyricslides.model.SlideContent
import com.lyricslides.model.SongInfo
import org.apache.poi.xslf.usermodel.XMLSlideShow
import org.apache.poi.xslf.usermodel.XSLFTextShape
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class PptxExporterTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `exports text-based slides with title and lyric text`() {
        val exporter = PptxExporter()
        val outputFile = File(tempDir, "test.pptx")
        val slides = listOf(
            SlideContent(
                title = "Test Song",
                subtitle = "Test Artist",
                lines = listOf("Hello world", "This should be text"),
                ccliLine = "CCLI Song # 12345"
            ),
            SlideContent(
                title = null,
                subtitle = null,
                lines = listOf("Verse 1", "Line 2"),
                ccliLine = ""
            )
        )

        exporter.exportSlidesToPptx(slides, outputFile)

        assertTrue(outputFile.exists())
        assertTrue(outputFile.length() > 0)
    }

    @Test
    fun `fits editable lyrics inside the scrim and uses the chosen wrapped lines`() {
        val lines = listOf(
            "A short lyric",
            "A very long lyric line that needs enough room to stretch across the center of the slide and still be easy to read",
            "Another short line",
            "The final line"
        )
        val outputFile = File(tempDir, "fitted.pptx")
        PptxExporter().exportSlidesToPptx(listOf(SlideContent(lines = lines)), outputFile, scrimPercent = 90)
        val textBounds = SlideTextLayout.lyricsBounds(90)
        val fittedLyrics = SlideTextLayout.fit(lines, textBounds, "Arial")

        XMLSlideShow(outputFile.inputStream()).use { presentation ->
            val lyricsShape = presentation.slides.single().shapes
                .filterIsInstance<XSLFTextShape>()
                .single { it.text.contains("A short lyric") }
            assertEquals(textBounds.x.toDouble(), lyricsShape.anchor.x)
            assertEquals(textBounds.y.toDouble(), lyricsShape.anchor.y)
            assertEquals(textBounds.width.toDouble(), lyricsShape.anchor.width)
            assertEquals(textBounds.height.toDouble(), lyricsShape.anchor.height)
            assertEquals(fittedLyrics.lines.size, lyricsShape.textParagraphs.size)
            assertEquals(fittedLyrics.fontSize.toDouble(), lyricsShape.textParagraphs.first().textRuns.last().fontSize)
        }

        val office = runCatching {
            ProcessBuilder(
                "libreoffice",
                "--headless",
                "-env:UserInstallation=${File(tempDir, "lo-pptx-profile").toURI()}",
                "--convert-to",
                "pdf",
                "--outdir",
                tempDir.absolutePath,
                outputFile.absolutePath
            ).redirectErrorStream(true).start()
        }.getOrNull()
        if (office != null) {
            assertTrue(office.waitFor(30, TimeUnit.SECONDS), "LibreOffice PPTX conversion timed out")
            val output = office.inputStream.bufferedReader().use { it.readText() }
            assertTrue(office.exitValue() == 0, output)
            val pdfFile = File(tempDir, "fitted.pdf")
            assertTrue(pdfFile.exists(), output)
            val textBoundsProcess = runCatching {
                ProcessBuilder("pdftotext", "-bbox", pdfFile.absolutePath, "-")
                    .redirectErrorStream(true)
                    .start()
            }.getOrNull()
            if (textBoundsProcess != null) {
                assertTrue(textBoundsProcess.waitFor(10, TimeUnit.SECONDS), "PPTX PDF text-bound extraction timed out")
                val pdfText = textBoundsProcess.inputStream.bufferedReader().use { it.readText() }
                assertTrue(textBoundsProcess.exitValue() == 0, pdfText)
                assertLyricsWordsWithinBounds(pdfText, lines.flatMap { it.split(Regex("\\s+")) }, textBounds)
            }
        }
    }

    private fun assertLyricsWordsWithinBounds(pdfText: String, lyrics: List<String>, bounds: java.awt.Rectangle) {
        val wordPattern = Regex("""<word xMin="([0-9.]+)" yMin="([0-9.]+)" xMax="([0-9.]+)" yMax="([0-9.]+)">(.*?)</word>""")
        val renderedWords = wordPattern.findAll(pdfText).map { match ->
            match.groupValues[5] to match.groupValues.drop(1).take(4).map(String::toDouble)
        }.toMap()
        val tolerance = 3.0
        val xMin = bounds.x - tolerance
        val yMin = bounds.y - tolerance
        val xMax = bounds.x + bounds.width + tolerance
        val yMax = bounds.y + bounds.height + tolerance

        for (word in lyrics) {
            val wordBounds = renderedWords[word]
            assertTrue(wordBounds != null, "Rendered PPTX PDF is missing lyric word '$word'")
            assertTrue(wordBounds[0] >= xMin && wordBounds[2] <= xMax, "PPTX lyric word '$word' exceeds horizontal scrim bounds")
            assertTrue(wordBounds[1] >= yMin && wordBounds[3] <= yMax, "PPTX lyric word '$word' exceeds vertical scrim bounds")
        }
    }
}
