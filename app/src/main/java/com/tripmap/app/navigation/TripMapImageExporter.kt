package com.tripmap.app.navigation

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.Trip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Generates clean, zero-timestamp route map images that can be shared directly to friends
 * on WeChat / system Share Sheet or saved to the system Photo Gallery without requiring
 * recipients to install TripMap.
 */
object TripMapImageExporter {

    private val CIRCLED_NUMBERS = listOf("①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩")

    internal fun buildRouteChainText(trip: Trip): String {
        if (trip.stops.isEmpty()) return ""
        return trip.stops.mapIndexed { idx, stop ->
            val marker = CIRCLED_NUMBERS.getOrElse(idx) { "${idx + 1}." }
            val nextArrow = if (idx < trip.stops.lastIndex) {
                val nextStop = trip.stops[idx + 1]
                val mode = trip.sharedLegModes[trip.sharedLegKey(stop.id, nextStop.id)]
                if (mode != null) " —${mode.shortLabel}→ " else " → "
            } else {
                ""
            }
            "$marker ${stop.name}$nextArrow"
        }.joinToString("")
    }

    /**
     * Composites a clean title pill & compact bottom route legend onto the captured high-res map
     * bitmap. Center-crops ultra-tall phone screen captures to a balanced 3:4 poster ratio ideal
     * for WeChat & preview framing, wraps ALL travelers without dropping any, and intentionally
     * shows ZERO timestamps or durations — pure visual route map only.
     */
    fun composeShareableMapPoster(
        rawMapBitmap: Bitmap,
        trip: Trip,
        isDarkMap: Boolean
    ): Bitmap {
        val rawW = rawMapBitmap.width.coerceAtLeast(1)
        val rawH = rawMapBitmap.height.coerceAtLeast(1)
        // Center-crop both ultra-tall portrait (e.g. 9:20 -> 3:4) and ultra-wide landscape (e.g. 20:9 -> 4:3)
        // so both phones and landscape/foldable screens yield a balanced, readable map poster.
        val cropW = min(rawW, (rawH * 4f / 3f).roundToInt().coerceAtLeast(1))
        val cropH = min(rawH, (cropW * 4f / 3f).roundToInt().coerceAtLeast(1))
        val cropLeft = ((rawW - cropW) / 2f).roundToInt().coerceAtLeast(0)
        val cropTop = ((rawH - cropH) / 2f).roundToInt().coerceAtLeast(0)
        val srcRect = android.graphics.Rect(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH)

        val shortSide = min(cropW, cropH).coerceAtLeast(1)
        val targetShort = shortSide.coerceAtLeast(720)
        val w = (cropW.toFloat() * targetShort / shortSide).roundToInt().coerceAtLeast(720)
        val h = (cropH.toFloat() * targetShort / shortSide).roundToInt().coerceAtLeast(720)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scale = min(w, h) / 1080f

        // 1. Draw the clean high-res cropped map snapshot filling the poster
        canvas.drawBitmap(rawMapBitmap, srcRect, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))

        val cardBgColor = if (isDarkMap) Color.argb(228, 15, 23, 42) else Color.argb(236, 255, 255, 255)
        val borderColor = if (isDarkMap) Color.argb(50, 255, 255, 255) else Color.argb(28, 15, 23, 42)
        val primaryText = if (isDarkMap) Color.rgb(248, 250, 252) else Color.rgb(15, 23, 42)
        val secondaryText = if (isDarkMap) Color.rgb(203, 213, 225) else Color.rgb(71, 85, 105)
        val accentBlue = if (isDarkMap) Color.rgb(56, 189, 248) else Color.rgb(37, 99, 235)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBgColor
            setShadowLayer(18f * scale, 0f, 6f * scale, Color.argb(if (isDarkMap) 120 else 45, 15, 23, 42))
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * scale
            color = borderColor
        }

        // 2. Minimal Top Title Pill (Trip Name + City + Stop Count — ZERO timestamps)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryText
            textSize = 40f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryText
            textSize = 27f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val topTitle = trip.title.ifBlank { "${trip.city}路线图" }
        val metaParts = buildList {
            if (trip.city.isNotBlank()) add(trip.city)
            if (trip.travelers.size > 1) add("${trip.travelers.size}人同行")
            if (trip.stops.isNotEmpty()) add("共${trip.stops.size}站")
        }
        val topSubtitle = metaParts.joinToString(" · ")

        val marginH = 38f * scale
        val topY = 40f * scale
        val topTextW = max(titlePaint.measureText(topTitle), subtitlePaint.measureText(topSubtitle))
        val topPillW = min(w - marginH * 2f - 120f * scale, topTextW + 84f * scale).coerceAtLeast(240f * scale)
        val topPillH = if (topSubtitle.isNotEmpty()) 120f * scale else 84f * scale
        val topRect = RectF(marginH, topY, marginH + topPillW, topY + topPillH)
        canvas.drawRoundRect(topRect, 30f * scale, 30f * scale, cardPaint)
        canvas.drawRoundRect(topRect, 30f * scale, 30f * scale, borderPaint)

        val clipTitle = ellipsizeText(topTitle, titlePaint, topPillW - 64f * scale)
        canvas.drawText(clipTitle, topRect.left + 32f * scale, topRect.top + 52f * scale, titlePaint)
        if (topSubtitle.isNotEmpty()) {
            val clipSub = ellipsizeText(topSubtitle, subtitlePaint, topPillW - 64f * scale)
            canvas.drawText(clipSub, topRect.left + 32f * scale, topRect.top + 94f * scale, subtitlePaint)
        }

        // 3. Compact Bottom Floating Route Legend (Multi-row wrapped origins + Ordered route stops, ZERO times)
        val routeText = buildRouteChainText(trip)
        val hasLegendContent = trip.travelers.isNotEmpty() || routeText.isNotEmpty()
        if (hasLegendContent) {
            val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryText
                textSize = 29f * scale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val travPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = secondaryText
                textSize = 25f * scale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val innerMaxW = w - marginH * 2f - 64f * scale
            val dotR = 9f * scale
            val chipGap = 22f * scale
            val dotTextGap = 10f * scale

            // Flow-wrap all travelers into rows so no traveler is ever silently dropped
            data class TravelerChip(val colorInt: Int, val label: String, val width: Float)
            val travelerRows = mutableListOf<MutableList<TravelerChip>>()
            var currentRow = mutableListOf<TravelerChip>()
            var currentRowW = 0f
            trip.travelers.forEach { t ->
                val rawLabel = "${t.name}(${t.origin.name})"
                val maxLabelW = (innerMaxW - dotR * 2f - dotTextGap).coerceAtLeast(80f * scale)
                val clipped = ellipsizeText(rawLabel, travPaint, maxLabelW)
                val chipW = dotR * 2f + dotTextGap + travPaint.measureText(clipped)
                val colorInt = (0xFF shl 24) or (t.colorHex.toInt() and 0x00FFFFFF)
                if (currentRow.isNotEmpty() && currentRowW + chipGap + chipW > innerMaxW) {
                    travelerRows.add(currentRow)
                    currentRow = mutableListOf()
                    currentRowW = 0f
                }
                if (currentRow.isNotEmpty()) currentRowW += chipGap
                currentRow.add(TravelerChip(colorInt, clipped, chipW))
                currentRowW += chipW
            }
            if (currentRow.isNotEmpty()) travelerRows.add(currentRow)

            val routeLines = if (routeText.isNotEmpty()) wrapTextLines(routeText, legendPaint, innerMaxW, maxLines = 3) else emptyList()

            val padV = 24f * scale
            val travRowH = 38f * scale
            val travBlockH = travelerRows.size * travRowH
            val gapBetween = if (travelerRows.isNotEmpty() && routeLines.isNotEmpty()) 14f * scale else 0f
            val lineH = 40f * scale
            val bottomCardH = padV * 2f + travBlockH + gapBetween + routeLines.size * lineH
            val bottomMargin = 40f * scale
            val bottomRect = RectF(
                marginH,
                h - bottomMargin - bottomCardH,
                w - marginH,
                h - bottomMargin
            )
            canvas.drawRoundRect(bottomRect, 30f * scale, 30f * scale, cardPaint)
            canvas.drawRoundRect(bottomRect, 30f * scale, 30f * scale, borderPaint)

            var curY = bottomRect.top + padV
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            travelerRows.forEach { row ->
                var curX = bottomRect.left + 32f * scale
                val baselineY = curY + 26f * scale
                val centerY = baselineY - 8.5f * scale
                row.forEach { chip ->
                    dotPaint.color = chip.colorInt
                    canvas.drawCircle(curX + dotR, centerY, dotR, dotPaint)
                    canvas.drawText(chip.label, curX + dotR * 2f + dotTextGap, baselineY, travPaint)
                    curX += chip.width + chipGap
                }
                curY += travRowH
            }

            if (travelerRows.isNotEmpty() && routeLines.isNotEmpty()) {
                curY += gapBetween
            }

            if (routeLines.isNotEmpty()) {
                legendPaint.color = primaryText
                routeLines.forEachIndexed { idx, line ->
                    canvas.drawText(line, bottomRect.left + 32f * scale, curY + 30f * scale + idx * lineH, legendPaint)
                }
            }
        }

        // Subtle tiny watermark corner pill
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentBlue
            alpha = 180
            textSize = 22f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("TripMap", w - marginH - 10f * scale, topY + 36f * scale, brandPaint)

        return out
    }

    /**
     * Offline/demo vector fallback map renderer when AMap MapView is unavailable or in demo mode.
     * Renders clean geographic roads, routes, and numbered pins in balanced 3:4 poster framing with ZERO timestamps.
     */
    fun renderFallbackVectorMap(
        trip: Trip,
        legsById: Map<String, ComputedLeg>,
        isDarkMap: Boolean,
        width: Int = 1080,
        height: Int = 1440
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scale = width / 1080f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                if (isDarkMap) intArrayOf(Color.rgb(19, 34, 56), Color.rgb(7, 12, 23))
                else intArrayOf(Color.rgb(242, 245, 248), Color.rgb(231, 239, 234)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val allPoints = buildList {
            trip.travelers.forEach { add(it.origin.point) }
            trip.stops.forEach { add(it.point) }
            legsById.values.forEach { addAll(it.polyline) }
        }
        val center = if (allPoints.isEmpty()) LatLngPoint(23.116, 113.275)
        else LatLngPoint(allPoints.map { it.lat }.average(), allPoints.map { it.lng }.average())
        val cosLat = cos(Math.toRadians(center.lat))
        val span = if (allPoints.size < 2) 0.12
        else {
            val latSpan = (allPoints.maxOf { it.lat } - allPoints.minOf { it.lat }).coerceAtLeast(0.024)
            val lngSpan = ((allPoints.maxOf { it.lng } - allPoints.minOf { it.lng }) * cosLat).coerceAtLeast(0.024)
            max(latSpan, lngSpan) * 1.65
        }
        val pxPerDeg = min(width * 0.72f, height * 0.48f) / span.toFloat()
        val cx = width * 0.5f
        val cy = height * 0.46f

        fun project(pt: LatLngPoint): Pair<Float, Float> {
            val x = cx + ((pt.lng - center.lng) * cosLat * pxPerDeg).toFloat()
            val y = cy - ((pt.lat - center.lat) * pxPerDeg).toFloat()
            return x to y
        }

        // Clean background urban grid
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkMap) Color.rgb(27, 43, 65) else Color.rgb(220, 228, 238)
            strokeWidth = 2f * scale
        }
        for (i in -6..6) {
            val latLine = center.lat + i * (span / 9.0)
            val p1 = project(LatLngPoint(latLine, center.lng - span))
            val p2 = project(LatLngPoint(latLine, center.lng + span))
            canvas.drawLine(p1.first, p1.second, p2.first, p2.second, gridPaint)
            val lngLine = center.lng + i * (span / 9.0)
            val p3 = project(LatLngPoint(center.lat - span, lngLine))
            val p4 = project(LatLngPoint(center.lat + span, lngLine))
            canvas.drawLine(p3.first, p3.second, p4.first, p4.second, gridPaint)
        }

        // Traveler dashed approach lines
        val firstStop = trip.stops.firstOrNull()
        trip.travelers.forEach { t ->
            val key = firstStop?.let { trip.approachLegKey(t.id, it.id) }
            val pts = key?.let { legsById[it]?.polyline }
                ?: listOfNotNull(t.origin.point, firstStop?.point)
            if (pts.size >= 2) {
                val path = Path()
                val start = project(pts.first())
                path.moveTo(start.first, start.second)
                pts.drop(1).forEach {
                    val p = project(it)
                    path.lineTo(p.first, p.second)
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 9f * scale
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = (0xFF shl 24) or (t.colorHex.toInt() and 0x00FFFFFF)
                    pathEffect = DashPathEffect(floatArrayOf(24f * scale, 16f * scale), 0f)
                }
                canvas.drawPath(path, paint)
            }
        }

        // Shared solid route lines
        val sharedColor = if (isDarkMap) Color.rgb(56, 189, 248) else Color.rgb(37, 99, 235)
        for (i in 0 until trip.stops.lastIndex) {
            val from = trip.stops[i]
            val to = trip.stops[i + 1]
            val pts = legsById[trip.sharedLegKey(from.id, to.id)]?.polyline ?: listOf(from.point, to.point)
            if (pts.size >= 2) {
                val path = Path()
                val start = project(pts.first())
                path.moveTo(start.first, start.second)
                pts.drop(1).forEach {
                    val p = project(it)
                    path.lineTo(p.first, p.second)
                }
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 22f * scale
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = if (isDarkMap) Color.argb(95, 56, 189, 248) else Color.argb(200, 255, 255, 255)
                }
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 11f * scale
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = sharedColor
                }
                canvas.drawPath(path, glow)
                canvas.drawPath(path, line)
            }
        }

        // Draw traveler origin markers
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 26f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = if (isDarkMap) Color.WHITE else Color.rgb(15, 23, 42)
        }
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkMap) Color.argb(230, 15, 23, 42) else Color.argb(242, 255, 255, 255)
        }
        val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG)

        trip.travelers.forEach { t ->
            val (rawPx, rawPy) = project(t.origin.point)
            // Offset slightly below Stop 0 when traveler's origin IS the meeting point so both remain visible
            val overlapsMeet = firstStop != null &&
                ScheduleCalculator.isSameSpot(t.origin.point, t.origin.name, firstStop.point, firstStop.name)
            val px = rawPx
            val py = if (overlapsMeet) rawPy + 26f * scale else rawPy
            val color = (0xFF shl 24) or (t.colorHex.toInt() and 0x00FFFFFF)
            circlePaint.color = Color.WHITE
            canvas.drawCircle(px, py, 24f * scale, circlePaint)
            circlePaint.color = color
            canvas.drawCircle(px, py, 19f * scale, circlePaint)
            val ty = py - (badgeText.descent() + badgeText.ascent()) / 2f
            canvas.drawText(t.name.take(1), px, ty, badgeText)
        }

        // Draw clean numbered stop badges + exact coordinate anchor dots (NO timestamps)
        val edgePad = 28f * scale
        trip.stops.forEachIndexed { idx, stop ->
            val (px, py) = project(stop.point)
            val isFirst = idx == 0
            val pinColor = if (isFirst) Color.rgb(225, 29, 72) else Color.rgb(37, 99, 235)

            // Exact geographic anchor dot so route polylines visually connect to each stop
            circlePaint.color = Color.argb(64, Color.red(pinColor), Color.green(pinColor), Color.blue(pinColor))
            canvas.drawCircle(px, py, 16f * scale, circlePaint)
            circlePaint.color = Color.WHITE
            canvas.drawCircle(px, py, 10.5f * scale, circlePaint)
            circlePaint.color = pinColor
            canvas.drawCircle(px, py, 7f * scale, circlePaint)

            val txt = if (stop.name.length > 8) stop.name.take(7) + "…" else stop.name
            val tw = labelPaint.measureText(txt)
            val pillW = 46f * scale + tw + 26f * scale
            val pillH = 54f * scale
            val maxLeft = (width - edgePad - pillW).coerceAtLeast(edgePad)
            val pillLeft = (px - pillW / 2f).coerceIn(edgePad, maxLeft)
            val pillBottom = (py - 16f * scale).coerceAtLeast(edgePad + pillH)
            val rect = RectF(pillLeft, pillBottom - pillH, pillLeft + pillW, pillBottom)
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillBg)
            circlePaint.color = pinColor
            val bx = rect.left + 28f * scale
            val by = rect.centerY()
            canvas.drawCircle(bx, by, 18f * scale, circlePaint)
            val ny = by - (badgeText.descent() + badgeText.ascent()) / 2f
            canvas.drawText(if (isFirst) "★" else "${idx + 1}", bx, ny, badgeText)
            val labelY = by - (labelPaint.descent() + labelPaint.ascent()) / 2f
            canvas.drawText(txt, bx + 26f * scale, labelY, labelPaint)
        }

        return bitmap
    }

    fun saveBitmapToShareCache(context: Context, bitmap: Bitmap): Uri {
        val dir = File(context.cacheDir, "shared_maps").apply { mkdirs() }
        val file = File(dir, "TripMap_Route.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            out.flush()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun shareMapImage(context: Context, bitmap: Bitmap, tripTitle: String): Result<Unit> = runCatching {
        val uri = withContext(Dispatchers.IO) { saveBitmapToShareCache(context, bitmap) }
        withContext(Dispatchers.Main) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, tripTitle.ifBlank { "路线规划图" })
                clipData = ClipData.newRawUri("TripMap Route", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "分享路线地图给好友").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    suspend fun saveMapImageToGallery(context: Context, bitmap: Bitmap, tripTitle: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeTitle = tripTitle.replace(Regex("[^\\w\\u4e00-\\u9fa5-]"), "_").take(24).ifBlank { "TripMap" }
                val fileName = "${safeTitle}_${System.currentTimeMillis() % 100000}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TripMap")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("无法写入系统相册")
                try {
                    resolver.openOutputStream(uri)?.use { stream ->
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)) {
                            error("图片压缩保存失败")
                        }
                    } ?: error("无法打开相册输出流")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
                "Pictures/TripMap/$fileName"
            }
        }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        if (text.isEmpty() || maxWidth <= 0f) return emptyList()
        val lines = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty() && lines.size < maxLines) {
            if (lines.size == maxLines - 1) {
                lines += ellipsizeText(remaining, paint, maxWidth)
                break
            }
            val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
            if (count >= remaining.length) {
                lines += remaining
                break
            }
            // Prefer breaking nicely before a space or a circled stop marker (②..⑩)
            val slice = remaining.substring(0, count)
            val stopMarkerPos = CIRCLED_NUMBERS.drop(1).maxOfOrNull { marker -> slice.lastIndexOf(marker) } ?: -1
            val niceBreak = max(slice.lastIndexOf(' '), stopMarkerPos).let { pos ->
                if (pos > count / 2) pos else count
            }
            lines += remaining.substring(0, niceBreak).trimEnd()
            remaining = remaining.substring(niceBreak).trimStart()
        }
        return lines
    }
}
