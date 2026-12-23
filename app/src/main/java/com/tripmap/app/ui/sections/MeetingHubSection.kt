package com.tripmap.app.ui.sections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    onAddTraveler: () -> Unit,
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
                        imageVector = TripIcons.Flag,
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
                    options = SCHEDULE_TIME_MODES,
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

            AnimatedVisibility(visible = trip.timeMode == TimeScheduleMode.BACKWARD) {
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
                            text = "碰头",
                            fontSize = 11.5.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        SoftActionChip("-15m", palette) { onAdjustMeetTime(-15) }
                        SoftActionChip("+15m", palette) { onAdjustMeetTime(+15) }
                        SoftActionChip("缓冲${trip.bufferMinutes}m", palette) {
                            val nextBuffer = if (trip.bufferMinutes >= 15) 0 else trip.bufferMinutes + 5
                            onAdjustBuffer(nextBuffer - trip.bufferMinutes)
                        }
                    }
                }
            }

            if (trip.travelers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accentBlue.copy(alpha = 0.08f))
                        .clickable { onAddTraveler() }
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+ 添加第一位同行成员及出发点",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accentBlue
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
                            palette = palette,
                            onSelectMode = { mode -> onSelectTravelerMode(tSched.traveler.id, mode) },
                            onAdjustDepart = { delta -> onAdjustDepartTime(tSched.traveler.id, delta) },
                            onEdit = { onEditTraveler(tSched.traveler) },
                            onOpenDetail = { tSched.leg?.let { onOpenLegDetail(it.id) } },
                            onLaunchNav = { tSched.leg?.let { onLaunchNav(it) } }
                        )
                    }
                }
            }

            val isLongWait = trip.timeMode == TimeScheduleMode.FORWARD && schedule.maxWaitMinutes >= 15
            val syncText = when {
                trip.stops.isEmpty() -> "请先在下方添加至少 1 个会合景点，系统将自动推算各自出发时间"
                trip.travelers.isEmpty() -> "添加同行成员后即可实时对比各自出发与到达时间"
                schedule.hasPendingLegs -> "正在计算各成员到会合点的实时耗时..."
                trip.timeMode == TimeScheduleMode.BACKWARD ->
                    "按上方最晚时间出发，全员 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 齐聚（含 ${trip.bufferMinutes} 分钟缓冲）"
                schedule.maxWaitMinutes > 0 && schedule.earliestTravelerName != null && schedule.latestTravelerName != null ->
                    "${schedule.earliestTravelerName} 最早到，需等 ${schedule.latestTravelerName} 约 ${schedule.maxWaitMinutes} 分钟 · ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 齐聚"
                else ->
                    "全员预计 ${ScheduleCalculator.formatMinuteOfDay(schedule.meetMinute)} 同步会合"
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
    hasMeetPoint: Boolean,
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
                    val primaryTimeText = if (item.leg == null && hasMeetPoint) {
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
                val durText = when {
                    !hasMeetPoint -> "待设会合点"
                    item.leg != null ->
                        "${ScheduleCalculator.formatDurationMinutes(item.leg.durationSec)} · ${ScheduleCalculator.formatDistance(item.leg.distanceMeters)}"
                    else -> "算路中..."
                }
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
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (timeMode == TimeScheduleMode.FORWARD) {
                    SoftActionChip("-", palette) { onAdjustDepart(-15) }
                    Text(
                        text = "${ScheduleCalculator.formatMinuteOfDay(item.departMinute)}发",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    SoftActionChip("+", palette) { onAdjustDepart(15) }
                }
                if (item.leg != null) {
                    NavPillButton(color = tColor, onClick = onLaunchNav)
                }
            }
        }
    }
}
