package com.tripmap.app.ui.sections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.engine.StopSchedule
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.TransportMode
import com.tripmap.app.ui.components.ActionOutlinePill
import com.tripmap.app.ui.components.NavPillButton
import com.tripmap.app.ui.components.SoftActionChip
import com.tripmap.app.ui.components.TransportModeLens
import com.tripmap.app.ui.components.TripIcons
import com.tripmap.app.ui.glass.GlassInnerTile
import com.tripmap.app.ui.glass.GlassPalette

@Composable
fun TimelineLegCard(
    leg: ComputedLeg,
    palette: GlassPalette,
    isFocused: Boolean,
    onSelectMode: (TransportMode) -> Unit,
    onOpenDetail: () -> Unit,
    onLaunchNav: () -> Unit
) {
    val isZeroDistanceLeg = leg.durationSec <= 0 && leg.distanceMeters <= 80
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(if (isZeroDistanceLeg) 44.dp else 74.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(if (isZeroDistanceLeg) 44.dp else 74.dp)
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
                .then(if (isZeroDistanceLeg) Modifier else Modifier.clickable { onOpenDetail() })
        ) {
            if (isZeroDistanceLeg) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "同地点衔接 · 0分钟",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.accentEmerald
                    )
                    Text(
                        text = "· 无需额外交通换乘",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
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
}

@Composable
fun TimelineStopRow(
    stopSchedule: StopSchedule,
    palette: GlassPalette,
    isFirst: Boolean,
    isLast: Boolean,
    isPendingTime: Boolean,
    isExpanded: Boolean,
    canDelete: Boolean,
    isMultiTraveler: Boolean = true,
    onToggleExpand: () -> Unit,
    onSetStayMinutes: (Int) -> Unit,
    onAdjustStay: (Int) -> Unit,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val isMeetStop = isFirst && isMultiTraveler
    val nodeColor = if (isMeetStop) palette.accentRose else palette.accentBlue
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier
                .width(54.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CompactTimelineClock(
                formatted = if (isPendingTime) "--:--" else ScheduleCalculator.formatMinuteOfDay(stopSchedule.arriveMinute),
                fontSizeSp = 12.5f,
                fontWeight = FontWeight.ExtraBold,
                color = palette.textPrimary,
                prefixColor = palette.accentRose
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
                    text = if (isMeetStop) "★" else "${stopSchedule.index + 1}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            CompactTimelineClock(
                formatted = if (isPendingTime) "--:--" else ScheduleCalculator.formatMinuteOfDay(stopSchedule.leaveMinute),
                fontSizeSp = 11f,
                fontWeight = FontWeight.Normal,
                color = palette.textMuted,
                prefixColor = palette.textMuted
            )
        }

        GlassInnerTile(
            palette = palette,
            cornerRadius = 20.dp,
            accentHighlight = if (isMeetStop) palette.accentRose else null,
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
                                val firstTagColor = if (isMeetStop) palette.accentRose else palette.accentBlue
                                Text(
                                    text = if (isMeetStop) "汇合点" else "首站",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = firstTagColor,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(firstTagColor.copy(alpha = 0.14f))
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
                        val isZeroStay = stopSchedule.stop.stayMinutes <= 0
                        val badgeText = when {
                            isZeroStay && isMeetStop -> "汇合即出发"
                            isZeroStay && isFirst -> "即停即走"
                            isZeroStay -> "途经即走"
                            stopSchedule.stop.stayMinutes >= 60 -> {
                                val h = stopSchedule.stop.stayMinutes / 60
                                val m = stopSchedule.stop.stayMinutes % 60
                                if (m == 0) "玩 ${h}h" else "玩 ${h}h${m}m"
                            }
                            else -> "玩 ${stopSchedule.stop.stayMinutes}m"
                        }
                        val badgeColor = if (isZeroStay) palette.accentEmerald else palette.accentBlue
                        Text(
                            text = badgeText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Icon(
                            imageVector = if (isExpanded) TripIcons.ExpandLess else TripIcons.ExpandMore,
                            contentDescription = "展开编辑",
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                0 to "即走(0分)",
                                30 to "30分",
                                60 to "1小时",
                                90 to "1.5h",
                                120 to "2小时",
                                180 to "3小时"
                            ).forEach { (mins, text) ->
                                val active = stopSchedule.stop.stayMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (active) palette.accentBlue
                                            else palette.textPrimary.copy(alpha = if (palette.isDark) 0.12f else 0.06f)
                                        )
                                        .clickable { onSetStayMinutes(mins) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = text,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) {
                                            if (palette.isDark) Color(0xFF0F172A) else Color.White
                                        } else palette.textSecondary
                                    )
                                }
                            }
                            SoftActionChip("-15m", palette) { onAdjustStay(-15) }
                            SoftActionChip("+15m", palette) { onAdjustStay(+15) }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ActionOutlinePill(
                                icon = Icons.Rounded.Edit,
                                label = "编辑",
                                palette = palette,
                                modifier = Modifier.weight(1f),
                                tint = palette.accentBlue,
                                onClick = onEdit
                            )
                            if (!isFirst) {
                                ActionOutlinePill(
                                    icon = TripIcons.ArrowUpward,
                                    label = "上移",
                                    palette = palette,
                                    modifier = Modifier.weight(1f),
                                    onClick = onMoveUp
                                )
                            }
                            if (!isLast) {
                                ActionOutlinePill(
                                    icon = TripIcons.ArrowDownward,
                                    label = "下移",
                                    palette = palette,
                                    modifier = Modifier.weight(1f),
                                    onClick = onMoveDown
                                )
                            }
                            if (canDelete) {
                                ActionOutlinePill(
                                    icon = TripIcons.DeleteOutline,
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
private fun CompactTimelineClock(
    formatted: String,
    fontSizeSp: Float,
    fontWeight: FontWeight,
    color: Color,
    prefixColor: Color
) {
    val spaceIdx = formatted.indexOf(' ')
    if (spaceIdx > 0) {
        val dayPrefix = formatted.substring(0, spaceIdx)
        val clockPart = formatted.substring(spaceIdx + 1)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = dayPrefix,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = prefixColor,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = clockPart,
                fontSize = fontSizeSp.sp,
                fontWeight = fontWeight,
                color = color,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }
    } else {
        Text(
            text = formatted,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            color = color,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}
