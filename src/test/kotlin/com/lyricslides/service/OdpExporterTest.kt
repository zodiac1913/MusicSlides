package com.lyricslides.service

import com.lyricslides.model.SlideContent
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import kotlin.test.assertTrue

class OdpExporterTest {
    @TempDir
    lateinit var tempDir: File

    @Test
    fun `exports standard widescreen slides with layered background scrim and editable text`() {
        val outputFile = File(tempDir, "test.odp")
        val background = BufferedImage(16, 9, BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().also { graphics ->
                graphics.color = Color.BLUE
                graphics.fillRect(0, 0, width, height)
                graphics.dispose()
            }
        }

        OdpExporter().exportToOdp(
            listOf(SlideContent(title = "Test & Song", lines = listOf("Hello world", "Second line"), ccliLine = "CCLI Song # 123")),
            outputFile,
            background,
            90
        )
        val lyricBounds = SlideTextLayout.lyricsBounds(90)
        val fittedLyrics = SlideTextLayout.fit(listOf("Hello world", "Second line"), lyricBounds, "Arial")

        ZipFile(outputFile).use { odp ->
            val entries = odp.entries().asSequence().map { it.name }.toSet()
            assertTrue(entries.contains("Pictures/background.png"))
            assertTrue(entries.contains("Pictures/scrim.png"))

            val content = odp.getInputStream(odp.getEntry("content.xml")).bufferedReader().use { it.readText() }
            val styles = odp.getInputStream(odp.getEntry("styles.xml")).bufferedReader().use { it.readText() }
            assertTrue(content.contains("Test &amp; Song"))
            assertTrue(content.contains("Hello world"))
            assertTrue(content.contains("CCLI Song # 123"))
            assertTrue(content.contains("Pictures/background.png"))
            assertTrue(content.contains("Pictures/scrim.png"))
            assertTrue(styles.contains("fo:page-width=\"33.8667cm\""))
            assertTrue(styles.contains("fo:page-height=\"19.05cm\""))
            assertTrue(content.contains("svg:x=\"${formatCm(lyricBounds.x, 33.8667, 1920)}\""))
            assertTrue(content.contains("svg:y=\"${formatCm(lyricBounds.y, 19.05, 1080)}\""))
            assertTrue(content.contains("svg:width=\"${formatCm(lyricBounds.width, 33.8667, 1920)}\""))
            assertTrue(content.contains("svg:height=\"${formatCm(lyricBounds.height, 19.05, 1080)}\""))
            assertTrue(content.contains("fo:font-size=\"${String.format(Locale.US, "%.1fpt", fittedLyrics.fontSize / 2.0)}\""))
        }

        val office = runCatching {
            ProcessBuilder(
                "libreoffice",
                "--headless",
                "-env:UserInstallation=${File(tempDir, "lo-profile").toURI()}",
                "--convert-to",
                "pdf",
                "--outdir",
                tempDir.absolutePath,
                outputFile.absolutePath
            ).redirectErrorStream(true).start()
        }.getOrNull()
        if (office != null) {
            val finished = office.waitFor(30, TimeUnit.SECONDS)
            if (!finished) office.destroyForcibly()
            assertTrue(finished, "LibreOffice conversion timed out")
            val output = office.inputStream.bufferedReader().use { it.readText() }
            assertTrue(office.exitValue() == 0, output)
            val pdfFile = File(tempDir, "test.pdf")
            assertTrue(pdfFile.exists(), output)
            val textBoundsProcess = runCatching {
                ProcessBuilder("pdftotext", "-bbox", pdfFile.absolutePath, "-")
                    .redirectErrorStream(true)
                    .start()
            }.getOrNull()
            if (textBoundsProcess != null) {
                assertTrue(textBoundsProcess.waitFor(10, TimeUnit.SECONDS), "PDF text-bound extraction timed out")
                val pdfText = textBoundsProcess.inputStream.bufferedReader().use { it.readText() }
                assertTrue(textBoundsProcess.exitValue() == 0, pdfText)
                assertLyricsWordsWithinBounds(pdfText, listOf("Hello", "world", "Second", "line"), lyricBounds)
            }
        }
    }

    private fun formatCm(value: Int, pageDimensionCm: Double, pixelDimension: Int): String =
        String.format(Locale.US, "%.4fcm", value * pageDimensionCm / pixelDimension)

    private fun assertLyricsWordsWithinBounds(pdfText: String, lyrics: List<String>, bounds: java.awt.Rectangle) {
        val wordPattern = Regex("""<word xMin="([0-9.]+)" yMin="([0-9.]+)" xMax="([0-9.]+)" yMax="([0-9.]+)">(.*?)</word>""")
        val renderedWords = wordPattern.findAll(pdfText).map { match ->
            match.groupValues[5] to match.groupValues.drop(1).take(4).map(String::toDouble)
        }.toMap()
        val pagePointsPerDesignUnit = 72.0 / 2.54 * 33.8667 / 1920.0
        val xMin = bounds.x * pagePointsPerDesignUnit - 2.0
        val yMin = bounds.y * pagePointsPerDesignUnit - 2.0
        val xMax = (bounds.x + bounds.width) * pagePointsPerDesignUnit + 2.0
        val yMax = (bounds.y + bounds.height) * pagePointsPerDesignUnit + 2.0

        for (word in lyrics) {
            val wordBounds = renderedWords[word]
            assertTrue(wordBounds != null, "Rendered PDF is missing lyric word '$word'")
            assertTrue(wordBounds[0] >= xMin && wordBounds[2] <= xMax, "Lyric word '$word' exceeds horizontal scrim bounds")
            assertTrue(wordBounds[1] >= yMin && wordBounds[3] <= yMax, "Lyric word '$word' exceeds vertical scrim bounds")
        }
    }
}