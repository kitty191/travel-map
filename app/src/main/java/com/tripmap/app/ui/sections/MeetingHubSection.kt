package com.tripmap.app.ui.sections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.engine.TravelerSchedule
import com.tripmap.app.engine.TripScheduleResult
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.Trip
import com.tripmap.app.ui.components.NavPillButton
import com.tripmap.app.ui.components.SoftActionChip
import com.tripmap.app.ui.components.TransportModeLens
import com.tripmap.app.ui.components.TripIcons
import com.tripmap.app.ui.glass.GlassInnerTile
import com.tripmap.app.ui.glass.GlassPalette
import com.tripmap.app.ui.glass.GlassSegmentedLens

private val SCHEDULE_TIME_MODES = listOf(TimeScheduleMode.BACKWARD, TimeScheduleMode.FORWARD)

@Composable
fun MeetingHubSection(
    trip: Trip,
    schedule: TripScheduleResult,
    palette: GlassPalette,
    onChangeTimeMode: (TimeScheduleMode) -> Unit,
    onAdjustMeetTime: (Int) -> Unit,
    onAdjustBuffer: (Int) -> Unit,
    onSelectTravelerMode: (String, TransportMode) -> Unit,
    onAdjustDepartTime: (String, Int) -> Unit,
    onSetInitialOrigin: () -> Unit,
    onAddTraveler: () -> Unit,
    onEditTraveler: (Traveler) -> Unit,
    onRemoveTraveler: (Traveler) -> Unit,
    onPickTravelerOriginAsMeetPoint: (Traveler) -> Unit,
    onOpenMeetPointPicker: () -> Unit,
    onOpenLegDetail: (String) -> Unit,
    onLaunchNav: (ComputedLeg) -> Unit
) {
    val isMultiTraveler = trip.travelers.size >= 2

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
                        imageVector = if (isMultiTraveler) TripIcons.Flag else Icons.Rounded.Place,
                        contentDescription = null,
                        tint = if (isMultiTraveler) palette.accentRose else palette.accentBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when {
                            trip.travelers.isEmpty() -> "第 1 步 · 设置出发起点"
                            isMultiTraveler -> "多人起点与汇合调度"
                            else -> "出发起点与同行人"
                        },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }

                if (trip.travelers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accentBlue.copy(alpha = if (palette.isDark) 0.20f else 0.11f))
                            .clickable { onAddTraveler() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "添加同伴",
                            tint = palette.accentBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "添加同伴",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accentBlue,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (trip.travelers.isNotEmpty() && (isMultiTraveler || trip.stops.isNotEmpty())) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isMultiTraveler) "时间调度方式" else "时间计算方式",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textSecondary
                    )
                    GlassSegmentedLens(
                        options = SCHEDULE_TIME_MODES,
                        selectedIndex = if (trip.timeMode == TimeScheduleMode.BACKWARD) 0 else 1,
                        onSelect = { idx ->
                            onChangeTimeMode(if (idx == 0) TimeScheduleMode.BACKWARD else TimeScheduleMode.FORWARD)
                        },
                        modifier = Modifier.width(156.dp),
                        height = 30.dp,
                        cornerRadius = 15.dp,
                        activeTint = palette.accentBlue,
                        isDark = palette.isDark
                    ) { mode, selected ->
                        val modeLabel = when {
                            isMultiTraveler -> mode.label
                            mode == TimeScheduleMode.BACKWARD -> "按到达算"
                            else -> "按出发算"
                        }
                        Text(
                            text = modeLabel,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                if (palette.isDark) Color(0xFF0F172A) else Color.White
                            } else palette.textSecondary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = trip.travelers.isNotEmpty() && trip.timeMode == TimeScheduleMode.BACKWARD && (isMultiTraveler || trip.stops.isNotEmpty())) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accentBlue.copy(alpha = if (palette.isDark) 0.16f else 0.10f))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = TripIcons.Schedule,
                            contentDescription = null,
                            tint = palette.accentBlue,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = ScheduleCalculator.formatMinuteOfDay(trip.targetMeetMinuteOfDay),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = if (isMultiTraveler) "碰头" else "到首站",
                            fontSize = 11.5.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        SoftActionChip("-15m", palette) { onAdjustMeetTime(-15) }
                        SoftActionChip("+15m", palette) { onAdjustMeetTime(+15) }
                        if (isMultiTraveler) {
                            SoftActionChip("缓冲${trip.bufferMinutes}m", palette) {
                                val nextBuffer = if (trip.bufferMinutes >= 15) 0 else trip.bufferMinutes + 5
                                onAdjustBuffer(nextBuffer - trip.bufferMinutes)
                            }
                        }
                    }
                }
            }

            if (trip.travelers.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                            .clickable { onSetInitialOrigin() }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "设置出发起点",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    Text(
                        text = "先选好你的出发位置，之后可以自由添加途经景点、同行同伴或指定汇合点",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = palette.textSecondary
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val itemsToShow = if (schedule.travelerSchedules.isNotEmpty()) {
                        schedule.travelerSchedules
                    } else {
                        trip.travelers.map { t ->
                            TravelerSchedule(
                                traveler = t,
                                leg = null,
                                departMinute = t.departMinuteOfDay,
                                arriveMinute = t.departMinuteOfDay,
                                waitMinutes = 0,
                                isEarliest = false,
                                isLatest = false
                            )
                        }
                    }
                    itemsToShow.forEach { tSched ->
                        TravelerGlassRow(
                            item = tSched,
                            timeMode = trip.timeMode,
                            hasMeetPoint = trip.stops.isNotEmpty(),
                            isMultiTraveler = isMultiTraveler,
                            palette = palette,
                            onSelectMode = { mode -> onSelectTravelerMode(tSched.traveler.id, mode) },
                            onAdjustDepart = { delta -> onAdjustDepartTime(tSched.traveler.id, delta) },
                            onEdit = { onEditTraveler(tSched.traveler) },
                            onRemove = { onRemoveTraveler(tSched.traveler) },
                            onOpenDetail = { tSched.leg?.let { onOpenLegDetail(it.id) } },
                            onLaunchNav = { tSched.leg?.let { onLaunchNav(it) } }
                        )
                    }
                }
            }

            val firstStop = trip.stops.firstOrNull()
            val matchedHostTraveler = firstStop?.let { meet ->
                trip.travelers.firstOrNull { t ->
                    ScheduleCalculator.isSameSpot(t.origin.point, t.origin.name, meet.point, meet.name)
                }
            }

            // Show explicit Meeting Point block once there are 2+ travelers (multi-person rendezvous)
            if (isMultiTraveler) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (palette.isDark) Color(0xFF0F172A).copy(alpha = 0.50f)
                            else Color.White.copy(alpha = 0.72f)
                        )
                        .border(
                            width = 0.8.dp,
                            color = if (firstStop == null) palette.accentRose.copy(alpha = 0.36f)
                            else palette.accentBlue.copy(alpha = 0.24f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = if (firstStop == null) palette.accentRose else palette.accentEmerald,
                                modifier = Modifier.size(17.dp)
                            )
                            Column {
                                Text(
                                    text = if (firstStop != null) "汇合地点：${firstStop.name}" else "选择全员汇合地点",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meetDesc = when {
                                    firstStop == null -> "可直接去某位同伴的起点碰头，也可约在车站或首站景点"
                                    matchedHostTraveler != null && firstStop.stayMinutes <= 0 ->
                                        "先到 ${matchedHostTraveler.name} 的起点碰头，汇合后直接一起出发去景点"
                                    firstStop.stayMinutes <= 0 -> "在此碰头即走（0分钟停留），汇合后前往下一站"
                                    else -> "在此汇合并游玩约 ${firstStop.stayMinutes} 分钟"
                                }
                                Text(
                                    text = meetDesc,
                                    fontSize = 11.sp,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        SoftActionChip(
                            label = if (firstStop == null) "选择地点" else "更换",
                            palette = palette,
                            onClick = onOpenMeetPointPicker
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        trip.travelers.forEach { t ->
                            val isThisOrigin = firstStop != null &&
                                ScheduleCalculator.isSameSpot(t.origin.point, t.origin.name, firstStop.point, firstStop.name)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        if (isThisOrigin) palette.accentEmerald
                                        else palette.accentBlue.copy(alpha = if (palette.isDark) 0.16f else 0.09f)
                                    )
                                    .clickable { onPickTravelerOriginAsMeetPoint(t) }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isThisOrigin) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                                Text(
                                    text = "去${t.name}起点汇合",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isThisOrigin) Color.White else palette.accentBlue,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(palette.textPrimary.copy(alpha = 0.06f))
                                .clickable { onOpenMeetPointPicker() }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "其他地点/景点...",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (trip.travelers.isNotEmpty()) {
                val isLongWait = isMultiTraveler && trip.timeMode == TimeScheduleMode.FORWARD && schedule.maxWaitMinutes >= 15
                val syncText = when {
                    !isMultiTraveler && trip.stops.isEmpty() ->
                        "已设好起点！点击下方「+ 添加途经点」规划行程，或点右上角「+ 添加同伴」开启多人汇合"
                    !isMultiTraveler && schedule.hasPendingLegs ->
                        "正在计算从起点出发的实时路线..."
                    !isMultiTraveler ->
                        "预计 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 到达首站「${trip.stops.first().name}」，可随时点「+ 添加同伴」"
                    trip.stops.isEmpty() ->
                        "可在上方一键「去某人起点汇合」，或点下方「添加途经点 / 设汇合点」"
                    schedule.hasPendingLegs ->
                        "正在计算各成员到汇合点的实时耗时..."
                    trip.timeMode == TimeScheduleMode.BACKWARD ->
                        "按上方时间出发，全员 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 在「${trip.stops.first().name}」齐聚"
                    schedule.maxWaitMinutes > 0 && schedule.earliestTravelerName != null && schedule.latestTravelerName != null ->
                        "${schedule.earliestTravelerName} 最早就绪，需等 ${schedule.latestTravelerName} 约 ${schedule.maxWaitMinutes} 分钟 · ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 齐聚"
                    else ->
                        "全员预计 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 同步汇合"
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
}

@Composable
private fun TravelerGlassRow(
    item: TravelerSchedule,
    timeMode: TimeScheduleMode,
    hasMeetPoint: Boolean,
    isMultiTraveler: Boolean,
    palette: GlassPalette,
    onSelectMode: (TransportMode) -> Unit,
    onAdjustDepart: (Int) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onOpenDetail: () -> Unit,
    onLaunchNav: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val tColor = Color(item.traveler.colorHex)
    val shape = RoundedCornerShape(18.dp)
    var confirmingDelete by remember(item.traveler.id) { mutableStateOf(false) }

    LaunchedEffect(confirmingDelete) {
        if (confirmingDelete) {
            delay(3200)
            confirmingDelete = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (palette.isDark) Color(0xFF0F172A).copy(alpha = 0.44f)
                else Color.White.copy(alpha = 0.62f)
            )
            .border(0.8.dp, tColor.copy(alpha = 0.28f), shape)
            .clickable {
                if (confirmingDelete) {
                    confirmingDelete = false
                } else if (item.leg != null && !item.isAtOriginMeetPoint) {
                    onOpenDetail()
                } else {
                    onEdit()
                }
            }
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
                        text = ScheduleCalculator.firstGrapheme(item.traveler.name),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.traveler.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (confirmingDelete) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFFEF4444))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        confirmingDelete = false
                                        onRemove()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "确认删除",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(palette.textPrimary.copy(alpha = 0.06f))
                                    .clickable { onEdit() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "编辑成员与起点",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444).copy(alpha = if (palette.isDark) 0.22f else 0.11f))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        confirmingDelete = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = TripIcons.DeleteOutline,
                                    contentDescription = "删除同伴",
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(15.5.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "起点：${item.traveler.origin.name}",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                when {
                    !hasMeetPoint -> {
                        Text(
                            text = "已设起点",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accentBlue
                        )
                        Text(
                            text = "待添加目的地",
                            fontSize = 11.sp,
                            color = palette.textMuted
                        )
                    }
                    item.isAtOriginMeetPoint -> {
                        Text(
                            text = if (isMultiTraveler) "原地汇合" else "从此处出发",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.accentEmerald
                        )
                        Text(
                            text = if (isMultiTraveler) "已在汇合点等候" else "起点即首站",
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val primaryTimeText = if (item.leg == null) {
                                "--:--"
                            } else {
                                ScheduleCalculator.formatMinuteOfDay(
                                    if (timeMode == TimeScheduleMode.BACKWARD) item.departMinute else item.arriveMinute
                                )
                            }
                            Text(
                                text = primaryTimeText,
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
                        val durText = if (item.leg != null) {
                            "${ScheduleCalculator.formatDurationMinutes(item.leg.durationSec)} · ${ScheduleCalculator.formatDistance(item.leg.distanceMeters)}"
                        } else {
                            "算路中..."
                        }
                        Text(
                            text = durText,
                            fontSize = 11.sp,
                            color = palette.textMuted
                        )
                    }
                }
            }
        }

        if (item.isAtOriginMeetPoint && hasMeetPoint) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isMultiTraveler) {
                        "📍 同伴来此起点与 ${item.traveler.name} 汇合后一起出发"
                    } else {
                        "📍 起点即首站，从此处直接开始行程"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accentEmerald,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.accentEmerald.copy(alpha = 0.12f))
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                )
                if (timeMode == TimeScheduleMode.FORWARD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isMultiTraveler) "就绪时间" else "出发时间",
                            fontSize = 11.5.sp,
                            color = palette.textSecondary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SoftActionChip("-15m", palette) { onAdjustDepart(-15) }
                            Text(
                                text = ScheduleCalculator.formatMinuteOfDay(item.departMinute),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            SoftActionChip("+15m", palette) { onAdjustDepart(15) }
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    if (item.leg != null) {
                        NavPillButton(color = tColor, onClick = onLaunchNav)
                    }
                }

                if (timeMode == TimeScheduleMode.FORWARD && (hasMeetPoint || isMultiTraveler)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "出发时间",
                            fontSize = 11.5.sp,
                            color = palette.textSecondary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SoftActionChip("-15m", palette) { onAdjustDepart(-15) }
                            Text(
                                text = ScheduleCalculator.formatMinuteOfDay(item.departMinute),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            SoftActionChip("+15m", palette) { onAdjustDepart(15) }
                        }
                    }
                }
            }
        }
    }
}
