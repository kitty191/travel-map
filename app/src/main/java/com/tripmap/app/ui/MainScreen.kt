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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Map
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.tripmap.app.navigation.AmapNavigationLauncher
import com.tripmap.app.ui.glass.GlassMaterial
import com.tripmap.app.ui.glass.GlassPressButton
import com.tripmap.app.ui.glass.GlassSegmentedLens
import com.tripmap.app.ui.glass.GlassSlideToNavigate
import com.tripmap.app.ui.glass.LiquidGlassBackdropHost
import com.tripmap.app.ui.glass.LiquidGlassSurface
import com.tripmap.app.ui.map.TripMapCanvas
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class SheetDetent(val fraction: Float) {
    OVERVIEW(0.21f),
    HALF(0.55f),
    EXPANDED(0.88f)
}

@Composable
fun MainScreen(viewModel: TripViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var backdropTick by remember { mutableIntStateOf(0) }
    var sheetDetent by remember { mutableStateOf(SheetDetent.HALF) }
    var dragAccumulatorPx by remember { mutableFloatStateOf(0f) }

    var showAddStopDialog by remember { mutableStateOf(false) }
    var editingTraveler by remember { mutableStateOf<Traveler?>(null) }
    var showAddTravelerDialog by remember { mutableStateOf(false) }
    var detailLegId by remember { mutableStateOf<String?>(null) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showTripSwitcher by remember { mutableStateOf(false) }

    // Trigger backdrop refresh when map routes change
    LaunchedEffect(state.legsById, state.selectedTravelerId, state.selectedLegId, state.forceDemoMap) {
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
        backdrop = {
            TripMapCanvas(
                trip = state.activeTrip,
                legsById = state.legsById,
                schedule = state.schedule,
                selectedTravelerId = state.selectedTravelerId,
                selectedLegId = state.selectedLegId,
                forceDemoCanvas = state.forceDemoMap,
                bottomSheetFraction = sheetDetent.fraction,
                onMapCameraMoved = { backdropTick++ }
            )
        },
        overlay = {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val screenHeight = maxHeight
                val density = LocalDensity.current

                // Top floating Liquid Glass controls
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: Trip title pill + Share + Settings
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassPressButton(
                            onClick = { showTripSwitcher = true },
                            modifier = Modifier.weight(1f),
                            cornerRadius = 22.dp,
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF2563EB).copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Map,
                                            contentDescription = null,
                                            tint = Color(0xFF1D4ED8),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = state.activeTrip.title,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0F172A),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val dataTag = if (state.effectiveWebServiceKey.isNotBlank()) "高德实时路线" else "广州演示模式"
                                        Text(
                                            text = "${state.activeTrip.city} · ${state.activeTrip.travelers.size}人 · $dataTag",
                                            fontSize = 11.sp,
                                            color = Color(0xFF475569),
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (state.isRouting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFF2563EB)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "切换行程",
                                        tint = Color(0xFF334155),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        GlassPressButton(
                            onClick = { showShareDialog = true },
                            cornerRadius = 20.dp,
                            material = GlassMaterial.CLEAR
                        ) {
                            Box(
                                modifier = Modifier.size(46.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "分享行程码",
                                    tint = Color(0xFF0F172A),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        GlassPressButton(
                            onClick = { showSettingsDialog = true },
                            cornerRadius = 20.dp,
                            material = GlassMaterial.CLEAR
                        ) {
                            Box(
                                modifier = Modifier.size(46.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "高德设置",
                                    tint = Color(0xFF0F172A),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Row 2: Mode Segmented Travel Lens + Traveler Filter Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassSegmentedLens(
                            options = listOf(TimeScheduleMode.BACKWARD, TimeScheduleMode.FORWARD),
                            selectedIndex = if (state.activeTrip.timeMode == TimeScheduleMode.BACKWARD) 0 else 1,
                            onSelect = { idx ->
                                viewModel.setTimeMode(if (idx == 0) TimeScheduleMode.BACKWARD else TimeScheduleMode.FORWARD)
                            },
                            modifier = Modifier.width(164.dp),
                            height = 36.dp,
                            activeTint = Color(0xFF2563EB)
                        ) { mode, selected ->
                            Text(
                                text = mode.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else Color(0xFF1E293B)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // "All" pill
                            val allSelected = state.selectedTravelerId == null && state.selectedLegId == null
                            GlassPressButton(
                                onClick = { viewModel.selectTravelerFilter(null) },
                                cornerRadius = 18.dp,
                                material = if (allSelected) GlassMaterial.TINTED else GlassMaterial.CLEAR,
                                tintColor = if (allSelected) Color(0xFF0F172A) else Color(0xFFF8FBFF),
                                tintAlpha = if (allSelected) 0.78f else 0.42f
                            ) {
                                Text(
                                    text = "全员",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (allSelected) Color.White else Color(0xFF1E293B)
                                )
                            }

                            state.activeTrip.travelers.forEach { traveler ->
                                val selected = state.selectedTravelerId == traveler.id
                                val tColor = Color(traveler.colorHex)
                                GlassPressButton(
                                    onClick = { viewModel.selectTravelerFilter(traveler.id) },
                                    cornerRadius = 18.dp,
                                    material = GlassMaterial.TINTED,
                                    tintColor = tColor,
                                    tintAlpha = if (selected) 0.80f else 0.24f
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (selected) Color.White else tColor)
                                        )
                                        Text(
                                            text = traveler.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) Color.White else Color(0xFF0F172A)
                                        )
                                    }
                                }
                            }

                            GlassPressButton(
                                onClick = { showAddTravelerDialog = true },
                                cornerRadius = 18.dp,
                                material = GlassMaterial.CLEAR
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonAdd,
                                        contentDescription = "添加同行人",
                                        tint = Color(0xFF1D4ED8),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "加人",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF1D4ED8)
                                    )
                                }
                            }
                        }
                    }

                    // Transient status toast banner
                    AnimatedVisibility(
                        visible = state.statusBanner != null,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        LiquidGlassSurface(
                            cornerRadius = 16.dp,
                            material = GlassMaterial.TINTED,
                            tintColor = Color(0xFF0F172A),
                            tintAlpha = 0.72f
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

                // 3-State Draggable Liquid Glass Bottom Sheet ("Hold" primitive)
                val targetHeight = screenHeight * sheetDetent.fraction
                val animatedSheetHeight by animateDpAsState(
                    targetValue = targetHeight,
                    animationSpec = spring(
                        dampingRatio = 0.74f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "sheetHeight"
                )

                LiquidGlassSurface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(animatedSheetHeight)
                        .padding(horizontal = 8.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 6.dp),
                    cornerRadius = 28.dp,
                    material = GlassMaterial.CLEAR,
                    tintColor = Color(0xFFF8FBFF),
                    tintAlpha = 0.56f,
                    blurRadius = 22.dp,
                    bezelWidth = 20.dp,
                    refractionStrength = 16.dp,
                    chromaticAberration = 1.8.dp,
                    elevation = 16.dp
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Drag Handle + Compact Summary Header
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
                                            val threshold = with(density) { 42.dp.toPx() }
                                            sheetDetent = when {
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
                                        }
                                    )
                                }
                                .clickable {
                                    sheetDetent = when (sheetDetent) {
                                        SheetDetent.OVERVIEW -> SheetDetent.HALF
                                        SheetDetent.HALF -> SheetDetent.EXPANDED
                                        SheetDetent.EXPANDED -> SheetDetent.HALF
                                    }
                                }
                                .padding(top = 10.dp, bottom = 8.dp, start = 16.dp, end = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(4.5.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF475569).copy(alpha = 0.35f))
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    val firstStopName = state.activeTrip.stops.firstOrNull()?.name ?: "未设会合点"
                                    Text(
                                        text = "会合 ${ScheduleCalculator.formatMinuteOfDay(state.schedule.meetMinute)} · $firstStopName",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = "${state.activeTrip.stops.size}个途经点 · 结束 ${ScheduleCalculator.formatMinuteOfDay(state.schedule.totalEndMinute)} · 约 ¥${state.schedule.totalEstimatedCostYuan.roundToInt()}",
                                        fontSize = 11.5.sp,
                                        color = Color(0xFF475569)
                                    )
                                }
                                GlassPressButton(
                                    onClick = { viewModel.refreshAllRoutes() },
                                    cornerRadius = 14.dp,
                                    material = GlassMaterial.CLEAR
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "刷新路线",
                                        tint = Color(0xFF1E293B),
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .size(16.dp)
                                    )
                                }
                            }
                        }

                        if (sheetDetent != SheetDetent.OVERVIEW) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.55f))

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Section 1: Multi-Origin Meeting Hub
                                item(key = "meeting_hub") {
                                    MeetingHubCard(
                                        trip = state.activeTrip,
                                        schedule = state.schedule,
                                        onAdjustMeetTime = viewModel::adjustTargetMeetTime,
                                        onAdjustBuffer = viewModel::adjustBufferMinutes,
                                        onSelectTravelerMode = viewModel::cycleTravelerMode,
                                        onAdjustDepartTime = viewModel::adjustTravelerDepartTime,
                                        onEditTraveler = { editingTraveler = it },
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
                                        },
                                        onAddTraveler = { showAddTravelerDialog = true }
                                    )
                                }

                                // Section 2 Header: Waypoint Timeline
                                item(key = "timeline_header") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "共同途经点时间轴",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF0F172A)
                                        )
                                        Text(
                                            text = "共 ${ScheduleCalculator.formatDistance(state.schedule.totalSharedDistanceMeters)}",
                                            fontSize = 12.sp,
                                            color = Color(0xFF475569)
                                        )
                                    }
                                }

                                // Waypoint Stops + Inter-Stop Legs
                                itemsIndexed(
                                    items = state.schedule.stopSchedules,
                                    key = { _, item -> item.stop.id }
                                ) { idx, stopSched ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (idx > 0 && stopSched.incomingLeg != null) {
                                            val prevStop = state.schedule.stopSchedules[idx - 1].stop
                                            SharedLegConnectorCard(
                                                leg = stopSched.incomingLeg,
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

                                        WaypointStopCard(
                                            stopSchedule = stopSched,
                                            isFirst = idx == 0,
                                            isLast = idx == state.schedule.stopSchedules.lastIndex,
                                            canDelete = state.activeTrip.stops.size > 1,
                                            onAdjustStay = { delta -> viewModel.adjustStopStay(stopSched.stop.id, delta) },
                                            onMoveUp = { viewModel.moveStop(idx, -1) },
                                            onMoveDown = { viewModel.moveStop(idx, +1) },
                                            onDelete = { viewModel.removeStop(stopSched.stop.id) }
                                        )
                                    }
                                }

                                // Add Stop CTA Button
                                item(key = "add_stop_btn") {
                                    GlassPressButton(
                                        onClick = {
                                            viewModel.searchPoi("")
                                            showAddStopDialog = true
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp, bottom = 14.dp),
                                        cornerRadius = 20.dp,
                                        material = GlassMaterial.TINTED,
                                        tintColor = Color(0xFF2563EB),
                                        tintAlpha = 0.82f
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 13.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "添加下一个途经景点",
                                                color = Color.White,
                                                fontSize = 14.sp,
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

    // Dialog 1: Add Stop POI Picker
    if (showAddStopDialog) {
        PoiPickerDialog(
            title = "添加途经景点",
            city = state.activeTrip.city,
            results = state.poiResults,
            isSearching = state.isSearchingPoi,
            onQueryChange = viewModel::searchPoi,
            onDismiss = { showAddStopDialog = false },
            onSelectPlace = { place ->
                viewModel.addStop(place)
                showAddStopDialog = false
            }
        )
    }

    // Dialog 2: Add / Edit Traveler
    if (showAddTravelerDialog || editingTraveler != null) {
        TravelerEditorDialog(
            existing = editingTraveler,
            city = state.activeTrip.city,
            poiResults = state.poiResults,
            isSearchingPoi = state.isSearchingPoi,
            canDelete = editingTraveler != null && state.activeTrip.travelers.size > 1,
            onQueryChange = viewModel::searchPoi,
            onDismiss = {
                showAddTravelerDialog = false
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
                showAddTravelerDialog = false
                editingTraveler = null
            },
            onDelete = {
                editingTraveler?.let { viewModel.removeTraveler(it.id) }
                editingTraveler = null
            }
        )
    }

    // Dialog 3: Leg Route Details + Slide-to-Navigate
    val currentDetailLeg = detailLegId?.let { state.legsById[it] }
    if (currentDetailLeg != null) {
        LegDetailDialog(
            leg = currentDetailLeg,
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

    // Dialog 4: Zero-Server WeChat Share Code Export / Import
    if (showShareDialog) {
        ShareTripDialog(
            shareCode = remember(state.activeTrip) { viewModel.exportShareCode() },
            onCopyCode = { code ->
                copyToClipboard(context, "TripMap 行程码", code)
                Toast.makeText(context, "已复制行程码，直接发微信群即可", Toast.LENGTH_SHORT).show()
            },
            onImportCode = { raw ->
                val res = viewModel.importShareCode(raw)
                res.onSuccess {
                    showShareDialog = false
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "导入失败", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { showShareDialog = false }
        )
    }

    // Dialog 5: Trip Switcher
    if (showTripSwitcher) {
        TripSwitcherDialog(
            trips = state.trips,
            activeTripId = state.activeTrip.id,
            onSelect = {
                viewModel.selectTrip(it)
                showTripSwitcher = false
            },
            onCreate = { title, city ->
                viewModel.createNewTrip(title, city)
                showTripSwitcher = false
            },
            onDismiss = { showTripSwitcher = false }
        )
    }

    // Dialog 6: Settings & AMap Key + Signing SHA1
    if (showSettingsDialog) {
        SettingsDialog(
            customWebKey = state.customWebServiceKey,
            hasBuildAndroidKey = BuildConfig.AMAP_ANDROID_KEY.isNotBlank(),
            forceDemoMap = state.forceDemoMap,
            signingSha1 = remember { AmapNavigationLauncher.getAppSigningSha1(context) },
            onCopySha1 = { sha1 ->
                copyToClipboard(context, "TripMap SHA1", sha1)
                Toast.makeText(context, "已复制 SHA1 签名指纹", Toast.LENGTH_SHORT).show()
            },
            onSaveWebKey = { key ->
                viewModel.saveCustomWebServiceKey(key)
                showSettingsDialog = false
            },
            onToggleDemoMap = viewModel::toggleDemoMapOverride,
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun MeetingHubCard(
    trip: com.tripmap.app.model.Trip,
    schedule: com.tripmap.app.engine.TripScheduleResult,
    onAdjustMeetTime: (Int) -> Unit,
    onAdjustBuffer: (Int) -> Unit,
    onSelectTravelerMode: (String, TransportMode) -> Unit,
    onAdjustDepartTime: (String, Int) -> Unit,
    onEditTraveler: (Traveler) -> Unit,
    onOpenLegDetail: (String) -> Unit,
    onLaunchNav: (ComputedLeg) -> Unit,
    onAddTraveler: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.62f))
            .border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Flag,
                    contentDescription = null,
                    tint = Color(0xFFE11D48),
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "多人各自出发 → 第1站会合",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
            }
            Text(
                text = "+ 加成员",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF2563EB),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onAddTraveler() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // Backward mode target meeting time & buffer controls
        if (trip.timeMode == TimeScheduleMode.BACKWARD) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2563EB).copy(alpha = 0.09f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = Color(0xFF1D4ED8),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "约定 ${ScheduleCalculator.formatMinuteOfDay(trip.targetMeetMinuteOfDay)} 会合",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1E3A8A)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TinyPillButton("-15分") { onAdjustMeetTime(-15) }
                    TinyPillButton("+15分") { onAdjustMeetTime(+15) }
                    TinyPillButton("缓冲${trip.bufferMinutes}m") {
                        onAdjustBuffer(if (trip.bufferMinutes >= 15) -15 else 5)
                    }
                }
            }
        }

        // Each Traveler Row
        schedule.travelerSchedules.forEach { tSched ->
            TravelerRowItem(
                item = tSched,
                timeMode = trip.timeMode,
                onSelectMode = { mode -> onSelectTravelerMode(tSched.traveler.id, mode) },
                onAdjustDepart = { delta -> onAdjustDepartTime(tSched.traveler.id, delta) },
                onEdit = { onEditTraveler(tSched.traveler) },
                onOpenDetail = { tSched.leg?.let { onOpenLegDetail(it.id) } },
                onLaunchNav = { tSched.leg?.let { onLaunchNav(it) } }
            )
        }

        // Sync Banner
        val syncText = when (trip.timeMode) {
            TimeScheduleMode.BACKWARD ->
                "按上方最晚出门时间出发，全员可于 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 准时会合（含 ${trip.bufferMinutes} 分钟防迟到缓冲）"
            TimeScheduleMode.FORWARD -> if (schedule.maxWaitMinutes > 0 && schedule.earliestTravelerName != null && schedule.latestTravelerName != null) {
                "${schedule.earliestTravelerName} 最早到，需等 ${schedule.latestTravelerName} 约 ${schedule.maxWaitMinutes} 分钟；全员预计 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 齐聚"
            } else {
                "全员预计 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 同步会合"
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (trip.timeMode == TimeScheduleMode.FORWARD && schedule.maxWaitMinutes >= 15)
                        Color(0xFFFEF3C7)
                    else
                        Color(0xFFECFDF5)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Text(
                text = syncText,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = if (trip.timeMode == TimeScheduleMode.FORWARD && schedule.maxWaitMinutes >= 15)
                    Color(0xFF92400E) else Color(0xFF065F46),
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun TravelerRowItem(
    item: TravelerSchedule,
    timeMode: TimeScheduleMode,
    onSelectMode: (TransportMode) -> Unit,
    onAdjustDepart: (Int) -> Unit,
    onEdit: () -> Unit,
    onOpenDetail: () -> Unit,
    onLaunchNav: () -> Unit
) {
    val tColor = Color(item.traveler.colorHex)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .border(1.dp, tColor.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
            .clickable { onOpenDetail() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(tColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.traveler.name.take(1),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = item.traveler.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "编辑成员",
                            tint = Color(0xFF64748B),
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onEdit() }
                        )
                    }
                    Text(
                        text = "起点：${item.traveler.origin.name}",
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                if (timeMode == TimeScheduleMode.BACKWARD) {
                    Text(
                        text = "${ScheduleCalculator.formatMinuteOfDay(item.departMinute)} 前出门",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFE11D48)
                    )
                } else {
                    Text(
                        text = "${ScheduleCalculator.formatMinuteOfDay(item.arriveMinute)} 到",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF0F172A)
                    )
                }
                val durText = item.leg?.let {
                    "${ScheduleCalculator.formatDurationMinutes(it.durationSec)} · ${ScheduleCalculator.formatDistance(it.distanceMeters)}"
                } ?: "计算中..."
                Text(
                    text = durText,
                    fontSize = 11.sp,
                    color = Color(0xFF64748B)
                )
            }
        }

        // Row 2: Mode lens + forward depart stepper + Nav button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportModeCompactSelector(
                selected = item.traveler.mode,
                accentColor = tColor,
                onSelect = onSelectMode
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (timeMode == TimeScheduleMode.FORWARD) {
                    TinyPillButton("${ScheduleCalculator.formatMinuteOfDay(item.departMinute)}出发") {
                        onAdjustDepart(15)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(tColor.copy(alpha = 0.14f))
                        .clickable { onLaunchNav() }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Navigation,
                            contentDescription = "高德导航",
                            tint = tColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "导航",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = tColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedLegConnectorCard(
    leg: ComputedLeg,
    isFocused: Boolean,
    onSelectMode: (TransportMode) -> Unit,
    onOpenDetail: () -> Unit,
    onLaunchNav: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Timeline vertical connector spine
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(62.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(62.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2563EB).copy(alpha = if (isFocused) 0.9f else 0.4f))
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isFocused) Color(0xFFDBEAFE).copy(alpha = 0.85f)
                    else Color.White.copy(alpha = 0.58f)
                )
                .border(
                    width = 1.dp,
                    color = if (isFocused) Color(0xFF2563EB).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable { onOpenDetail() }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${ScheduleCalculator.formatDurationMinutes(leg.durationSec)} · ${ScheduleCalculator.formatDistance(leg.distanceMeters)} · ${leg.summary}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1E293B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2563EB))
                        .clickable { onLaunchNav() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Navigation,
                            contentDescription = "高德导航",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "导航",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportModeCompactSelector(
                    selected = leg.mode,
                    accentColor = Color(0xFF2563EB),
                    onSelect = onSelectMode
                )
                Text(
                    text = "详情 >",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF2563EB)
                )
            }
        }
    }
}

@Composable
private fun WaypointStopCard(
    stopSchedule: StopSchedule,
    isFirst: Boolean,
    isLast: Boolean,
    canDelete: Boolean,
    onAdjustStay: (Int) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = if (isFirst) Color(0xFFE11D48) else Color(0xFF1D4ED8)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.92f), RoundedCornerShape(20.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${stopSchedule.index + 1}",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stopSchedule.stop.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isFirst) {
                    Text(
                        text = "会合点",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE11D48),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFFFE4E6))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = "${ScheduleCalculator.formatMinuteOfDay(stopSchedule.arriveMinute)} 到  →  ${ScheduleCalculator.formatMinuteOfDay(stopSchedule.leaveMinute)} 离开",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF2563EB)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "游玩 ${stopSchedule.stop.stayMinutes} 分钟",
                    fontSize = 11.5.sp,
                    color = Color(0xFF475569)
                )
                TinyIconPill(Icons.Rounded.Remove, "减少15分钟") { onAdjustStay(-15) }
                TinyIconPill(Icons.Rounded.Add, "增加15分钟") { onAdjustStay(+15) }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!isFirst) {
                TinyIconPill(Icons.Rounded.ArrowUpward, "上移") { onMoveUp() }
            }
            if (!isLast) {
                TinyIconPill(Icons.Rounded.ArrowDownward, "下移") { onMoveDown() }
            }
            if (canDelete) {
                TinyIconPill(Icons.Rounded.DeleteOutline, "删除", tint = Color(0xFFEF4444)) { onDelete() }
            }
        }
    }
}

@Composable
private fun TransportModeCompactSelector(
    selected: TransportMode,
    accentColor: Color,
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
        modifier = Modifier.width(156.dp),
        height = 30.dp,
        cornerRadius = 15.dp,
        activeTint = accentColor
    ) { mode, isSelected ->
        Icon(
            imageVector = transportIcon(mode),
            contentDescription = mode.label,
            tint = if (isSelected) Color.White else Color(0xFF475569),
            modifier = Modifier.size(15.dp)
        )
    }
}

private fun transportIcon(mode: TransportMode): ImageVector = when (mode) {
    TransportMode.TRANSIT -> Icons.Rounded.DirectionsTransit
    TransportMode.DRIVING -> Icons.Rounded.DirectionsCar
    TransportMode.WALKING -> Icons.Rounded.DirectionsWalk
    TransportMode.RIDING -> Icons.Rounded.DirectionsBike
}

@Composable
private fun TinyPillButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.82f))
            .border(0.8.dp, Color(0xFFCBD5E1), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF1E293B)
        )
    }
}

@Composable
private fun TinyIconPill(
    icon: ImageVector,
    description: String,
    tint: Color = Color(0xFF334155),
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color(0xFFF1F5F9))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun GlassModalDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 620.dp),
            cornerRadius = 26.dp,
            material = GlassMaterial.CLEAR,
            tintColor = Color(0xFFF8FBFF),
            tintAlpha = 0.84f,
            blurRadius = 24.dp,
            bezelWidth = 18.dp,
            refractionStrength = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                    TinyIconPill(Icons.Rounded.Close, "关闭") { onDismiss() }
                }
                content()
            }
        }
    }
}

@Composable
private fun PoiPickerDialog(
    title: String,
    city: String,
    results: List<PoiPlace>,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelectPlace: (PoiPlace) -> Unit
) {
    var query by remember { mutableStateOf("") }

    GlassModalDialog(title = "$title（$city）", onDismiss = onDismiss) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onQueryChange(it)
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("输入景点、餐厅、地铁站名...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (isSearching) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.White.copy(alpha = 0.75f),
                unfocusedContainerColor = Color.White.copy(alpha = 0.65f)
            )
        )

        LazyColumn(
            modifier = Modifier.heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(results, key = { it.id }) { place ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.75f))
                        .clickable { onSelectPlace(place) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Place,
                        contentDescription = null,
                        tint = Color(0xFF2563EB),
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(place.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
                        Text(
                            place.address,
                            fontSize = 11.5.sp,
                            color = Color(0xFF64748B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(Icons.Rounded.Add, contentDescription = "添加", tint = Color(0xFF2563EB))
                }
            }
        }
    }
}

@Composable
private fun TravelerEditorDialog(
    existing: Traveler?,
    city: String,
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
    var selectedColor by remember {
        mutableStateOf(existing?.colorHex ?: TravelerColorPalette.first())
    }
    var departMinute by remember { mutableIntStateOf(existing?.departMinuteOfDay ?: (9 * 60 + 30)) }
    var query by remember { mutableStateOf("") }

    GlassModalDialog(
        title = if (existing == null) "添加同行成员" else "编辑成员 · ${existing.name}",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("成员昵称") },
                placeholder = { Text("例如：小明 / 阿杰") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            // Color picker row
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("专属颜色", fontSize = 12.sp, color = Color(0xFF475569))
                TravelerColorPalette.forEach { hex ->
                    val chosen = hex == selectedColor
                    Box(
                        modifier = Modifier
                            .size(if (chosen) 28.dp else 22.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (chosen) 2.5.dp else 1.dp,
                                color = Color.White,
                                shape = CircleShape
                            )
                            .clickable { selectedColor = hex }
                    )
                }
            }

            // Mode selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("偏好出行方式", fontSize = 12.sp, color = Color(0xFF475569))
                TransportModeCompactSelector(
                    selected = selectedMode,
                    accentColor = Color(selectedColor),
                    onSelect = { selectedMode = it }
                )
            }

            // Depart time (for forward mode)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("正向出发时间：${ScheduleCalculator.formatMinuteOfDay(departMinute)}", fontSize = 12.sp, color = Color(0xFF475569))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TinyPillButton("-15分") { departMinute = (departMinute - 15).coerceAtLeast(300) }
                    TinyPillButton("+15分") { departMinute = (departMinute + 15).coerceAtMost(1400) }
                }
            }

            // Origin picker
            Text("出发起点：${selectedOrigin.name}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onQueryChange(it)
                },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("搜索 $city 出发地（机场/高铁站/酒店）...", fontSize = 12.sp) },
                trailingIcon = {
                    if (isSearchingPoi) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                poiResults.take(5).forEach { place ->
                    val isSelected = place.id == selectedOrigin.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) Color(0xFFDBEAFE) else Color.White.copy(alpha = 0.72f))
                            .clickable { selectedOrigin = place }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(place.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                            Text(place.address, fontSize = 11.sp, color = Color(0xFF64748B), maxLines = 1)
                        }
                        if (isSelected) {
                            Text("已选", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2563EB))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canDelete) {
                    GlassPressButton(
                        onClick = onDelete,
                        cornerRadius = 16.dp,
                        material = GlassMaterial.TINTED,
                        tintColor = Color(0xFFEF4444),
                        tintAlpha = 0.78f
                    ) {
                        Text(
                            text = "移除",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
                GlassPressButton(
                    onClick = { onSave(name, selectedOrigin, selectedMode, selectedColor, departMinute) },
                    modifier = Modifier.weight(1f),
                    cornerRadius = 16.dp,
                    material = GlassMaterial.TINTED,
                    tintColor = Color(0xFF2563EB),
                    tintAlpha = 0.85f
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("保存成员", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegDetailDialog(
    leg: ComputedLeg,
    onSelectTransitOption: (Int) -> Unit,
    onLaunchNav: () -> Unit,
    onDismiss: () -> Unit
) {
    GlassModalDialog(title = "${leg.fromName} → ${leg.toName}", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2563EB).copy(alpha = 0.08f))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "${leg.mode.label} · ${ScheduleCalculator.formatDurationMinutes(leg.durationSec)}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = "${ScheduleCalculator.formatDistance(leg.distanceMeters)} · ${leg.summary}",
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                }
                Text(
                    text = if (leg.costYuan > 0.0) "约 ¥${leg.costYuan.roundToInt()}" else "免费",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF1D4ED8)
                )
            }

            if (leg.transitOptions.size > 1) {
                GlassSegmentedLens(
                    options = leg.transitOptions,
                    selectedIndex = leg.selectedOptionIndex,
                    onSelect = onSelectTransitOption,
                    modifier = Modifier.fillMaxWidth(),
                    height = 38.dp
                ) { opt, selected ->
                    Text(
                        text = "${opt.label} ${ScheduleCalculator.formatDurationMinutes(opt.durationSec)}",
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else Color(0xFF1E293B),
                        maxLines = 1
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                leg.steps.forEachIndexed { idx, step ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.72f))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0EA5E9))
                                .padding(top = 2.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(step.instruction, fontSize = 13.sp, color = Color(0xFF0F172A))
                            if (step.distanceMeters > 0) {
                                Text(
                                    text = "${step.modeHint} · ${ScheduleCalculator.formatDistance(step.distanceMeters)}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        }
                    }
                }
            }

            // "Drag" Liquid Glass Slide-to-Navigate Control
            GlassSlideToNavigate(
                label = "向右滑动 · 唤起高德实时导航",
                onConfirmed = onLaunchNav
            )
        }
    }
}

@Composable
private fun ShareTripDialog(
    shareCode: String,
    onCopyCode: (String) -> Unit,
    onImportCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var importText by remember { mutableStateOf("") }

    GlassModalDialog(title = "无服务器分享 / 导入行程", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "复制下方压缩行程码发到微信群，朋友粘贴即可导入全员起点、路线与时间轴：",
                fontSize = 12.sp,
                color = Color(0xFF475569)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFF1F5F9))
                    .padding(10.dp)
            ) {
                Text(
                    text = shareCode,
                    fontSize = 11.sp,
                    color = Color(0xFF334155),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlassPressButton(
                onClick = { onCopyCode(shareCode) },
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                material = GlassMaterial.TINTED,
                tintColor = Color(0xFF10B981),
                tintAlpha = 0.85f
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("一键复制行程码发微信", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider()

            Text("或粘贴朋友发来的行程码导入：", fontSize = 12.sp, color = Color(0xFF475569))
            OutlinedTextField(
                value = importText,
                onValueChange = { importText = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("粘贴 TRIP1://... 文本", fontSize = 12.sp) },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp)
            )
            GlassPressButton(
                onClick = { onImportCode(importText) },
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                material = GlassMaterial.TINTED,
                tintColor = Color(0xFF2563EB),
                tintAlpha = 0.85f
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("导入此行程", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TripSwitcherDialog(
    trips: List<com.tripmap.app.model.Trip>,
    activeTripId: String,
    onSelect: (String) -> Unit,
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTitle by remember { mutableStateOf("") }
    var newCity by remember { mutableStateOf("广州") }

    GlassModalDialog(title = "我的旅行规划", onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            trips.forEach { t ->
                val isCurrent = t.id == activeTripId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isCurrent) Color(0xFFDBEAFE) else Color.White.copy(alpha = 0.72f))
                        .clickable { onSelect(t.id) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(t.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF0F172A))
                        Text("${t.city} · ${t.travelers.size}人 · ${t.stops.size}站", fontSize = 11.5.sp, color = Color(0xFF64748B))
                    }
                    if (isCurrent) {
                        Text("当前", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2563EB))
                    }
                }
            }

            HorizontalDivider()

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    modifier = Modifier.weight(1.4f),
                    placeholder = { Text("新行程名称", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = newCity,
                    onValueChange = { newCity = it },
                    modifier = Modifier.weight(0.8f),
                    placeholder = { Text("城市", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }
            GlassPressButton(
                onClick = { onCreate(newTitle, newCity) },
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                material = GlassMaterial.TINTED,
                tintColor = Color(0xFF2563EB),
                tintAlpha = 0.85f
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ 创建新行程", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    customWebKey: String,
    hasBuildAndroidKey: Boolean,
    forceDemoMap: Boolean,
    signingSha1: String,
    onCopySha1: (String) -> Unit,
    onSaveWebKey: (String) -> Unit,
    onToggleDemoMap: () -> Unit,
    onDismiss: () -> Unit
) {
    var keyInput by remember { mutableStateOf(customWebKey) }
    val agslActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    GlassModalDialog(title = "高德 Key & 材质状态", onDismiss = onDismiss) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFF1F5F9))
                    .padding(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (agslActive) "✨ Liquid Glass 光学折射：已开启 (Android ${Build.VERSION.RELEASE} AGSL)"
                        else "Liquid Glass：兼容磨砂模式 (Android ${Build.VERSION.RELEASE})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A)
                    )
                    Text(
                        text = if (hasBuildAndroidKey) "🗺️ 高德 Android 底图 Key：已配置" else "🗺️ 高德 Android 底图 Key：未填（当前使用广州演示底图）",
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569)
                    )
                    Text(
                        text = "📦 包名：com.tripmap.app",
                        fontSize = 11.5.sp,
                        color = Color(0xFF475569)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🔑 SHA1: $signingSha1",
                            fontSize = 10.5.sp,
                            color = Color(0xFF334155),
                            modifier = Modifier.weight(1f),
                            maxLines = 2
                        )
                        TinyPillButton("复制") { onCopySha1(signingSha1) }
                    }
                }
            }

            Text(
                text = "高德 Web 服务 Key（粘贴后立即切换真实地铁/打车/步行/骑行算路与 POI 搜索，无需重新打包）：",
                fontSize = 12.sp,
                color = Color(0xFF475569)
            )
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("粘贴高德 Web服务 Key（留空则用广州演示数据）", fontSize = 12.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            if (hasBuildAndroidKey) {
                TinyPillButton(if (forceDemoMap) "切回高德实时底图" else "临时切换广州演示底图") {
                    onToggleDemoMap()
                }
            }

            GlassPressButton(
                onClick = { onSaveWebKey(keyInput) },
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                material = GlassMaterial.TINTED,
                tintColor = Color(0xFF2563EB),
                tintAlpha = 0.85f
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存并重新计算路线", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
