package com.tripmap.app.ui.map

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.CameraPosition
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.tripmap.app.BuildConfig
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.engine.TripScheduleResult
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.LegType
import com.tripmap.app.model.Trip
import kotlin.math.cos
import kotlin.math.max

/**
 * Unified Map Layer:
 * - Automatically mounts real AMap TextureMapView (compatible with Android 13+ AGSL Liquid Glass!)
 *   whenever AMAP_ANDROID_KEY is configured in local.properties.
 * - Falls back to an interactive, pan/pinch-zoomable stylized Guangzhou map canvas when no key is set
 *   so users can immediately test Liquid Glass optical refraction and all multi-origin features.
 */
@Composable
fun TripMapCanvas(
    trip: Trip,
    legsById: Map<String, ComputedLeg>,
    schedule: TripScheduleResult,
    selectedTravelerId: String?,
    selectedLegId: String?,
    forceDemoCanvas: Boolean,
    bottomSheetFraction: Float,
    onMapCameraMoved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val useRealAmap = BuildConfig.AMAP_ANDROID_KEY.isNotBlank() && !forceDemoCanvas

    if (useRealAmap) {
        RealAmapTextureLayer(
            trip = trip,
            legsById = legsById,
            schedule = schedule,
            selectedTravelerId = selectedTravelerId,
            selectedLegId = selectedLegId,
            bottomSheetFraction = bottomSheetFraction,
            onMapCameraMoved = onMapCameraMoved,
            modifier = modifier
        )
    } else {
        InteractiveDemoMapCanvas(
            trip = trip,
            legsById = legsById,
            schedule = schedule,
            selectedTravelerId = selectedTravelerId,
            selectedLegId = selectedLegId,
            onMapCameraMoved = onMapCameraMoved,
            modifier = modifier
        )
    }
}

@Composable
private fun RealAmapTextureLayer(
    trip: Trip,
    legsById: Map<String, ComputedLeg>,
    schedule: TripScheduleResult,
    selectedTravelerId: String?,
    selectedLegId: String?,
    bottomSheetFraction: Float,
    onMapCameraMoved: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember { TextureMapView(context) }
    var aMapRef by remember { mutableStateOf<AMap?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        mapView.onCreate(null)
        val aMap = mapView.map
        aMapRef = aMap
        aMap.uiSettings.apply {
            isZoomControlsEnabled = false
            isScaleControlsEnabled = true
            isCompassEnabled = false
        }
        aMap.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
            override fun onCameraChange(position: CameraPosition?) {
                onMapCameraMoved()
            }

            override fun onCameraChangeFinish(position: CameraPosition?) {
                onMapCameraMoved()
            }
        })

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(trip, legsById, selectedTravelerId, selectedLegId, bottomSheetFraction, aMapRef) {
        val aMap = aMapRef ?: return@LaunchedEffect
        aMap.clear()

        val boundsBuilder = LatLngBounds.Builder()
        var pointCount = 0

        val hasFocus = selectedTravelerId != null || selectedLegId != null

        // Draw approach legs (dashed per traveler color)
        trip.travelers.forEach { traveler ->
            val firstStop = trip.stops.firstOrNull()
            val legKey = firstStop?.let { trip.approachLegKey(traveler.id, it.id) }
            val leg = legKey?.let { legsById[it] }
            val focused = !hasFocus || selectedTravelerId == traveler.id || selectedLegId == legKey
            val alpha = if (focused) 0xFF else 0x42
            val argb = (alpha shl 24) or (traveler.colorHex.toInt() and 0x00FFFFFF)

            val pts = leg?.polyline?.map { LatLng(it.lat, it.lng) }
                ?: listOfNotNull(
                    LatLng(traveler.origin.point.lat, traveler.origin.point.lng),
                    firstStop?.let { LatLng(it.point.lat, it.point.lng) }
                )

            if (pts.size >= 2) {
                aMap.addPolyline(
                    PolylineOptions()
                        .addAll(pts)
                        .width(if (focused) 12f else 8f)
                        .color(argb)
                        .setDottedLine(true)
                        .setDottedLineType(PolylineOptions.DOTTEDLINE_TYPE_CIRCLE)
                )
            }

            val originLatLng = LatLng(traveler.origin.point.lat, traveler.origin.point.lng)
            aMap.addMarker(
                MarkerOptions()
                    .position(originLatLng)
                    .title("${traveler.name} · 起点")
                    .snippet(traveler.origin.name)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
            )
            if (focused) {
                boundsBuilder.include(originLatLng)
                pointCount++
            }
        }

        // Draw shared route legs (bold solid deep blue)
        for (i in 0 until trip.stops.lastIndex) {
            val from = trip.stops[i]
            val to = trip.stops[i + 1]
            val key = trip.sharedLegKey(from.id, to.id)
            val leg = legsById[key]
            val focused = !hasFocus || selectedLegId == key
            val alpha = if (focused) 0xFF else 0x44
            val primaryColor = (alpha shl 24) or 0x002563EB

            val pts = leg?.polyline?.map { LatLng(it.lat, it.lng) }
                ?: listOf(LatLng(from.point.lat, from.point.lng), LatLng(to.point.lat, to.point.lng))

            if (pts.size >= 2) {
                if (focused) {
                    aMap.addPolyline(
                        PolylineOptions()
                            .addAll(pts)
                            .width(22f)
                            .color(AndroidColor.argb(210, 255, 255, 255))
                    )
                }
                aMap.addPolyline(
                    PolylineOptions()
                        .addAll(pts)
                        .width(if (focused) 14f else 9f)
                        .color(primaryColor)
                )
            }
        }

        // Draw numbered stop markers
        schedule.stopSchedules.forEach { stopSched ->
            val latLng = LatLng(stopSched.stop.point.lat, stopSched.stop.point.lng)
            val badge = if (stopSched.index == 0) "会合点 #1" else "第 ${stopSched.index + 1} 站"
            aMap.addMarker(
                MarkerOptions()
                    .position(latLng)
                    .title("$badge · ${stopSched.stop.name}")
                    .snippet("${ScheduleCalculator.formatMinuteOfDay(stopSched.arriveMinute)} ~ ${ScheduleCalculator.formatMinuteOfDay(stopSched.leaveMinute)}")
                    .icon(
                        BitmapDescriptorFactory.defaultMarker(
                            if (stopSched.index == 0) BitmapDescriptorFactory.HUE_ROSE
                            else BitmapDescriptorFactory.HUE_BLUE
                        )
                    )
            )
            boundsBuilder.include(latLng)
            pointCount++
        }

        if (pointCount >= 2) {
            val bottomPadding = (mapView.height * bottomSheetFraction).toInt().coerceAtLeast(180)
            runCatching {
                aMap.animateCamera(
                    CameraUpdateFactory.newLatLngBoundsRect(
                        boundsBuilder.build(),
                        110,
                        110,
                        240,
                        bottomPadding + 80
                    )
                )
            }
        }
        onMapCameraMoved()
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.fillMaxSize()
    )
}

/**
 * Rich, stylized interactive map canvas for immediate Liquid Glass testing before entering an AMap Key.
 * Renders real projected Guangzhou geography (Pearl River, parks, avenues) + all multi-origin routes & markers.
 */
@Composable
private fun InteractiveDemoMapCanvas(
    trip: Trip,
    legsById: Map<String, ComputedLeg>,
    schedule: TripScheduleResult,
    selectedTravelerId: String?,
    selectedLegId: String?,
    onMapCameraMoved: () -> Unit,
    modifier: Modifier = Modifier
) {
    var zoom by remember { mutableFloatStateOf(1.0f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val allPoints = remember(trip, legsById) {
        buildList {
            trip.travelers.forEach { add(it.origin.point) }
            trip.stops.forEach { add(it.point) }
            legsById.values.forEach { addAll(it.polyline) }
        }
    }

    val centerPoint = remember(allPoints) {
        if (allPoints.isEmpty()) LatLngPoint(23.118, 113.275)
        else LatLngPoint(
            lat = allPoints.map { it.lat }.average(),
            lng = allPoints.map { it.lng }.average()
        )
    }

    val baseSpan = remember(allPoints) {
        if (allPoints.size < 2) 0.14
        else {
            val latSpan = (allPoints.maxOf { it.lat } - allPoints.minOf { it.lat }).coerceAtLeast(0.03)
            val lngSpan = (allPoints.maxOf { it.lng } - allPoints.minOf { it.lng }).coerceAtLeast(0.03)
            max(latSpan, lngSpan) * 1.38
        }
    }

    val textPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFFEAF2F8), Color(0xFFF3F7FA), Color(0xFFE7F1EC))
                )
            )
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(0.65f, 4.2f)
                    panOffset += pan
                    onMapCameraMoved()
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cosLat = cos(Math.toRadians(centerPoint.lat))
            val pixelsPerDeg = (minOf(size.width, size.height) / baseSpan.toFloat()) * zoom
            val originScreen = Offset(size.width * 0.5f, size.height * 0.36f) + panOffset

            fun project(pt: LatLngPoint): Offset {
                val dx = ((pt.lng - centerPoint.lng) * cosLat * pixelsPerDeg).toFloat()
                val dy = (-(pt.lat - centerPoint.lat) * pixelsPerDeg).toFloat()
                return Offset(originScreen.x + dx, originScreen.y + dy)
            }

            // 1. Stylized Guangzhou Parks & Green Belts (vibrant colors make Liquid Glass refraction pop!)
            drawDemoPark(project(LatLngPoint(23.1404, 113.2647)), 68f * zoom, Color(0xFFA7E3BE))
            drawDemoPark(project(LatLngPoint(23.1220, 113.3240)), 52f * zoom, Color(0xFFB5E8C8))
            drawDemoPark(project(LatLngPoint(23.0950, 113.2980)), 78f * zoom, Color(0xFF9EDFB8))
            drawDemoPark(project(LatLngPoint(23.1330, 113.2300)), 54f * zoom, Color(0xFFBDEBD0))

            // 2. Flowing Pearl River (珠江) waterway
            val riverPts = listOf(
                LatLngPoint(23.135, 113.195),
                LatLngPoint(23.112, 113.235),
                LatLngPoint(23.106, 113.246),
                LatLngPoint(23.112, 113.268),
                LatLngPoint(23.110, 113.296),
                LatLngPoint(23.111, 113.326),
                LatLngPoint(23.108, 113.368)
            ).map(::project)
            val riverPath = Path().apply {
                moveTo(riverPts.first().x, riverPts.first().y)
                for (i in 1 until riverPts.size) {
                    val prev = riverPts[i - 1]
                    val curr = riverPts[i]
                    quadraticBezierTo(prev.x, prev.y, (prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
                }
                lineTo(riverPts.last().x, riverPts.last().y)
            }
            drawPath(
                path = riverPath,
                color = Color(0xFF7DD3FC).copy(alpha = 0.72f),
                style = Stroke(width = 34f * zoom, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = riverPath,
                color = Color(0xFF38BDF8).copy(alpha = 0.42f),
                style = Stroke(width = 16f * zoom, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 3. Urban arterial avenues grid
            val roadColor = Color.White.copy(alpha = 0.86f)
            val minorRoadColor = Color(0xFFCBD5E1).copy(alpha = 0.48f)
            for (g in -6..6) {
                val latLine = centerPoint.lat + g * 0.018
                val p1 = project(LatLngPoint(latLine, centerPoint.lng - 0.25))
                val p2 = project(LatLngPoint(latLine, centerPoint.lng + 0.25))
                drawLine(if (g % 2 == 0) roadColor else minorRoadColor, p1, p2, strokeWidth = if (g % 2 == 0) 6f * zoom else 2.2f * zoom)

                val lngLine = centerPoint.lng + g * 0.020
                val v1 = project(LatLngPoint(centerPoint.lat - 0.25, lngLine))
                val v2 = project(LatLngPoint(centerPoint.lat + 0.25, lngLine))
                drawLine(if (g % 2 == 0) roadColor else minorRoadColor, v1, v2, strokeWidth = if (g % 2 == 0) 6f * zoom else 2.2f * zoom)
            }

            val hasFocus = selectedTravelerId != null || selectedLegId != null

            // 4. Traveler approach routes (dashed colored polylines)
            val firstStop = trip.stops.firstOrNull()
            trip.travelers.forEach { traveler ->
                val legKey = firstStop?.let { trip.approachLegKey(traveler.id, it.id) }
                val leg = legKey?.let { legsById[it] }
                val focused = !hasFocus || selectedTravelerId == traveler.id || selectedLegId == legKey
                val routeColor = Color(traveler.colorHex).copy(alpha = if (focused) 0.94f else 0.24f)

                val pts = leg?.polyline?.map(::project)
                    ?: listOfNotNull(project(traveler.origin.point), firstStop?.let { project(it.point) })

                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    // Soft glow halo underneath focused route
                    if (focused) {
                        drawPath(
                            path = path,
                            color = Color(traveler.colorHex).copy(alpha = 0.22f),
                            style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    drawPath(
                        path = path,
                        color = routeColor,
                        style = Stroke(
                            width = if (focused) 8f else 5f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(22f, 14f), 0f)
                        )
                    )
                }
            }

            // 5. Shared multi-waypoint route (bold solid outlined path)
            for (i in 0 until trip.stops.lastIndex) {
                val from = trip.stops[i]
                val to = trip.stops[i + 1]
                val key = trip.sharedLegKey(from.id, to.id)
                val leg = legsById[key]
                val focused = !hasFocus || selectedLegId == key
                val pts = leg?.polyline?.map(::project) ?: listOf(project(from.point), project(to.point))

                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = path,
                        color = Color.White.copy(alpha = if (focused) 0.92f else 0.30f),
                        style = Stroke(width = if (focused) 17f else 10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = Color(0xFF2563EB).copy(alpha = if (focused) 0.96f else 0.26f),
                        style = Stroke(width = if (focused) 10f else 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            // 6. Traveler Origin Pins
            trip.travelers.forEach { traveler ->
                val focused = !hasFocus || selectedTravelerId == traveler.id
                val pos = project(traveler.origin.point)
                val c = Color(traveler.colorHex).copy(alpha = if (focused) 1f else 0.35f)
                drawCircle(color = c.copy(alpha = if (focused) 0.24f else 0.08f), radius = 32f, center = pos)
                drawCircle(color = Color.White, radius = 21f, center = pos)
                drawCircle(color = c, radius = 16.5f, center = pos)

                drawContext.canvas.nativeCanvas.apply {
                    textPaint.color = AndroidColor.WHITE
                    textPaint.textSize = 24f
                    drawText(traveler.name.take(1), pos.x, pos.y + 8f, textPaint)

                    textPaint.color = AndroidColor.argb(if (focused) 235 else 100, 15, 23, 42)
                    textPaint.textSize = 26f
                    drawText("${traveler.name}·${traveler.origin.name.take(6)}", pos.x, pos.y - 28f, textPaint)
                }
            }

            // 7. Numbered Stop Pins with ETA
            schedule.stopSchedules.forEach { stopSched ->
                val pos = project(stopSched.stop.point)
                val isMeet = stopSched.index == 0
                val pinColor = if (isMeet) Color(0xFFE11D48) else Color(0xFF1D4ED8)
                drawCircle(color = pinColor.copy(alpha = 0.20f), radius = if (isMeet) 38f else 30f, center = pos)
                drawCircle(color = Color.White, radius = if (isMeet) 24f else 20f, center = pos)
                drawCircle(color = pinColor, radius = if (isMeet) 19f else 16f, center = pos)

                drawContext.canvas.nativeCanvas.apply {
                    textPaint.color = AndroidColor.WHITE
                    textPaint.textSize = 26f
                    drawText("${stopSched.index + 1}", pos.x, pos.y + 9f, textPaint)

                    val eta = ScheduleCalculator.formatMinuteOfDay(stopSched.arriveMinute)
                    textPaint.color = AndroidColor.rgb(15, 23, 42)
                    textPaint.textSize = 27f
                    val tag = if (isMeet) "★${stopSched.stop.name} $eta" else "${stopSched.stop.name} $eta"
                    drawText(tag, pos.x, pos.y + 48f, textPaint)
                }
            }
        }
    }
}

private fun DrawScope.drawDemoPark(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.85f), color.copy(alpha = 0.15f)),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}
