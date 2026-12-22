package com.tripmap.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tripmap.app.BuildConfig
import com.tripmap.app.data.GuangzhouDemoData
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.engine.StopSchedule
import com.tripmap.app.engine.TravelerSchedule
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.TravelerColorPalette
import com.tripmap.app.model.Trip
import com.tripmap.app.navigation.AmapNavigationLauncher
import com.tripmap.app.ui.glass.GlassInnerTile
import com.tripmap.app.ui.glass.GlassMaterial
import com.tripmap.app.ui.glass.GlassPalette
import com.tripmap.app.ui.glass.GlassPressButton
import com.tripmap.app.ui.glass.GlassSegmentedLens
import com.tripmap.app.ui.glass.GlassSlideToNavigate
import com.tripmap.app.ui.glass.GlassTier
import com.tripmap.app.ui.glass.LiquidGlassBackdropHost
import com.tripmap.app.ui.glass.LiquidGlassSurface
import com.tripmap.app.ui.glass.glassPaletteFor
import com.tripmap.app.ui.map.TripMapCanvas
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class SheetDetent(val fraction: Float) {
    OVERVIEW(0.19f),
    HALF(0.54f),
    EXPANDED(0.89f)
}

@Composable
fun MainScreen(viewModel: TripViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val palette = remember(state.isDarkMap) { glassPaletteFor(state.isDarkMap) }

    var backdropTick by remember { mutableIntStateOf(0) }
    var recenterNonce by remember { mutableIntStateOf(0) }
    var sheetDetent by remember { mutableStateOf(SheetDetent.HALF) }
    var dragAccumulatorPx by remember { mutableFloatStateOf(0f) }
    var expandedStopId by remember { mutableStateOf<String?>(null) }

    var showAddStopSheet by remember { mutableStateOf(false) }
    var editingTraveler by remember { mutableStateOf<Traveler?>(null) }
    var showAddTravelerSheet by remember { mutableStateOf(false) }
    var detailLegId by remember { mutableStateOf<String?>(null) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showTripSwitcherSheet by remember { mutableStateOf(false) }

    LaunchedEffect(
        state.legsById,
        state.selectedTravelerId,
        state.selectedLegId,
        state.isDarkMap,
        state.forceDemoMap
    ) {
        backdropTick++
    }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(2600)
            viewModel.clearStatusBanner()
        }
    }

    LiquidGlassBackdropHost(
        backdropTick = backdropTick,
        isDarkMap = state.isDarkMap,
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
                onMapCameraMoved = { backdropTick++ },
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

                // Top Crystal Liquid Glass Floating Chrome (open, airy, high optical clarity)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Row 1: Sleek Trip Command Pill + Share & Settings Crystal Orbs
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
                                    // Live / Demo glowing status dot
                                    val isLive = state.effectiveWebServiceKey.isNotBlank()
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (isLive) palette.accentEmerald else palette.accentBlue)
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
                                        Text(
                                            text = "${state.activeTrip.city} · ${state.activeTrip.travelers.size}人同行 · ${if (isLive) "高德实时" else "演示模式"}",
                                            fontSize = 11.sp,
                                            color = palette.textSecondary,
                                            maxLines = 1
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

                    // Row 2: Uncluttered Floating Crystal Traveler Filter Orbs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val allSelected = state.selectedTravelerId == null && state.selectedLegId == null
                        GlassPressButton(
                            onClick = { viewModel.selectTravelerFilter(null) },
                            cornerRadius = 20.dp,
                            tier = GlassTier.CRYSTAL_PILL,
                            material = if (allSelected) GlassMaterial.TINTED else GlassMaterial.CLEAR,
                            tintColor = if (allSelected) {
                                if (palette.isDark) Color(0xFF38BDF8) else Color(0xFF0F172A)
                            } else null,
                            tintAlpha = if (allSelected) 0.78f else null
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
                                onClick = { viewModel.selectTravelerFilter(traveler.id) },
                                cornerRadius = 20.dp,
                                tier = GlassTier.CRYSTAL_PILL,
                                material = GlassMaterial.TINTED,
                                tintColor = tColor,
                                tintAlpha = if (selected) 0.80f else 0.18f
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
                                    imageVector = Icons.Rounded.PersonAdd,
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

                    // Status toast pill
                    AnimatedVisibility(
                        visible = state.statusBanner != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        LiquidGlassSurface(
                            cornerRadius = 18.dp,
                            tier = GlassTier.CRYSTAL_PILL,
                            material = GlassMaterial.TINTED,
                            tintColor = Color(0xFF0F172A),
                            tintAlpha = 0.74f
                        ) {
                            Text(
                                text = state.statusBanner.orEmpty(),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Target height of 3-state Liquid Glass Bottom Sheet
                val targetHeight = screenHeight * sheetDetent.fraction
                val animatedSheetHeight by animateDpAsState(
                    targetValue = targetHeight,
                    animationSpec = spring(
                        dampingRatio = 0.76f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "sheetHeight"
                )

                // Right-edge floating Crystal Glass Map Controls (Night mode + Recenter)
                if (sheetDetent != SheetDetent.EXPANDED) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = animatedSheetHeight + 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassPressButton(
                            onClick = { viewModel.toggleDarkMap() },
                            cornerRadius = 22.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.isDarkMap) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "切换日夜地图",
                                    tint = if (state.isDarkMap) Color(0xFFFBBF24) else palette.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        GlassPressButton(
                            onClick = {
                                viewModel.selectTravelerFilter(null)
                                recenterNonce++
                            },
                            cornerRadius = 22.dp,
                            tier = GlassTier.CRYSTAL_PILL
                        ) {
                            Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = "全览居中",
                                    tint = palette.accentBlue,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                // 3-State Draggable Liquid Glass Bottom Sheet ("Hold" primitive)
                LiquidGlassSurface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(animatedSheetHeight)
                        .padding(horizontal = 8.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 6.dp),
                    cornerRadius = 30.dp,
                    tier = GlassTier.FROSTED_SHEET,
                    material = GlassMaterial.CLEAR,
                    elevation = 18.dp
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Drag Handle + Hero Summary Header
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(sheetDetent) {
                                    detectVerticalDragGestures(
                                        onDragStart = { dragAccumulatorPx = 0f },
                                        onVerticalDrag = { _, dragAmount ->
                                            dragAccumulatorPx += dragAmount
                                        },
                                        onDragEnd = {
                                            val threshold = with(density) { 40.dp.toPx() }
                                            val next = when {
                                                dragAccumulatorPx < -threshold -> when (sheetDetent) {
                                                    SheetDetent.OVERVIEW -> SheetDetent.HALF
                                                    SheetDetent.HALF -> SheetDetent.EXPANDED
                                                    SheetDetent.EXPANDED -> SheetDetent.EXPANDED
                                                }
                                                dragAccumulatorPx > threshold -> when (sheetDetent) {
                                                    SheetDetent.EXPANDED -> SheetDetent.HALF
                                                    SheetDetent.HALF -> SheetDetent.OVERVIEW
                                                    SheetDetent.OVERVIEW -> SheetDetent.OVERVIEW
                                                }
                                                else -> sheetDetent
                                            }
                                            if (next != sheetDetent) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                sheetDetent = next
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
                                    Text(
                                        text = ScheduleCalculator.formatMinuteOfDay(state.schedule.meetMinute),
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = palette.textPrimary,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Column(modifier = Modifier.padding(bottom = 2.dp)) {
                                        val firstStopName = state.activeTrip.stops.firstOrNull()?.name ?: "未设会合点"
                                        Text(
                                            text = "$firstStopName 会合",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${state.activeTrip.stops.size}站 · 结束 ${ScheduleCalculator.formatMinuteOfDay(state.schedule.totalEndMinute)} · 约 ¥${state.schedule.totalEstimatedCostYuan.roundToInt()}",
                                            fontSize = 11.5.sp,
                                            color = palette.textSecondary,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(palette.innerTileBg)
                                        .border(0.8.dp, palette.innerTileTopGlint, CircleShape)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.refreshAllRoutes()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新路线",
                                        tint = palette.textPrimary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        if (sheetDetent != SheetDetent.OVERVIEW) {
                            HorizontalDivider(color = palette.divider)

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // Section 1: Multi-Origin Meeting Hub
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
                                        onEditTraveler = {
                                            viewModel.searchPoi("")
                                            editingTraveler = it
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

                                // Section 2 Header: Waypoint Timeline
                                item(key = "timeline_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp, start = 2.dp, end = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "共同打卡时间轴",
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

                                // Swiss-Clean Timeline Stops + Inter-Stop Legs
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
                                            isExpanded = expandedStopId == stopSched.stop.id,
                                            canDelete = state.activeTrip.stops.size > 1,
                                            onToggleExpand = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                expandedStopId = if (expandedStopId == stopSched.stop.id) null else stopSched.stop.id
                                            },
                                            onSetStayMinutes = { mins -> viewModel.setStopStayMinutes(stopSched.stop.id, mins) },
                                            onAdjustStay = { delta -> viewModel.adjustStopStay(stopSched.stop.id, delta) },
                                            onMoveUp = { viewModel.moveStop(idx, -1) },
                                            onMoveDown = { viewModel.moveStop(idx, +1) },
                                            onDelete = {
                                                expandedStopId = null
                                                viewModel.removeStop(stopSched.stop.id)
                                            }
                                        )
                                    }
                                }

                                // Add Stop Glass CTA
                                item(key = "add_stop_btn") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp, bottom = 18.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    colors = listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))
                                                )
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = Color.White.copy(alpha = 0.45f),
                                                shape = RoundedCornerShape(20.dp)
                                            )
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.searchPoi("")
                                                showAddStopSheet = true
                                            }
                                            .padding(vertical = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "添加下一个途经景点",
                                                color = Color.White,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )

    // Slide-Up Liquid Glass Sheets (zero clunky centered dialogs!)
    if (showAddStopSheet) {
        PoiPickerSheet(
            title = "添加途经景点",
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

    if (showAddTravelerSheet || editingTraveler != null) {
        TravelerEditorSheet(
            existing = editingTraveler,
            city = state.activeTrip.city,
            palette = palette,
            poiResults = state.poiResults,
            isSearchingPoi = state.isSearchingPoi,
            canDelete = editingTraveler != null && state.activeTrip.travelers.size > 1,
            onQueryChange = viewModel::searchPoi,
            onDismiss = {
                showAddTravelerSheet = false
                editingTraveler = null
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
                editingTraveler = null
            },
            onDelete = {
                editingTraveler?.let { viewModel.removeTraveler(it.id) }
                editingTraveler = null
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
        ShareTripSheet(
            shareCode = remember(state.activeTrip) { viewModel.exportShareCode() },
            palette = palette,
            onCopyCode = { code ->
                copyToClipboard(context, "TripMap 行程码", code)
                Toast.makeText(context, "已复制行程码，直接发微信群即可", Toast.LENGTH_SHORT).show()
            },
            onImportCode = { raw ->
                val res = viewModel.importShareCode(raw)
                res.onSuccess { showShareSheet = false }
                    .onFailure { err ->
                        Toast.makeText(context, err.message ?: "导入失败", Toast.LENGTH_LONG).show()
                    }
            },
            onDismiss = { showShareSheet = false }
        )
    }

    if (showTripSwitcherSheet) {
        TripSwitcherSheet(
            trips = state.trips,
            activeTripId = state.activeTrip.id,
            palette = palette,
            onSelect = {
                viewModel.selectTrip(it)
                showTripSwitcherSheet = false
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
            forceDemoMap = state.forceDemoMap,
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
            onToggleDemoMap = viewModel::toggleDemoMapOverride,
            onDismiss = { showSettingsSheet = false }
        )
    }
}

@Composable
private fun MeetingHubSection(
    trip: Trip,
    schedule: com.tripmap.app.engine.TripScheduleResult,
    palette: GlassPalette,
    onChangeTimeMode: (TimeScheduleMode) -> Unit,
    onAdjustMeetTime: (Int) -> Unit,
    onAdjustBuffer: (Int) -> Unit,
    onSelectTravelerMode: (String, TransportMode) -> Unit,
    onAdjustDepartTime: (String, Int) -> Unit,
    onEditTraveler: (Traveler) -> Unit,
    onOpenLegDetail: (String) -> Unit,
    onLaunchNav: (ComputedLeg) -> Unit
) {
    GlassInnerTile(
        palette = palette,
        cornerRadius = 24.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Section header + Integrated Mode Travel Lens
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Flag,
                        contentDescription = null,
                        tint = palette.accentRose,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "多人会合调度",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }

                GlassSegmentedLens(
                    options = listOf(TimeScheduleMode.BACKWARD, TimeScheduleMode.FORWARD),
                    selectedIndex = if (trip.timeMode == TimeScheduleMode.BACKWARD) 0 else 1,
                    onSelect = { idx ->
                        onChangeTimeMode(if (idx == 0) TimeScheduleMode.BACKWARD else TimeScheduleMode.FORWARD)
                    },
                    modifier = Modifier.width(152.dp),
                    height = 32.dp,
                    cornerRadius = 16.dp,
                    activeTint = palette.accentBlue,
                    isDark = palette.isDark
                ) { mode, selected ->
                    Text(
                        text = mode.label,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            if (palette.isDark) Color(0xFF0F172A) else Color.White
                        } else palette.textSecondary
                    )
                }
            }

            // Target Meeting Time Control Strip (Backward mode)
            AnimatedVisibility(visible = trip.timeMode == TimeScheduleMode.BACKWARD) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accentBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = palette.accentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = ScheduleCalculator.formatMinuteOfDay(trip.targetMeetMinuteOfDay),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.textPrimary,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "准时碰头",
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SoftActionChip("-15m", palette) { onAdjustMeetTime(-15) }
                        SoftActionChip("+15m", palette) { onAdjustMeetTime(+15) }
                        SoftActionChip("缓冲${trip.bufferMinutes}m", palette) {
                            onAdjustBuffer(if (trip.bufferMinutes >= 15) -15 else 5)
                        }
                    }
                }
            }

            // Traveler Cards
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                schedule.travelerSchedules.forEach { tSched ->
                    TravelerGlassRow(
                        item = tSched,
                        timeMode = trip.timeMode,
                        palette = palette,
                        onSelectMode = { mode -> onSelectTravelerMode(tSched.traveler.id, mode) },
                        onAdjustDepart = { delta -> onAdjustDepartTime(tSched.traveler.id, delta) },
                        onEdit = { onEditTraveler(tSched.traveler) },
                        onOpenDetail = { tSched.leg?.let { onOpenLegDetail(it.id) } },
                        onLaunchNav = { tSched.leg?.let { onLaunchNav(it) } }
                    )
                }
            }

            // Clean Sync Summary Footer
            val isLongWait = trip.timeMode == TimeScheduleMode.FORWARD && schedule.maxWaitMinutes >= 15
            val syncText = when (trip.timeMode) {
                TimeScheduleMode.BACKWARD ->
                    "按上方最晚时间出发，全员 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 齐聚（含 ${trip.bufferMinutes} 分钟缓冲）"
                TimeScheduleMode.FORWARD -> if (schedule.maxWaitMinutes > 0 && schedule.earliestTravelerName != null && schedule.latestTravelerName != null) {
                    "${schedule.earliestTravelerName} 最早到，需等 ${schedule.latestTravelerName} 约 ${schedule.maxWaitMinutes} 分钟 · ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 齐聚"
                } else {
                    "全员预计 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 同步会合"
                }
            }
            val bannerBg = if (isLongWait) {
                Color(0xFFF59E0B).copy(alpha = if (palette.isDark) 0.18f else 0.14f)
            } else {
                palette.accentEmerald.copy(alpha = if (palette.isDark) 0.18f else 0.12f)
            }
            val bannerFg = if (isLongWait) {
                if (palette.isDark) Color(0xFFFCD34D) else Color(0xFF92400E)
            } else {
                if (palette.isDark) Color(0xFF6EE7B7) else Color(0xFF065F46)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(bannerBg)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = syncText,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = bannerFg
                )
            }
        }
    }
}

@Composable
private fun TravelerGlassRow(
    item: TravelerSchedule,
    timeMode: TimeScheduleMode,
    palette: GlassPalette,
    onSelectMode: (TransportMode) -> Unit,
    onAdjustDepart: (Int) -> Unit,
    onEdit: () -> Unit,
    onOpenDetail: () -> Unit,
    onLaunchNav: () -> Unit
) {
    val tColor = Color(item.traveler.colorHex)
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (palette.isDark) Color(0xFF0F172A).copy(alpha = 0.44f)
                else Color.White.copy(alpha = 0.62f)
            )
            .border(0.8.dp, tColor.copy(alpha = 0.28f), shape)
            .clickable { onOpenDetail() }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(tColor, tColor.copy(alpha = 0.78f))
                            )
                        )
                        .border(1.2.dp, Color.White.copy(alpha = 0.75f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.traveler.name.take(1),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.traveler.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "编辑成员",
                            tint = palette.textMuted,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onEdit() }
                        )
                    }
                    Text(
                        text = item.traveler.origin.name,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = ScheduleCalculator.formatMinuteOfDay(
                            if (timeMode == TimeScheduleMode.BACKWARD) item.departMinute else item.arriveMinute
                        ),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (timeMode == TimeScheduleMode.BACKWARD) palette.accentRose else palette.textPrimary,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = if (timeMode == TimeScheduleMode.BACKWARD) "出门" else "到达",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (timeMode == TimeScheduleMode.BACKWARD) palette.accentRose else palette.textSecondary
                    )
                }
                val durText = item.leg?.let {
                    "${ScheduleCalculator.formatDurationMinutes(it.durationSec)} · ${ScheduleCalculator.formatDistance(it.distanceMeters)}"
                } ?: "算路中..."
                Text(
                    text = durText,
                    fontSize = 11.sp,
                    color = palette.textMuted
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportModeLens(
                selected = item.traveler.mode,
                accentColor = tColor,
                isDark = palette.isDark,
                onSelect = onSelectMode
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (timeMode == TimeScheduleMode.FORWARD) {
                    SoftActionChip("${ScheduleCalculator.formatMinuteOfDay(item.departMinute)}发", palette) {
                        onAdjustDepart(15)
                    }
                }
                NavPillButton(color = tColor, onClick = onLaunchNav)
            }
        }
    }
}

@Composable
private fun TimelineLegCard(
    leg: ComputedLeg,
    palette: GlassPalette,
    isFocused: Boolean,
    onSelectMode: (TransportMode) -> Unit,
    onOpenDetail: () -> Unit,
    onLaunchNav: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Time Gutter vertical dashed connector
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(74.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(74.dp)
                    .clip(CircleShape)
                    .background(palette.accentBlue.copy(alpha = if (isFocused) 0.90f else 0.34f))
            )
        }

        GlassInnerTile(
            palette = palette,
            cornerRadius = 18.dp,
            accentHighlight = if (isFocused) palette.accentBlue else null,
            modifier = Modifier
                .weight(1f)
                .clickable { onOpenDetail() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = ScheduleCalculator.formatDurationMinutes(leg.durationSec),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "· ${ScheduleCalculator.formatDistance(leg.distanceMeters)} · ${leg.summary}",
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    NavPillButton(color = palette.accentBlue, onClick = onLaunchNav)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransportModeLens(
                        selected = leg.mode,
                        accentColor = palette.accentBlue,
                        isDark = palette.isDark,
                        onSelect = onSelectMode
                    )
                    Text(
                        text = "换乘详情 ›",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accentBlue
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineStopRow(
    stopSchedule: StopSchedule,
    palette: GlassPalette,
    isFirst: Boolean,
    isLast: Boolean,
    isExpanded: Boolean,
    canDelete: Boolean,
    onToggleExpand: () -> Unit,
    onSetStayMinutes: (Int) -> Unit,
    onAdjustStay: (Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val nodeColor = if (isFirst) palette.accentRose else palette.accentBlue
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        // Left Swiss Tabular Time Gutter
        Column(
            modifier = Modifier
                .width(54.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = ScheduleCalculator.formatMinuteOfDay(stopSchedule.arriveMinute),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.textPrimary,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(nodeColor)
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isFirst) "★" else "${stopSchedule.index + 1}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Text(
                text = ScheduleCalculator.formatMinuteOfDay(stopSchedule.leaveMinute),
                fontSize = 11.sp,
                color = palette.textMuted,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }

        // Right Clean Expandable Stop Card (zero permanent CRUD button clutter!)
        GlassInnerTile(
            palette = palette,
            cornerRadius = 20.dp,
            accentHighlight = if (isFirst) palette.accentRose else null,
            modifier = Modifier
                .weight(1f)
                .clickable { onToggleExpand() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stopSchedule.stop.name,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isFirst) {
                                Text(
                                    text = "会合点",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accentRose,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.accentRose.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (stopSchedule.stop.note.isNotBlank()) {
                            Text(
                                text = stopSchedule.stop.note,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text(
                                text = stopSchedule.stop.address,
                                fontSize = 11.5.sp,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val stayLabel = if (stopSchedule.stop.stayMinutes >= 60) {
                            val h = stopSchedule.stop.stayMinutes / 60
                            val m = stopSchedule.stop.stayMinutes % 60
                            if (m == 0) "${h}h" else "${h}h${m}m"
                        } else "${stopSchedule.stop.stayMinutes}m"
                        Text(
                            text = "玩 $stayLabel",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accentBlue,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.accentBlue.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "展开编辑",
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Expandable Edit Drawer (Stay presets + Reorder + Delete)
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = palette.divider)

                        // Quick Stay Duration Presets
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(30 to "30分", 60 to "1小时", 90 to "1.5h", 120 to "2小时", 180 to "3小时").forEach { (mins, text) ->
                                val active = stopSchedule.stop.stayMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (active) palette.accentBlue
                                            else palette.textPrimary.copy(alpha = 0.06f)
                                        )
                                        .clickable { onSetStayMinutes(mins) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = text,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) Color.White else palette.textSecondary
                                    )
                                }
                            }
                            SoftActionChip("-15m", palette) { onAdjustStay(-15) }
                            SoftActionChip("+15m", palette) { onAdjustStay(+15) }
                        }

                        // Clean Reorder & Remove Actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!isFirst) {
                                ActionOutlinePill(
                                    icon = Icons.Rounded.ArrowUpward,
                                    label = "上移",
                                    palette = palette,
                                    modifier = Modifier.weight(1f),
                                    onClick = onMoveUp
                                )
                            }
                            if (!isLast) {
                                ActionOutlinePill(
                                    icon = Icons.Rounded.ArrowDownward,
                                    label = "下移",
                                    palette = palette,
                                    modifier = Modifier.weight(1f),
                                    onClick = onMoveDown
                                )
                            }
                            if (canDelete) {
                                ActionOutlinePill(
                                    icon = Icons.Rounded.DeleteOutline,
                                    label = "移除",
                                    palette = palette,
                                    modifier = Modifier.weight(1f),
                                    tint = Color(0xFFEF4444),
                                    onClick = onDelete
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportModeLens(
    selected: TransportMode,
    accentColor: Color,
    isDark: Boolean,
    onSelect: (TransportMode) -> Unit
) {
    val modes = listOf(
        TransportMode.TRANSIT,
        TransportMode.DRIVING,
        TransportMode.WALKING,
        TransportMode.RIDING
    )
    GlassSegmentedLens(
        options = modes,
        selectedIndex = modes.indexOf(selected).coerceAtLeast(0),
        onSelect = { idx -> onSelect(modes[idx]) },
        modifier = Modifier.width(164.dp),
        height = 32.dp,
        cornerRadius = 16.dp,
        activeTint = accentColor,
        isDark = isDark
    ) { mode, isSelected ->
        Icon(
            imageVector = transportIcon(mode),
            contentDescription = mode.label,
            tint = if (isSelected) Color.White else if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
            modifier = Modifier.size(16.dp)
        )
    }
}

private fun transportIcon(mode: TransportMode): ImageVector = when (mode) {
    TransportMode.TRANSIT -> Icons.Rounded.DirectionsTransit
    TransportMode.DRIVING -> Icons.Rounded.DirectionsCar
    TransportMode.WALKING -> Icons.AutoMirrored.Rounded.DirectionsWalk
    TransportMode.RIDING -> Icons.AutoMirrored.Rounded.DirectionsBike
}

@Composable
private fun NavPillButton(color: Color, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.16f))
            .border(0.8.dp, color.copy(alpha = 0.36f), RoundedCornerShape(14.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Navigation,
            contentDescription = "高德导航",
            tint = color,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "导航",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun SoftActionChip(label: String, palette: GlassPalette, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(
                if (palette.isDark) Color.White.copy(alpha = 0.12f)
                else Color.White.copy(alpha = 0.80f)
            )
            .border(0.7.dp, palette.innerTileBorder, RoundedCornerShape(11.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary
        )
    }
}

@Composable
private fun ActionOutlinePill(
    icon: ImageVector,
    label: String,
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    tint: Color = palette.textPrimary,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.09f))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tint)
    }
}

/**
 * Edge-to-edge Slide-Up Liquid Glass Sheet replacing clunky centered dialogs.
 */
@Composable
private fun GlassBottomModalSheet(
    title: String,
    subtitle: String? = null,
    palette: GlassPalette,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = 660.dp)
                    .clip(shape)
                    .background(
                        if (palette.isDark) Color(0xF00F172A)
                        else Color(0xF5F8FBFF)
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (palette.isDark) 0.35f else 0.95f),
                                Color.Transparent
                            )
                        ),
                        shape = shape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Sheet grabber pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(palette.textMuted.copy(alpha = 0.35f))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary
                            )
                            if (subtitle != null) {
                                Text(
                                    text = subtitle,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(palette.textPrimary.copy(alpha = 0.08f))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "关闭",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    content()
                }
            }
        }
    }
}

@Composable
private fun GlassPillInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: GlassPalette,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isLoading: Boolean = false,
    singleLine: Boolean = true
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (palette.isDark) Color(0xFF1E293B).copy(alpha = 0.85f)
                else Color(0xFF0F172A).copy(alpha = 0.055f)
            )
            .border(0.8.dp, palette.innerTileBorder, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, fontSize = 13.5.sp, color = palette.textMuted)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = TextStyle(
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(palette.accentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accentBlue)
        }
    }
}

@Composable
private fun PoiPickerSheet(
    title: String,
    city: String,
    palette: GlassPalette,
    results: List<PoiPlace>,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelectPlace: (PoiPlace) -> Unit
) {
    var query by remember { mutableStateOf("") }

    GlassBottomModalSheet(title = title, subtitle = "搜索 $city 景点、美食、车站或地铁口", palette = palette, onDismiss = onDismiss) {
        GlassPillInput(
            value = query,
            onValueChange = {
                query = it
                onQueryChange(it)
            },
            placeholder = "例如：陶陶居、北京路、广州塔...",
            palette = palette,
            leadingIcon = Icons.Rounded.Search,
            isLoading = isSearching
        )

        LazyColumn(
            modifier = Modifier.heightIn(max = 380.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(results, key = { it.id }) { place ->
                GlassInnerTile(
                    palette = palette,
                    cornerRadius = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectPlace(place) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(palette.accentBlue.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Place, contentDescription = null, tint = palette.accentBlue, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(place.name, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                            Text(
                                place.address,
                                fontSize = 11.5.sp,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Rounded.Add, contentDescription = "添加", tint = palette.accentBlue, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TravelerEditorSheet(
    existing: Traveler?,
    city: String,
    palette: GlassPalette,
    poiResults: List<PoiPlace>,
    isSearchingPoi: Boolean,
    canDelete: Boolean,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, PoiPlace, TransportMode, Long, Int) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var selectedOrigin by remember {
        mutableStateOf(existing?.origin ?: GuangzhouDemoData.guangzhouPoiPresets.last())
    }
    var selectedMode by remember { mutableStateOf(existing?.mode ?: TransportMode.TRANSIT) }
    var selectedColor by remember { mutableStateOf(existing?.colorHex ?: TravelerColorPalette.first()) }
    var departMinute by remember { mutableIntStateOf(existing?.departMinuteOfDay ?: (9 * 60 + 30)) }
    var query by remember { mutableStateOf("") }

    GlassBottomModalSheet(
        title = if (existing == null) "添加同行成员" else "编辑成员 · ${existing.name}",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassPillInput(
                value = name,
                onValueChange = { name = it },
                placeholder = "输入成员昵称（如：阿杰 / 小美）",
                palette = palette
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("路线配色", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TravelerColorPalette.forEach { hex ->
                        val chosen = hex == selectedColor
                        Box(
                            modifier = Modifier
                                .size(if (chosen) 30.dp else 24.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(if (chosen) 2.5.dp else 1.dp, Color.White, CircleShape)
                                .clickable { selectedColor = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (chosen) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("出行方式", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                TransportModeLens(
                    selected = selectedMode,
                    accentColor = Color(selectedColor),
                    isDark = palette.isDark,
                    onSelect = { selectedMode = it }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "正向出发：${ScheduleCalculator.formatMinuteOfDay(departMinute)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftActionChip("-15m", palette) { departMinute = (departMinute - 15).coerceAtLeast(300) }
                    SoftActionChip("+15m", palette) { departMinute = (departMinute + 15).coerceAtMost(1400) }
                }
            }

            Text(
                text = "当前起点：${selectedOrigin.name}",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )

            GlassPillInput(
                value = query,
                onValueChange = {
                    query = it
                    onQueryChange(it)
                },
                placeholder = "搜索 $city 起点（机场/高铁站/酒店）...",
                palette = palette,
                leadingIcon = Icons.Rounded.Search,
                isLoading = isSearchingPoi
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                poiResults.take(5).forEach { place ->
                    val isSelected = place.id == selectedOrigin.id
                    GlassInnerTile(
                        palette = palette,
                        cornerRadius = 14.dp,
                        accentHighlight = if (isSelected) palette.accentBlue else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedOrigin = place }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(place.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                                Text(place.address, fontSize = 11.sp, color = palette.textMuted, maxLines = 1)
                            }
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accentBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canDelete) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                            .clickable { onDelete() }
                            .padding(horizontal = 18.dp, vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("移除", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                        .clickable { onSave(name, selectedOrigin, selectedMode, selectedColor, departMinute) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存成员", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                }
            }
        }
    }
}

@Composable
private fun LegDetailSheet(
    leg: ComputedLeg,
    palette: GlassPalette,
    onSelectTransitOption: (Int) -> Unit,
    onLaunchNav: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassBottomModalSheet(
        title = "${leg.fromName} → ${leg.toName}",
        subtitle = "${leg.mode.label} · ${ScheduleCalculator.formatDurationMinutes(leg.durationSec)} · ${ScheduleCalculator.formatDistance(leg.distanceMeters)}",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassInnerTile(
                palette = palette,
                cornerRadius = 18.dp,
                accentHighlight = palette.accentBlue,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(leg.summary, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text(
                            text = if (leg.isLiveAmapData) "数据来源：高德实时路径规划" else "数据来源：广州演示路线估算",
                            fontSize = 11.5.sp,
                            color = palette.textMuted
                        )
                    }
                    Text(
                        text = if (leg.costYuan > 0.0) "约 ¥${leg.costYuan.roundToInt()}" else "免费",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.accentBlue
                    )
                }
            }

            if (leg.transitOptions.size > 1) {
                GlassSegmentedLens(
                    options = leg.transitOptions,
                    selectedIndex = leg.selectedOptionIndex,
                    onSelect = onSelectTransitOption,
                    modifier = Modifier.fillMaxWidth(),
                    height = 38.dp,
                    activeTint = palette.accentBlue,
                    isDark = palette.isDark
                ) { opt, selected ->
                    Text(
                        text = "${opt.label} ${ScheduleCalculator.formatDurationMinutes(opt.durationSec)}",
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            if (palette.isDark) Color(0xFF0F172A) else Color.White
                        } else palette.textSecondary,
                        maxLines = 1
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                leg.steps.forEachIndexed { idx, step ->
                    GlassInnerTile(palette = palette, cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentBlue),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(step.instruction, fontSize = 13.5.sp, color = palette.textPrimary, fontWeight = FontWeight.Medium)
                                if (step.distanceMeters > 0) {
                                    Text(
                                        text = "${step.modeHint} · ${ScheduleCalculator.formatDistance(step.distanceMeters)}",
                                        fontSize = 11.5.sp,
                                        color = palette.textMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            GlassSlideToNavigate(
                label = "向右滑动 · 唤起高德实时导航",
                onConfirmed = onLaunchNav,
                isDark = palette.isDark
            )
        }
    }
}

@Composable
private fun ShareTripSheet(
    shareCode: String,
    palette: GlassPalette,
    onCopyCode: (String) -> Unit,
    onImportCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var importText by remember { mutableStateOf("") }

    GlassBottomModalSheet(
        title = "无服务器分享行程",
        subtitle = "复制口令发微信群，同行朋友粘贴即可完整导入",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassInnerTile(palette = palette, cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = shareCode,
                    fontSize = 11.5.sp,
                    color = palette.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF059669), Color(0xFF10B981))))
                    .clickable { onCopyCode(shareCode) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("一键复制行程码发微信", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = palette.divider)

            GlassPillInput(
                value = importText,
                onValueChange = { importText = it },
                placeholder = "或粘贴朋友发来的 TRIP1://... 行程码",
                palette = palette,
                singleLine = false
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                    .clickable { onImportCode(importText) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("导入此行程", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TripSwitcherSheet(
    trips: List<Trip>,
    activeTripId: String,
    palette: GlassPalette,
    onSelect: (String) -> Unit,
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTitle by remember { mutableStateOf("") }
    var newCity by remember { mutableStateOf("广州") }

    GlassBottomModalSheet(title = "我的旅行规划", palette = palette, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            trips.forEach { t ->
                val isCurrent = t.id == activeTripId
                GlassInnerTile(
                    palette = palette,
                    cornerRadius = 16.dp,
                    accentHighlight = if (isCurrent) palette.accentBlue else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(t.id) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(t.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.textPrimary)
                            Text("${t.city} · ${t.travelers.size}人 · ${t.stops.size}个途经点", fontSize = 12.sp, color = palette.textSecondary)
                        }
                        if (isCurrent) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accentBlue)
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassPillInput(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    placeholder = "新行程名（如：深圳周末游）",
                    palette = palette,
                    modifier = Modifier.weight(1.5f)
                )
                GlassPillInput(
                    value = newCity,
                    onValueChange = { newCity = it },
                    placeholder = "城市",
                    palette = palette,
                    modifier = Modifier.weight(0.75f)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                    .clickable { onCreate(newTitle, newCity) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("+ 创建新行程", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SettingsSheet(
    customWebKey: String,
    hasBuildAndroidKey: Boolean,
    forceDemoMap: Boolean,
    signingSha1: String,
    palette: GlassPalette,
    onCopySha1: (String) -> Unit,
    onSaveWebKey: (String) -> Unit,
    onToggleDemoMap: () -> Unit,
    onDismiss: () -> Unit
) {
    var keyInput by remember { mutableStateOf(customWebKey) }
    val agslActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    GlassBottomModalSheet(
        title = "高德 Key 与材质引擎",
        subtitle = if (agslActive) "Android ${Build.VERSION.RELEASE} · AGSL 光学折射已激活" else "兼容磨砂模式",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassInnerTile(palette = palette, cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (hasBuildAndroidKey) "🗺️ 高德 Android 底图 Key：已内置" else "🗺️ 高德 Android 底图 Key：未填（当前为广州矢量演示底图）",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "包名 PackageName：com.tripmap.app",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SHA1: $signingSha1",
                            fontSize = 11.sp,
                            color = palette.textMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        SoftActionChip("复制 SHA1", palette) { onCopySha1(signingSha1) }
                    }
                }
            }

            Text(
                text = "高德 Web 服务 Key（粘贴保存即刻启用全国真实搜索与实时公交/打车算路）：",
                fontSize = 12.sp,
                color = palette.textSecondary
            )
            GlassPillInput(
                value = keyInput,
                onValueChange = { keyInput = it },
                placeholder = "粘贴高德「Web服务」Key（留空用演示数据）",
                palette = palette
            )

            if (hasBuildAndroidKey) {
                SoftActionChip(if (forceDemoMap) "切回高德实时底图" else "临时查看演示矢量底图", palette) {
                    onToggleDemoMap()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                    .clickable { onSaveWebKey(keyInput) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("保存并重新算路", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
