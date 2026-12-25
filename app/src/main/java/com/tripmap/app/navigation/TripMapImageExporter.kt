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
import android.graphics.Rect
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
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Trip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure geographic basemap snapshot plus exact normalized [0f..1f] projected coordinates inside
 * [cropRect] so poster-grade vector routes, arrows, transport pills, and collision-free pins
 * render identically crisp over both real AMap basemaps and offline cartographic fallbacks.
 */
data class CapturedBaseMap(
    val bitmap: Bitmap,
    val cropRect: Rect,
    val travelerOriginNorm: Map<String, Pair<Float, Float>>,
    val stopNorm: Map<String, Pair<Float, Float>>,
    val legPolylinesNorm: Map<String, List<Pair<Float, Float>>>
)

/**
 * Generates clean, magazine-grade zero-timestamp route map poster cards that can be shared
 * directly to friends on WeChat / system Share Sheet or saved to the system Photo Gallery
 * without requiring recipients to install TripMap.
 */
object TripMapImageExporter {

    const val MAP_WINDOW_ASPECT = 952f / 860f

    private val CIRCLED_NUMBERS = listOf("①", "②", "③", "④", "⑤", "⑥", "⑦", "⑧", "⑨", "⑩")

    internal data class Box2D(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private data class OriginPillItem(
        val initial: String,
        val colorInt: Int,
        val label: String,
        val width: Float
    )

    private sealed interface FlowToken {
        val width: Float

        data class StopNode(
            val badgeText: String,
            val isPrimary: Boolean,
            val name: String,
            override val width: Float
        ) : FlowToken

        data class ModeConnector(
            val label: String,
            override val width: Float
        ) : FlowToken
    }

    private data class SegmentMidpointInfo(
        val x: Float,
        val y: Float,
        val angle: Double,
        val pixelLength: Float,
        val modeLabel: String,
        val accentColor: Int
    )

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

    internal fun overlapArea(a: Box2D, b: Box2D, pad: Float = 0f): Float {
        val ox = min(a.right + pad, b.right) - max(a.left - pad, b.left)
        if (ox <= 0f) return 0f
        val oy = min(a.bottom + pad, b.bottom) - max(a.top - pad, b.top)
        if (oy <= 0f) return 0f
        return ox * oy
    }

    /**
     * Finds the closest non-overlapping label placement around anchor ([anchorX], [anchorY])
     * strictly clamped inside [bounds]. Evaluates inner and outer 8-direction rings so dense
     * urban stops (such as nearby Guangzhou landmarks) never cover each other.
     */
    internal fun findBestNonOverlappingBox(
        anchorX: Float,
        anchorY: Float,
        width: Float,
        height: Float,
        bounds: Box2D,
        occupied: List<Box2D>,
        gap: Float = 18f,
        pad: Float = 8f
    ): Box2D {
        val halfW = width * 0.5f
        val halfH = height * 0.5f
        val minLeft = bounds.left
        val maxLeft = (bounds.right - width).coerceAtLeast(minLeft)
        val minTop = bounds.top
        val maxTop = (bounds.bottom - height).coerceAtLeast(minTop)

        fun clamped(cx: Float, cy: Float): Box2D {
            val l = (cx - halfW).coerceIn(minLeft, maxLeft)
            val t = (cy - halfH).coerceIn(minTop, maxTop)
            return Box2D(l, t, l + width, t + height)
        }

        val candidates = buildList {
            for (ring in listOf(1.0f, 1.85f, 2.7f)) {
                val dy = (halfH + gap) * ring
                val dx = (halfW + gap) * ring
                val diagX = (halfW * 0.78f + gap) * ring
                val diagY = (halfH + gap * 0.85f) * ring
                add(clamped(anchorX, anchorY - dy))             // Top
                add(clamped(anchorX, anchorY + dy))             // Bottom
                add(clamped(anchorX + dx, anchorY))             // Right
                add(clamped(anchorX - dx, anchorY))             // Left
                add(clamped(anchorX + diagX, anchorY - diagY))  // Top-Right
                add(clamped(anchorX - diagX, anchorY - diagY))  // Top-Left
                add(clamped(anchorX + diagX, anchorY + diagY))  // Bottom-Right
                add(clamped(anchorX - diagX, anchorY + diagY))  // Bottom-Left
            }
        }

        var bestBox = candidates.first()
        var bestScore = Float.MAX_VALUE
        for (cand in candidates) {
            var overlap = 0f
            for (occ in occupied) {
                overlap += overlapArea(cand, occ, pad)
            }
            val distPenalty = hypot(
                (cand.centerX - anchorX).toDouble(),
                (cand.centerY - anchorY).toDouble()
            ).toFloat() * 0.08f
            val score = overlap * 100f + distPenalty
            if (overlap == 0f && score < bestScore) {
                bestScore = score
                bestBox = cand
                // First zero-overlap candidate in priority order is usually ideal if close
                if (distPenalty < (halfW + halfH) * 0.25f) return cand
            } else if (score < bestScore) {
                bestScore = score
                bestBox = cand
            }
        }
        return bestBox
    }

    /**
     * Renders a clean, uncluttered Apple-Maps-style cartographic vector basemap and matching
     * normalized [0f..1f] coordinates for offline/demo mode so both real AMap and demo mode
     * share the exact same editorial poster renderer.
     */
    fun renderCleanVectorBaseMap(
        trip: Trip,
        legsById: Map<String, ComputedLeg>,
        isDarkMap: Boolean,
        width: Int = 952,
        height: Int = 860
    ): CapturedBaseMap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scale = width / 952f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                width.toFloat(),
                height.toFloat(),
                if (isDarkMap) intArrayOf(Color.rgb(17, 29, 49), Color.rgb(10, 17, 30))
                else intArrayOf(Color.rgb(241, 245, 249), Color.rgb(231, 239, 235)),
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
        else LatLngPoint(
            (allPoints.minOf { it.lat } + allPoints.maxOf { it.lat }) * 0.5,
            (allPoints.minOf { it.lng } + allPoints.maxOf { it.lng }) * 0.5
        )
        val cosLat = cos(Math.toRadians(center.lat)).coerceAtLeast(0.2)
        val spanLat = if (allPoints.size < 2) 0.095
        else (allPoints.maxOf { it.lat } - allPoints.minOf { it.lat }).coerceAtLeast(0.020)
        val spanLng = if (allPoints.size < 2) 0.105
        else ((allPoints.maxOf { it.lng } - allPoints.minOf { it.lng }) * cosLat).coerceAtLeast(0.022)

        val pxPerDeg = min(
            (width * 0.66f) / spanLng.toFloat(),
            (height * 0.64f) / spanLat.toFloat()
        )
        val cx = width * 0.5f
        val cy = height * 0.5f

        fun projectPx(pt: LatLngPoint): Pair<Float, Float> {
            val x = cx + ((pt.lng - center.lng) * cosLat * pxPerDeg).toFloat()
            val y = cy - ((pt.lat - center.lat) * pxPerDeg).toFloat()
            return x to y
        }

        fun projectNorm(pt: LatLngPoint): Pair<Float, Float> {
            val (x, y) = projectPx(pt)
            return (x / width.toFloat()) to (y / height.toFloat())
        }

        // Subtle urban grid blocks
        val minorRoadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkMap) Color.rgb(25, 39, 61) else Color.rgb(222, 229, 238)
            strokeWidth = 1.8f * scale
        }
        val gridStep = max(spanLat, spanLng) / 6.0
        for (i in -6..6) {
            val latLine = center.lat + i * gridStep
            val p1 = projectPx(LatLngPoint(latLine, center.lng - gridStep * 8.0 / cosLat))
            val p2 = projectPx(LatLngPoint(latLine, center.lng + gridStep * 8.0 / cosLat))
            canvas.drawLine(p1.first, p1.second, p2.first, p2.second, minorRoadPaint)

            val lngLine = center.lng + i * (gridStep / cosLat)
            val p3 = projectPx(LatLngPoint(center.lat - gridStep * 8.0, lngLine))
            val p4 = projectPx(LatLngPoint(center.lat + gridStep * 8.0, lngLine))
            canvas.drawLine(p3.first, p3.second, p4.first, p4.second, minorRoadPaint)
        }

        // Soft stylized parks
        val parkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkMap) Color.argb(90, 16, 78, 62) else Color.argb(130, 187, 230, 204)
        }
        canvas.drawCircle(width * 0.22f, height * 0.24f, 92f * scale, parkPaint)
        canvas.drawCircle(width * 0.78f, height * 0.72f, 110f * scale, parkPaint)
        canvas.drawCircle(width * 0.72f, height * 0.22f, 64f * scale, parkPaint)

        // Stylized waterway ribbon (Pearl River silhouette for Guangzhou, gentle river for other cities)
        val riverOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 34f * scale
            color = if (isDarkMap) Color.rgb(14, 58, 93) else Color.rgb(179, 224, 252)
        }
        val riverCore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 18f * scale
            color = if (isDarkMap) Color.rgb(21, 90, 134) else Color.rgb(206, 236, 254)
        }
        val riverPts = if (trip.city.contains("广州")) {
            listOf(
                LatLngPoint(23.148, 113.214),
                LatLngPoint(23.124, 113.229),
                LatLngPoint(23.106, 113.237),
                LatLngPoint(23.108, 113.255),
                LatLngPoint(23.113, 113.275),
                LatLngPoint(23.111, 113.302),
                LatLngPoint(23.112, 113.330),
                LatLngPoint(23.106, 113.372)
            ).map(::projectPx)
        } else {
            listOf(
                (width * -0.05f) to (height * 0.62f),
                (width * 0.28f) to (height * 0.56f),
                (width * 0.62f) to (height * 0.64f),
                (width * 1.05f) to (height * 0.54f)
            )
        }
        val riverPath = buildSmoothPath(riverPts)
        canvas.drawPath(riverPath, riverOuter)
        canvas.drawPath(riverPath, riverCore)

        // Major arterial roads
        val arterialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 7f * scale
            color = if (isDarkMap) Color.rgb(42, 60, 88) else Color.rgb(255, 255, 255)
        }
        canvas.drawPath(
            buildSmoothPath(
                listOf(
                    (width * -0.04f) to (height * 0.34f),
                    (width * 0.45f) to (height * 0.38f),
                    (width * 1.04f) to (height * 0.31f)
                )
            ),
            arterialPaint
        )
        canvas.drawPath(
            buildSmoothPath(
                listOf(
                    (width * 0.42f) to (height * -0.04f),
                    (width * 0.48f) to (height * 0.48f),
                    (width * 0.54f) to (height * 1.04f)
                )
            ),
            arterialPaint
        )

        val travelerOriginNorm = trip.travelers.associate { t -> t.id to projectNorm(t.origin.point) }
        val stopNorm = trip.stops.associate { s -> s.id to projectNorm(s.point) }
        val legPolylinesNorm = buildMap {
            val firstStop = trip.stops.firstOrNull()
            trip.travelers.forEach { t ->
                if (firstStop != null) {
                    val key = trip.approachLegKey(t.id, firstStop.id)
                    val pts = legsById[key]?.polyline?.takeIf { it.size >= 2 }
                        ?: listOf(t.origin.point, firstStop.point)
                    put(key, pts.map(::projectNorm))
                }
            }
            for (i in 0 until trip.stops.lastIndex) {
                val from = trip.stops[i]
                val to = trip.stops[i + 1]
                val key = trip.sharedLegKey(from.id, to.id)
                val pts = legsById[key]?.polyline?.takeIf { it.size >= 2 }
                    ?: listOf(from.point, to.point)
                put(key, pts.map(::projectNorm))
            }
        }

        return CapturedBaseMap(
            bitmap = bitmap,
            cropRect = Rect(0, 0, width, height),
            travelerOriginNorm = travelerOriginNorm,
            stopNorm = stopNorm,
            legPolylinesNorm = legPolylinesNorm
        )
    }

    /**
     * Composes a polished, 3-zone framed travel route poster card:
     * 1. Clean Editorial Header (Trip title, city/party/stop tag, TripMap emblem — ZERO timestamps)
     * 2. Rounded Inset Hero Map Window (Real AMap or clean vector basemap + vivid directional
     *    routes + floating midpoint transport pills + collision-free numbered pins with leader lines)
     * 3. Structured Visual Route Flow Strip below the map (Colored origins + numbered stop chips
     *    connected by transport mode arrows — ZERO timestamps/durations anywhere!)
     */
    fun composeShareableMapPoster(
        captured: CapturedBaseMap,
        trip: Trip,
        legsById: Map<String, ComputedLeg>,
        isDarkMap: Boolean
    ): Bitmap {
        val posterW = 1080
        val s = posterW / 1080f

        // Theme palette
        val outerBgTop = if (isDarkMap) Color.rgb(7, 11, 21) else Color.rgb(235, 240, 248)
        val outerBgBot = if (isDarkMap) Color.rgb(13, 21, 38) else Color.rgb(245, 247, 251)
        val cardBg = if (isDarkMap) Color.rgb(17, 25, 42) else Color.WHITE
        val cardBorder = if (isDarkMap) Color.argb(46, 255, 255, 255) else Color.argb(20, 15, 23, 42)
        val textPrimary = if (isDarkMap) Color.rgb(248, 250, 252) else Color.rgb(15, 23, 42)
        val textSecondary = if (isDarkMap) Color.rgb(191, 206, 224) else Color.rgb(71, 85, 105)
        val textMuted = if (isDarkMap) Color.rgb(134, 154, 180) else Color.rgb(120, 134, 155)
        val dividerColor = if (isDarkMap) Color.argb(34, 255, 255, 255) else Color.argb(22, 15, 23, 42)
        val accentBlue = if (isDarkMap) Color.rgb(56, 189, 248) else Color.rgb(37, 99, 235)
        val accentRose = if (isDarkMap) Color.rgb(251, 113, 133) else Color.rgb(225, 29, 72)
        val chipBg = if (isDarkMap) Color.rgb(28, 40, 64) else Color.rgb(244, 247, 252)
        val chipBorder = if (isDarkMap) Color.argb(48, 255, 255, 255) else Color.argb(26, 15, 23, 42)

        val outerPad = 34f * s
        val cardLeft = outerPad
        val cardRight = posterW - outerPad
        val cardW = cardRight - cardLeft
        val cardPadH = 30f * s
        val innerW = cardW - cardPadH * 2f

        // Measure Zone 3 (Origin pills + Visual Route Flow pills) first so total poster height fits snugly!
        val travChipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textPrimary
        }
        val stopChipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 25f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textPrimary
        }
        val modeChipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = accentBlue
        }

        // Pre-layout traveler origin chips (includes transport mode toward meeting point; ZERO timestamps)
        val originRows = mutableListOf<MutableList<OriginPillItem>>()
        val originPillH = 48f * s
        val originRowGap = 12f * s
        val originColGap = 12f * s
        val isMulti = trip.travelers.size >= 2
        val firstStopForMeta = trip.stops.firstOrNull()
        if (trip.travelers.isNotEmpty()) {
            var row = mutableListOf<OriginPillItem>()
            var rowW = 0f
            trip.travelers.forEach { t ->
                val atMeet = firstStopForMeta != null && ScheduleCalculator.isSameSpot(
                    t.origin.point, t.origin.name, firstStopForMeta.point, firstStopForMeta.name
                )
                val approachMode = if (firstStopForMeta != null && !atMeet) {
                    val key = trip.approachLegKey(t.id, firstStopForMeta.id)
                    (legsById[key]?.mode ?: t.mode).shortLabel
                } else null
                val raw = when {
                    atMeet && isMulti -> "${t.name} · ${t.origin.name}(汇合处)"
                    approachMode != null -> "${t.name} · ${t.origin.name} · $approachMode"
                    else -> "${t.name} · ${t.origin.name}"
                }
                val maxTextW = (innerW - 76f * s).coerceAtLeast(120f * s)
                val label = ellipsizeText(raw, travChipTextPaint, maxTextW)
                val w = 48f * s + travChipTextPaint.measureText(label) + 22f * s
                val colorInt = (0xFF shl 24) or (t.colorHex.toInt() and 0x00FFFFFF)
                if (row.isNotEmpty() && rowW + originColGap + w > innerW) {
                    originRows.add(row)
                    row = mutableListOf()
                    rowW = 0f
                }
                if (row.isNotEmpty()) rowW += originColGap
                row.add(OriginPillItem(ScheduleCalculator.firstGrapheme(t.name), colorInt, label, w))
                rowW += w
            }
            if (row.isNotEmpty()) originRows.add(row)
        }

        // Pre-layout visual route flow tokens (Stop pill + Mode arrow connector)
        val flowRows = mutableListOf<MutableList<FlowToken>>()
        val flowRowH = 52f * s
        val flowRowGap = 14f * s
        val flowColGap = 10f * s
        val soloStartsAtFirstStop = !isMulti && trip.travelers.size == 1 && firstStopForMeta != null &&
            ScheduleCalculator.isSameSpot(
                trip.travelers.first().origin.point,
                trip.travelers.first().origin.name,
                firstStopForMeta.point,
                firstStopForMeta.name
            )
        if (trip.stops.isNotEmpty()) {
            val tokens = buildList<FlowToken> {
                trip.stops.forEachIndexed { idx, stop ->
                    val shortName = ScheduleCalculator.takeGraphemes(stop.name, 8, "…")
                    val displayName = when {
                        idx == 0 && isMulti -> "$shortName(汇合)"
                        idx == 0 && soloStartsAtFirstStop -> "$shortName(起点)"
                        else -> shortName
                    }
                    val badgeText = when {
                        idx == 0 && isMulti -> "★"
                        idx == 0 && soloStartsAtFirstStop -> "起"
                        else -> "${idx + 1}"
                    }
                    val tw = stopChipTextPaint.measureText(displayName)
                    val nodeW = 48f * s + tw + 22f * s
                    add(FlowToken.StopNode(badgeText, idx == 0, displayName, nodeW))

                    if (idx < trip.stops.lastIndex) {
                        val nextStop = trip.stops[idx + 1]
                        val key = trip.sharedLegKey(stop.id, nextStop.id)
                        val mode = legsById[key]?.mode ?: trip.sharedLegModes[key] ?: TransportMode.TRANSIT
                        val modeLabel = mode.shortLabel
                        val mw = modeChipTextPaint.measureText(modeLabel)
                        val connW = mw + 54f * s
                        add(FlowToken.ModeConnector(modeLabel, connW))
                    }
                }
            }

            var row = mutableListOf<FlowToken>()
            var rowW = 0f
            var i = 0
            while (i < tokens.size) {
                val tok = tokens[i]
                // Keep [ModeConnector] glued with its following [StopNode] so a row never ends
                // with a dangling "[打车]→" arrow at the right edge.
                if (tok is FlowToken.ModeConnector && i + 1 < tokens.size) {
                    val nextStopTok = tokens[i + 1]
                    val pairW = tok.width + flowColGap + nextStopTok.width
                    val neededW = if (row.isEmpty()) pairW else flowColGap + pairW
                    if (row.isNotEmpty() && rowW + neededW > innerW) {
                        flowRows.add(row)
                        row = mutableListOf()
                        rowW = 0f
                    }
                    if (row.isNotEmpty()) rowW += flowColGap
                    row.add(tok)
                    rowW += tok.width
                    // Add paired stop on same row if it fits, otherwise wrap cleanly
                    if (rowW + flowColGap + nextStopTok.width > innerW && row.size > 1) {
                        flowRows.add(row)
                        row = mutableListOf()
                        rowW = 0f
                    }
                    if (row.isNotEmpty()) rowW += flowColGap
                    row.add(nextStopTok)
                    rowW += nextStopTok.width
                    i += 2
                } else {
                    if (row.isNotEmpty() && rowW + flowColGap + tok.width > innerW) {
                        flowRows.add(row)
                        row = mutableListOf()
                        rowW = 0f
                    }
                    if (row.isNotEmpty()) rowW += flowColGap
                    row.add(tok)
                    rowW += tok.width
                    i += 1
                }
            }
            if (row.isNotEmpty()) flowRows.add(row)
        }

        // Calculate clean total poster height dynamically
        val headerH = 142f * s
        val mapW = innerW
        val mapH = (mapW / MAP_WINDOW_ASPECT).roundToInt().toFloat()
        val afterMapGap = 28f * s
        val kickerH = 34f * s
        val originsSectionH = if (originRows.isNotEmpty()) {
            kickerH + originRows.size * originPillH + (originRows.size - 1).coerceAtLeast(0) * originRowGap + 22f * s
        } else 0f
        val routeSectionH = if (flowRows.isNotEmpty()) {
            (if (originRows.isNotEmpty()) 20f * s else 0f) +
                kickerH + flowRows.size * flowRowH + (flowRows.size - 1).coerceAtLeast(0) * flowRowGap + 18f * s
        } else 0f
        val footerH = 66f * s
        val cardH = headerH + mapH + afterMapGap + originsSectionH + routeSectionH + footerH
        val posterH = (outerPad * 2f + cardH).roundToInt().coerceAtLeast(1120)

        val out = Bitmap.createBitmap(posterW, posterH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 0. Soft editorial outer canvas backdrop
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, posterW.toFloat(), posterH.toFloat(),
                intArrayOf(outerBgTop, outerBgBot), null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, posterW.toFloat(), posterH.toFloat(), outerPaint)

        // Main rounded card with soft elevation shadow
        val cardRect = RectF(cardLeft, outerPad, cardRight, outerPad + cardH)
        val cardRadius = 42f * s
        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBg
            setShadowLayer(26f * s, 0f, 10f * s, Color.argb(if (isDarkMap) 130 else 36, 15, 23, 42))
        }
        val cardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * s
            color = cardBorder
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardFillPaint)
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardStrokePaint)

        // ================= ZONE 1: EDITORIAL HEADER =================
        val headerLeft = cardRect.left + cardPadH
        val headerTop = cardRect.top + 30f * s

        // Minimalist right brand mark (measured first so left meta pill never collides on long city names)
        val brandTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textMuted
        }
        val brandLabel = "TripMap"
        val brandW = brandTextPaint.measureText(brandLabel) + 44f * s
        val metaPillH = 38f * s
        val brandRect = RectF(cardRect.right - cardPadH - brandW, headerTop, cardRect.right - cardPadH, headerTop + metaPillH)
        val brandBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = chipBg }
        canvas.drawRoundRect(brandRect, metaPillH / 2f, metaPillH / 2f, brandBgPaint)
        // Tiny 2-dot route emblem inside brand pill
        val dotEmblemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentRose }
        canvas.drawCircle(brandRect.left + 18f * s, brandRect.centerY(), 4.5f * s, dotEmblemPaint)
        dotEmblemPaint.color = accentBlue
        canvas.drawCircle(brandRect.left + 30f * s, brandRect.centerY(), 4.5f * s, dotEmblemPaint)
        val brandY = brandRect.centerY() - (brandTextPaint.descent() + brandTextPaint.ascent()) / 2f
        canvas.drawText(brandLabel, brandRect.left + 40f * s, brandY, brandTextPaint)

        val metaParts = buildList {
            if (trip.city.isNotBlank()) add(trip.city)
            when (trip.travelers.size) {
                0 -> Unit
                1 -> add("单人路线")
                else -> add("${trip.travelers.size}人同行")
            }
            if (trip.stops.isNotEmpty()) add("共${trip.stops.size}站")
        }
        val rawMetaText = metaParts.joinToString(" · ").ifEmpty { "旅行路线图" }
        val metaTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = accentBlue
        }
        val maxMetaTextW = (innerW - brandW - 48f * s).coerceAtLeast(160f * s)
        val metaText = ellipsizeText(rawMetaText, metaTextPaint, maxMetaTextW)
        val metaPillW = metaTextPaint.measureText(metaText) + 32f * s
        val metaRect = RectF(headerLeft, headerTop, headerLeft + metaPillW, headerTop + metaPillH)
        val metaBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isDarkMap) 44 else 24, Color.red(accentBlue), Color.green(accentBlue), Color.blue(accentBlue))
        }
        canvas.drawRoundRect(metaRect, metaPillH / 2f, metaPillH / 2f, metaBgPaint)
        val metaTextY = metaRect.centerY() - (metaTextPaint.descent() + metaTextPaint.ascent()) / 2f
        canvas.drawText(metaText, metaRect.left + 16f * s, metaTextY, metaTextPaint)

        // Main bold Trip Title (ZERO timestamps)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 46f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textPrimary
        }
        val topTitle = ellipsizeText(trip.title.ifBlank { "${trip.city}路线图" }, titlePaint, innerW)
        canvas.drawText(topTitle, headerLeft, headerTop + metaPillH + 56f * s, titlePaint)

        // ================= ZONE 2: HERO ROUNDED MAP WINDOW =================
        val mapLeft = cardRect.left + cardPadH
        val mapTop = cardRect.top + headerH
        val mapRect = RectF(mapLeft, mapTop, mapLeft + mapW, mapTop + mapH)
        val mapRadius = 30f * s
        val mapClipPath = Path().apply {
            addRoundRect(mapRect, mapRadius, mapRadius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(mapClipPath)

        // 2a. Pure geographic basemap cropped cleanly to mapRect
        canvas.drawBitmap(captured.bitmap, captured.cropRect, mapRect, Paint(Paint.FILTER_BITMAP_FLAG))

        // 2b. Subtle contrast veil so vivid route ribbons & numbered pins stand out unmistakably
        val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkMap) Color.argb(34, 9, 14, 26) else Color.argb(26, 248, 250, 252)
        }
        canvas.drawRect(mapRect, veilPaint)

        fun normToMap(norm: Pair<Float, Float>): Pair<Float, Float> {
            return (mapRect.left + norm.first * mapRect.width()) to (mapRect.top + norm.second * mapRect.height())
        }

        val firstStop = trip.stops.firstOrNull()

        val segmentMidpoints = mutableListOf<SegmentMidpointInfo>()

        // 2c. Draw Traveler Approach Routes (glowing dashed colored paths + midpoint directional arrow)
        trip.travelers.forEach { t ->
            if (firstStop == null) return@forEach
            val sameAsMeet = ScheduleCalculator.isSameSpot(t.origin.point, t.origin.name, firstStop.point, firstStop.name)
            if (sameAsMeet) return@forEach

            val key = trip.approachLegKey(t.id, firstStop.id)
            val normPts = captured.legPolylinesNorm[key]?.takeIf { it.size >= 2 }
                ?: listOfNotNull(captured.travelerOriginNorm[t.id], captured.stopNorm[firstStop.id])
            if (normPts.size >= 2) {
                val pxPts = normPts.map(::normToMap)
                val path = buildPolylinePath(pxPts)
                val rgb = t.colorHex.toInt() and 0x00FFFFFF
                val solidColor = (0xFF shl 24) or rgb
                val haloColor = ((if (isDarkMap) 0x44 else 0x30) shl 24) or rgb

                val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 15f * s
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = haloColor
                }
                val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 7f * s
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = solidColor
                    pathEffect = DashPathEffect(floatArrayOf(18f * s, 12f * s), 0f)
                }
                canvas.drawPath(path, haloPaint)
                canvas.drawPath(path, dashPaint)

                val approachLen = polylineLength(pxPts)
                // Directional arrow along approach path pointing toward meeting point
                samplePointAndAngleAt(pxPts, 0.56f)?.let { (mx, my, angle) ->
                    drawFilledArrowhead(canvas, mx, my, angle, 12.5f * s, solidColor, Color.WHITE)
                }
                if (approachLen >= 150f * s) {
                    samplePointAndAngleAt(pxPts, 0.42f)?.let { (mx, my, angle) ->
                        val mode = legsById[key]?.mode ?: t.mode
                        segmentMidpoints.add(SegmentMidpointInfo(mx, my, angle, approachLen, mode.shortLabel, solidColor))
                    }
                }
            }
        }

        // 2d. Draw Shared Multi-Stop Route (crisp outer casing + glowing cobalt/cyan ribbon + white chevrons)

        for (i in 0 until trip.stops.lastIndex) {
            val from = trip.stops[i]
            val to = trip.stops[i + 1]
            val key = trip.sharedLegKey(from.id, to.id)
            val normPts = captured.legPolylinesNorm[key]?.takeIf { it.size >= 2 }
                ?: listOfNotNull(captured.stopNorm[from.id], captured.stopNorm[to.id])
            if (normPts.size >= 2) {
                val pxPts = normPts.map(::normToMap)
                val path = buildPolylinePath(pxPts)
                val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 20f * s
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = if (isDarkMap) Color.argb(95, 56, 189, 248) else Color.argb(235, 255, 255, 255)
                }
                val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 10.5f * s
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = accentBlue
                }
                canvas.drawPath(path, casingPaint)
                canvas.drawPath(path, corePaint)

                val totalLen = polylineLength(pxPts)
                // Draw clean white directional chevrons along the shared route
                val chevronFractions = when {
                    totalLen >= 280f * s -> listOf(0.28f, 0.72f)
                    totalLen >= 90f * s -> listOf(0.50f)
                    else -> emptyList()
                }
                chevronFractions.forEach { frac ->
                    samplePointAndAngleAt(pxPts, frac)?.let { (cxPt, cyPt, angle) ->
                        drawChevron(canvas, cxPt, cyPt, angle, 7.5f * s, if (isDarkMap) Color.rgb(15, 23, 42) else Color.WHITE, 2.8f * s)
                    }
                }

                samplePointAndAngleAt(pxPts, 0.50f)?.let { (mx, my, angle) ->
                    val mode = legsById[key]?.mode ?: trip.sharedLegModes[key] ?: TransportMode.TRANSIT
                    segmentMidpoints.add(SegmentMidpointInfo(mx, my, angle, totalLen, mode.shortLabel, accentBlue))
                }
            }
        }

        // 2e. Draw Exact Coordinate Anchor Dots (origins + stops) and reserve their boxes for collision avoidance
        val occupiedBoxes = mutableListOf<Box2D>()
        val mapInnerBounds = Box2D(
            left = mapRect.left + 16f * s,
            top = mapRect.top + 16f * s,
            right = mapRect.right - 16f * s,
            bottom = mapRect.bottom - 16f * s
        )
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        val stopScreenPts = trip.stops.mapNotNull { stop ->
            captured.stopNorm[stop.id]?.let { stop to normToMap(it) }
        }
        val travelerScreenPts = trip.travelers.mapNotNull { t ->
            captured.travelerOriginNorm[t.id]?.let { t to normToMap(it) }
        }

        // Reserve anchor dot circles so no callout pill covers another pin dot
        stopScreenPts.forEach { (_, pt) ->
            val r = 15f * s
            occupiedBoxes.add(Box2D(pt.first - r, pt.second - r, pt.first + r, pt.second + r))
        }
        travelerScreenPts.forEach { (_, pt) ->
            val r = 14f * s
            occupiedBoxes.add(Box2D(pt.first - r, pt.second - r, pt.first + r, pt.second + r))
        }

        // Paint anchor dots
        travelerScreenPts.forEach { (t, pt) ->
            val colorInt = (0xFF shl 24) or (t.colorHex.toInt() and 0x00FFFFFF)
            dotPaint.color = Color.argb(66, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
            canvas.drawCircle(pt.first, pt.second, 17f * s, dotPaint)
            dotPaint.color = Color.WHITE
            canvas.drawCircle(pt.first, pt.second, 11f * s, dotPaint)
            dotPaint.color = colorInt
            canvas.drawCircle(pt.first, pt.second, 7.5f * s, dotPaint)
        }
        stopScreenPts.forEachIndexed { idx, (_, pt) ->
            val pinColor = if (idx == 0) accentRose else accentBlue
            dotPaint.color = Color.argb(72, Color.red(pinColor), Color.green(pinColor), Color.blue(pinColor))
            canvas.drawCircle(pt.first, pt.second, 19f * s, dotPaint)
            dotPaint.color = Color.WHITE
            canvas.drawCircle(pt.first, pt.second, 12.5f * s, dotPaint)
            dotPaint.color = pinColor
            canvas.drawCircle(pt.first, pt.second, 8.5f * s, dotPaint)
        }

        // 2f. Collision-Free Callout Pills (Stops first -> Origins second -> Transport midpoint badges last)
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkMap) Color.argb(242, 15, 23, 42) else Color.argb(248, 255, 255, 255)
            setShadowLayer(12f * s, 0f, 4f * s, Color.argb(if (isDarkMap) 140 else 65, 15, 23, 42))
        }
        val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * s
        }
        val pillLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 23f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textPrimary
        }
        val pillBadgeNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
        }
        val leaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f * s
            strokeCap = Paint.Cap.ROUND
        }

        // Stop callout pills (NO timestamps!)
        stopScreenPts.forEachIndexed { idx, (stop, pt) ->
            val isFirst = idx == 0
            val pinColor = if (isFirst) accentRose else accentBlue
            val clippedName = ScheduleCalculator.takeGraphemes(stop.name, 7, "…")
            val label = when {
                isFirst && isMulti -> "汇合·$clippedName"
                isFirst && soloStartsAtFirstStop -> "起点·$clippedName"
                else -> clippedName
            }
            val badgeText = when {
                isFirst && isMulti -> "★"
                isFirst && soloStartsAtFirstStop -> "起"
                else -> "${idx + 1}"
            }
            val tw = pillLabelPaint.measureText(label)
            val pillH = 48f * s
            val badgeR = 16f * s
            val pillW = 10f * s + badgeR * 2f + 10f * s + tw + 18f * s

            val box = findBestNonOverlappingBox(
                anchorX = pt.first,
                anchorY = pt.second,
                width = pillW,
                height = pillH,
                bounds = mapInnerBounds,
                occupied = occupiedBoxes,
                gap = 20f * s,
                pad = 8f * s
            )
            occupiedBoxes.add(box)

            // Crisp leader stem starting from the outer rim of the anchor dot to callout pill
            leaderPaint.color = Color.argb(190, Color.red(pinColor), Color.green(pinColor), Color.blue(pinColor))
            val nearestX = pt.first.coerceIn(box.left + 12f * s, box.right - 12f * s)
            val nearestY = pt.second.coerceIn(box.top + 8f * s, box.bottom - 8f * s)
            val ldx = nearestX - pt.first
            val ldy = nearestY - pt.second
            val lDist = hypot(ldx.toDouble(), ldy.toDouble()).toFloat()
            if (lDist > 14f * s) {
                val rim = 12.5f * s / lDist
                canvas.drawLine(pt.first + ldx * rim, pt.second + ldy * rim, nearestX, nearestY, leaderPaint)
            }

            val rect = RectF(box.left, box.top, box.right, box.bottom)
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillBgPaint)
            pillBorderPaint.color = Color.argb(if (isDarkMap) 150 else 95, Color.red(pinColor), Color.green(pinColor), Color.blue(pinColor))
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillBorderPaint)

            val bx = rect.left + 8f * s + badgeR
            val by = rect.centerY()
            dotPaint.color = pinColor
            canvas.drawCircle(bx, by, badgeR, dotPaint)
            val ny = by - (pillBadgeNumPaint.descent() + pillBadgeNumPaint.ascent()) / 2f
            canvas.drawText(badgeText, bx, ny, pillBadgeNumPaint)

            val ty = by - (pillLabelPaint.descent() + pillLabelPaint.ascent()) / 2f
            canvas.drawText(label, bx + badgeR + 9f * s, ty, pillLabelPaint)
        }

        // Traveler origin pills (colored avatar initial + origin name; omit duplicate pill in solo same-start mode)
        val originLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 21f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textSecondary
        }
        travelerScreenPts.forEach { (t, pt) ->
            if (soloStartsAtFirstStop) return@forEach
            val colorInt = (0xFF shl 24) or (t.colorHex.toInt() and 0x00FFFFFF)
            val originShort = ScheduleCalculator.takeGraphemes(t.origin.name, 5, "…")
            val label = if (isMulti) "${t.name}·$originShort" else "起点·$originShort"
            val avatarText = if (isMulti) ScheduleCalculator.firstGrapheme(t.name) else "起"
            val tw = originLabelPaint.measureText(label)
            val pillH = 42f * s
            val badgeR = 14f * s
            val pillW = 8f * s + badgeR * 2f + 8f * s + tw + 16f * s

            val box = findBestNonOverlappingBox(
                anchorX = pt.first,
                anchorY = pt.second,
                width = pillW,
                height = pillH,
                bounds = mapInnerBounds,
                occupied = occupiedBoxes,
                gap = 18f * s,
                pad = 8f * s
            )
            occupiedBoxes.add(box)

            leaderPaint.color = Color.argb(180, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
            val nearestX = pt.first.coerceIn(box.left + 10f * s, box.right - 10f * s)
            val nearestY = pt.second.coerceIn(box.top + 8f * s, box.bottom - 8f * s)
            val ldx = nearestX - pt.first
            val ldy = nearestY - pt.second
            val lDist = hypot(ldx.toDouble(), ldy.toDouble()).toFloat()
            if (lDist > 13f * s) {
                val rim = 11f * s / lDist
                canvas.drawLine(pt.first + ldx * rim, pt.second + ldy * rim, nearestX, nearestY, leaderPaint)
            }

            val rect = RectF(box.left, box.top, box.right, box.bottom)
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillBgPaint)
            pillBorderPaint.color = Color.argb(if (isDarkMap) 150 else 100, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillBorderPaint)

            val bx = rect.left + 7f * s + badgeR
            val by = rect.centerY()
            dotPaint.color = colorInt
            canvas.drawCircle(bx, by, badgeR, dotPaint)
            val iy = by - (pillBadgeNumPaint.descent() + pillBadgeNumPaint.ascent()) / 2f
            canvas.drawText(avatarText, bx, iy, pillBadgeNumPaint)

            val ty = by - (originLabelPaint.descent() + originLabelPaint.ascent()) / 2f
            canvas.drawText(label, bx + badgeR + 8f * s, ty, originLabelPaint)
        }

        // Midpoint floating transport mode badges on spacious shared segments (zero overlap guarantee!)
        val segBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18.5f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = accentBlue
            textAlign = Paint.Align.CENTER
        }
        segmentMidpoints.forEach { seg ->
            if (seg.pixelLength < 105f * s) return@forEach
            val bw = segBadgeTextPaint.measureText(seg.modeLabel) + 26f * s
            val bh = 32f * s
            // Try exact midpoint first, then perpendicular offsets so it stays hugging the route
            val perpAngle = seg.angle + Math.PI / 2.0
            val candidatePoints = listOf(
                seg.x to seg.y,
                (seg.x + cos(perpAngle).toFloat() * 24f * s) to (seg.y + sin(perpAngle).toFloat() * 24f * s),
                (seg.x - cos(perpAngle).toFloat() * 24f * s) to (seg.y - sin(perpAngle).toFloat() * 24f * s)
            )
            val chosen = candidatePoints.firstNotNullOfOrNull { (cxPt, cyPt) ->
                val box = Box2D(
                    (cxPt - bw * 0.5f).coerceIn(mapInnerBounds.left, mapInnerBounds.right - bw),
                    (cyPt - bh * 0.5f).coerceIn(mapInnerBounds.top, mapInnerBounds.bottom - bh),
                    (cxPt - bw * 0.5f).coerceIn(mapInnerBounds.left, mapInnerBounds.right - bw) + bw,
                    (cyPt - bh * 0.5f).coerceIn(mapInnerBounds.top, mapInnerBounds.bottom - bh) + bh
                )
                val collides = occupiedBoxes.any { overlapArea(box, it, 6f * s) > 0f }
                if (!collides) box else null
            }
            if (chosen != null) {
                occupiedBoxes.add(chosen)
                val r = RectF(chosen.left, chosen.top, chosen.right, chosen.bottom)
                val segBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isDarkMap) Color.argb(235, 17, 25, 42) else Color.argb(245, 255, 255, 255)
                }
                canvas.drawRoundRect(r, bh / 2f, bh / 2f, segBg)
                pillBorderPaint.color = Color.argb(if (isDarkMap) 150 else 115, Color.red(seg.accentColor), Color.green(seg.accentColor), Color.blue(seg.accentColor))
                canvas.drawRoundRect(r, bh / 2f, bh / 2f, pillBorderPaint)
                segBadgeTextPaint.color = seg.accentColor
                val ty = r.centerY() - (segBadgeTextPaint.descent() + segBadgeTextPaint.ascent()) / 2f
                canvas.drawText(seg.modeLabel, r.centerX(), ty, segBadgeTextPaint)
            }
        }

        canvas.restore()

        // Crisp hairline border around the rounded map window
        val mapBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * s
            color = cardBorder
        }
        canvas.drawRoundRect(mapRect, mapRadius, mapRadius, mapBorderPaint)

        // ================= ZONE 3: VISUAL ROUTE ITINERARY PANEL (BELOW MAP) =================
        var curY = mapRect.bottom + afterMapGap
        val kickerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 21f * s
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = textMuted
        }
        val chipFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = chipBg }
        val chipStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * s
            color = chipBorder
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 1.6f * s
        }

        // 3a. Colored Origin Pills
        if (originRows.isNotEmpty()) {
            canvas.drawText(if (isMulti) "出发起点" else "我的起点", headerLeft, curY + 20f * s, kickerPaint)
            curY += kickerH
            originRows.forEachIndexed { rIdx, row ->
                var curX = headerLeft
                row.forEach { item ->
                    val rect = RectF(curX, curY, curX + item.width, curY + originPillH)
                    canvas.drawRoundRect(rect, originPillH / 2f, originPillH / 2f, chipFillPaint)
                    canvas.drawRoundRect(rect, originPillH / 2f, originPillH / 2f, chipStrokePaint)

                    val avR = 15f * s
                    val avCx = rect.left + 8f * s + avR
                    val avCy = rect.centerY()
                    dotPaint.color = item.colorInt
                    canvas.drawCircle(avCx, avCy, avR, dotPaint)
                    val avY = avCy - (pillBadgeNumPaint.descent() + pillBadgeNumPaint.ascent()) / 2f
                    canvas.drawText(item.initial, avCx, avY, pillBadgeNumPaint)

                    val lblY = avCy - (travChipTextPaint.descent() + travChipTextPaint.ascent()) / 2f
                    canvas.drawText(item.label, avCx + avR + 10f * s, lblY, travChipTextPaint)
                    curX += item.width + originColGap
                }
                curY += originPillH + if (rIdx < originRows.lastIndex) originRowGap else 22f * s
            }
        }

        // 3b. Visual Route Flow Strip (Stops + Transport Mode Connectors, ZERO timestamps!)
        if (flowRows.isNotEmpty()) {
            if (originRows.isNotEmpty()) {
                canvas.drawLine(headerLeft, curY, cardRect.right - cardPadH, curY, dividerPaint)
                curY += 20f * s
            }
            canvas.drawText("路线顺序", headerLeft, curY + 20f * s, kickerPaint)
            curY += kickerH

            val modeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isDarkMap) 42 else 22, Color.red(accentBlue), Color.green(accentBlue), Color.blue(accentBlue))
            }
            val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 22f * s
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                color = accentBlue
            }

            flowRows.forEachIndexed { rIdx, row ->
                var curX = headerLeft
                row.forEach { token ->
                    when (token) {
                        is FlowToken.StopNode -> {
                            val rect = RectF(curX, curY, curX + token.width, curY + flowRowH)
                            val nodeColor = if (token.isPrimary) accentRose else accentBlue
                            canvas.drawRoundRect(rect, flowRowH / 2f, flowRowH / 2f, chipFillPaint)
                            pillBorderPaint.color = Color.argb(if (isDarkMap) 95 else 60, Color.red(nodeColor), Color.green(nodeColor), Color.blue(nodeColor))
                            canvas.drawRoundRect(rect, flowRowH / 2f, flowRowH / 2f, pillBorderPaint)

                            val badgeR = 16.5f * s
                            val bx = rect.left + 9f * s + badgeR
                            val by = rect.centerY()
                            dotPaint.color = nodeColor
                            canvas.drawCircle(bx, by, badgeR, dotPaint)
                            val ny = by - (pillBadgeNumPaint.descent() + pillBadgeNumPaint.ascent()) / 2f
                            canvas.drawText(token.badgeText, bx, ny, pillBadgeNumPaint)

                            val ty = by - (stopChipTextPaint.descent() + stopChipTextPaint.ascent()) / 2f
                            canvas.drawText(token.name, bx + badgeR + 10f * s, ty, stopChipTextPaint)
                        }

                        is FlowToken.ModeConnector -> {
                            val pillH = 34f * s
                            val pillTop = curY + (flowRowH - pillH) * 0.5f
                            val pillW = token.width - 28f * s
                            val rect = RectF(curX, pillTop, curX + pillW, pillTop + pillH)
                            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, modeBgPaint)
                            val my = rect.centerY() - (modeChipTextPaint.descent() + modeChipTextPaint.ascent()) / 2f
                            canvas.drawText(token.label, rect.left + 13f * s, my, modeChipTextPaint)
                            val ay = rect.centerY() - (arrowPaint.descent() + arrowPaint.ascent()) / 2f
                            canvas.drawText("→", rect.right + 5f * s, ay, arrowPaint)
                        }
                    }
                    curX += token.width + flowColGap
                }
                curY += flowRowH + if (rIdx < flowRows.lastIndex) flowRowGap else 18f * s
            }
        }

        // 3c. Clean Minimalist Footer
        val footerTop = cardRect.bottom - footerH
        canvas.drawLine(headerLeft, footerTop, cardRect.right - cardPadH, footerTop, dividerPaint)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 21f * s
            color = textMuted
        }
        val footerY = footerTop + footerH * 0.54f - (footerPaint.descent() + footerPaint.ascent()) / 2f
        canvas.drawText("纯路线总览 · 好友无需下载即可查看", headerLeft, footerY, footerPaint)
        footerPaint.textAlign = Paint.Align.RIGHT
        footerPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("TripMap 同行地图", cardRect.right - cardPadH, footerY, footerPaint)

        return out
    }

    fun saveBitmapToShareCache(context: Context, bitmap: Bitmap): Uri {
        val dir = File(context.cacheDir, "shared_maps").apply { mkdirs() }
        // Prune older cached route images (keep latest 2 previous files) so each export gets a
        // fresh URI withoutWeChat/system Share Sheet thumbnail cache collisions or cache bloat.
        dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(2)
            ?.forEach { old -> runCatching { old.delete() } }
        val file = File(dir, "TripMap_Route_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)) {
                error("路线海报图片编码失败")
            }
            out.flush()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    suspend fun shareMapImage(context: Context, bitmap: Bitmap, tripTitle: String): Result<Unit> = runCatching {
        val uri = withContext(Dispatchers.IO) { saveBitmapToShareCache(context, bitmap) }
        withContext(Dispatchers.Main) {
            val clip = ClipData.newRawUri("TripMap Route", uri)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, tripTitle.ifBlank { "路线规划图" })
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "分享路线地图给好友").apply {
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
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

    private fun buildPolylinePath(pts: List<Pair<Float, Float>>): Path {
        val path = Path()
        if (pts.isEmpty()) return path
        path.moveTo(pts.first().first, pts.first().second)
        pts.drop(1).forEach { path.lineTo(it.first, it.second) }
        return path
    }

    private fun buildSmoothPath(pts: List<Pair<Float, Float>>): Path {
        val path = Path()
        if (pts.size < 2) return path
        path.moveTo(pts.first().first, pts.first().second)
        for (i in 1 until pts.size) {
            val prev = pts[i - 1]
            val curr = pts[i]
            path.quadTo(prev.first, prev.second, (prev.first + curr.first) * 0.5f, (prev.second + curr.second) * 0.5f)
        }
        path.lineTo(pts.last().first, pts.last().second)
        return path
    }

    private fun polylineLength(pts: List<Pair<Float, Float>>): Float {
        var total = 0f
        for (i in 1 until pts.size) {
            total += hypot(
                (pts[i].first - pts[i - 1].first).toDouble(),
                (pts[i].second - pts[i - 1].second).toDouble()
            ).toFloat()
        }
        return total
    }

    private fun samplePointAndAngleAt(pts: List<Pair<Float, Float>>, fraction: Float): Triple<Float, Float, Double>? {
        if (pts.size < 2) return null
        val total = polylineLength(pts)
        if (total < 1f) return null
        val target = total * fraction.coerceIn(0.05f, 0.95f)
        var acc = 0f
        for (i in 1 until pts.size) {
            val p0 = pts[i - 1]
            val p1 = pts[i]
            val seg = hypot((p1.first - p0.first).toDouble(), (p1.second - p0.second).toDouble()).toFloat()
            if (acc + seg >= target && seg > 0.001f) {
                val t = ((target - acc) / seg).coerceIn(0f, 1f)
                val x = p0.first + (p1.first - p0.first) * t
                val y = p0.second + (p1.second - p0.second) * t
                val angle = atan2((p1.second - p0.second).toDouble(), (p1.first - p0.first).toDouble())
                return Triple(x, y, angle)
            }
            acc += seg
        }
        val a = pts[pts.lastIndex - 1]
        val b = pts.last()
        return Triple(b.first, b.second, atan2((b.second - a.second).toDouble(), (b.first - a.first).toDouble()))
    }

    private fun drawChevron(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angle: Double,
        arm: Float,
        color: Int,
        strokeW: Float
    ) {
        val leftA = angle + Math.toRadians(142.0)
        val rightA = angle - Math.toRadians(142.0)
        val lx = cx + (cos(leftA) * arm).toFloat()
        val ly = cy + (sin(leftA) * arm).toFloat()
        val rx = cx + (cos(rightA) * arm).toFloat()
        val ry = cy + (sin(rightA) * arm).toFloat()
        val path = Path().apply {
            moveTo(lx, ly)
            lineTo(cx, cy)
            lineTo(rx, ry)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        canvas.drawPath(path, paint)
    }

    private fun drawFilledArrowhead(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angle: Double,
        size: Float,
        fillColor: Int,
        strokeColor: Int
    ) {
        val tipX = cx + (cos(angle) * size * 0.55).toFloat()
        val tipY = cy + (sin(angle) * size * 0.55).toFloat()
        val leftA = angle + Math.toRadians(145.0)
        val rightA = angle - Math.toRadians(145.0)
        val lx = tipX + (cos(leftA) * size).toFloat()
        val ly = tipY + (sin(leftA) * size).toFloat()
        val rx = tipX + (cos(rightA) * size).toFloat()
        val ry = tipY + (sin(rightA) * size).toFloat()
        val path = Path().apply {
            moveTo(tipX, tipY)
            lineTo(lx, ly)
            lineTo(rx, ry)
            close()
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            strokeJoin = Paint.Join.ROUND
            color = strokeColor
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        canvas.drawPath(path, strokePaint)
        canvas.drawPath(path, fillPaint)
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}
