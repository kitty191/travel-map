package com.tripmap.app.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.amap.api.maps.model.BitmapDescriptor
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.tripmap.app.engine.ScheduleCalculator
import kotlin.math.ceil

/**
 * Generates crisp, retina-scaled Apple/Liquid-Glass-style custom map pins for AMap TextureMapView,
 * replacing default Android teardrop markers with cohesive avatar & numbered stop badges.
 */
object MapMarkerBitmapFactory {

    fun createTravelerMarker(
        context: Context,
        initial: String,
        caption: String,
        colorArgb: Int,
        isFocused: Boolean,
        isDark: Boolean
    ): BitmapDescriptor {
        val d = context.resources.displayMetrics.density
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = if (isDark) AndroidColor.WHITE else AndroidColor.rgb(15, 23, 42)
        }
        val clipped = ScheduleCalculator.takeGraphemes(caption, 8, "…")
        val textW = labelPaint.measureText(clipped)
        val pillW = textW + 16f * d
        val pillH = 22f * d
        val orbR = 15f * d
        val pad = 8f * d

        val width = ceil(maxOf(pillW, orbR * 2f) + pad * 2f).toInt()
        val height = ceil(pillH + 5f * d + orbR * 2f + pad * 2f).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = width / 2f

        val alphaScale = if (isFocused) 1f else 0.42f

        // Frosted caption pill above orb
        val pillRect = RectF(cx - pillW / 2f, pad, cx + pillW / 2f, pad + pillH)
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) AndroidColor.argb((225 * alphaScale).toInt(), 15, 23, 42)
            else AndroidColor.argb((235 * alphaScale).toInt(), 255, 255, 255)
            setShadowLayer(5f * d, 0f, 2f * d, AndroidColor.argb(65, 15, 23, 42))
        }
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBg)

        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * d
            color = if (isDark) AndroidColor.argb((90 * alphaScale).toInt(), 255, 255, 255)
            else AndroidColor.argb((45 * alphaScale).toInt(), 15, 23, 42)
        }
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBorder)

        labelPaint.alpha = (255 * alphaScale).toInt()
        val textY = pillRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
        canvas.drawText(clipped, cx - textW / 2f, textY, labelPaint)

        // Glowing avatar orb
        val orbCy = pad + pillH + 5f * d + orbR
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            alpha = (if (isFocused) 64 else 24)
        }
        canvas.drawCircle(cx, orbCy, orbR + 4f * d, haloPaint)

        val whiteRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            alpha = (255 * alphaScale).toInt()
            setShadowLayer(4f * d, 0f, 2f * d, AndroidColor.argb(80, 15, 23, 42))
        }
        canvas.drawCircle(cx, orbCy, orbR, whiteRing)

        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorArgb
            alpha = (255 * alphaScale).toInt()
        }
        canvas.drawCircle(cx, orbCy, orbR - 2.6f * d, corePaint)

        val initialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            alpha = (255 * alphaScale).toInt()
            textSize = 13f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val iy = orbCy - (initialPaint.descent() + initialPaint.ascent()) / 2f
        canvas.drawText(ScheduleCalculator.firstGrapheme(initial), cx, iy, initialPaint)

        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }

    fun createStopMarker(
        context: Context,
        orderNumber: Int,
        name: String,
        etaText: String,
        isMeetPoint: Boolean,
        isDark: Boolean
    ): BitmapDescriptor {
        val d = context.resources.displayMetrics.density
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = if (isDark) AndroidColor.WHITE else AndroidColor.rgb(15, 23, 42)
        }
        val etaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = if (isMeetPoint) AndroidColor.rgb(225, 29, 72)
            else if (isDark) AndroidColor.rgb(56, 189, 248) else AndroidColor.rgb(37, 99, 235)
        }

        val label = ScheduleCalculator.takeGraphemes(name, 7, "…")
        val hasEta = etaText.isNotBlank()
        val titleW = titlePaint.measureText(label)
        val etaW = if (hasEta) etaPaint.measureText(etaText) else 0f
        val badgeD = 22f * d
        val pillW = badgeD + 8f * d + titleW + (if (hasEta) 6f * d + etaW else 0f) + 12f * d
        val pillH = 30f * d
        val pointerH = 7f * d
        val pad = 8f * d

        val width = ceil(pillW + pad * 2f).toInt()
        val height = ceil(pillH + pointerH + pad * 2f).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val rect = RectF(pad, pad, pad + pillW, pad + pillH)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDark) AndroidColor.argb(235, 15, 23, 42) else AndroidColor.argb(242, 255, 255, 255)
            setShadowLayer(6f * d, 0f, 3f * d, AndroidColor.argb(85, 15, 23, 42))
        }
        canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, bgPaint)

        // Small triangular pointer dot underneath
        val pinColor = if (isMeetPoint) AndroidColor.rgb(225, 29, 72) else AndroidColor.rgb(37, 99, 235)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pinColor }
        canvas.drawCircle(rect.centerX(), rect.bottom + pointerH * 0.55f, 3.6f * d, dotPaint)

        // Numbered circle badge inside pill
        val badgeCx = rect.left + 4f * d + badgeD / 2f
        val badgeCy = rect.centerY()
        canvas.drawCircle(badgeCx, badgeCy, badgeD / 2f, dotPaint)

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 11.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val numY = badgeCy - (numPaint.descent() + numPaint.ascent()) / 2f
        canvas.drawText(if (isMeetPoint) "★" else "$orderNumber", badgeCx, numY, numPaint)

        // Venue title + optional ETA
        val textX = badgeCx + badgeD / 2f + 6f * d
        val titleY = rect.centerY() - (titlePaint.descent() + titlePaint.ascent()) / 2f
        canvas.drawText(label, textX, titleY, titlePaint)

        if (hasEta) {
            val etaY = rect.centerY() - (etaPaint.descent() + etaPaint.ascent()) / 2f
            canvas.drawText(etaText, textX + titleW + 6f * d, etaY, etaPaint)
        }

        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }
}
