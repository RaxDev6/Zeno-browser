/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser.webapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Produces padded adaptive icon layers (108dp ratio canvas with ~61% safe zone)
 * so logos are not cropped under Android's round or squircle launcher masks.
 */
object AdaptiveIconGenerator {
    private const val CANVAS_SIZE = 432
    // Android adaptive icon safe zone is 66dp out of 108dp (~61%). Use slightly smaller
    // content box (56%) so square/wide icons sit comfortably inside round masks.
    private const val SAFE_CONTENT_FRACTION = 0.56f
    private const val DEFAULT_BG_COLOR = 0xFF1F2430.toInt()

    data class Layers(
        val foregroundPng: ByteArray,
        val backgroundPng: ByteArray,
        val previewBitmap: Bitmap,
        val backgroundColor: Int,
    )

    fun generate(
        sourceIcon: Bitmap?,
        appName: String,
        preferredBackgroundColor: Int? = null,
    ): Layers {
        val rawSource = sourceIcon?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        // Copy HARDWARE bitmaps (and snapshot external bitmaps) into software ARGB_8888 so
        // getPixel() and software Canvas.drawBitmap() never throw, and to avoid recycled races.
        val tempCopy: Bitmap? =
            if (rawSource != null) {
                runCatching {
                    if (rawSource.config == Bitmap.Config.HARDWARE || rawSource.config == null) {
                        rawSource.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        rawSource.copy(rawSource.config ?: Bitmap.Config.ARGB_8888, false)
                    }
                }.getOrNull()
            } else {
                null
            }
        val safeSource = tempCopy?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
        try {
            val bgColor = preferredBackgroundColor
                ?.let { makeOpaque(it) }
                ?: sampleCornerColor(safeSource)
                ?: DEFAULT_BG_COLOR

            val bgBitmap = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
            Canvas(bgBitmap).drawColor(bgColor)

            val fgBitmap = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
            val fgCanvas = Canvas(fgBitmap)
            fgCanvas.drawColor(Color.TRANSPARENT)

            val maxSide = (CANVAS_SIZE * SAFE_CONTENT_FRACTION).toInt()
            if (safeSource != null) {
                val scale = minOf(
                    maxSide.toFloat() / safeSource.width.toFloat(),
                    maxSide.toFloat() / safeSource.height.toFloat(),
                )
                val drawW = (safeSource.width * scale).toInt().coerceAtLeast(1)
                val drawH = (safeSource.height * scale).toInt().coerceAtLeast(1)
                val left = (CANVAS_SIZE - drawW) / 2f
                val top = (CANVAS_SIZE - drawH) / 2f
                val dest = RectF(left, top, left + drawW, top + drawH)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                fgCanvas.drawBitmap(safeSource, null, dest, paint)
            } else {
                drawMonogram(fgCanvas, appName, bgColor)
            }

            val preview = Bitmap.createBitmap(CANVAS_SIZE, CANVAS_SIZE, Bitmap.Config.ARGB_8888)
            Canvas(preview).apply {
                drawBitmap(bgBitmap, 0f, 0f, null)
                drawBitmap(fgBitmap, 0f, 0f, null)
            }

            val fgBytes = toPng(fgBitmap)
            val bgBytes = toPng(bgBitmap)
            fgBitmap.recycle()
            bgBitmap.recycle()

            return Layers(
                foregroundPng = fgBytes,
                backgroundPng = bgBytes,
                previewBitmap = preview,
                backgroundColor = bgColor,
            )
        } finally {
            tempCopy?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun drawMonogram(canvas: Canvas, appName: String, bgColor: Int) {
        val letter = appName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
        val isDarkBg = (
            0.299 * Color.red(bgColor) +
                0.587 * Color.green(bgColor) +
                0.114 * Color.blue(bgColor)
            ) < 160
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkBg) Color.WHITE else 0xFF18181B.toInt()
            textSize = CANVAS_SIZE * 0.34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bounds = Rect()
        textPaint.getTextBounds(letter, 0, letter.length, bounds)
        val baseline = CANVAS_SIZE / 2f - bounds.exactCenterY()
        canvas.drawText(letter, CANVAS_SIZE / 2f, baseline, textPaint)
    }

    private fun sampleCornerColor(bitmap: Bitmap?): Int? {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2) return null
        if (bitmap.config == Bitmap.Config.HARDWARE) return null
        val samples = listOf(
            bitmap.getPixel(0, 0),
            bitmap.getPixel(bitmap.width - 1, 0),
            bitmap.getPixel(0, bitmap.height - 1),
            bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
        )
        val opaque = samples.filter { Color.alpha(it) >= 220 }
        if (opaque.isEmpty()) return Color.WHITE
        val avgR = opaque.sumOf { Color.red(it) } / opaque.size
        val avgG = opaque.sumOf { Color.green(it) } / opaque.size
        val avgB = opaque.sumOf { Color.blue(it) } / opaque.size
        return Color.rgb(avgR, avgG, avgB)
    }

    private fun makeOpaque(color: Int): Int =
        if (Color.alpha(color) < 255) Color.WHITE else color

    private fun toPng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    fun parseHexColor(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val cleaned = raw.trim().lowercase(Locale.US)
            Color.parseColor(cleaned)
        }.getOrNull()
    }
}
