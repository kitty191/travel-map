package com.tripmap.app.ui.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView
import com.amap.api.maps.model.BitmapDescriptor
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
import com.tripmap.app.model.Trip
import com.tripmap.app.navigation.CapturedBaseMap
import com.tripmap.app.navigation.TripMapImageExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Captures a clean, zero-timestamp high-resolution route map image from the active AMap MapView
 * (falling back cleanly to the vector map renderer in offline demo mode).
 * Serialized with [Mutex] so overlapping/cancelled requests never interleave map overlays or camera
 * restore, and performs heavy Bitmap compositing off the Main thread.
 */
class MapSnapshotController {
    private val captureMutex = Mutex()
    internal var captureHandler: (suspend (Trip, Map<String, ComputedLeg>, Boolean) -> CapturedBaseMap?)? = null

    suspend fun captureCleanRouteMap(
        trip: Trip,
        legsById: Map<String, ComputedLeg>,
        isDarkMap: Boolean
    ): Bitmap {
        val capturedBase = captureMutex.withLock {
            runCatching {
                captureHandler?.invoke(trip, legsById, isDarkMap)
            }.getOrNull()
        }
        return withContext(Dispatchers.Default) {
            val baseMap = capturedBase ?: TripMapImageExporter.renderCleanVectorBaseMap(
                trip = trip,
                legsById = legsById,
                isDarkMap = isDarkMap
            )
            try {
                TripMapImageExporter.composeShareableMapPoster(
                    captured = baseMap,
                    trip = trip,
                    legsById = legsById,
                    isDarkMap = isDarkMap
                )
            } finally {
                if (!baseMap.bitmap.isRecycled) {
                    runCatching { baseMap.bitmap.recycle() }
                }
            }
        }
    }
}

private class AmapRenderModeController(private val mapView: MapView) {
    private var activeMap: AMap? = null
    private var isContinuousRender: Boolean = false
    private var isDestroyed: Boolean = false
    private var idleDeadlineMs: Long = 0L

    private val restoreIdleRunnable = Runnable {
        if (!isDestroyed && isContinuousRender) {
            isContinuousRender = false
            idleDeadlineMs = 0L
            runCatching { activeMap?.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY) }
        }
    }

    fun attach(aMap: AMap) {
        activeMap = aMap
        isDestroyed = false
        idleDeadlineMs = 0L
    }

    fun boostRenderMode() {
        if (isDestroyed) return
        mapView.removeCallbacks(restoreIdleRunnable)
        idleDeadlineMs = 0L
        if (!isContinuousRender) {
            isContinuousRender = true
            // Bypass AMap SDK's internal 40fps / 16ms Handler sleep loop in RENDERMODE_WHEN_DIRTY
            // so GLSurfaceView renders directly locked to native display VSync (60-120fps).
            runCatching { activeMap?.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY) }
        }
    }

    fun scheduleIdleRenderMode(delayMs: Long = 800L) {
        if (isDestroyed) return
        val now = SystemClock.uptimeMillis()
        val requestedDeadline = now + delayMs
        // Never shorten an already-scheduled longer window (e.g. 1600ms theme switch followed by 900ms overlay redraw)
        val effectiveDeadline = maxOf(idleDeadlineMs, requestedDeadline)
        val effectiveDelay = (effectiveDeadline - now).coerceAtLeast(delayMs)
        idleDeadlineMs = effectiveDeadline
        mapView.removeCallbacks(restoreIdleRunnable)
        mapView.postDelayed(restoreIdleRunnable, effectiveDelay)
    }

    fun restoreIdleImmediately() {
        mapView.removeCallbacks(restoreIdleRunnable)
        idleDeadlineMs = 0L
        if (isContinuousRender) {
            isContinuousRender = false
            runCatching { activeMap?.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY) }
        }
    }

    fun markDestroyed() {
        isDestroyed = true
        restoreIdleImmediately()
        activeMap = null
    }
}

private fun hasMeaningfulCoordinateSpan(points: List<LatLng>): Boolean {
    if (points.size < 2) return false
    var minLat = points[0].latitude
    var maxLat = minLat
    var minLng = points[0].longitude
    var maxLng = minLng
    for (i in 1 until points.size) {
        val p = points[i]
        if (p.latitude < minLat) minLat = p.latitude
        if (p.latitude > maxLat) maxLat = p.latitude
        if (p.longitude < minLng) minLng = p.longitude
        if (p.longitude > maxLng) maxLng = p.longitude
    }
    return (maxLat - minLat) >= 0.0008 || (maxLng - minLng) >= 0.0008
}

@Composable
fun rememberMapSnapshotController(): MapSnapshotController = remember { MapSnapshotController() }

/**
 * Commercial-grade Dual Map Canvas:
 * - Real AMap MapView (60-120Hz VSync rendering, Daylight/Night mode, cached custom retina glass pins)
 *   automatically activates once AMAP_ANDROID_KEY is set in local.properties.
 * - Stylized Cartographic Vector Canvas (Daylight & Luminous Midnight themes) with Guangzhou waterways
 *   for Guangzhou trips and clean generic cartographic grid for other cities.
 */
@Composable
fun TripMapCanvas(
    trip: Trip,
    legsById: Map<String, ComputedLeg>,
    schedule: TripScheduleResult,
    selectedTravelerId: String?,
    selectedLegId: String?,
    isDarkMap: Boolean,
    forceDemoCanvas: Boolean,
    recenterNonce: Int,
    bottomSheetFraction: Float,
    snapshotController: MapSnapshotController? = null,
    onMapCameraMoving: () -> Unit = {},
    onMapCameraMoved: () -> Unit,
    onMarkerTapped: (travelerId: String?) -> Unit,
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
            isDarkMap = isDarkMap,
            recenterNonce = recenterNonce,
            bottomSheetFraction = bottomSheetFraction,
            snapshotController = snapshotController,
            onMapCameraMoving = onMapCameraMoving,
            onMapCameraMoved = onMapCameraMoved,
            onMarkerTapped = onMarkerTapped,
            modifier = modifier
        )
    } else {
        DisposableEffect(snapshotController) {
            snapshotController?.captureHandler = null
            onDispose { snapshotController?.captureHandler = null }
        }
        CartographicDemoMapCanvas(
            trip = trip,
            legsById = legsById,
            schedule = schedule,
            selectedTravelerId = selectedTravelerId,
            selectedLegId = selectedLegId,
            isDarkMap = isDarkMap,
            recenterNonce = recenterNonce,
            onMapCameraMoving = onMapCameraMoving,
            onMapCameraMoved = onMapCameraMoved,
            onMarkerTapped = onMarkerTapped,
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
    isDarkMap: Boolean,
    recenterNonce: Int,
    bottomSheetFraction: Float,
    snapshotController: MapSnapshotController?,
    onMapCameraMoving: () -> Unit,
    onMapCameraMoved: () -> Unit,
    onMarkerTapped: (travelerId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Native GLSurfaceView-backed MapView runs on a dedicated SurfaceFlinger hardware layer
    // (zero TextureView frame copy / HWUI RenderThread lock contention during pan/zoom).
    val mapView = remember { MapView(context) }
    val renderModeController = remember(mapView) { AmapRenderModeController(mapView) }
    var aMapRef by remember { mutableStateOf<AMap?>(null) }
    var isCapturingSnapshot by remember { mutableStateOf(false) }
    val latestOnMapCameraMoving by rememberUpdatedState(onMapCameraMoving)
    val latestOnMapCameraMoved by rememberUpdatedState(onMapCameraMoved)
    val latestOnMarkerTapped by rememberUpdatedState(onMarkerTapped)
    val latestTrip by rememberUpdatedState(trip)
    val latestLegsById by rememberUpdatedState(legsById)
    val latestSchedule by rememberUpdatedState(schedule)
    val latestSelectedTravelerId by rememberUpdatedState(selectedTravelerId)
    val latestSelectedLegId by rememberUpdatedState(selectedLegId)
    val latestIsDarkMap by rememberUpdatedState(isDarkMap)

    // Cache generated retina marker icons so overlay updates don't churn ARGB_8888 Bitmaps
    val markerIconCache = remember {
        object : LinkedHashMap<String, BitmapDescriptor>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BitmapDescriptor>?): Boolean {
                return size > 64
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        var isDestroyed = false
        val postTileRefresh220 = Runnable {
            if (!isDestroyed) latestOnMapCameraMoved()
        }
        val postTileRefresh600 = Runnable {
            if (!isDestroyed) latestOnMapCameraMoved()
        }
        fun clearPendingCallbacks() {
            mapView.removeCallbacks(postTileRefresh220)
            mapView.removeCallbacks(postTileRefresh600)
        }
        fun safeDestroy() {
            if (!isDestroyed) {
                isDestroyed = true
                clearPendingCallbacks()
                renderModeController.markDestroyed()
                runCatching { mapView.onPause() }
                runCatching { mapView.onDestroy() }
            }
        }

        mapView.onCreate(null)
        val aMap = mapView.map
        renderModeController.attach(aMap)
        aMapRef = aMap
        runCatching { aMap.setRenderFps(40) }
        aMap.showBuildings(false)
        aMap.uiSettings.apply {
            isZoomControlsEnabled = false
            isScaleControlsEnabled = false
            isCompassEnabled = false
            isTiltGesturesEnabled = true
            isRotateGesturesEnabled = true
        }
        aMap.setOnMapTouchListener { event ->
            when (event?.actionMasked) {
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_MOVE -> renderModeController.boostRenderMode()
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> renderModeController.scheduleIdleRenderMode(900L)
            }
        }
        fun applyMapTheme(aMap: AMap, dark: Boolean) {
            renderModeController.boostRenderMode()
            val targetType = if (dark) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
            if (aMap.mapType != targetType) {
                aMap.mapType = targetType
            }
            // Keep GLSurfaceView running continuously long enough for AMap's GLMapEngine to load
            // the new style assets and redraw vector tiles cleanly without freezing mid-transition.
            renderModeController.scheduleIdleRenderMode(1600L)
        }

        aMap.setOnMapLoadedListener {
            if (!isDestroyed) {
                applyMapTheme(aMap, latestIsDarkMap)
                latestOnMapCameraMoved()
            }
        }
        aMap.setOnCameraChangeListener(object : AMap.OnCameraChangeListener {
            override fun onCameraChange(position: CameraPosition?) {
                mapView.removeCallbacks(postTileRefresh220)
                mapView.removeCallbacks(postTileRefresh600)
                renderModeController.boostRenderMode()
                if (!isDestroyed) latestOnMapCameraMoving()
            }

            override fun onCameraChangeFinish(position: CameraPosition?) {
                mapView.removeCallbacks(postTileRefresh220)
                mapView.removeCallbacks(postTileRefresh600)
                renderModeController.scheduleIdleRenderMode(800L)
                if (!isDestroyed) {
                    latestOnMapCameraMoved()
                    mapView.postDelayed(postTileRefresh220, 220L)
                    mapView.postDelayed(postTileRefresh600, 600L)
                }
            }
        })
        aMap.setOnMarkerClickListener { marker ->
            val tag = marker.`object` as? String
            if (tag != null && tag.startsWith("trav:")) {
                latestOnMarkerTapped(tag.removePrefix("trav:"))
            } else {
                latestOnMarkerTapped(null)
            }
            true
        }

        val observer = LifecycleEventObserver { _, event ->
            if (isDestroyed) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching { mapView.onResume() }
                Lifecycle.Event.ON_PAUSE -> {
                    clearPendingCallbacks()
                    renderModeController.restoreIdleImmediately()
                    runCatching { mapView.onPause() }
                }
                Lifecycle.Event.ON_DESTROY -> safeDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            clearPendingCallbacks()
            lifecycleOwner.lifecycle.removeObserver(observer)
            markerIconCache.clear()
            safeDestroy()
        }
    }

    LaunchedEffect(isDarkMap, aMapRef) {
        if (isCapturingSnapshot) return@LaunchedEffect
        val aMap = aMapRef ?: return@LaunchedEffect
        renderModeController.boostRenderMode()
        aMap.mapType = if (isDarkMap) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
        renderModeController.scheduleIdleRenderMode(1600L)
        onMapCameraMoved()
    }

    // Effect 1: Draw markers & polylines (does NOT depend on bottomSheetFraction or recenterNonce!)
    LaunchedEffect(trip, legsById, schedule, selectedTravelerId, selectedLegId, isDarkMap, aMapRef) {
        if (isCapturingSnapshot) return@LaunchedEffect
        val aMap = aMapRef ?: return@LaunchedEffect
        renderModeController.boostRenderMode()
        renderAmapOverlays(
            context = context,
            aMap = aMap,
            markerIconCache = markerIconCache,
            trip = trip,
            legsById = legsById,
            schedule = schedule,
            selectedTravelerId = selectedTravelerId,
            selectedLegId = selectedLegId,
            isDarkMap = isDarkMap,
            showEtaOnStops = true
        )
        renderModeController.scheduleIdleRenderMode(900L)
        onMapCameraMoved()
    }

    // Register clean basemap + exact projected coordinates capture handler for ShareTripSheet.
    // Captures a pure, uncluttered AMap geographic basemap (zero raw SDK pins) and projects all
    // origins, stops, and polylines via aMap.projection so TripMapImageExporter can render
    // crisp poster-grade routes, directional arrows, transport badges, and collision-free pins.
    DisposableEffect(snapshotController, mapView, aMapRef) {
        snapshotController?.captureHandler = handler@{ captureTrip, captureLegs, captureDark ->
            withContext(Dispatchers.Main) {
                val aMap = aMapRef ?: return@withContext null
                val viewW = mapView.width
                val viewH = mapView.height
                if (viewW <= 0 || viewH <= 0) return@withContext null

                val prevCamera = aMap.cameraPosition
                isCapturingSnapshot = true
                try {
                    val targetMapType = if (captureDark) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                    if (aMap.mapType != targetMapType) {
                        aMap.mapType = targetMapType
                    }
                    // Clear raw SDK markers/polylines so the captured basemap is 100% pure geography
                    aMap.clear()

                    val exportPoints = buildList<LatLng> {
                        captureTrip.travelers.forEach { add(LatLng(it.origin.point.lat, it.origin.point.lng)) }
                        captureTrip.stops.forEach { add(LatLng(it.point.lat, it.point.lng)) }
                        captureLegs.values.forEach { leg ->
                            leg.polyline.forEach { add(LatLng(it.lat, it.lng)) }
                        }
                    }

                    val cropW = minOf(viewW, (viewH * TripMapImageExporter.MAP_WINDOW_ASPECT).toInt()).coerceAtLeast(1)
                    val cropH = minOf(viewH, (cropW / TripMapImageExporter.MAP_WINDOW_ASPECT).toInt()).coerceAtLeast(1)
                    val cropLeft = ((viewW - cropW) / 2).coerceAtLeast(0)
                    val cropTop = ((viewH - cropH) / 2).coerceAtLeast(0)
                    val cropBottom = (viewH - cropTop - cropH).coerceAtLeast(0)

                    renderModeController.boostRenderMode()
                    if (exportPoints.isNotEmpty() && !hasMeaningfulCoordinateSpan(exportPoints)) {
                        aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(exportPoints.first(), 14.5f))
                    } else if (exportPoints.size >= 2) {
                        val boundsBuilder = LatLngBounds.Builder()
                        exportPoints.forEach { boundsBuilder.include(it) }
                        // Frame all route points inside the middle 68% of the map window so
                        // collision-free callout pills have plenty of margin on all 4 sides.
                        val sidePad = (cropLeft + (cropW * 0.16f).toInt()).coerceIn(48, (viewW * 0.42f).toInt())
                        val topPad = (cropTop + (cropH * 0.17f).toInt()).coerceIn(60, (viewH * 0.42f).toInt())
                        val bottomPad = (cropBottom + (cropH * 0.17f).toInt()).coerceIn(60, (viewH * 0.42f).toInt())
                        runCatching {
                            aMap.moveCamera(
                                CameraUpdateFactory.newLatLngBoundsRect(
                                    boundsBuilder.build(),
                                    sidePad,
                                    sidePad,
                                    topPad,
                                    bottomPad
                                )
                            )
                        }
                    }

                    // Give GLSurfaceView time to render the clean geographic tiles at target framing
                    delay(540L)

                    val rawBmp = withTimeoutOrNull(3500L) {
                        suspendCancellableCoroutine<Bitmap?> { cont ->
                            val resumed = AtomicBoolean(false)
                            fun finish(bmp: Bitmap?) {
                                if (resumed.compareAndSet(false, true) && cont.isActive) {
                                    cont.resume(bmp)
                                }
                            }
                            aMap.getMapScreenShot(object : AMap.OnMapScreenShotListener {
                                override fun onMapScreenShot(bitmap: Bitmap?) {
                                    if (bitmap != null) finish(bitmap)
                                }

                                override fun onMapScreenShot(bitmap: Bitmap?, status: Int) {
                                    finish(bitmap)
                                }
                            })
                        }
                    } ?: return@withContext null

                    val projection = aMap.projection ?: return@withContext null
                    fun projectNorm(pt: LatLngPoint): Pair<Float, Float>? {
                        val sp = runCatching { projection.toScreenLocation(LatLng(pt.lat, pt.lng)) }.getOrNull()
                            ?: return null
                        return ((sp.x.toFloat() - cropLeft) / cropW.toFloat()) to
                            ((sp.y.toFloat() - cropTop) / cropH.toFloat())
                    }

                    val travelerOriginNorm = buildMap {
                        captureTrip.travelers.forEach { t ->
                            projectNorm(t.origin.point)?.let { put(t.id, it) }
                        }
                    }
                    val stopNorm = buildMap {
                        captureTrip.stops.forEach { s ->
                            projectNorm(s.point)?.let { put(s.id, it) }
                        }
                    }
                    val legPolylinesNorm = buildMap {
                        val firstStop = captureTrip.stops.firstOrNull()
                        captureTrip.travelers.forEach { t ->
                            if (firstStop != null) {
                                val key = captureTrip.approachLegKey(t.id, firstStop.id)
                                val pts = captureLegs[key]?.polyline?.takeIf { it.size >= 2 }
                                    ?: listOf(t.origin.point, firstStop.point)
                                val projected = pts.mapNotNull(::projectNorm)
                                if (projected.size >= 2) put(key, projected)
                            }
                        }
                        for (i in 0 until captureTrip.stops.lastIndex) {
                            val from = captureTrip.stops[i]
                            val to = captureTrip.stops[i + 1]
                            val key = captureTrip.sharedLegKey(from.id, to.id)
                            val pts = captureLegs[key]?.polyline?.takeIf { it.size >= 2 }
                                ?: listOf(from.point, to.point)
                            val projected = pts.mapNotNull(::projectNorm)
                            if (projected.size >= 2) put(key, projected)
                        }
                    }

                    val sx = rawBmp.width.toFloat() / viewW.toFloat()
                    val sy = rawBmp.height.toFloat() / viewH.toFloat()
                    val bmpCropRect = android.graphics.Rect(
                        (cropLeft * sx).toInt().coerceIn(0, (rawBmp.width - 1).coerceAtLeast(0)),
                        (cropTop * sy).toInt().coerceIn(0, (rawBmp.height - 1).coerceAtLeast(0)),
                        ((cropLeft + cropW) * sx).toInt().coerceIn(1, rawBmp.width.coerceAtLeast(1)),
                        ((cropTop + cropH) * sy).toInt().coerceIn(1, rawBmp.height.coerceAtLeast(1))
                    )

                    CapturedBaseMap(
                        bitmap = rawBmp,
                        cropRect = bmpCropRect,
                        travelerOriginNorm = travelerOriginNorm,
                        stopNorm = stopNorm,
                        legPolylinesNorm = legPolylinesNorm
                    )
                } finally {
                    // Restore normal interactive overlays & user's previous camera position
                    runCatching {
                        renderAmapOverlays(
                            context = context,
                            aMap = aMap,
                            markerIconCache = markerIconCache,
                            trip = latestTrip,
                            legsById = latestLegsById,
                            schedule = latestSchedule,
                            selectedTravelerId = latestSelectedTravelerId,
                            selectedLegId = latestSelectedLegId,
                            isDarkMap = latestIsDarkMap,
                            showEtaOnStops = true
                        )
                        val desiredMapType = if (latestIsDarkMap) AMap.MAP_TYPE_NIGHT else AMap.MAP_TYPE_NORMAL
                        if (aMap.mapType != desiredMapType) {
                            aMap.mapType = desiredMapType
                        }
                        if (prevCamera != null) {
                            aMap.moveCamera(CameraUpdateFactory.newCameraPosition(prevCamera))
                        }
                        renderModeController.scheduleIdleRenderMode(400L)
                    }
                    isCapturingSnapshot = false
                }
            }
        }
        onDispose {
            snapshotController?.captureHandler = null
        }
    }

    // Geometry signature tracks trip ID, ordered traveler origins, and ordered stop coordinates
    // so editing an origin or reordering/replacing stops automatically re-frames the camera.
    val cameraGeometrySignature = remember(trip) {
        buildString {
            append(trip.id).append('|')
            trip.travelers.forEach { t ->
                append(t.id).append(':')
                    .append(t.origin.point.lat).append(',')
                    .append(t.origin.point.lng).append(';')
            }
            append('|')
            trip.stops.forEach { s ->
                append(s.id).append(':')
                    .append(s.point.lat).append(',')
                    .append(s.point.lng).append(';')
            }
        }
    }

    // Track focused leg polyline endpoints/midpoint so focused camera re-frames once async route arrives.
    val focusedLegKey = when {
        selectedLegId != null -> selectedLegId
        selectedTravelerId != null -> trip.stops.firstOrNull()?.let { trip.approachLegKey(selectedTravelerId, it.id) }
        else -> null
    }
    val focusedLeg = focusedLegKey?.let { legsById[it] }
    val focusedPolylineSignature = remember(focusedLegKey, focusedLeg?.polyline, focusedLeg?.mode) {
        val poly = focusedLeg?.polyline
        if (focusedLeg == null || poly.isNullOrEmpty()) {
            ""
        } else {
            val first = poly.first()
            val mid = poly[poly.size / 2]
            val last = poly.last()
            "${focusedLeg.id}|${focusedLeg.mode.name}|${poly.size}|${first.lat},${first.lng}|${mid.lat},${mid.lng}|${last.lat},${last.lng}"
        }
    }

    // Effect 2: Camera framing on geometry/order change, focus selection, focused route load, or recenter button
    LaunchedEffect(
        cameraGeometrySignature,
        selectedTravelerId,
        selectedLegId,
        focusedPolylineSignature,
        recenterNonce,
        aMapRef
    ) {
        if (isCapturingSnapshot) return@LaunchedEffect
        val aMap = aMapRef ?: return@LaunchedEffect
        val focusPoints = buildList<LatLng> {
            when {
                selectedLegId != null -> {
                    val leg = legsById[selectedLegId]
                    if (leg != null) {
                        add(LatLng(leg.fromPoint.lat, leg.fromPoint.lng))
                        add(LatLng(leg.toPoint.lat, leg.toPoint.lng))
                        leg.polyline.forEach { add(LatLng(it.lat, it.lng)) }
                    }
                }
                selectedTravelerId != null -> {
                    val traveler = trip.travelers.firstOrNull { it.id == selectedTravelerId }
                    val firstStop = trip.stops.firstOrNull()
                    if (traveler != null) {
                        add(LatLng(traveler.origin.point.lat, traveler.origin.point.lng))
                        if (firstStop != null) {
                            add(LatLng(firstStop.point.lat, firstStop.point.lng))
                            legsById[trip.approachLegKey(traveler.id, firstStop.id)]?.polyline?.forEach {
                                add(LatLng(it.lat, it.lng))
                            }
                        }
                    }
                }
            }
            if (isEmpty()) {
                trip.travelers.forEach { add(LatLng(it.origin.point.lat, it.origin.point.lng)) }
                trip.stops.forEach { add(LatLng(it.point.lat, it.point.lng)) }
            }
        }

        if (focusPoints.isEmpty()) return@LaunchedEffect

        mapView.post {
            val viewW = mapView.width
            val viewH = mapView.height
            if (viewW <= 0 || viewH <= 0) return@post

            runCatching {
                renderModeController.boostRenderMode()
                if (!hasMeaningfulCoordinateSpan(focusPoints)) {
                    val anchor = focusPoints.first()
                    val southOffset = if (bottomSheetFraction > 0.25f) {
                        0.0042 * (bottomSheetFraction.coerceAtMost(0.56f) / 0.54f)
                    } else 0.0
                    aMap.animateCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(anchor.latitude - southOffset, anchor.longitude),
                            14.5f
                        )
                    )
                } else {
                    val boundsBuilder = LatLngBounds.Builder()
                    focusPoints.forEach { boundsBuilder.include(it) }

                    // Clamp paddings strictly inside MapView dimensions so EXPANDED sheet never throws
                    val sidePad = 96.coerceAtMost((viewW * 0.18f).toInt())
                    val topPad = 220.coerceAtMost((viewH * 0.24f).toInt())
                    val desiredBottom = (viewH * bottomSheetFraction.coerceAtMost(0.56f)).toInt() + 56
                    val maxBottom = (viewH - topPad - (viewH * 0.22f).toInt()).coerceAtLeast(80)
                    val bottomPad = desiredBottom.coerceIn(80, maxBottom)

                    aMap.animateCamera(
                        CameraUpdateFactory.newLatLngBoundsRect(
                            boundsBuilder.build(),
                            sidePad,
                            sidePad,
                            topPad,
                            bottomPad
                        )
                    )
                }
                // Always schedule idle fallback in case camera is already at target and onCameraChangeFinish doesn't fire
                renderModeController.scheduleIdleRenderMode(900L)
            }
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier.fillMaxSize()
    )
}

private fun renderAmapOverlays(
    context: Context,
    aMap: AMap,
    markerIconCache: MutableMap<String, BitmapDescriptor>,
    trip: Trip,
    legsById: Map<String, ComputedLeg>,
    schedule: TripScheduleResult,
    selectedTravelerId: String?,
    selectedLegId: String?,
    isDarkMap: Boolean,
    showEtaOnStops: Boolean
) {
    aMap.clear()

    val hasFocus = selectedTravelerId != null || selectedLegId != null
    val isMultiTraveler = trip.travelers.size >= 2

    // Traveler approach routes (dashed colored polylines + cached custom avatar pins)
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
                    .width(if (focused) 13f else 7f)
                    .color(argb)
                    .setDottedLine(true)
                    .setDottedLineType(PolylineOptions.DOTTEDLINE_TYPE_CIRCLE)
            )
        }

        val originLatLng = LatLng(traveler.origin.point.lat, traveler.origin.point.lng)
        val caption = "${traveler.name}·${traveler.origin.name}"
        val initialGlyph = ScheduleCalculator.firstGrapheme(traveler.name)
        val iconCacheKey = "t:$initialGlyph|$caption|${traveler.colorHex}|$focused|$isDarkMap"
        val icon = markerIconCache.getOrPut(iconCacheKey) {
            MapMarkerBitmapFactory.createTravelerMarker(
                context = context,
                initial = traveler.name,
                caption = caption,
                colorArgb = (0xFF shl 24) or (traveler.colorHex.toInt() and 0x00FFFFFF),
                isFocused = focused,
                isDark = isDarkMap
            )
        }
        val overlapsMeet = firstStop != null &&
            ScheduleCalculator.isSameSpot(traveler.origin.point, traveler.origin.name, firstStop.point, firstStop.name)
        val marker = aMap.addMarker(
            MarkerOptions()
                .position(originLatLng)
                // Place traveler pin neatly below Stop 0's ★ badge when sharing the same spot
                .anchor(0.5f, if (overlapsMeet) -0.06f else 0.80f)
                .icon(icon)
        )
        marker?.`object` = "trav:${traveler.id}"
    }

    // Shared multi-waypoint routes (glowing solid cobalt/cyan ribbon)
    for (i in 0 until trip.stops.lastIndex) {
        val from = trip.stops[i]
        val to = trip.stops[i + 1]
        val key = trip.sharedLegKey(from.id, to.id)
        val leg = legsById[key]
        val focused = !hasFocus || selectedLegId == key
        val alpha = if (focused) 0xFF else 0x44
        val baseRgb = if (isDarkMap) 0x0038BDF8 else 0x002563EB
        val primaryColor = (alpha shl 24) or baseRgb

        val pts = leg?.polyline?.map { LatLng(it.lat, it.lng) }
            ?: listOf(LatLng(from.point.lat, from.point.lng), LatLng(to.point.lat, to.point.lng))

        if (pts.size >= 2) {
            if (focused) {
                aMap.addPolyline(
                    PolylineOptions()
                        .addAll(pts)
                        .width(24f)
                        .color(
                            if (isDarkMap) AndroidColor.argb(120, 56, 189, 248)
                            else AndroidColor.argb(220, 255, 255, 255)
                        )
                )
            }
            aMap.addPolyline(
                PolylineOptions()
                    .addAll(pts)
                    .width(if (focused) 14f else 8f)
                    .color(primaryColor)
            )
        }
    }

    // Custom glass pill stop markers (with or without timestamps)
    schedule.stopSchedules.forEach { stopSched ->
        val latLng = LatLng(stopSched.stop.point.lat, stopSched.stop.point.lng)
        val eta = if (!showEtaOnStops) {
            ""
        } else if (stopSched.isTimePending) {
            "--:--"
        } else {
            ScheduleCalculator.formatMinuteOfDay(stopSched.arriveMinute)
        }
        val isMeet = stopSched.index == 0 && isMultiTraveler
        val iconCacheKey = "s:${stopSched.index + 1}|${stopSched.stop.name}|$eta|$isMeet|$isDarkMap"
        val icon = markerIconCache.getOrPut(iconCacheKey) {
            MapMarkerBitmapFactory.createStopMarker(
                context = context,
                orderNumber = stopSched.index + 1,
                name = stopSched.stop.name,
                etaText = eta,
                isMeetPoint = isMeet,
                isDark = isDarkMap
            )
        }
        aMap.addMarker(
            MarkerOptions()
                .position(latLng)
                .anchor(0.5f, 0.94f)
                .icon(icon)
        )
    }
}

@Composable
private fun CartographicDemoMapCanvas(
    trip: Trip,
    legsById: Map<String, ComputedLeg>,
    schedule: TripScheduleResult,
    selectedTravelerId: String?,
    selectedLegId: String?,
    isDarkMap: Boolean,
    recenterNonce: Int,
    onMapCameraMoving: () -> Unit,
    onMapCameraMoved: () -> Unit,
    onMarkerTapped: (travelerId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    var zoom by remember { mutableFloatStateOf(1.0f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    val isMultiTraveler = trip.travelers.size >= 2

    LaunchedEffect(recenterNonce, trip.id, trip.stops.size, trip.travelers.size) {
        zoom = 1.0f
        panOffset = Offset.Zero
        onMapCameraMoved()
    }

    // Subtle animated route dash flow (intentionally kept local to Canvas without calling
    // onMapCameraMoved() at 60fps so idle demo mode remains low-power and only resamples glass on interaction/state change).
    val infiniteTransition = rememberInfiniteTransition(label = "routeFlow")
    val dashPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dashPhase"
    )

    val allPoints = remember(trip, legsById) {
        buildList {
            trip.travelers.forEach { add(it.origin.point) }
            trip.stops.forEach { add(it.point) }
            legsById.values.forEach { addAll(it.polyline) }
        }
    }

    val centerPoint = remember(allPoints) {
        if (allPoints.isEmpty()) LatLngPoint(23.116, 113.275)
        else LatLngPoint(
            lat = allPoints.map { it.lat }.average(),
            lng = allPoints.map { it.lng }.average()
        )
    }

    val baseSpan = remember(allPoints) {
        if (allPoints.size < 2) 0.135
        else {
            val latSpan = (allPoints.maxOf { it.lat } - allPoints.minOf { it.lat }).coerceAtLeast(0.032)
            val lngSpan = (allPoints.maxOf { it.lng } - allPoints.minOf { it.lng }).coerceAtLeast(0.032)
            max(latSpan, lngSpan) * 1.44
        }
    }

    val isGuangzhouCity = remember(trip.city) { trip.city.contains("广州") }
    var lastCanvasSize by remember { mutableStateOf(Offset(1080f, 2200f)) }

    val mapBgBrush = remember(isDarkMap) {
        if (isDarkMap) {
            Brush.radialGradient(
                colors = listOf(Color(0xFF132238), Color(0xFF0B1322), Color(0xFF070C17))
            )
        } else {
            Brush.linearGradient(
                colors = listOf(Color(0xFFF2F5F8), Color(0xFFEBEFF4), Color(0xFFE7EFEA))
            )
        }
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val districtPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
        }
    }
    val pillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val pillBorderPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(mapBgBrush)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    waitForUpOrCancellation()
                    onMapCameraMoved()
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(0.65f, 4.5f)
                    panOffset += pan
                    onMapCameraMoving()
                }
            }
            .pointerInput(trip, zoom, panOffset, lastCanvasSize) {
                detectTapGestures { tapOffset ->
                    val cosLat = cos(Math.toRadians(centerPoint.lat))
                    val pixelsPerDeg = (minOf(lastCanvasSize.x, lastCanvasSize.y) / baseSpan.toFloat()) * zoom
                    val originScreen = Offset(lastCanvasSize.x * 0.5f, lastCanvasSize.y * 0.34f) + panOffset
                    fun project(pt: LatLngPoint): Offset {
                        val dx = ((pt.lng - centerPoint.lng) * cosLat * pixelsPerDeg).toFloat()
                        val dy = (-(pt.lat - centerPoint.lat) * pixelsPerDeg).toFloat()
                        return Offset(originScreen.x + dx, originScreen.y + dy)
                    }
                    val hit = trip.travelers.minByOrNull { t ->
                        val p = project(t.origin.point)
                        hypot((p.x - tapOffset.x).toDouble(), (p.y - tapOffset.y).toDouble())
                    }
                    val dist = hit?.let {
                        val p = project(it.origin.point)
                        hypot((p.x - tapOffset.x).toDouble(), (p.y - tapOffset.y).toDouble())
                    } ?: Double.MAX_VALUE
                    if (hit != null && dist < 44f * density) {
                        onMarkerTapped(hit.id)
                    } else {
                        onMarkerTapped(null)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            lastCanvasSize = Offset(size.width, size.height)
            val cosLat = cos(Math.toRadians(centerPoint.lat))
            val pixelsPerDeg = (minOf(size.width, size.height) / baseSpan.toFloat()) * zoom
            val originScreen = Offset(size.width * 0.5f, size.height * 0.34f) + panOffset

            fun project(pt: LatLngPoint): Offset {
                val dx = ((pt.lng - centerPoint.lng) * cosLat * pixelsPerDeg).toFloat()
                val dy = (-(pt.lat - centerPoint.lat) * pixelsPerDeg).toFloat()
                return Offset(originScreen.x + dx, originScreen.y + dy)
            }

            val parkOuter = if (isDarkMap) Color(0xFF103730) else Color(0xFFCCEAD6)
            val parkInner = if (isDarkMap) Color(0xFF144B3F) else Color(0xFFB3E2C4)
            val majorRoad = if (isDarkMap) Color(0xFF283B55) else Color(0xFFFFFFFF)
            val highwayWarm = if (isDarkMap) Color(0xFF3E4C66) else Color(0xFFFCE6B8)
            val minorRoad = if (isDarkMap) Color(0xFF1B2B41) else Color(0xFFDDE4EE)

            // Subtle urban block network around active trip center
            for (g in -5..5) {
                val latL = centerPoint.lat + g * 0.014
                drawLine(
                    minorRoad,
                    project(LatLngPoint(latL, centerPoint.lng - 0.18)),
                    project(LatLngPoint(latL, centerPoint.lng + 0.18)),
                    strokeWidth = 1.6f * zoom * density * 0.45f
                )
                val lngL = centerPoint.lng + g * 0.016
                drawLine(
                    minorRoad,
                    project(LatLngPoint(centerPoint.lat - 0.18, lngL)),
                    project(LatLngPoint(centerPoint.lat + 0.18, lngL)),
                    strokeWidth = 1.6f * zoom * density * 0.45f
                )
            }

            if (isGuangzhouCity) {
                // Guangzhou cartographic backdrop: parklands, Pearl River, Inner Ring & districts
                drawLayeredPark(project(LatLngPoint(23.1404, 113.2647)), 54f * zoom * density * 0.45f, parkOuter, parkInner)
                drawLayeredPark(project(LatLngPoint(23.1240, 113.2310)), 34f * zoom * density * 0.45f, parkOuter, parkInner)
                drawLayeredPark(project(LatLngPoint(23.1190, 113.3242)), 38f * zoom * density * 0.45f, parkOuter, parkInner)
                drawLayeredPark(project(LatLngPoint(23.0810, 113.3080)), 62f * zoom * density * 0.45f, parkOuter, parkInner)
                drawLayeredPark(project(LatLngPoint(23.1680, 113.2980)), 76f * zoom * density * 0.45f, parkOuter, parkInner)

                val riverMain = listOf(
                    LatLngPoint(23.148, 113.214),
                    LatLngPoint(23.124, 113.229),
                    LatLngPoint(23.106, 113.237),
                    LatLngPoint(23.107, 113.252),
                    LatLngPoint(23.113, 113.272),
                    LatLngPoint(23.111, 113.298),
                    LatLngPoint(23.112, 113.324),
                    LatLngPoint(23.109, 113.356),
                    LatLngPoint(23.102, 113.395)
                ).map(::project)
                val riverSouth = listOf(
                    LatLngPoint(23.106, 113.237),
                    LatLngPoint(23.089, 113.249),
                    LatLngPoint(23.073, 113.268),
                    LatLngPoint(23.066, 113.306),
                    LatLngPoint(23.079, 113.354)
                ).map(::project)

                val riverOuter = if (isDarkMap) Color(0xFF0E3A5D) else Color(0xFF93D5FA)
                val riverCore = if (isDarkMap) Color(0xFF155E8A) else Color(0xFFBBE6FE)
                drawOrganicRibbon(riverMain, 24f * zoom * density * 0.45f, riverOuter)
                drawOrganicRibbon(riverMain, 13f * zoom * density * 0.45f, riverCore)
                drawOrganicRibbon(riverSouth, 19f * zoom * density * 0.45f, riverOuter)
                drawOrganicRibbon(riverSouth, 10f * zoom * density * 0.45f, riverCore)

                drawLayeredPark(project(LatLngPoint(23.1088, 113.3060)), 14f * zoom * density * 0.45f, parkInner, parkOuter)

                val innerRing = listOf(
                    LatLngPoint(23.140, 113.246),
                    LatLngPoint(23.142, 113.285),
                    LatLngPoint(23.132, 113.314),
                    LatLngPoint(23.104, 113.312),
                    LatLngPoint(23.095, 113.275),
                    LatLngPoint(23.104, 113.244),
                    LatLngPoint(23.128, 113.238),
                    LatLngPoint(23.140, 113.246)
                ).map(::project)
                drawOrganicRibbon(innerRing, 6.5f * zoom * density * 0.45f, highwayWarm)

                val zhongshanAve = listOf(
                    LatLngPoint(23.125, 113.218),
                    LatLngPoint(23.126, 113.268),
                    LatLngPoint(23.131, 113.325),
                    LatLngPoint(23.133, 113.375)
                ).map(::project)
                val gzAve = listOf(
                    LatLngPoint(23.172, 113.316),
                    LatLngPoint(23.132, 113.315),
                    LatLngPoint(23.096, 113.314),
                    LatLngPoint(23.055, 113.316)
                ).map(::project)
                val liedeAxis = listOf(
                    LatLngPoint(23.155, 113.326),
                    LatLngPoint(23.120, 113.326),
                    LatLngPoint(23.092, 113.325)
                ).map(::project)
                drawOrganicRibbon(zhongshanAve, 5.2f * zoom * density * 0.45f, majorRoad)
                drawOrganicRibbon(gzAve, 5.2f * zoom * density * 0.45f, majorRoad)
                drawOrganicRibbon(liedeAxis, 4.4f * zoom * density * 0.45f, majorRoad)

                drawContext.canvas.nativeCanvas.apply {
                    districtPaint.color = if (isDarkMap) AndroidColor.argb(85, 148, 163, 184) else AndroidColor.argb(95, 71, 85, 105)
                    districtPaint.textSize = 11f * density
                    val districts = listOf(
                        "荔湾西关" to LatLngPoint(23.120, 113.235),
                        "越秀" to LatLngPoint(23.133, 113.274),
                        "珠江新城" to LatLngPoint(23.124, 113.326),
                        "海珠" to LatLngPoint(23.094, 113.288)
                    )
                    districts.forEach { (name, coord) ->
                        val pt = project(coord)
                        drawText(name, pt.x, pt.y, districtPaint)
                    }
                }
            } else {
                // Clean generalized cartographic parks & arterial axes for non-Guangzhou cities
                drawLayeredPark(project(LatLngPoint(centerPoint.lat + 0.024, centerPoint.lng - 0.025)), 52f * zoom * density * 0.45f, parkOuter, parkInner)
                drawLayeredPark(project(LatLngPoint(centerPoint.lat - 0.022, centerPoint.lng + 0.028)), 44f * zoom * density * 0.45f, parkOuter, parkInner)
                drawOrganicRibbon(
                    listOf(
                        LatLngPoint(centerPoint.lat, centerPoint.lng - 0.14),
                        LatLngPoint(centerPoint.lat + 0.005, centerPoint.lng),
                        LatLngPoint(centerPoint.lat - 0.004, centerPoint.lng + 0.14)
                    ).map(::project),
                    5.2f * zoom * density * 0.45f,
                    majorRoad
                )
                drawOrganicRibbon(
                    listOf(
                        LatLngPoint(centerPoint.lat - 0.14, centerPoint.lng),
                        LatLngPoint(centerPoint.lat, centerPoint.lng + 0.006),
                        LatLngPoint(centerPoint.lat + 0.14, centerPoint.lng - 0.005)
                    ).map(::project),
                    5.2f * zoom * density * 0.45f,
                    highwayWarm
                )
                drawContext.canvas.nativeCanvas.apply {
                    districtPaint.color = if (isDarkMap) AndroidColor.argb(85, 148, 163, 184) else AndroidColor.argb(95, 71, 85, 105)
                    districtPaint.textSize = 12f * density
                    val pt = project(centerPoint)
                    drawText(trip.city, pt.x, pt.y, districtPaint)
                }
            }

            val hasFocus = selectedTravelerId != null || selectedLegId != null

            // Traveler Approach Routes (animated dashed luminous ribbons)
            val firstStop = trip.stops.firstOrNull()
            trip.travelers.forEach { traveler ->
                val legKey = firstStop?.let { trip.approachLegKey(traveler.id, it.id) }
                val leg = legKey?.let { legsById[it] }
                val focused = !hasFocus || selectedTravelerId == traveler.id || selectedLegId == legKey
                val baseColor = Color(traveler.colorHex)
                val routeColor = baseColor.copy(alpha = if (focused) 0.95f else 0.22f)

                val pts = leg?.polyline?.map(::project)
                    ?: listOfNotNull(project(traveler.origin.point), firstStop?.let { project(it.point) })

                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    if (focused) {
                        drawPath(
                            path = path,
                            color = baseColor.copy(alpha = if (isDarkMap) 0.34f else 0.20f),
                            style = Stroke(width = 16f * density * 0.45f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    drawPath(
                        path = path,
                        color = routeColor,
                        style = Stroke(
                            width = (if (focused) 8.5f else 4.5f) * density * 0.45f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(22f, 14f), -dashPhase)
                        )
                    )
                }
            }

            // Shared Multi-Waypoint Route (glowing solid ribbon + directional chevrons)
            val sharedCoreColor = if (isDarkMap) Color(0xFF38BDF8) else Color(0xFF2563EB)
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
                        color = if (isDarkMap) sharedCoreColor.copy(alpha = if (focused) 0.34f else 0.10f)
                        else Color.White.copy(alpha = if (focused) 0.94f else 0.25f),
                        style = Stroke(width = (if (focused) 20f else 11f) * density * 0.45f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = sharedCoreColor.copy(alpha = if (focused) 0.98f else 0.24f),
                        style = Stroke(width = (if (focused) 11f else 6f) * density * 0.45f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    if (focused && pts.size >= 3) {
                        val midIdx = pts.size / 2
                        val pA = pts[midIdx - 1]
                        val pB = pts[midIdx]
                        drawRouteChevron(pA, pB, Color.White.copy(alpha = 0.92f), 5.2f * density * 0.45f)
                    }
                }
            }

            // Traveler Origin Orbs + Sleek Rounded Pill Callouts
            trip.travelers.forEach { traveler ->
                val focused = !hasFocus || selectedTravelerId == traveler.id
                val rawPos = project(traveler.origin.point)
                val overlapsMeet = firstStop != null &&
                    ScheduleCalculator.isSameSpot(traveler.origin.point, traveler.origin.name, firstStop.point, firstStop.name)
                val pos = if (overlapsMeet) Offset(rawPos.x, rawPos.y - 22f * density) else rawPos
                val c = Color(traveler.colorHex).copy(alpha = if (focused) 1f else 0.32f)
                val orbR = 13f * density

                drawCircle(color = c.copy(alpha = if (focused) 0.26f else 0.08f), radius = orbR + 6f * density, center = pos)
                drawCircle(color = Color.White.copy(alpha = if (focused) 0.98f else 0.45f), radius = orbR, center = pos)
                drawCircle(color = c, radius = orbR - 2.4f * density, center = pos)

                drawContext.canvas.nativeCanvas.apply {
                    labelPaint.textAlign = Paint.Align.CENTER
                    labelPaint.textSize = 11.5f * density
                    labelPaint.color = AndroidColor.WHITE
                    val iy = pos.y - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    drawText(ScheduleCalculator.firstGrapheme(traveler.name), pos.x, iy, labelPaint)

                    val tag = "${traveler.name}·${ScheduleCalculator.takeGraphemes(traveler.origin.name, 6)}"
                    labelPaint.textSize = 10.5f * density
                    labelPaint.textAlign = Paint.Align.LEFT
                    val tw = labelPaint.measureText(tag)
                    val ph = 20f * density
                    val pw = tw + 14f * density
                    val rect = RectF(pos.x - pw / 2f, pos.y - orbR - 6f * density - ph, pos.x + pw / 2f, pos.y - orbR - 6f * density)

                    pillPaint.color = if (isDarkMap) AndroidColor.argb(if (focused) 225 else 90, 15, 23, 42)
                    else AndroidColor.argb(if (focused) 238 else 100, 255, 255, 255)
                    drawRoundRect(rect, ph / 2f, ph / 2f, pillPaint)

                    pillBorderPaint.strokeWidth = 0.9f * density
                    pillBorderPaint.color = if (isDarkMap) AndroidColor.argb(if (focused) 90 else 30, 255, 255, 255)
                    else AndroidColor.argb(if (focused) 36 else 16, 15, 23, 42)
                    drawRoundRect(rect, ph / 2f, ph / 2f, pillBorderPaint)

                    labelPaint.color = if (isDarkMap) AndroidColor.argb(if (focused) 245 else 110, 248, 250, 252)
                    else AndroidColor.argb(if (focused) 238 else 110, 15, 23, 42)
                    val ty = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    drawText(tag, rect.left + 7f * density, ty, labelPaint)
                }
            }

            // Numbered Stop Pill Callouts
            schedule.stopSchedules.forEach { stopSched ->
                val pos = project(stopSched.stop.point)
                val isMeet = stopSched.index == 0 && isMultiTraveler
                val pinColor = if (isMeet) Color(0xFFE11D48) else sharedCoreColor

                drawCircle(color = pinColor.copy(alpha = 0.25f), radius = 11f * density, center = pos)
                drawCircle(color = Color.White, radius = 6.2f * density, center = pos)
                drawCircle(color = pinColor, radius = 4.2f * density, center = pos)

                drawContext.canvas.nativeCanvas.apply {
                    val eta = if (stopSched.isTimePending) {
                        "--:--"
                    } else {
                        ScheduleCalculator.formatMinuteOfDay(stopSched.arriveMinute)
                    }
                    val title = ScheduleCalculator.takeGraphemes(stopSched.stop.name, 7)
                    labelPaint.textSize = 11f * density
                    labelPaint.textAlign = Paint.Align.LEFT
                    val titleW = labelPaint.measureText(title)
                    labelPaint.textSize = 10f * density
                    val etaW = labelPaint.measureText(eta)

                    val badgeD = 20f * density
                    val ph = 26f * density
                    val pw = badgeD + 6f * density + titleW + 6f * density + etaW + 10f * density
                    val rect = RectF(pos.x - pw / 2f, pos.y + 8f * density, pos.x + pw / 2f, pos.y + 8f * density + ph)

                    pillPaint.color = if (isDarkMap) AndroidColor.argb(235, 15, 23, 42) else AndroidColor.argb(245, 255, 255, 255)
                    drawRoundRect(rect, ph / 2f, ph / 2f, pillPaint)

                    pillBorderPaint.strokeWidth = 1f * density
                    pillBorderPaint.color = if (isMeet) AndroidColor.argb(120, 225, 29, 72)
                    else if (isDarkMap) AndroidColor.argb(85, 255, 255, 255) else AndroidColor.argb(36, 15, 23, 42)
                    drawRoundRect(rect, ph / 2f, ph / 2f, pillBorderPaint)

                    val badgeCx = rect.left + 3f * density + badgeD / 2f
                    val badgeCy = rect.centerY()
                    pillPaint.color = if (isMeet) AndroidColor.rgb(225, 29, 72)
                    else if (isDarkMap) AndroidColor.rgb(56, 189, 248) else AndroidColor.rgb(37, 99, 235)
                    drawCircle(badgeCx, badgeCy, badgeD / 2f, pillPaint)

                    labelPaint.color = AndroidColor.WHITE
                    labelPaint.textAlign = Paint.Align.CENTER
                    labelPaint.textSize = 10.5f * density
                    val ny = badgeCy - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    drawText(if (isMeet) "★" else "${stopSched.index + 1}", badgeCx, ny, labelPaint)

                    labelPaint.textAlign = Paint.Align.LEFT
                    labelPaint.textSize = 11f * density
                    labelPaint.color = if (isDarkMap) AndroidColor.rgb(248, 250, 252) else AndroidColor.rgb(15, 23, 42)
                    val tx = badgeCx + badgeD / 2f + 5f * density
                    val ty = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    drawText(title, tx, ty, labelPaint)

                    labelPaint.textSize = 10f * density
                    labelPaint.color = if (isMeet) AndroidColor.rgb(225, 29, 72)
                    else if (isDarkMap) AndroidColor.rgb(56, 189, 248) else AndroidColor.rgb(37, 99, 235)
                    val ey = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
                    drawText(eta, tx + titleW + 5f * density, ey, labelPaint)
                }
            }
        }
    }
}

private fun DrawScope.drawLayeredPark(center: Offset, radius: Float, outer: Color, inner: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(outer.copy(alpha = 0.82f), outer.copy(alpha = 0.0f)),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
    drawCircle(
        color = inner.copy(alpha = 0.42f),
        radius = radius * 0.56f,
        center = center + Offset(radius * 0.08f, -radius * 0.06f)
    )
}

private fun DrawScope.drawOrganicRibbon(points: List<Offset>, width: Float, color: Color) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            quadraticTo(prev.x, prev.y, (prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
        }
        lineTo(points.last().x, points.last().y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawRouteChevron(from: Offset, to: Offset, color: Color, armLen: Float) {
    val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
    val tip = Offset((from.x + to.x) * 0.5f, (from.y + to.y) * 0.5f)
    val leftAngle = angle + Math.toRadians(145.0)
    val rightAngle = angle - Math.toRadians(145.0)
    val leftPt = Offset(tip.x + (cos(leftAngle) * armLen).toFloat(), tip.y + (sin(leftAngle) * armLen).toFloat())
    val rightPt = Offset(tip.x + (cos(rightAngle) * armLen).toFloat(), tip.y + (sin(rightAngle) * armLen).toFloat())
    val path = Path().apply {
        moveTo(leftPt.x, leftPt.y)
        lineTo(tip.x, tip.y)
        lineTo(rightPt.x, rightPt.y)
    }
    drawPath(path = path, color = color, style = Stroke(width = armLen * 0.42f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
