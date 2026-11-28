package com.esde.steamscraper

import com.esde.steamscraper.data.esde.EsDeMiximageGenerator
import com.esde.steamscraper.data.esde.EsDePathResolver
import com.esde.steamscraper.data.model.MiximageConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EsDeMiximageGeneratorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parses ES-DE Miximage settings from fragment es_settings xml`() {
        val settingsFile = File(tempFolder.root, "es_settings.xml").apply {
            writeText(
                """
                <?xml version="1.0"?>
                <bool name="MiximageCoverFallback" value="true" />
                <bool name="MiximageIncludeBox" value="true" />
                <bool name="MiximageIncludeMarquee" value="false" />
                <bool name="MiximageIncludePhysicalMedia" value="true" />
                <bool name="MiximageRemoveLetterboxes" value="false" />
                <string name="MiximageBoxSize" value="large" />
                <string name="MiximageFileFormat" value="webp" />
                <string name="MiximagePhysicalMediaSize" value="small" />
                <string name="MiximageResolution" value="1920x1440" />
                <string name="MiximageScreenshotHorizontalFit" value="contain" />
                """.trimIndent()
            )
        }

        val config = EsDePathResolver().parseMiximageConfig(settingsFile)
        assertEquals("1920x1440", config.resolution)
        assertEquals("large", config.boxSize)
        assertEquals("small", config.physicalMediaSize)
        assertEquals("webp", config.fileFormat)
        assertEquals("contain", config.screenshotHorizontalFit)
        assertTrue(config.coverFallback)
        assertFalse(config.includeMarquee)
        assertFalse(config.removeLetterboxes)
    }

    @Test
    fun `computes ES-DE layout dimensions matching resolution multiplier and box size`() {
        val dims1280 = EsDeMiximageGenerator.calculateLayoutDimensions(MiximageConfig())
        assertEquals(1280, dims1280.width)
        assertEquals(960, dims1280.height)
        assertEquals(1060, dims1280.screenshotWidth)
        assertEquals(800, dims1280.screenshotHeight)
        assertEquals(40, dims1280.screenshotOffset)
        assertEquals(12, dims1280.screenshotFrameWidth)
        assertEquals(620, dims1280.marqueeTargetWidth)
        assertEquals(460, dims1280.marqueeTargetHeight)
        assertEquals(500, dims1280.coverTargetWidth)
        assertEquals(600, dims1280.boxTargetHeight)

        val dims640 = EsDeMiximageGenerator.calculateLayoutDimensions(
            MiximageConfig(resolution = "640x480", boxSize = "small")
        )
        assertEquals(640, dims640.width)
        assertEquals(480, dims640.height)
        assertEquals(212, dims640.coverTargetWidth)
        assertEquals(254, dims640.boxTargetHeight)
    }

    @Test
    fun `matches ES-DE marquee sizing heuristic for wide and tall logos`() {
        // Wide logo (e.g. 800x200, ratio 4.0) should scale generously within 620x460
        val (wideW, wideH) = EsDeMiximageGenerator.calculateMarqueeSize(620, 460, 800, 200)
        assertTrue("Expected wide logo width > 500, got $wideW", wideW > 500)
        assertTrue("Expected wide logo height <= 460, got $wideH", wideH <= 460)

        // Tall narrow logo (e.g. 200x800) must clamp to targetHeight
        val (tallW, tallH) = EsDeMiximageGenerator.calculateMarqueeSize(620, 460, 200, 800)
        assertEquals(460, tallH)
        assertTrue(tallW <= 620)
    }

    @Test
    fun `sampleFrameColor clamps pitch black screenshots to minimum 10 percent lightness`() {
        val blackPixels = IntArray(100 * 100) { 0xFF000000.toInt() }
        val color = EsDeMiximageGenerator.sampleFrameColor(blackPixels, 100, 100, 1280)
        val r = (color ushr 16) and 0xFF
        val g = (color ushr 8) and 0xFF
        val b = color and 0xFF
        // 10% lightness in RGB is ~26
        assertTrue("Expected non-black frame color >= 24, got ($r,$g,$b)", r >= 24 && g >= 24 && b >= 24)
    }

    @Test
    fun `boxBlurAlpha softens sharp alpha edge smoothly`() {
        val size = 21
        val alpha = IntArray(size * size)
        alpha[10 * size + 10] = 255
        val blurred = EsDeMiximageGenerator.boxBlurAlpha(alpha, size, size, radius = 2, iterations = 4)
        // Center should spread into neighbors
        assertTrue(blurred[10 * size + 10] > 0)
        assertTrue(blurred[10 * size + 11] > 0)
        assertTrue(blurred[10 * size + 10] < 255)
    }
}
