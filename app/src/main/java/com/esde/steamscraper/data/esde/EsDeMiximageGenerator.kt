package com.esde.steamscraper.data.esde

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import com.esde.steamscraper.data.model.MediaType
import com.esde.steamscraper.data.model.MiximageConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Generates ES-DE compatible composite miximages (screenshot with adaptive colored rounded frame,
 * top-right marquee logo, bottom-left 3D box / cover fallback, and optional physical media).
 *
 * Ported to Kotlin + Android Bitmap/Canvas based on the ES-DE Frontend miximage generator:
 * - Source: https://gitlab.com/es-de/emulationstation-de
 *   - `es-app/src/MiximageGenerator.cpp` (layout proportions, screenshot crop/contain fit,
 *     marquee sizing heuristic, adaptive HSL frame color sampling, rounded frame corners)
 *   - `es-core/src/utils/CImgUtil.cpp` (letterbox/pillarbox cropping, transparent padding trim,
 *     4-pass box-blurred drop shadow)
 * - Original ES-DE license: SPDX-License-Identifier: MIT
 *
 * Automatically respects the user's `Miximage*` preferences from `ES-DE/settings/es_settings.xml`.
 */
class EsDeMiximageGenerator {

    sealed class Result {
        data class Success(val file: File) : Result()
        data class Skipped(val reason: String) : Result()
        data class Failed(val reason: String) : Result()
    }

    suspend fun generate(
        mediaSteamDir: File,
        stem: String,
        config: MiximageConfig
    ): Result = withContext(Dispatchers.IO) {
        val screenshotFile = findAsset(mediaSteamDir, "screenshots", stem, IMAGE_EXTENSIONS)
            ?: return@withContext Result.Skipped("No screenshot found")

        val marqueeFile = if (config.includeMarquee) {
            findAsset(mediaSteamDir, "marquees", stem, IMAGE_EXTENSIONS)
        } else null

        var is3dBox = false
        val boxFile = if (config.includeBox) {
            val box3d = findAsset(mediaSteamDir, "3dboxes", stem, IMAGE_EXTENSIONS)
            if (box3d != null) {
                is3dBox = true
                box3d
            } else if (config.coverFallback) {
                findAsset(mediaSteamDir, "covers", stem, IMAGE_EXTENSIONS)
            } else null
        } else null

        val physicalMediaFile = if (config.includePhysicalMedia) {
            findAsset(mediaSteamDir, "physicalmedia", stem, IMAGE_EXTENSIONS)
        } else null

        val dims = calculateLayoutDimensions(config)

        var rawScreenshot = decodeArgbBitmap(screenshotFile)
            ?: return@withContext Result.Failed("Unable to decode screenshot")

        try {
            if (config.removeLetterboxes) {
                rawScreenshot = cropLetterboxes(rawScreenshot)
            }
            if (config.removePillarboxes) {
                rawScreenshot = cropPillarboxes(rawScreenshot)
            }

            val preparedScreenshot = prepareScreenshot(rawScreenshot, dims, config)
            val screenshotBitmap = preparedScreenshot.bitmap
            val frameColor = preparedScreenshot.frameColor

            // Ensure screenshot is fully opaque (matches ES-DE MiximageGenerator.cpp line 517)
            makeOpaque(screenshotBitmap)

            val canvasBitmap = Bitmap.createBitmap(dims.width, dims.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(canvasBitmap)

            val xPosScreenshot = dims.width / 2 - dims.screenshotWidth / 2 + dims.screenshotOffset
            val yPosScreenshot = dims.height / 2 - dims.screenshotHeight / 2

            // Draw rounded frame behind screenshot (matches ES-DE lines 710-738)
            drawScreenshotFrame(
                canvas = canvas,
                xPosScreenshot = xPosScreenshot,
                yPosScreenshot = yPosScreenshot,
                dims = dims,
                frameColor = frameColor
            )

            // Draw screenshot on top of frame
            canvas.drawBitmap(screenshotBitmap, xPosScreenshot.toFloat(), yPosScreenshot.toFloat(), null)
            screenshotBitmap.recycle()

            // Marquee (top-right)
            if (marqueeFile != null) {
                decodeArgbBitmap(marqueeFile)?.let { decoded ->
                    val trimmed = removeTransparentPadding(decoded)
                    val (targetW, targetH) = calculateMarqueeSize(
                        targetWidth = dims.marqueeTargetWidth,
                        targetHeight = dims.marqueeTargetHeight,
                        srcWidth = trimmed.width,
                        srcHeight = trimmed.height
                    )
                    val scaled = scaleBitmap(trimmed, max(1, targetW), max(1, targetH), smooth = true)
                    if (scaled !== trimmed) trimmed.recycle()
                    val shadowed = addDropShadow(scaled, dims.shadowSize)
                    scaled.recycle()

                    val xPosMarquee = dims.width - shadowed.width
                    val yPosMarquee = 0
                    canvas.drawBitmap(shadowed, xPosMarquee.toFloat(), yPosMarquee.toFloat(), null)
                    shadowed.recycle()
                }
            }

            // 3D box / Cover (bottom-left)
            var boxDrawnWidth = 0
            if (boxFile != null) {
                decodeArgbBitmap(boxFile)?.let { decoded ->
                    var boxBmp = removeTransparentPadding(decoded)
                    val ratio = boxBmp.width.toFloat() / max(1, boxBmp.height).toFloat()
                    if (ratio > 1.14f && config.rotateHorizontalBoxes) {
                        val rotated = rotate90(boxBmp)
                        boxBmp.recycle()
                        boxBmp = rotated
                    }

                    val targetW = if (is3dBox) dims.boxTargetWidth else dims.coverTargetWidth
                    val (scaledW, scaledH) = calculateBoxSize(
                        srcWidth = boxBmp.width,
                        srcHeight = boxBmp.height,
                        targetWidth = targetW,
                        targetHeight = dims.boxTargetHeight
                    )
                    val scaled = scaleBitmap(boxBmp, max(1, scaledW), max(1, scaledH), smooth = true)
                    if (scaled !== boxBmp) boxBmp.recycle()
                    val shadowed = addDropShadow(scaled, dims.shadowSize)
                    scaled.recycle()

                    boxDrawnWidth = shadowed.width
                    val xPosBox = 0
                    val yPosBox = dims.height - shadowed.height
                    canvas.drawBitmap(shadowed, xPosBox.toFloat(), yPosBox.toFloat(), null)
                    shadowed.recycle()
                }
            }

            // Physical media (bottom-left, to the right of the box)
            if (physicalMediaFile != null) {
                decodeArgbBitmap(physicalMediaFile)?.let { decoded ->
                    val trimmed = removeTransparentPadding(decoded)
                    val scaleX = dims.physicalMediaTargetWidth.toFloat() / max(1, trimmed.width).toFloat()
                    val scaleY = dims.physicalMediaTargetHeight.toFloat() / max(1, trimmed.height).toFloat()
                    val scale = min(scaleX, scaleY)
                    val scaledW = max(1, (trimmed.width * scale).toInt())
                    val scaledH = max(1, (trimmed.height * scale).toInt())
                    val scaled = scaleBitmap(trimmed, scaledW, scaledH, smooth = true)
                    if (scaled !== trimmed) trimmed.recycle()
                    val shadowed = addDropShadow(scaled, dims.shadowSize)
                    scaled.recycle()

                    val xPosPhys = boxDrawnWidth + 16 * dims.resolutionMultiplier
                    val yPosPhys = dims.height - shadowed.height
                    canvas.drawBitmap(shadowed, xPosPhys.toFloat(), yPosPhys.toFloat(), null)
                    shadowed.recycle()
                }
            }

            // Ensure downloaded_media/.nomedia exists on Android (matches ES-DE lines 916-922)
            mediaSteamDir.parentFile?.let { mediaRoot ->
                runCatching {
                    val noMedia = File(mediaRoot, ".nomedia")
                    if (!noMedia.exists()) noMedia.createNewFile()
                }
            }

            val useWebp = config.fileFormat.equals("webp", ignoreCase = true)
            val ext = if (useWebp) "webp" else "png"
            val outputDir = File(mediaSteamDir, MediaType.MIXIMAGE.esDeFolder)
            val targetFile = File(outputDir, "$stem.$ext")
            targetFile.parentFile?.mkdirs()

            val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
            try {
                FileOutputStream(tmpFile).use { out ->
                    val format = if (useWebp) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        } else {
                            @Suppress("DEPRECATION")
                            Bitmap.CompressFormat.WEBP
                        }
                    } else {
                        Bitmap.CompressFormat.PNG
                    }
                    val quality = if (useWebp) 85 else 100
                    if (!canvasBitmap.compress(format, quality, out)) {
                        tmpFile.delete()
                        return@withContext Result.Failed("Failed to encode miximage")
                    }
                }

                // Remove any stale miximage with a different extension (matches ES-DE line 936)
                for (oldExt in MediaType.MIXIMAGE.allowedExtensions) {
                    if (!oldExt.equals(ext, ignoreCase = true)) {
                        val stale = File(outputDir, "$stem.$oldExt")
                        if (stale.isFile) stale.delete()
                    }
                }

                if (!tmpFile.renameTo(targetFile)) {
                    if (targetFile.exists()) targetFile.delete()
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                }
            } finally {
                canvasBitmap.recycle()
                if (tmpFile.exists()) tmpFile.delete()
            }

            Result.Success(targetFile)
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            if (!rawScreenshot.isRecycled) rawScreenshot.recycle()
        }
    }

    private data class PreparedScreenshot(
        val bitmap: Bitmap,
        val frameColor: Int
    )

    private fun prepareScreenshot(
        source: Bitmap,
        dims: LayoutDimensions,
        config: MiximageConfig
    ): PreparedScreenshot {
        val fileWidth = source.width
        val fileHeight = source.height
        val fileAspect = fileWidth.toFloat() / max(1, fileHeight).toFloat()

        val containImage =
            (fileAspect >= 1.0f && config.screenshotHorizontalFit.equals("contain", true)) ||
                (fileAspect < 1.0f && config.screenshotVerticalFit.equals("contain", true))
        val cropImage =
            (fileAspect >= 1.0f && config.screenshotHorizontalFit.equals("crop", true)) ||
                (fileAspect < 1.0f && config.screenshotVerticalFit.equals("crop", true))

        val miximageAspectRatio = 1.325f
        val highThreshold = config.screenshotAspectThreshold.equals("high", true)
        val maxAspectValue = if (highThreshold) 1.6f else 1.375f
        val minAspectValue = if (highThreshold) 1.05f else 1.275f
        val smooth = config.screenshotScaling.equals("smooth", true)

        val outsideThreshold = fileAspect > maxAspectValue || fileAspect < minAspectValue

        if (cropImage && outsideThreshold) {
            val cropped = if (fileWidth >= fileHeight && fileAspect > miximageAspectRatio) {
                val scaledW = max(dims.screenshotWidth, (dims.screenshotHeight * fileAspect).roundToInt())
                val resized = scaleBitmap(source, scaledW, dims.screenshotHeight, smooth)
                val offsetX = max(0, (resized.width - dims.screenshotWidth) / 2)
                val out = Bitmap.createBitmap(
                    resized,
                    offsetX,
                    0,
                    min(dims.screenshotWidth, resized.width - offsetX),
                    dims.screenshotHeight
                )
                if (resized !== source && resized !== out) resized.recycle()
                out
            } else {
                val scaledH = max(dims.screenshotHeight, (dims.screenshotWidth / fileAspect).roundToInt())
                val resized = scaleBitmap(source, dims.screenshotWidth, scaledH, smooth)
                val offsetY = max(0, (resized.height - dims.screenshotHeight) / 2)
                val out = Bitmap.createBitmap(
                    resized,
                    0,
                    offsetY,
                    dims.screenshotWidth,
                    min(dims.screenshotHeight, resized.height - offsetY)
                )
                if (resized !== source && resized !== out) resized.recycle()
                out
            }
            val frameColor = sampleFrameColorFromBitmap(cropped, dims.width)
            return PreparedScreenshot(cropped, frameColor)
        }

        if (containImage && outsideThreshold) {
            val stretchedForSampling = scaleBitmap(source, dims.screenshotWidth, dims.screenshotHeight, smooth)
            val frameColor = sampleFrameColorFromBitmap(stretchedForSampling, dims.width)
            if (stretchedForSampling !== source) stretchedForSampling.recycle()

            val out = Bitmap.createBitmap(dims.screenshotWidth, dims.screenshotHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val fillColor = if (config.screenshotBlankAreasColor.equals("frame", true)) {
                frameColor
            } else {
                0xFF000000.toInt()
            }
            canvas.drawColor(fillColor)

            if (fileWidth >= fileHeight && fileAspect > miximageAspectRatio) {
                val ratio = dims.screenshotWidth.toFloat() / fileWidth.toFloat()
                val resizeH = max(1, (fileHeight * ratio).roundToInt())
                val fitted = scaleBitmap(source, dims.screenshotWidth, resizeH, smooth)
                canvas.drawBitmap(fitted, 0f, ((dims.screenshotHeight - resizeH) / 2).toFloat(), null)
                if (fitted !== source) fitted.recycle()
            } else {
                val ratio = dims.screenshotHeight.toFloat() / fileHeight.toFloat()
                val resizeW = max(1, (fileWidth * ratio).roundToInt())
                val fitted = scaleBitmap(source, resizeW, dims.screenshotHeight, smooth)
                canvas.drawBitmap(fitted, ((dims.screenshotWidth - resizeW) / 2).toFloat(), 0f, null)
                if (fitted !== source) fitted.recycle()
            }
            return PreparedScreenshot(out, frameColor)
        }

        val stretched = scaleBitmap(source, dims.screenshotWidth, dims.screenshotHeight, smooth)
        val out = if (stretched === source) source.copy(Bitmap.Config.ARGB_8888, true) else stretched
        val frameColor = sampleFrameColorFromBitmap(out, dims.width)
        return PreparedScreenshot(out, frameColor)
    }

    private fun drawScreenshotFrame(
        canvas: Canvas,
        xPosScreenshot: Int,
        yPosScreenshot: Int,
        dims: LayoutDimensions,
        frameColor: Int
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameColor
            style = Paint.Style.FILL
        }

        val fw = dims.screenshotFrameWidth
        val sw = dims.screenshotWidth
        val sh = dims.screenshotHeight
        val radius = (8 * dims.resolutionMultiplier).toFloat()
        val offset = 2 * dims.resolutionMultiplier

        // Upper / lower frame bars
        canvas.drawRect(
            (xPosScreenshot + 2).toFloat(),
            (yPosScreenshot - fw).toFloat(),
            (xPosScreenshot + sw - 2).toFloat(),
            (yPosScreenshot + sh + fw).toFloat(),
            paint
        )
        // Left / right frame bars
        canvas.drawRect(
            (xPosScreenshot - fw).toFloat(),
            (yPosScreenshot + 2).toFloat(),
            (xPosScreenshot + sw + fw).toFloat(),
            (yPosScreenshot + sh - 2).toFloat(),
            paint
        )
        // Rounded corners (matches ES-DE MiximageGenerator.cpp lines 722-738)
        canvas.drawCircle((xPosScreenshot + offset).toFloat(), (yPosScreenshot + offset).toFloat(), radius, paint)
        canvas.drawCircle((xPosScreenshot + sw - offset - 1).toFloat(), (yPosScreenshot + offset).toFloat(), radius, paint)
        canvas.drawCircle((xPosScreenshot + sw - offset - 1).toFloat(), (yPosScreenshot + sh - offset - 1).toFloat(), radius, paint)
        canvas.drawCircle((xPosScreenshot + offset).toFloat(), (yPosScreenshot + sh - offset - 1).toFloat(), radius, paint)
    }

    private fun sampleFrameColorFromBitmap(bitmap: Bitmap, canvasWidth: Int): Int {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return sampleFrameColor(pixels, w, h, canvasWidth)
    }

    private fun makeOpaque(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            pixels[i] = pixels[i] or (0xFF shl 24)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun decodeArgbBitmap(file: File): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        return if (decoded.config == Bitmap.Config.ARGB_8888 && decoded.isMutable) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, true)
            decoded.recycle()
            copy
        }
    }

    private fun scaleBitmap(src: Bitmap, targetWidth: Int, targetHeight: Int, smooth: Boolean): Bitmap {
        if (src.width == targetWidth && src.height == targetHeight) return src
        val out = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            isFilterBitmap = smooth
            isAntiAlias = smooth
            isDither = smooth
        }
        canvas.drawBitmap(
            src,
            Rect(0, 0, src.width, src.height),
            Rect(0, 0, targetWidth, targetHeight),
            paint
        )
        return out
    }

    private fun rotate90(src: Bitmap): Bitmap {
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    private fun cropLetterboxes(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 2 || h <= 2) return src
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        var top = 0
        while (top < h - 1 && isRowPureBlack(pixels, w, top)) top++

        var bottom = h - 1
        while (bottom > top && isRowPureBlack(pixels, w, bottom)) bottom--

        if (top == 0 && bottom == h - 1) return src
        val newH = bottom - top + 1
        if (newH <= 0) return src
        val cropped = Bitmap.createBitmap(src, 0, top, w, newH)
        src.recycle()
        return cropped
    }

    private fun cropPillarboxes(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 2 || h <= 2) return src
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        var left = 0
        while (left < w - 1 && isColumnPureBlack(pixels, w, h, left)) left++

        var right = w - 1
        while (right > left && isColumnPureBlack(pixels, w, h, right)) right--

        if (left == 0 && right == w - 1) return src
        val newW = right - left + 1
        if (newW <= 0) return src
        val cropped = Bitmap.createBitmap(src, left, 0, newW, h)
        src.recycle()
        return cropped
    }

    private fun isRowPureBlack(pixels: IntArray, width: Int, row: Int): Boolean {
        val start = row * width
        for (x in 0 until width) {
            if ((pixels[start + x] and 0x00FFFFFF) != 0) return false
        }
        return true
    }

    private fun isColumnPureBlack(pixels: IntArray, width: Int, height: Int, col: Int): Boolean {
        for (y in 0 until height) {
            if ((pixels[y * width + col] and 0x00FFFFFF) != 0) return false
        }
        return true
    }

    private fun removeTransparentPadding(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 1 || h <= 1) return src
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowStart = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowStart + x] ushr 24) and 0xFF
                if (alpha > 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return src
        if (minX == 0 && minY == 0 && maxX == w - 1 && maxY == h - 1) return src
        val cropped = Bitmap.createBitmap(src, minX, minY, maxX - minX + 1, maxY - minY + 1)
        src.recycle()
        return cropped
    }

    /**
     * Port of ES-DE's `Utils::CImg::addDropShadow(image, shadowDistance, 0.6f, 4)`:
     * creates a padded canvas (`+shadowDistance * 3`), offsets a black alpha silhouette by
     * `(+shadowDistance, +shadowDistance)`, applies 4 passes of separable box blur of width
     * `shadowDistance`, composites the source image at `(0, 0)`, and trims transparent margins.
     */
    private fun addDropShadow(src: Bitmap, shadowDistance: Int): Bitmap {
        val pad = shadowDistance * 3
        val outW = src.width + pad
        val outH = src.height + pad

        val srcPixels = IntArray(src.width * src.height)
        src.getPixels(srcPixels, 0, src.width, 0, 0, src.width, src.height)

        val shadowAlpha = IntArray(outW * outH)
        for (y in 0 until src.height) {
            val srcRow = y * src.width
            val dstRow = (y + shadowDistance) * outW + shadowDistance
            for (x in 0 until src.width) {
                val a = (srcPixels[srcRow + x] ushr 24) and 0xFF
                // ES-DE divides by 0.6f (intensifying semi-transparent edges) before 4x box blur,
                // capped at 255; applying ~0.75 opacity produces the same soft dark shadow look.
                shadowAlpha[dstRow + x] = min(255, (a * 0.75f).toInt())
            }
        }

        val blurredAlpha = boxBlurAlpha(
            alpha = shadowAlpha,
            width = outW,
            height = outH,
            radius = max(1, shadowDistance / 2),
            iterations = 4
        )

        val shadowPixels = IntArray(outW * outH)
        for (i in blurredAlpha.indices) {
            shadowPixels[i] = (blurredAlpha[i].coerceIn(0, 255) shl 24) // black RGB = 0
        }

        val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        result.setPixels(shadowPixels, 0, outW, 0, 0, outW, outH)

        val canvas = Canvas(result)
        canvas.drawBitmap(src, 0f, 0f, null)

        return removeTransparentPadding(result)
    }

    private fun findAsset(mediaSteamDir: File, folder: String, stem: String, extensions: List<String>): File? {
        val dir = File(mediaSteamDir, folder)
        if (!dir.isDirectory) return null
        for (ext in extensions) {
            val candidate = File(dir, "$stem.$ext")
            if (candidate.isFile && candidate.length() > 0L) return candidate
        }
        return null
    }

    internal data class LayoutDimensions(
        val width: Int,
        val height: Int,
        val resolutionMultiplier: Int,
        val screenshotWidth: Int,
        val screenshotHeight: Int,
        val screenshotOffset: Int,
        val screenshotFrameWidth: Int,
        val marqueeTargetWidth: Int,
        val marqueeTargetHeight: Int,
        val boxTargetWidth: Int,
        val boxTargetHeight: Int,
        val coverTargetWidth: Int,
        val physicalMediaTargetWidth: Int,
        val physicalMediaTargetHeight: Int,
        val shadowSize: Int
    )

    companion object {
        private val IMAGE_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp")

        internal fun calculateLayoutDimensions(config: MiximageConfig): LayoutDimensions {
            val mult = when (config.resolution.lowercase()) {
                "640x480" -> 1
                "1920x1440" -> 3
                else -> 2 // default 1280x960
            }
            val (boxW, boxH, coverW) = when (config.boxSize.lowercase()) {
                "small" -> Triple(264 * mult, 254 * mult, 212 * mult)
                "large" -> Triple(372 * mult, 360 * mult, 300 * mult)
                else -> Triple(310 * mult, 300 * mult, 250 * mult)
            }
            val (physW, physH) = when (config.physicalMediaSize.lowercase()) {
                "small" -> 120 * mult to 96 * mult
                "large" -> 196 * mult to 156 * mult
                else -> 150 * mult to 120 * mult
            }
            return LayoutDimensions(
                width = 640 * mult,
                height = 480 * mult,
                resolutionMultiplier = mult,
                screenshotWidth = 530 * mult,
                screenshotHeight = 400 * mult,
                screenshotOffset = 20 * mult,
                screenshotFrameWidth = 6 * mult,
                marqueeTargetWidth = 310 * mult,
                marqueeTargetHeight = 230 * mult,
                boxTargetWidth = boxW,
                boxTargetHeight = boxH,
                coverTargetWidth = coverW,
                physicalMediaTargetWidth = physW,
                physicalMediaTargetHeight = physH,
                shadowSize = 6 * mult
            )
        }

        /**
         * Exact port of `MiximageGenerator::calculateMarqueeSize` from ES-DE (`MiximageGenerator.cpp` lines 801-832).
         */
        internal fun calculateMarqueeSize(
            targetWidth: Int,
            targetHeight: Int,
            srcWidth: Int,
            srcHeight: Int
        ): Pair<Int, Int> {
            val safeW = max(1, srcWidth)
            val safeH = max(1, srcHeight)
            val widthRatio = safeW.toFloat() / safeH.toFloat()

            var widthModifier = (0.5f + widthRatio / 6.5f).coerceIn(0.0f, 1.0f)
            if (widthRatio >= 4f) {
                widthModifier += (widthRatio / 40.0f).coerceIn(0.0f, 0.3f)
            }

            val adjustedTargetWidth = (targetWidth.toFloat() * widthModifier).toInt()
            var scaleFactor = adjustedTargetWidth.toFloat() / safeW.toFloat()

            if ((scaleFactor * safeH.toFloat()).toInt() > targetHeight.toFloat()) {
                scaleFactor = targetHeight.toFloat() / safeH.toFloat()
            }

            val outW = max(1, (safeW.toFloat() * scaleFactor).toInt())
            val outH = max(1, (safeH.toFloat() * scaleFactor).toInt())
            return outW to outH
        }

        /**
         * Exact port of ES-DE box/cover target sizing (`MiximageGenerator.cpp` lines 620-641).
         */
        internal fun calculateBoxSize(
            srcWidth: Int,
            srcHeight: Int,
            targetWidth: Int,
            targetHeight: Int
        ): Pair<Int, Int> {
            val safeW = max(1, srcWidth)
            val safeH = max(1, srcHeight)
            var scaleFactor = targetHeight.toFloat() / safeH.toFloat()
            val projectedW = (safeW * scaleFactor).toInt()
            return if (projectedW > targetWidth) {
                scaleFactor = targetWidth.toFloat() / safeW.toFloat()
                targetWidth to max(1, (safeH * scaleFactor).toInt())
            } else {
                max(1, projectedW) to targetHeight
            }
        }

        /**
         * Port of `MiximageGenerator::sampleFrameColor` from ES-DE (`MiximageGenerator.cpp` lines 834-898).
         * Samples grid pixels across the screenshot, averages RGB, and adjusts HSL saturation (x0.9)
         * and lightness (x1.25, clamped >= 0.10) to avoid pitch-black frames.
         */
        internal fun sampleFrameColor(
            pixels: IntArray,
            width: Int,
            height: Int,
            canvasWidth: Int
        ): Int {
            val samples = max(1, (canvasWidth.toFloat() * 0.03125f).toInt())
            var red = 0L
            var green = 0L
            var blue = 0L
            var totalCount = 0L

            var r = samples / 2
            while (r < height) {
                var c = samples / 2
                val rowOffset = r * width
                while (c < width) {
                    val px = pixels[rowOffset + c]
                    red += (px ushr 16) and 0xFF
                    green += (px ushr 8) and 0xFF
                    blue += px and 0xFF
                    totalCount++
                    c += samples
                }
                r += samples
            }

            val avgR = if (totalCount > 0) (red / totalCount).toInt().coerceIn(0, 255) else 0
            val avgG = if (totalCount > 0) (green / totalCount).toInt().coerceIn(0, 255) else 0
            val avgB = if (totalCount > 0) (blue / totalCount).toInt().coerceIn(0, 255) else 0

            val hsl = rgbToHsl(avgR, avgG, avgB)
            hsl[1] = (hsl[1] * 0.9f).coerceIn(0.0f, 1.0f)
            hsl[2] = (hsl[2] * 1.25f).coerceIn(0.10f, 1.0f)
            return hslToRgb(hsl[0], hsl[1], hsl[2])
        }

        internal fun rgbToHsl(rInt: Int, gInt: Int, bInt: Int): FloatArray {
            val r = rInt / 255f
            val g = gInt / 255f
            val b = bInt / 255f
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = maxC - minC
            val l = (maxC + minC) / 2f
            val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
            val h = when {
                delta == 0f -> 0f
                maxC == r -> 60f * (((g - b) / delta) % 6f)
                maxC == g -> 60f * (((b - r) / delta) + 2f)
                else -> 60f * (((r - g) / delta) + 4f)
            }.let { if (it < 0f) it + 360f else it }
            return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
        }

        internal fun hslToRgb(h: Float, s: Float, l: Float): Int {
            val c = (1f - abs(2f * l - 1f)) * s
            val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
            val m = l - c / 2f
            val (r1, g1, b1) = when {
                h < 60f -> Triple(c, x, 0f)
                h < 120f -> Triple(x, c, 0f)
                h < 180f -> Triple(0f, c, x)
                h < 240f -> Triple(0f, x, c)
                h < 300f -> Triple(x, 0f, c)
                else -> Triple(c, 0f, x)
            }
            val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
            val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
            val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        /**
         * Fast O(W*H) separable box blur applied `iterations` times to a single-channel alpha array.
         */
        internal fun boxBlurAlpha(
            alpha: IntArray,
            width: Int,
            height: Int,
            radius: Int,
            iterations: Int
        ): IntArray {
            if (radius <= 0 || width <= 0 || height <= 0) return alpha.copyOf()
            var src = alpha.copyOf()
            var tmp = IntArray(width * height)
            val window = radius * 2 + 1

            repeat(iterations) {
                // Horizontal pass
                for (y in 0 until height) {
                    val row = y * width
                    var sum = 0
                    for (k in -radius..radius) {
                        val cx = k.coerceIn(0, width - 1)
                        sum += src[row + cx]
                    }
                    for (x in 0 until width) {
                        tmp[row + x] = sum / window
                        val removeX = (x - radius).coerceIn(0, width - 1)
                        val addX = (x + radius + 1).coerceIn(0, width - 1)
                        sum += src[row + addX] - src[row + removeX]
                    }
                }
                // Vertical pass
                for (x in 0 until width) {
                    var sum = 0
                    for (k in -radius..radius) {
                        val cy = k.coerceIn(0, height - 1)
                        sum += tmp[cy * width + x]
                    }
                    for (y in 0 until height) {
                        src[y * width + x] = sum / window
                        val removeY = (y - radius).coerceIn(0, height - 1)
                        val addY = (y + radius + 1).coerceIn(0, height - 1)
                        sum += tmp[addY * width + x] - tmp[removeY * width + x]
                    }
                }
            }
            return src
        }
    }
}
