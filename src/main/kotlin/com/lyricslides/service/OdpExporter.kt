package com.lyricslides.service

import com.lyricslides.model.SlideContent
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO

/** Exports editable, layered slides to OpenDocument Presentation format. */
class OdpExporter {

    fun exportToOdp(
        slideContents: List<SlideContent>,
        outputFile: File,
        backgroundImage: BufferedImage? = null,
        scrimPercent: Int = 90
    ) {
        val widthCm = "33.8667cm"
        val heightCm = "19.05cm"
        val backgroundBytes = backgroundImage?.let(::encodePng)
        val scrimBytes = createScrimImage(scrimPercent)?.let(::encodePng)

        outputFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            val mimeBytes = "application/vnd.oasis.opendocument.presentation".toByteArray(Charsets.UTF_8)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = java.util.zip.CRC32().apply { update(mimeBytes) }.value
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mimeBytes)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("META-INF/manifest.xml"))
            zip.write(buildManifest(backgroundBytes != null, scrimBytes != null).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("styles.xml"))
            zip.write(buildStyles(widthCm, heightCm, scrimPercent).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            backgroundBytes?.let { writeEntry(zip, "Pictures/background.png", it) }
            scrimBytes?.let { writeEntry(zip, "Pictures/scrim.png", it) }

            zip.putNextEntry(ZipEntry("content.xml"))
            zip.write(buildContent(
                slideContents,
                widthCm,
                heightCm,
                backgroundBytes != null,
                scrimBytes != null,
                scrimPercent
            ).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    private fun encodePng(image: BufferedImage): ByteArray = ByteArrayOutputStream().use { output ->
        ImageIO.write(image, "PNG", output)
        output.toByteArray()
    }

    private fun createScrimImage(percent: Int): BufferedImage? {
        val coverage = percent.coerceIn(0, 100)
        if (coverage == 0) return null

        val width = SlideGenerator.SLIDE_WIDTH * coverage / 100
        val height = SlideGenerator.SLIDE_HEIGHT * coverage / 100
        return BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { image ->
            val graphics = image.createGraphics()
            graphics.color = Color(0, 0, 0, 160)
            val cornerRadius = if (coverage == 100) 0 else 40
            graphics.fillRoundRect(0, 0, width, height, cornerRadius, cornerRadius)
            graphics.dispose()
        }
    }

    private fun writeEntry(zip: ZipOutputStream, path: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun buildManifest(hasBackground: Boolean, hasScrim: Boolean): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.2">""")
        appendLine("""  <manifest:file-entry manifest:media-type="application/vnd.oasis.opendocument.presentation" manifest:full-path="/"/>""")
        appendLine("""  <manifest:file-entry manifest:media-type="text/xml" manifest:full-path="content.xml"/>""")
        appendLine("""  <manifest:file-entry manifest:media-type="text/xml" manifest:full-path="styles.xml"/>""")
        if (hasBackground) {
            appendLine("""  <manifest:file-entry manifest:media-type="image/png" manifest:full-path="Pictures/background.png"/>""")
        }
        if (hasScrim) {
            appendLine("""  <manifest:file-entry manifest:media-type="image/png" manifest:full-path="Pictures/scrim.png"/>""")
        }
        appendLine("""</manifest:manifest>""")
    }

    private fun buildStyles(widthCm: String, heightCm: String, scrimPercent: Int): String = """<?xml version="1.0" encoding="UTF-8"?>
<office:document-styles xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
    xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0"
    xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"
    xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"
    xmlns:presentation="urn:oasis:names:tc:opendocument:xmlns:presentation:1.0"
    xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0"
    office:version="1.2">
  <office:font-face-decls>
    <style:font-face style:name="Arial" svg:font-family="Arial" style:font-family-generic="swiss" style:font-pitch="variable"/>
  </office:font-face-decls>
  <office:styles>
    <!-- An explicit presentation-page-layout is required: without it LibreOffice
         Impress discards the custom page-layout below and falls back to its
         default 28x15.75cm slide, making every frame overflow the slide. -->
    <style:presentation-page-layout style:name="AL1"/>
  </office:styles>
  <office:automatic-styles>
    <style:page-layout style:name="PM0">
      <style:page-layout-properties fo:page-width="$widthCm" fo:page-height="$heightCm" style:print-orientation="landscape"/>
    </style:page-layout>
  </office:automatic-styles>
  <office:master-styles>
    <style:master-page style:name="Default" style:page-layout-name="PM0" style:presentation-page-layout-name="AL1"/>
  </office:master-styles>
</office:document-styles>"""

    private fun buildContent(
        slideContents: List<SlideContent>,
        widthCm: String,
        heightCm: String,
        hasBackground: Boolean,
        hasScrim: Boolean,
        scrimPercent: Int
    ): String = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"""")
        appendLine("""    xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0"""")
        appendLine("""    xmlns:draw="urn:oasis:names:tc:opendocument:xmlns:drawing:1.0"""")
        appendLine("""    xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"""")
        appendLine("""    xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"""")
        appendLine("""    xmlns:xlink="http://www.w3.org/1999/xlink"""")
        appendLine("""    xmlns:presentation="urn:oasis:names:tc:opendocument:xmlns:presentation:1.0"""")
        appendLine("""    xmlns:svg="urn:oasis:names:tc:opendocument:xmlns:svg-compatible:1.0"""")
        appendLine("""    office:version="1.2">""")
        appendLine("""  <office:automatic-styles>""")
        appendLine("""    <style:style style:name="imageFrame" style:family="graphic"><style:graphic-properties draw:stroke="none" draw:fill="none"/></style:style>""")
        appendLine("""    <style:style style:name="textFrame" style:family="graphic"><style:graphic-properties draw:stroke="none" draw:fill="none" draw:textarea-vertical-align="middle"/></style:style>""")
        appendParagraphStyle("Title", 24.0, "#ffffff", true)
        appendParagraphStyle("Subtitle", 14.0, "#ffffff", false)
        appendParagraphStyle("Ccli", 7.0, "#dcdcdc", false)
        for ((index, content) in slideContents.withIndex()) {
            if (content.lines.isNotEmpty()) {
                val textBounds = SlideTextLayout.lyricsBounds(scrimPercent)
                val fittedLyrics = SlideTextLayout.fit(content.lines, textBounds, "Arial")
                appendParagraphStyle("Lyrics${index + 1}", fittedLyrics.fontSize / 2.0, "#ffffff", true)
            }
        }
        appendLine("""  </office:automatic-styles>""")
        appendLine("""  <office:body><office:presentation>""")

        for ((index, content) in slideContents.withIndex()) {
            appendLine("""    <draw:page draw:name="Slide${index + 1}" draw:master-page-name="Default">""")
            if (hasBackground) {
                appendImageFrame("Pictures/background.png", 0, 0, SlideGenerator.SLIDE_WIDTH, SlideGenerator.SLIDE_HEIGHT, widthCm, heightCm)
            }
            if (hasScrim) {
                val coverage = scrimPercent.coerceIn(0, 100)
                val scrimWidth = SlideGenerator.SLIDE_WIDTH * coverage / 100
                val scrimHeight = SlideGenerator.SLIDE_HEIGHT * coverage / 100
                if (coverage > 0) {
                    appendImageFrame(
                        "Pictures/scrim.png",
                        (SlideGenerator.SLIDE_WIDTH - scrimWidth) / 2,
                        (SlideGenerator.SLIDE_HEIGHT - scrimHeight) / 2,
                        scrimWidth,
                        scrimHeight,
                        widthCm,
                        heightCm
                    )
                }
            }

            if (!content.title.isNullOrBlank()) {
                appendTextFrame(content.title, "Title", 120, 140, 1680, 180, widthCm, heightCm)
            }
            if (!content.subtitle.isNullOrBlank()) {
                appendTextFrame(content.subtitle, "Subtitle", 120, 340, 1680, 120, widthCm, heightCm)
            }
            if (content.lines.isNotEmpty()) {
                val textBounds = SlideTextLayout.lyricsBounds(scrimPercent)
                val fittedLyrics = SlideTextLayout.fit(content.lines, textBounds, "Arial")
                appendTextFrame(
                    fittedLyrics.lines.joinToString("\n"),
                    "Lyrics${index + 1}",
                    textBounds.x,
                    textBounds.y,
                    textBounds.width,
                    textBounds.height,
                    widthCm,
                    heightCm
                )
            }
            if (content.ccliLine.isNotBlank()) {
                appendTextFrame(content.ccliLine, "Ccli", 1320, 1000, 500, 50, widthCm, heightCm)
            }
            appendLine("""    </draw:page>""")
        }

        appendLine("""  </office:presentation></office:body>""")
        appendLine("""</office:document-content>""")
    }

    private fun StringBuilder.appendParagraphStyle(name: String, fontSize: Double, color: String, bold: Boolean) {
        val weight = if (bold) "bold" else "normal"
        appendLine("""    <style:style style:name="$name" style:family="paragraph">""")
        appendLine("""      <style:paragraph-properties fo:text-align="center" fo:margin-top="0cm" fo:margin-bottom="0cm" fo:line-height="100%"/>""")
        appendLine("""      <style:text-properties style:font-name="Arial" fo:font-family="Arial" fo:font-size="${formatPoints(fontSize)}" fo:font-weight="$weight" fo:color="$color"/>""")
        appendLine("""    </style:style>""")
    }

    private fun StringBuilder.appendImageFrame(
        imagePath: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        pageWidthCm: String,
        pageHeightCm: String
    ) {
        appendLine("""      <draw:frame draw:style-name="imageFrame" svg:x="${formatCm(x, pageWidthCm, SlideGenerator.SLIDE_WIDTH)}" svg:y="${formatCm(y, pageHeightCm, SlideGenerator.SLIDE_HEIGHT)}" svg:width="${formatCm(width, pageWidthCm, SlideGenerator.SLIDE_WIDTH)}" svg:height="${formatCm(height, pageHeightCm, SlideGenerator.SLIDE_HEIGHT)}">""")
        appendLine("""        <draw:image xlink:href="$imagePath" xlink:type="simple" xlink:show="embed" xlink:actuate="onLoad"/>""")
        appendLine("""      </draw:frame>""")
    }

    private fun StringBuilder.appendTextFrame(
        text: String,
        styleName: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        pageWidthCm: String,
        pageHeightCm: String
    ) {
        appendLine("""      <draw:frame draw:style-name="textFrame" svg:x="${formatCm(x, pageWidthCm, SlideGenerator.SLIDE_WIDTH)}" svg:y="${formatCm(y, pageHeightCm, SlideGenerator.SLIDE_HEIGHT)}" svg:width="${formatCm(width, pageWidthCm, SlideGenerator.SLIDE_WIDTH)}" svg:height="${formatCm(height, pageHeightCm, SlideGenerator.SLIDE_HEIGHT)}">""")
        appendLine("""        <draw:text-box>""")
        for (line in text.split('\n')) {
            appendLine("""          <text:p text:style-name="$styleName">${escapeXml(line)}</text:p>""")
        }
        appendLine("""        </draw:text-box>""")
        appendLine("""      </draw:frame>""")
    }

    private fun formatCm(value: Int, pageDimension: String, pixelDimension: Int): String {
        val dimension = pageDimension.removeSuffix("cm").toDouble()
        return String.format(Locale.US, "%.4fcm", value * dimension / pixelDimension)
    }

    private fun formatPoints(value: Double): String = String.format(Locale.US, "%.1fpt", value)

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
