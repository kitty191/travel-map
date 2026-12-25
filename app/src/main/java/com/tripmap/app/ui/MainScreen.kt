package com.tripmap.app.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tripmap.app.BuildConfig
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.model.TravelerColorPalette
import com.tripmap.app.navigation.AmapNavigationLauncher
import com.tripmap.app.navigation.TripMapImageExporter
import com.tripmap.app.ui.components.TripIcons
import com.tripmap.app.ui.components.copyToClipboard
import com.tripmap.app.ui.glass.GlassMaterial
import com.tripmap.app.ui.glass.GlassPressButton
import com.tripmap.app.ui.glass.GlassTier
import com.tripmap.app.ui.glass.LiquidGlassBackdropHost
import com.tripmap.app.ui.glass.LiquidGlassSurface
import com.tripmap.app.ui.glass.glassPaletteFor
import com.tripmap.app.ui.glass.rememberBackdropController
import com.tripmap.app.ui.map.TripMapCanvas
import com.tripmap.app.ui.map.rememberMapSnapshotController
import com.tripmap.app.ui.sections.MeetingHubSection
import com.tripmap.app.ui.sections.TimelineLegCard
import com.tripmap.app.ui.sections.TimelineStopRow
import com.tripmap.app.ui.sheets.CreateTripPromptSheet
import com.tripmap.app.ui.sheets.LegDetailSheet
import com.tripmap.app.ui.sheets.PoiPickerSheet
import com.tripmap.app.ui.sheets.SettingsSheet
import com.tripmap.app.ui.sheets.ShareTripSheet
import com.tripmap.app.ui.sheets.StopEditorSheet
import com.tripmap.app.ui.sheets.TravelerEditorSheet
import com.tripmap.app.ui.sheets.TripSwitcherSheet
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class SheetDetent(val fraction: Float) {
    OVERVIEW(0.19f),
    HALF(0.54f),
    EXPANDED(0.89f)
}

@Composable
fun MainScreen(viewModel: TripViewModel = viewModel(factory = TripViewModel.Factory)) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val palette = remember(state.isDarkMap) { glassPaletteFor(state.isDarkMap) }
    val backdropController = rememberBackdropController()
    val mapSnapshotController = rememberMapSnapshotController()
    val mainScope = rememberCoroutineScope()

    var recenterNonce by rememberSaveable { mutableIntStateOf(0) }
    var sheetDetent by rememberSaveable { mutableStateOf(SheetDetent.HALF) }
    var expandedStopId by rememberSaveable { mutableStateOf<String?>(null) }

    var showAddStopSheet by rememberSaveable { mutableStateOf(false) }
    var showInitialOriginPickerSheet by rememberSaveable { mutableStateOf(false) }
    var showMeetPointPickerSheet by rememberSaveable { mutableStateOf(false) }
    var editingTravelerId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingStopId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddTravelerSheet by rememberSaveable { mutableStateOf(false) }
    var detailLegId by rememberSaveable { mutableStateOf<String?>(null) }
    var showShareSheet by rememberSaveable { mutableStateOf(false) }
    var shareMapBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isGeneratingShareMap by remember { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showTripSwitcherSheet by rememberSaveable { mutableStateOf(false) }

    val editingTraveler = editingTravelerId?.let { id ->
        state.activeTrip.travelers.firstOrNull { it.id == id }
    }
    val editingStopIdx = editingStopId?.let { id ->
        state.activeTrip.stops.indexOfFirst { it.id == id }.takeIf { it >= 0 }
    }
    val editingStop = editingStopIdx?.let { state.activeTrip.stops.getOrNull(it) }

    LaunchedEffect(
        state.activeTrip,
        state.schedule,
        state.legsById,
        state.selectedTravelerId,
        state.selectedLegId,
        state.isDarkMap,
        state.forceDemoMap
    ) {
        backdropController.invalidate()
    }

    LaunchedEffect(state.activeTrip.id) {
        expandedStopId = null
    }

    LaunchedEffect(state.showCreateTripPrompt) {
        if (state.showCreateTripPrompt) {
            showTripSwitcherSheet = false
        }
    }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(3600)
            viewModel.clearStatusBanner()
        }
    }

    // Three-state routing status indicator (excludes 0m local short-circuit legs so they never mask key errors):
    // 1. LIVE (Green): at least one real non-zero leg returned verified live AMap data
    // 2. DEGRADED (Amber): live key configured, yet all real legs degraded to offline or live error occurred
    // 3. DEMO (Blue): no live key configured or manually switched to offline demo routing
    val realLegs = state.legsById.values.filter { it.distanceMeters > 0 || it.durationSec > 0 }
    val hasAnyLiveLeg = realLegs.any { it.isLiveAmapData }
    val isDegradedLive = !hasAnyLiveLeg && state.effectiveWebServiceKey.isNotBlank() && (
        (realLegs.isNotEmpty() && realLegs.all { !it.isLiveAmapData }) ||
            state.lastRoutingError != null
        )
    val (statusDotColor, statusModeText) = when {
        hasAnyLiveLeg -> palette.accentEmerald to "高德实时"
        isDegradedLive -> Color(0xFFF59E0B) to "高德异常·已降级"
        state.effectiveWebServiceKey.isNotBlank() -> palette.accentEmerald to "高德实时"
        else -> palette.accentBlue to "演示模式"
    }

    val useRealAmap = BuildConfig.AMAP_ANDROID_KEY.isNotBlank() && !state.forceDemoMap

    Box(modifier = Modifier.fillMaxSize()) {
    LiquidGlassBackdropHost(
        controller = backdropController,
        isDarkMap = state.isDarkMap,
        enableLiveBackdrop = !useRealAmap,
        backdrop = {
            TripMapCanvas(
                trip = state.activeTrip,
                legsById = state.legsById,
                schedule = state.schedule,
                selectedTravelerId = state.selectedTravelerId,
                selectedLegId = state.selectedLegId,
                isDarkMap = state.isDarkMap,
                forceDemoCanvas = state.forceDemoMap,
                recenterNonce = recenterNonce,
                bottomSheetFraction = sheetDetent.fraction,
                snapshotController = mapSnapshotController,
                onMapCameraMoving = {
                    if (!useRealAmap) backdropController.invalidateThrottled(24L)
                },
                onMapCameraMoved = {
                    if (!useRealAmap) backdropController.invalidate()
                },
                onMarkerTapped = { tappedTravelerId ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectTravelerFilter(tappedTravelerId)
                }
            )
        },
        overlay = {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val screenHeight = maxHeight
                val density = LocalDensity.current

                // Top Crystal Liquid Glass Floating Chrome
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassPressButton(
                            onClick = { showTripSwitcherSheet = true },
                            modifier = Modifier.weight(1f),
                            cornerRadius = 24.dp,
                            tier = GlassTier.CRYSTAL_PILL,
                            material = GlassMaterial.CLEAR
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(statusDotColor)
                                    )
                                    Column {
                                        Text(
                                            text = state.activeTrip.title,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val partyLabel = when (state.activeTrip.travelers.size) {
                                            0 -> "待设起点"
                                            1 -> "单人规划"
                                            else -> "${state.activeTrip.travelers.size}人同行"
                                        }
                                        Text(
                                            text = "${state.activeTrip.city} · $partyLabel · $statusModeText",
                                            fontSize = 11.sp,
                                            color = palette.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (state.isRouting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = palette.accentBlue
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "切换行程",
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        GlassPressButton(
                            onClick = { showShareSheet = true },
                            cornerRadius = 23.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "分享行程码",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        GlassPressButton(
                            onClick = { showSettingsSheet = true },
                            cornerRadius = 23.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "高德设置",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    // Traveler Filter Orbs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val allSelected = state.selectedTravelerId == null && state.selectedLegId == null
                        GlassPressButton(
                            onClick = {
                                viewModel.selectTravelerFilter(null)
                                if (sheetDetent == SheetDetent.EXPANDED) sheetDetent = SheetDetent.HALF
                            },
                            cornerRadius = 20.dp,
                            tier = GlassTier.CRYSTAL_PILL,
                            material = if (allSelected) GlassMaterial.TINTED else GlassMaterial.CLEAR,
                            tintColor = if (allSelected) {
                                if (palette.isDark) Color(0xFF38BDF8) else Color(0xFF0F172A)
                            } else null,
                            tintAlpha = if (allSelected) 0.94f else null
                        ) {
                            Text(
                                text = "全员",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (allSelected) {
                                    if (palette.isDark) Color(0xFF0F172A) else Color.White
                                } else palette.textPrimary
                            )
                        }

                        state.activeTrip.travelers.forEach { traveler ->
                            val selected = state.selectedTravelerId == traveler.id
                            val tColor = Color(traveler.colorHex)
                            GlassPressButton(
                                onClick = {
                                    viewModel.selectTravelerFilter(traveler.id)
                                    if (sheetDetent == SheetDetent.EXPANDED) sheetDetent = SheetDetent.HALF
                                },
                                cornerRadius = 20.dp,
                                tier = GlassTier.CRYSTAL_PILL,
                                material = if (selected) GlassMaterial.TINTED else GlassMaterial.CLEAR,
                                tintColor = if (selected) tColor else null,
                                tintAlpha = if (selected) 0.94f else null
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) Color.White else tColor)
                                    )
                                    Text(
                                        text = traveler.name,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) Color.White else palette.textPrimary
                                    )
                                }
                            }
                        }

                        GlassPressButton(
                            onClick = {
                                viewModel.searchPoi("")
                                showAddTravelerSheet = true
                            },
                            cornerRadius = 20.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = TripIcons.PersonAdd,
                                    contentDescription = "添加成员",
                                    tint = palette.accentBlue,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "加人",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accentBlue
                                )
                            }
                        }
                    }
                }

                val coroutineScope = rememberCoroutineScope()
                val expandedHeight = screenHeight * SheetDetent.EXPANDED.fraction
                val expandedHeightPx = with(density) { expandedHeight.toPx() }
                val halfOffsetPx = with(density) {
                    (screenHeight * (SheetDetent.EXPANDED.fraction - SheetDetent.HALF.fraction)).toPx()
                }
                val overviewOffsetPx = with(density) {
                    (screenHeight * (SheetDetent.EXPANDED.fraction - SheetDetent.OVERVIEW.fraction)).toPx()
                }
                fun detentOffsetPx(detent: SheetDetent): Float = when (detent) {
                    SheetDetent.EXPANDED -> 0f
                    SheetDetent.HALF -> halfOffsetPx
                    SheetDetent.OVERVIEW -> overviewOffsetPx
                }

                val sheetOffsetAnim = remember { Animatable(detentOffsetPx(sheetDetent)) }
                var isDraggingSheet by remember { mutableStateOf(false) }

                LaunchedEffect(sheetDetent, halfOffsetPx, overviewOffsetPx) {
                    if (!isDraggingSheet) {
                        sheetOffsetAnim.animateTo(
                            targetValue = detentOffsetPx(sheetDetent),
                            animationSpec = spring(
                                dampingRatio = 0.78f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    }
                }

                // Right-edge floating map controls: smoothly fade out all the way down to 2px
                // (never abruptly vanish on drag release, and zero per-frame recompositions via derivedStateOf).
                val showFloatingMapControls by remember {
                    derivedStateOf { sheetOffsetAnim.value > 2f }
                }
                if (showFloatingMapControls) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp)
                            .offset { IntOffset(0, (-expandedHeightPx + sheetOffsetAnim.value).roundToInt()) }
                            .graphicsLayer {
                                val fadeZone = (halfOffsetPx * 0.45f).coerceAtLeast(1f)
                                alpha = (sheetOffsetAnim.value / fadeZone).coerceIn(0f, 1f)
                            },
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassPressButton(
                            onClick = { viewModel.toggleDarkMap() },
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 22.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isDarkMap) TripIcons.LightMode else TripIcons.DarkMode,
                                    contentDescription = "切换日夜地图",
                                    tint = if (state.isDarkMap) Color(0xFFFBBF24) else palette.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        GlassPressButton(
                            onClick = {
                                viewModel.selectTravelerFilter(null)
                                if (sheetDetent == SheetDetent.EXPANDED) sheetDetent = SheetDetent.HALF
                                recenterNonce++
                            },
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 22.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = TripIcons.MyLocation,
                                    contentDescription = "全览居中",
                                    tint = palette.accentBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // 3-State Draggable Liquid Glass Bottom Sheet (fixed height + offset translation = zero LazyColumn relayout)
                LiquidGlassSurface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(expandedHeight)
                        .offset { IntOffset(0, sheetOffsetAnim.value.roundToInt()) }
                        .padding(horizontal = 8.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 6.dp),
                    cornerRadius = 28.dp,
                    tier = GlassTier.FROSTED_SHEET,
                    material = GlassMaterial.CLEAR,
                    elevation = 10.dp
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(halfOffsetPx, overviewOffsetPx) {
                                    var totalDrag = 0f
                                    var dragOffset = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            totalDrag = 0f
                                            dragOffset = sheetOffsetAnim.value
                                            isDraggingSheet = true
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            totalDrag += dragAmount
                                            dragOffset = (dragOffset + dragAmount)
                                                .coerceIn(0f, overviewOffsetPx)
                                            val snapped = dragOffset
                                            coroutineScope.launch {
                                                sheetOffsetAnim.snapTo(snapped)
                                            }
                                        },
                                        onDragEnd = {
                                            isDraggingSheet = false
                                            val current = dragOffset
                                            val swipeThreshold = with(density) { 36.dp.toPx() }
                                            val next = when {
                                                totalDrag < -swipeThreshold -> when {
                                                    current < halfOffsetPx * 0.85f -> SheetDetent.EXPANDED
                                                    else -> SheetDetent.HALF
                                                }
                                                totalDrag > swipeThreshold -> when {
                                                    current > halfOffsetPx * 1.15f -> SheetDetent.OVERVIEW
                                                    else -> SheetDetent.HALF
                                                }
                                                else -> listOf(
                                                    SheetDetent.EXPANDED,
                                                    SheetDetent.HALF,
                                                    SheetDetent.OVERVIEW
                                                ).minBy { abs(detentOffsetPx(it) - current) }
                                            }
                                            if (next != sheetDetent) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                sheetDetent = next
                                            } else {
                                                coroutineScope.launch {
                                                    sheetOffsetAnim.animateTo(
                                                        targetValue = detentOffsetPx(next),
                                                        animationSpec = spring(
                                                            dampingRatio = 0.78f,
                                                            stiffness = Spring.StiffnessMediumLow
                                                        )
                                                    )
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            isDraggingSheet = false
                                            coroutineScope.launch {
                                                sheetOffsetAnim.animateTo(
                                                    targetValue = detentOffsetPx(sheetDetent),
                                                    animationSpec = spring(
                                                        dampingRatio = 0.78f,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    sheetDetent = when (sheetDetent) {
                                        SheetDetent.OVERVIEW -> SheetDetent.HALF
                                        SheetDetent.HALF -> SheetDetent.EXPANDED
                                        SheetDetent.EXPANDED -> SheetDetent.HALF
                                    }
                                }
                                .padding(top = 10.dp, bottom = 12.dp, start = 18.dp, end = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(4.5.dp)
                                    .clip(CircleShape)
                                    .background(palette.textMuted.copy(alpha = 0.40f))
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val noOriginYet = state.activeTrip.travelers.isEmpty()
                                    val isMultiPerson = state.activeTrip.travelers.size >= 2
                                    val firstStopName = state.activeTrip.stops.firstOrNull()?.name

                                    if (noOriginYet) {
                                        Column(modifier = Modifier.padding(bottom = 2.dp)) {
                                            Text(
                                                text = "请先设置出发起点",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "设好起点后可自由添加途经点、同伴或汇合点",
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                    } else if (firstStopName == null) {
                                        Column(modifier = Modifier.padding(bottom = 2.dp)) {
                                            Text(
                                                text = "从 ${state.activeTrip.travelers.first().origin.name} 出发",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = palette.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isMultiPerson) {
                                                    "${state.activeTrip.travelers.size}人已设起点 · 待选汇合点或途经点"
                                                } else {
                                                    "已设出发起点 · 点击下方添加途经点"
                                                },
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary
                                            )
                                        }
                                    } else {
                                        val firstStopPending = state.schedule.stopSchedules.firstOrNull()?.isTimePending == true
                                        Text(
                                            text = if (firstStopPending) {
                                                "--:--"
                                            } else {
                                                ScheduleCalculator.formatMinuteOfDay(state.schedule.meetMinute)
                                            },
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = palette.textPrimary,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                        Column(modifier = Modifier.padding(bottom = 2.dp)) {
                                            val headline = if (isMultiPerson) "$firstStopName 汇合" else "首站 $firstStopName"
                                            Text(
                                                text = headline,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val costSummary = if (isMultiPerson) {
                                                "人均约 ¥${state.schedule.perPersonEstimatedCostYuan.roundToInt()}"
                                            } else {
                                                "约 ¥${state.schedule.totalEstimatedCostYuan.roundToInt()}"
                                            }
                                            val endPending = state.schedule.stopSchedules.lastOrNull()?.isTimePending == true
                                            val endText = if (endPending) "--:--" else ScheduleCalculator.formatMinuteOfDay(state.schedule.totalEndMinute)
                                            Text(
                                                text = "${state.activeTrip.stops.size}站 · 结束 $endText · $costSummary",
                                                fontSize = 11.5.sp,
                                                color = palette.textSecondary,
                                                style = TextStyle(fontFeatureSettings = "tnum")
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(palette.innerTileBg)
                                        .border(0.8.dp, palette.innerTileTopGlint, CircleShape)
                                        .clickable(enabled = !state.isRouting) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.refreshAllRoutes()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (state.isRouting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                            color = palette.accentBlue
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "刷新路线",
                                            tint = palette.textPrimary,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = palette.divider)

                        val settledBottomPad = with(density) { detentOffsetPx(sheetDetent).toDp() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                userScrollEnabled = sheetDetent != SheetDetent.OVERVIEW,
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 14.dp,
                                    bottom = 18.dp + settledBottomPad
                                ),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                item(key = "meeting_hub") {
                                    MeetingHubSection(
                                        trip = state.activeTrip,
                                        schedule = state.schedule,
                                        palette = palette,
                                        onChangeTimeMode = viewModel::setTimeMode,
                                        onAdjustMeetTime = viewModel::adjustTargetMeetTime,
                                        onAdjustBuffer = viewModel::adjustBufferMinutes,
                                        onSelectTravelerMode = viewModel::cycleTravelerMode,
                                        onAdjustDepartTime = viewModel::adjustTravelerDepartTime,
                                        onSetInitialOrigin = {
                                            viewModel.searchPoi("")
                                            showInitialOriginPickerSheet = true
                                        },
                                        onAddTraveler = {
                                            viewModel.searchPoi("")
                                            showAddTravelerSheet = true
                                        },
                                        onEditTraveler = { traveler ->
                                            viewModel.searchPoi("")
                                            editingTravelerId = traveler.id
                                        },
                                        onRemoveTraveler = { traveler ->
                                            viewModel.removeTraveler(traveler.id)
                                        },
                                        onPickTravelerOriginAsMeetPoint = { traveler ->
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.setMeetingPoint(
                                                place = traveler.origin,
                                                stayMinutes = 0,
                                                note = "与${traveler.name}在此起点汇合后出发"
                                            )
                                        },
                                        onOpenMeetPointPicker = {
                                            viewModel.searchPoi("")
                                            showMeetPointPickerSheet = true
                                        },
                                        onOpenLegDetail = { legId ->
                                            viewModel.selectLegFocus(legId)
                                            detailLegId = legId
                                        },
                                        onLaunchNav = { leg ->
                                            AmapNavigationLauncher.launchRoute(
                                                context = context,
                                                fromPoint = leg.fromPoint,
                                                fromName = leg.fromName,
                                                toPoint = leg.toPoint,
                                                toName = leg.toName,
                                                mode = leg.mode
                                            )
                                        }
                                    )
                                }

                                if (state.activeTrip.stops.isNotEmpty()) {
                                    item(key = "timeline_header") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp, start = 2.dp, end = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (state.activeTrip.travelers.size >= 2) "共同打卡时间轴" else "路线与途经点",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "全程 ${ScheduleCalculator.formatDistance(state.schedule.totalSharedDistanceMeters)}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = palette.textSecondary
                                            )
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = state.schedule.stopSchedules,
                                    key = { _, item -> item.stop.id }
                                ) { idx, stopSched ->
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (idx > 0 && stopSched.incomingLeg != null) {
                                            val prevStop = state.schedule.stopSchedules[idx - 1].stop
                                            TimelineLegCard(
                                                leg = stopSched.incomingLeg,
                                                palette = palette,
                                                isFocused = state.selectedLegId == stopSched.incomingLeg.id,
                                                onSelectMode = { mode ->
                                                    viewModel.setSharedLegMode(prevStop.id, stopSched.stop.id, mode)
                                                },
                                                onOpenDetail = {
                                                    viewModel.selectLegFocus(stopSched.incomingLeg.id)
                                                    detailLegId = stopSched.incomingLeg.id
                                                },
                                                onLaunchNav = {
                                                    AmapNavigationLauncher.launchRoute(
                                                        context = context,
                                                        fromPoint = stopSched.incomingLeg.fromPoint,
                                                        fromName = stopSched.incomingLeg.fromName,
                                                        toPoint = stopSched.incomingLeg.toPoint,
                                                        toName = stopSched.incomingLeg.toName,
                                                        mode = stopSched.incomingLeg.mode
                                                    )
                                                }
                                            )
                                        }

                                        TimelineStopRow(
                                            stopSchedule = stopSched,
                                            palette = palette,
                                            isFirst = idx == 0,
                                            isLast = idx == state.schedule.stopSchedules.lastIndex,
                                            isPendingTime = stopSched.isTimePending,
                                            isExpanded = expandedStopId == stopSched.stop.id,
                                            canDelete = true,
                                            isMultiTraveler = state.activeTrip.travelers.size >= 2,
                                            onToggleExpand = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                expandedStopId = if (expandedStopId == stopSched.stop.id) null else stopSched.stop.id
                                            },
                                            onSetStayMinutes = { mins -> viewModel.setStopStayMinutes(stopSched.stop.id, mins) },
                                            onAdjustStay = { delta -> viewModel.adjustStopStay(stopSched.stop.id, delta) },
                                            onEdit = {
                                                viewModel.searchPoi("")
                                                editingStopId = stopSched.stop.id
                                            },
                                            onMoveUp = { viewModel.moveStop(idx, -1) },
                                            onMoveDown = { viewModel.moveStop(idx, +1) },
                                            onDelete = {
                                                expandedStopId = null
                                                viewModel.removeStop(stopSched.stop.id)
                                            }
                                        )
                                    }
                                }

                                item(key = "add_stop_btn") {
                                    if (state.activeTrip.travelers.isEmpty()) {
                                        // Before origin is set, keep primary focus on Step 1 (setting origin) while
                                        // still offering a subtle secondary entry to add waypoints directly if desired.
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 2.dp, bottom = 18.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(palette.innerTileBg)
                                                .border(0.9.dp, palette.accentBlue.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    viewModel.searchPoi("")
                                                    showAddStopSheet = true
                                                }
                                                .padding(vertical = 12.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    tint = palette.accentBlue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "也可以先添加途经点",
                                                    color = palette.accentBlue,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp, bottom = 18.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1.25f)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(
                                                        Brush.horizontalGradient(
                                                            colors = listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))
                                                        )
                                                    )
                                                    .border(
                                                        width = 1.dp,
                                                        color = Color.White.copy(alpha = 0.45f),
                                                        shape = RoundedCornerShape(18.dp)
                                                    )
                                                    .clickable {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        viewModel.searchPoi("")
                                                        showAddStopSheet = true
                                                    }
                                                    .padding(vertical = 13.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Add,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = "添加途经点",
                                                        color = Color.White,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }

                                            val isMulti = state.activeTrip.travelers.size >= 2
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(palette.accentEmerald.copy(alpha = if (palette.isDark) 0.24f else 0.14f))
                                                    .border(
                                                        width = 1.dp,
                                                        color = palette.accentEmerald.copy(alpha = 0.42f),
                                                        shape = RoundedCornerShape(18.dp)
                                                    )
                                                    .clickable {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        viewModel.searchPoi("")
                                                        if (isMulti) {
                                                            showMeetPointPickerSheet = true
                                                        } else {
                                                            showAddTravelerSheet = true
                                                        }
                                                    }
                                                    .padding(vertical = 13.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isMulti) Icons.Rounded.Place else TripIcons.PersonAdd,
                                                        contentDescription = null,
                                                        tint = palette.accentEmerald,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                    Text(
                                                        text = when {
                                                            !isMulti -> "添加同伴"
                                                            state.activeTrip.stops.isEmpty() -> "设置汇合点"
                                                            else -> "更换汇合点"
                                                        },
                                                        color = palette.accentEmerald,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (sheetDetent == SheetDetent.OVERVIEW) {
                                // In collapsed OVERVIEW mode, touching or swiping up on the peek slit expands to HALF
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {
                                            var dragSum = 0f
                                            detectVerticalDragGestures(
                                                onDragStart = { dragSum = 0f },
                                                onVerticalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragSum += dragAmount
                                                },
                                                onDragEnd = {
                                                    if (dragSum < -with(density) { 18.dp.toPx() }) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        sheetDetent = SheetDetent.HALF
                                                    }
                                                }
                                            )
                                        }
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            sheetDetent = SheetDetent.HALF
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }
    )

    if (showInitialOriginPickerSheet) {
        PoiPickerSheet(
            title = "设置出发起点",
            city = state.activeTrip.city,
            palette = palette,
            results = state.poiResults,
            isSearching = state.isSearchingPoi,
            onQueryChange = viewModel::searchPoi,
            onDismiss = { showInitialOriginPickerSheet = false },
            onSelectPlace = { place ->
                viewModel.setInitialOrigin(place)
                showInitialOriginPickerSheet = false
            }
        )
    }

    if (showMeetPointPickerSheet) {
        PoiPickerSheet(
            title = "选择全员汇合地点",
            city = state.activeTrip.city,
            palette = palette,
            results = state.poiResults,
            isSearching = state.isSearchingPoi,
            onQueryChange = viewModel::searchPoi,
            onDismiss = { showMeetPointPickerSheet = false },
            onSelectPlace = { place ->
                viewModel.setMeetingPoint(place = place, stayMinutes = 0, note = "全员在此碰头后出发")
                showMeetPointPickerSheet = false
            },
            isPickingMeetPoint = true,
            travelers = state.activeTrip.travelers,
            onSelectMeetPoint = { place, stayMins, note ->
                viewModel.setMeetingPoint(place = place, stayMinutes = stayMins, note = note)
                showMeetPointPickerSheet = false
            }
        )
    }

    if (showAddStopSheet) {
        PoiPickerSheet(
            title = if (state.activeTrip.travelers.size >= 2) "添加共同途经点" else "添加途经点",
            city = state.activeTrip.city,
            palette = palette,
            results = state.poiResults,
            isSearching = state.isSearchingPoi,
            onQueryChange = viewModel::searchPoi,
            onDismiss = { showAddStopSheet = false },
            onSelectPlace = { place ->
                viewModel.addStop(place)
                showAddStopSheet = false
            }
        )
    }

    if (editingStop != null) {
        val isFirstStop = editingStopIdx == 0
        StopEditorSheet(
            existing = editingStop,
            isMeetPoint = isFirstStop && state.activeTrip.travelers.size >= 2,
            isFirstStop = isFirstStop,
            city = state.activeTrip.city,
            palette = palette,
            poiResults = state.poiResults,
            isSearchingPoi = state.isSearchingPoi,
            onQueryChange = viewModel::searchPoi,
            onDismiss = { editingStopId = null },
            onSave = { newPlace, note, stayMins ->
                viewModel.updateStop(
                    stopId = editingStop.id,
                    newPlace = newPlace,
                    note = note,
                    stayMinutes = stayMins
                )
                editingStopId = null
            }
        )
    }

    if (showAddTravelerSheet || editingTraveler != null) {
        val suggestedColor = TravelerColorPalette[state.activeTrip.travelers.size % TravelerColorPalette.size]
        TravelerEditorSheet(
            existing = editingTraveler,
            city = state.activeTrip.city,
            suggestedColorHex = suggestedColor,
            palette = palette,
            poiResults = state.poiResults,
            isSearchingPoi = state.isSearchingPoi,
            canDelete = editingTraveler != null,
            onQueryChange = viewModel::searchPoi,
            onDismiss = {
                showAddTravelerSheet = false
                editingTravelerId = null
            },
            onSave = { name, origin, mode, color, depMin ->
                viewModel.addOrUpdateTraveler(
                    existingId = editingTraveler?.id,
                    name = name,
                    origin = origin,
                    mode = mode,
                    colorHex = color,
                    departMinute = depMin
                )
                showAddTravelerSheet = false
                editingTravelerId = null
            },
            onDelete = {
                editingTraveler?.let { viewModel.removeTraveler(it.id) }
                editingTravelerId = null
            }
        )
    }

    val currentDetailLeg = detailLegId?.let { state.legsById[it] }
    if (currentDetailLeg != null) {
        LegDetailSheet(
            leg = currentDetailLeg,
            palette = palette,
            onSelectTransitOption = { idx -> viewModel.selectTransitOption(currentDetailLeg.id, idx) },
            onLaunchNav = {
                AmapNavigationLauncher.launchRoute(
                    context = context,
                    fromPoint = currentDetailLeg.fromPoint,
                    fromName = currentDetailLeg.fromName,
                    toPoint = currentDetailLeg.toPoint,
                    toName = currentDetailLeg.toName,
                    mode = currentDetailLeg.mode
                )
            },
            onDismiss = { detailLegId = null }
        )
    }

    if (showShareSheet) {
        val canExportMap = state.activeTrip.stops.isNotEmpty() || state.activeTrip.travelers.isNotEmpty()
        val canExportCode = com.tripmap.app.engine.TripShareCodec.canEncode(state.activeTrip)
        val shareSheetScope = rememberCoroutineScope()
        var isExportingImage by remember { mutableStateOf(false) }
        var shareGenerateJob by remember { mutableStateOf<Job?>(null) }
        var shareGenerateGen by remember { mutableIntStateOf(0) }

        DisposableEffect(Unit) {
            onDispose {
                shareGenerateGen++
                shareGenerateJob?.cancel()
                isGeneratingShareMap = false
                shareMapBitmap = null
            }
        }

        fun triggerGenerateMap() {
            if (!canExportMap) return
            val gen = ++shareGenerateGen
            shareGenerateJob?.cancel()
            isGeneratingShareMap = true
            shareGenerateJob = shareSheetScope.launch {
                try {
                    val bmp = runCatching {
                        mapSnapshotController.captureCleanRouteMap(
                            trip = state.activeTrip,
                            legsById = state.legsById,
                            isDarkMap = state.isDarkMap
                        )
                    }.getOrNull()
                    if (showShareSheet && shareGenerateGen == gen) {
                        shareMapBitmap = bmp
                    }
                } finally {
                    if (shareGenerateGen == gen) {
                        isGeneratingShareMap = false
                    }
                }
            }
        }

        LaunchedEffect(
            showShareSheet,
            state.activeTrip,
            state.legsById,
            state.isRouting,
            state.isDarkMap,
            state.forceDemoMap
        ) {
            if (!canExportMap) {
                shareGenerateGen++
                shareGenerateJob?.cancel()
                isGeneratingShareMap = false
                shareMapBitmap = null
            } else if (!state.isRouting) {
                triggerGenerateMap()
            }
        }

        ShareTripSheet(
            canExportMap = canExportMap,
            canExportCode = canExportCode,
            shareCode = remember(state.activeTrip, canExportCode) {
                if (canExportCode) viewModel.exportShareCode() else ""
            },
            mapPreviewBitmap = shareMapBitmap,
            isGeneratingMap = isGeneratingShareMap || (canExportMap && state.isRouting),
            palette = palette,
            onRegenerateMap = { triggerGenerateMap() },
            onShareMapImage = { bmp ->
                if (!isExportingImage) {
                    mainScope.launch {
                        isExportingImage = true
                        TripMapImageExporter.shareMapImage(context, bmp, state.activeTrip.title)
                            .onFailure { err ->
                                Toast.makeText(context, "调起分享失败：${err.message ?: "请重试"}", Toast.LENGTH_SHORT).show()
                            }
                        isExportingImage = false
                    }
                }
            },
            onSaveMapToGallery = { bmp ->
                if (!isExportingImage) {
                    mainScope.launch {
                        isExportingImage = true
                        TripMapImageExporter.saveMapImageToGallery(context, bmp, state.activeTrip.title)
                            .onSuccess { savedPath ->
                                Toast.makeText(context, "已保存到相册 $savedPath", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, "保存相册失败：${err.message ?: "请重试"}", Toast.LENGTH_LONG).show()
                            }
                        isExportingImage = false
                    }
                }
            },
            onCopyCode = { code ->
                copyToClipboard(context, "TripMap 行程码", code)
                Toast.makeText(context, "已复制行程码，直接发微信群即可", Toast.LENGTH_SHORT).show()
            },
            onImportCode = { raw ->
                val res = viewModel.importShareCode(raw)
                res.onSuccess {
                    shareGenerateGen++
                    shareGenerateJob?.cancel()
                    isGeneratingShareMap = false
                    showShareSheet = false
                    shareMapBitmap = null
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "导入失败", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = {
                shareGenerateGen++
                shareGenerateJob?.cancel()
                isGeneratingShareMap = false
                showShareSheet = false
                shareMapBitmap = null
            }
        )
    }

    if (showTripSwitcherSheet) {
        TripSwitcherSheet(
            trips = state.trips,
            activeTripId = state.activeTrip.id,
            activeCity = state.activeTrip.city,
            palette = palette,
            onSelect = {
                viewModel.selectTrip(it)
                showTripSwitcherSheet = false
            },
            onRename = { id, title, city ->
                viewModel.renameTrip(id, title, city)
            },
            onDelete = { id ->
                viewModel.deleteTrip(id)
            },
            onCreate = { title, city ->
                viewModel.createNewTrip(title, city)
                showTripSwitcherSheet = false
            },
            onDismiss = { showTripSwitcherSheet = false }
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            customWebKey = state.customWebServiceKey,
            hasBuildAndroidKey = BuildConfig.AMAP_ANDROID_KEY.isNotBlank(),
            hasBuildWebKey = state.hasBuildWebServiceKey,
            forceDemoRouting = state.forceDemoRouting,
            forceDemoMap = state.forceDemoMap,
            isDarkMap = state.isDarkMap,
            isAmapAppInstalled = remember { AmapNavigationLauncher.isAmapInstalled(context) },
            signingSha1 = remember { AmapNavigationLauncher.getAppSigningSha1(context) },
            palette = palette,
            onCopySha1 = { sha1 ->
                copyToClipboard(context, "TripMap SHA1", sha1)
                Toast.makeText(context, "已复制 SHA1 签名指纹", Toast.LENGTH_SHORT).show()
            },
            onSaveWebKey = { key ->
                viewModel.saveCustomWebServiceKey(key)
                showSettingsSheet = false
            },
            onToggleDemoRouting = viewModel::toggleDemoRoutingOverride,
            onToggleDemoMap = viewModel::toggleDemoMapOverride,
            onToggleDarkMap = viewModel::toggleDarkMap,
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (state.showCreateTripPrompt) {
        CreateTripPromptSheet(
            defaultCity = state.activeTrip.city,
            canDismiss = state.trips.isNotEmpty(),
            palette = palette,
            onCreate = { title, city ->
                viewModel.createNewTrip(title, city)
                sheetDetent = SheetDetent.HALF
            },
            onDismiss = { viewModel.dismissCreateTripPrompt() }
        )
    }

    // Floating status/error banner sits above ALL in-window modals so API key or network errors
    // triggered inside POI search / edit sheets are never hidden underneath the modal scrim.
    AnimatedVisibility(
        visible = state.statusBanner != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 12.dp, start = 16.dp, end = 16.dp)
    ) {
        LiquidGlassSurface(
            cornerRadius = 18.dp,
            tier = GlassTier.CRYSTAL_PILL,
            material = GlassMaterial.TINTED,
            tintColor = if (state.isDarkMap) Color(0xFF334155) else Color(0xFF0F172A),
            tintAlpha = 0.90f,
            elevation = 8.dp
        ) {
            Text(
                text = state.statusBanner.orEmpty(),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
    }
    }
}
