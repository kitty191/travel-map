package com.tripmap.app.ui.sheets

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.TravelerColorPalette
import com.tripmap.app.model.Trip
import com.tripmap.app.model.TripStop
import com.tripmap.app.ui.components.GlassBottomModalSheet
import com.tripmap.app.ui.components.GlassPillInput
import com.tripmap.app.ui.components.SoftActionChip
import com.tripmap.app.ui.components.TransportModeLens
import com.tripmap.app.ui.components.TripIcons
import com.tripmap.app.ui.glass.GlassInnerTile
import com.tripmap.app.ui.glass.GlassPalette
import com.tripmap.app.ui.glass.GlassSegmentedLens
import com.tripmap.app.ui.glass.GlassSlideToNavigate
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val NullablePoiPlaceSaver = listSaver<PoiPlace?, String>(
    save = { poi ->
        if (poi == null) {
            emptyList()
        } else {
            listOf(poi.id, poi.name, poi.address, poi.point.lat.toString(), poi.point.lng.toString())
        }
    },
    restore = { saved ->
        if (saved.size < 5) {
            null
        } else {
            val lat = saved[3].toDoubleOrNull() ?: return@listSaver null
            val lng = saved[4].toDoubleOrNull() ?: return@listSaver null
            PoiPlace(
                id = saved[0],
                name = saved[1],
                address = saved[2],
                point = LatLngPoint(lat = lat, lng = lng)
            )
        }
    }
)

@Composable
fun PoiPickerSheet(
    title: String,
    city: String,
    palette: GlassPalette,
    results: List<PoiPlace>,
    isSearching: Boolean,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelectPlace: (PoiPlace) -> Unit,
    isPickingMeetPoint: Boolean = false,
    travelers: List<Traveler> = emptyList(),
    onSelectMeetPoint: ((place: PoiPlace, stayMinutes: Int, note: String) -> Unit)? = null
) {
    var query by rememberSaveable { mutableStateOf("") }
    var meetAndDepartImmediately by rememberSaveable { mutableStateOf(true) }

    GlassBottomModalSheet(
        title = title,
        subtitle = if (isPickingMeetPoint) {
            "可直接选某位同伴的起点碰头（碰头即走），也可约在车站或首站景点"
        } else {
            "搜索 $city 及周边景点、美食、车站或地铁口"
        },
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        if (isPickingMeetPoint && travelers.isNotEmpty() && onSelectMeetPoint != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "一键去同行人的起点汇合（汇合后一起去景点）：",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    travelers.forEach { t ->
                        val tColor = Color(t.colorHex)
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(tColor.copy(alpha = if (palette.isDark) 0.20f else 0.11f))
                                .border(0.8.dp, tColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelectMeetPoint(t.origin, 0, "与${t.name}在此起点汇合后出发")
                                }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(tColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = ScheduleCalculator.firstGrapheme(t.name),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Column {
                                Text(
                                    text = "去 ${t.name} 的起点",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = t.origin.name,
                                    fontSize = 10.5.sp,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isPickingMeetPoint && onSelectMeetPoint != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (meetAndDepartImmediately) palette.accentEmerald
                            else palette.textPrimary.copy(alpha = if (palette.isDark) 0.12f else 0.06f)
                        )
                        .clickable { meetAndDepartImmediately = true }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "仅碰头即走（0分钟）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (meetAndDepartImmediately) {
                            if (palette.isDark) Color(0xFF0F172A) else Color.White
                        } else palette.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (!meetAndDepartImmediately) palette.accentBlue
                            else palette.textPrimary.copy(alpha = if (palette.isDark) 0.12f else 0.06f)
                        )
                        .clickable { meetAndDepartImmediately = false }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "在此游玩停留（1.5h）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (!meetAndDepartImmediately) {
                            if (palette.isDark) Color(0xFF0F172A) else Color.White
                        } else palette.textSecondary
                    )
                }
            }
        }

        GlassPillInput(
            value = query,
            onValueChange = {
                query = it
                onQueryChange(it)
            },
            placeholder = if (isPickingMeetPoint) "或搜索其他汇合地点（地铁口/酒店/景点）..." else "输入关键词搜索地点...",
            palette = palette,
            leadingIcon = Icons.Rounded.Search,
            isLoading = isSearching
        )

        if (results.isEmpty() && !isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (query.isBlank()) "请输入地点关键词开始搜索" else "未找到匹配地点，请换个关键词试试",
                    fontSize = 13.sp,
                    color = palette.textMuted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(results, key = { it.id }) { place ->
                    GlassInnerTile(
                        palette = palette,
                        cornerRadius = 16.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isPickingMeetPoint && onSelectMeetPoint != null) {
                                    val stay = if (meetAndDepartImmediately) 0 else 90
                                    val note = if (meetAndDepartImmediately) "全员在此碰头后出发" else "首站会合游玩"
                                    onSelectMeetPoint(place, stay, note)
                                } else {
                                    onSelectPlace(place)
                                }
                            }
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
    }
}

@Composable
fun StopEditorSheet(
    existing: TripStop,
    isMeetPoint: Boolean,
    isFirstStop: Boolean = isMeetPoint,
    city: String,
    palette: GlassPalette,
    poiResults: List<PoiPlace>,
    isSearchingPoi: Boolean,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (PoiPlace, String, Int) -> Unit
) {
    var selectedPlace by rememberSaveable(existing.id, stateSaver = NullablePoiPlaceSaver) {
        mutableStateOf(
            PoiPlace(
                id = existing.id,
                name = existing.name,
                address = existing.address,
                point = existing.point
            )
        )
    }
    var note by rememberSaveable(existing.id) { mutableStateOf(existing.note) }
    var stayMinutes by rememberSaveable(existing.id) { mutableIntStateOf(existing.stayMinutes) }
    var query by rememberSaveable(existing.id) { mutableStateOf("") }

    val activePlace = selectedPlace ?: PoiPlace(
        id = existing.id,
        name = existing.name,
        address = existing.address,
        point = existing.point
    )

    GlassBottomModalSheet(
        title = when {
            isMeetPoint -> "编辑首站会合点 · ${existing.name}"
            isFirstStop -> "编辑首站地点 · ${existing.name}"
            else -> "编辑途经景点 · ${existing.name}"
        },
        subtitle = "可更换地点、修改游玩时长与打卡备注",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassInnerTile(
                palette = palette,
                cornerRadius = 16.dp,
                accentHighlight = if (isMeetPoint) palette.accentRose else palette.accentBlue,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "当前选定地点：${activePlace.name}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                    if (activePlace.address.isNotBlank()) {
                        Text(
                            text = activePlace.address,
                            fontSize = 11.5.sp,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val stayText = when {
                stayMinutes <= 0 -> if (isMeetPoint) "碰头即走（0分钟停留）" else "即停即走（0分钟停留）"
                stayMinutes >= 60 -> {
                    val h = stayMinutes / 60
                    val m = stayMinutes % 60
                    if (m == 0) "${h}小时" else "${h}小时${m}分"
                }
                else -> "${stayMinutes}分钟"
            }
            Text(
                text = "预计停留时长：$stayText",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary
            )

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
                ).forEach { (mins, label) ->
                    val active = stayMinutes == mins
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) palette.accentBlue
                                else palette.textPrimary.copy(alpha = if (palette.isDark) 0.12f else 0.06f)
                            )
                            .clickable { stayMinutes = mins }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) {
                                if (palette.isDark) Color(0xFF0F172A) else Color.White
                            } else palette.textSecondary
                        )
                    }
                }
                SoftActionChip("-15m", palette) { stayMinutes = (stayMinutes - 15).coerceIn(0, 480) }
                SoftActionChip("+15m", palette) { stayMinutes = (stayMinutes + 15).coerceIn(0, 480) }
            }

            GlassPillInput(
                value = note,
                onValueChange = { note = it },
                placeholder = "打卡备注（如：首站碰头 / 顺路吃茶点）",
                palette = palette
            )

            Text(
                text = "更换地点（搜索 $city 景点、餐厅或地标）：",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary
            )

            GlassPillInput(
                value = query,
                onValueChange = {
                    query = it
                    onQueryChange(it)
                },
                placeholder = "输入新地点名称进行替换...",
                palette = palette,
                leadingIcon = Icons.Rounded.Search,
                isLoading = isSearchingPoi
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                poiResults.take(10).forEach { place ->
                    val isSelected = place.point == activePlace.point && place.name == activePlace.name
                    GlassInnerTile(
                        palette = palette,
                        cornerRadius = 14.dp,
                        accentHighlight = if (isSelected) palette.accentBlue else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedPlace = place }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(place.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                                Text(place.address, fontSize = 11.sp, color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accentBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                    .clickable { onSave(activePlace, note, stayMinutes) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("保存景点修改", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            }
        }
    }
}

@Composable
fun TravelerEditorSheet(
    existing: Traveler?,
    city: String,
    suggestedColorHex: Long,
    palette: GlassPalette,
    poiResults: List<PoiPlace>,
    isSearchingPoi: Boolean,
    canDelete: Boolean,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, PoiPlace, TransportMode, Long, Int) -> Unit,
    onDelete: () -> Unit
) {
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var selectedOrigin by rememberSaveable(existing?.id, stateSaver = NullablePoiPlaceSaver) {
        mutableStateOf(existing?.origin ?: poiResults.firstOrNull())
    }
    var selectedModeName by rememberSaveable(existing?.id) {
        mutableStateOf((existing?.mode ?: TransportMode.TRANSIT).name)
    }
    val selectedMode = TransportMode.entries.firstOrNull { it.name == selectedModeName } ?: TransportMode.TRANSIT
    var selectedColor by rememberSaveable(existing?.id) {
        mutableLongStateOf(existing?.colorHex ?: suggestedColorHex)
    }
    var departMinute by rememberSaveable(existing?.id) {
        mutableIntStateOf(existing?.departMinuteOfDay ?: (9 * 60 + 30))
    }
    var query by rememberSaveable(existing?.id) { mutableStateOf("") }

    LaunchedEffect(poiResults) {
        if (existing == null && selectedOrigin == null && poiResults.isNotEmpty()) {
            selectedOrigin = poiResults.first()
        }
    }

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
                    onSelect = { selectedModeName = it.name }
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
                    SoftActionChip("-15m", palette) { departMinute = (departMinute - 15).coerceAtLeast(4 * 60) }
                    SoftActionChip("+15m", palette) { departMinute = (departMinute + 15).coerceAtMost(23 * 60 + 45) }
                }
            }

            Text(
                text = selectedOrigin?.let { "当前起点：${it.name}" } ?: "请在下方搜索并选择一个出发起点",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selectedOrigin != null) palette.textPrimary else palette.accentRose
            )

            GlassPillInput(
                value = query,
                onValueChange = {
                    query = it
                    onQueryChange(it)
                },
                placeholder = "搜索 $city 或跨城起点（机场/高铁站/酒店）...",
                palette = palette,
                leadingIcon = Icons.Rounded.Search,
                isLoading = isSearchingPoi
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                poiResults.take(10).forEach { place ->
                    val isSelected = place.id == selectedOrigin?.id ||
                        (place.point == selectedOrigin?.point && place.name == selectedOrigin?.name)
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
                                Text(place.address, fontSize = 11.sp, color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                val canSave = selectedOrigin != null
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (canSave) Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9)))
                            else Brush.horizontalGradient(listOf(Color(0xFF94A3B8), Color(0xFF94A3B8)))
                        )
                        .clickable(enabled = canSave) {
                            selectedOrigin?.let { origin ->
                                onSave(name, origin, selectedMode, selectedColor, departMinute)
                            }
                        }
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
fun LegDetailSheet(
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
                            text = if (leg.isLiveAmapData) "数据来源：高德实时路径规划" else "数据来源：离线估算路线",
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
fun ShareTripSheet(
    canExportMap: Boolean,
    canExportCode: Boolean,
    shareCode: String,
    mapPreviewBitmap: Bitmap?,
    isGeneratingMap: Boolean,
    palette: GlassPalette,
    onRegenerateMap: () -> Unit,
    onShareMapImage: (Bitmap) -> Unit,
    onSaveMapToGallery: (Bitmap) -> Unit,
    onCopyCode: (String) -> Unit,
    onImportCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var importText by rememberSaveable { mutableStateOf("") }
    var showFullPreview by remember { mutableStateOf(false) }

    GlassBottomModalSheet(
        title = "分享路线地图",
        subtitle = "自动排版为高清纯路线海报发给好友，对方无需下载软件",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Section 1 (Primary): Direct Route Map Image (NO timestamps, NO app required for friends!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "纯路线地图预览（不含时间）",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                if (canExportMap && !isGeneratingMap) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.accentBlue.copy(alpha = 0.10f))
                            .clickable { onRegenerateMap() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "重新生成",
                            tint = palette.accentBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "重新生成",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accentBlue
                        )
                    }
                }
            }

            if (!canExportMap) {
                GlassInnerTile(
                    palette = palette,
                    cornerRadius = 16.dp,
                    accentHighlight = palette.accentRose,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "请先设置出发起点或添加途经点后，即可生成路线地图图片",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accentRose,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                val previewShape = RoundedCornerShape(20.dp)
                val previewAspect = mapPreviewBitmap?.let { bmp ->
                    if (bmp.height > 0) (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.55f, 1.35f)
                    else 0.72f
                } ?: 0.72f
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 356.dp)
                            .aspectRatio(previewAspect, matchHeightConstraintsFirst = previewAspect <= 1f)
                            .clip(previewShape)
                            .background(if (palette.isDark) Color(0xFF0B1322) else Color(0xFFEAF0F6))
                            .border(0.9.dp, palette.innerTileBorder, previewShape)
                            .clickable(enabled = mapPreviewBitmap != null && !isGeneratingMap) {
                                showFullPreview = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isGeneratingMap -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(16.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.6.dp,
                                        color = palette.accentBlue
                                    )
                                    Text(
                                        text = "正在排版高清路线海报...",
                                        fontSize = 12.sp,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                            mapPreviewBitmap != null -> {
                                Image(
                                    bitmap = mapPreviewBitmap.asImageBitmap(),
                                    contentDescription = "路线规划地图预览",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(10.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color(0xB80F172A))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "点击查看大图",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = "点击「重新生成」制作路线图",
                                    fontSize = 12.sp,
                                    color = palette.textMuted
                                )
                            }
                        }
                    }
                }

                val readyBitmap = mapPreviewBitmap
                val canShareImage = readyBitmap != null && !isGeneratingMap
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.25f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (canShareImage) Brush.horizontalGradient(listOf(Color(0xFF059669), Color(0xFF10B981)))
                                else Brush.horizontalGradient(listOf(Color(0xFF94A3B8), Color(0xFF94A3B8)))
                            )
                            .clickable(enabled = canShareImage) {
                                readyBitmap?.let(onShareMapImage)
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "直接发给好友",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (canShareImage) Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9)))
                                else Brush.horizontalGradient(listOf(Color(0xFF94A3B8), Color(0xFF94A3B8)))
                            )
                            .clickable(enabled = canShareImage) {
                                readyBitmap?.let(onSaveMapToGallery)
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "保存到相册",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            HorizontalDivider(color = palette.divider)

            // Section 2 (Secondary): Optional TRIP1:// share code for friends who also use TripMap
            Text(
                text = "同行好友也装了 TripMap？可互传协作行程码：",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassInnerTile(
                    palette = palette,
                    cornerRadius = 14.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (canExportCode) shareCode else "补齐成员与景点后可导出行程码",
                        fontSize = 11.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (canExportCode) palette.accentBlue.copy(alpha = 0.14f)
                            else palette.textPrimary.copy(alpha = 0.06f)
                        )
                        .clickable(enabled = canExportCode) { onCopyCode(shareCode) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = TripIcons.ContentCopy,
                            contentDescription = null,
                            tint = if (canExportCode) palette.accentBlue else palette.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "复制口令",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (canExportCode) palette.accentBlue else palette.textMuted
                        )
                    }
                }
            }

            GlassPillInput(
                value = importText,
                onValueChange = { importText = it },
                placeholder = "或粘贴朋友发来的 TRIP1://... 行程码导入",
                palette = palette,
                singleLine = false
            )
            if (importText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentBlue)
                        .clickable { onImportCode(importText) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("导入此行程", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
            }
        }
    }

    val fullBitmap = mapPreviewBitmap
    if (showFullPreview && fullBitmap != null) {
        Dialog(
            onDismissRequest = { showFullPreview = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            var zoom by remember(fullBitmap) { mutableFloatStateOf(1f) }
            var pan by remember(fullBitmap) { mutableStateOf(Offset.Zero) }
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                val nextZoom = (zoom * zoomChange).coerceIn(1f, 3.5f)
                zoom = nextZoom
                pan = if (nextZoom <= 1.02f) {
                    Offset.Zero
                } else {
                    val maxPanX = (viewportSize.width.coerceAtLeast(1080) * (nextZoom - 1f) * 0.52f).coerceAtLeast(0f)
                    val maxPanY = (viewportSize.height.coerceAtLeast(1600) * (nextZoom - 1f) * 0.52f).coerceAtLeast(0f)
                    Offset(
                        x = (pan.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                        y = (pan.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xEC060A14))
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoom > 1.1f) {
                                    zoom = 1f
                                    pan = Offset.Zero
                                } else {
                                    zoom = 2.15f
                                }
                            },
                            onTap = {
                                if (zoom <= 1.05f) showFullPreview = false
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 74.dp, bottom = 92.dp, start = 14.dp, end = 14.dp)
                        .onSizeChanged { viewportSize = it }
                        .transformable(state = transformState),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = fullBitmap.asImageBitmap(),
                        contentDescription = "高清路线海报全屏预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            }
                    )
                }

                // Top lightbox header
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (zoom > 1.05f) "双指缩放 · 双击还原" else "高清路线海报 · 双指可缩放",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { showFullPreview = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭大图预览",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Bottom quick share/save bar
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.25f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF059669), Color(0xFF10B981))))
                            .clickable { onShareMapImage(fullBitmap) }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "直接发给好友",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                            .clickable { onSaveMapToGallery(fullBitmap) }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "保存到相册",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TripSwitcherSheet(
    trips: List<Trip>,
    activeTripId: String,
    activeCity: String = "广州",
    palette: GlassPalette,
    onSelect: (String) -> Unit,
    onRename: (String, String, String) -> Unit,
    onDelete: (String) -> Unit,
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var newTitle by rememberSaveable { mutableStateOf("") }
    var newCity by rememberSaveable(activeCity) { mutableStateOf(activeCity.ifBlank { "广州" }) }
    var editingTripId by rememberSaveable { mutableStateOf<String?>(null) }
    var editTitle by rememberSaveable { mutableStateOf("") }
    var editCity by rememberSaveable { mutableStateOf("") }
    var revealedTripId by remember { mutableStateOf<String?>(null) }

    GlassBottomModalSheet(
        title = "我的旅行规划",
        subtitle = "点击切换行程 · 左滑行程卡片可删除",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            trips.forEach { t ->
                val isCurrent = t.id == activeTripId
                val isEditing = editingTripId == t.id
                SwipeableTripRow(
                    trip = t,
                    isCurrent = isCurrent,
                    isEditing = isEditing,
                    isRevealed = revealedTripId == t.id,
                    onRevealChange = { open ->
                        revealedTripId = if (open) t.id else if (revealedTripId == t.id) null else revealedTripId
                    },
                    onSelect = {
                        revealedTripId = null
                        onSelect(t.id)
                    },
                    onStartEdit = {
                        revealedTripId = null
                        editingTripId = t.id
                        editTitle = t.title
                        editCity = t.city
                    },
                    onDelete = {
                        revealedTripId = null
                        if (editingTripId == t.id) editingTripId = null
                        onDelete(t.id)
                    },
                    editTitle = editTitle,
                    editCity = editCity,
                    onEditTitleChange = { editTitle = it },
                    onEditCityChange = { editCity = it },
                    onCancelEdit = { editingTripId = null },
                    onSaveEdit = {
                        onRename(t.id, editTitle, editCity)
                        editingTripId = null
                    },
                    palette = palette
                )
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
                    showClearButton = false,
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
private fun SwipeableTripRow(
    trip: Trip,
    isCurrent: Boolean,
    isEditing: Boolean,
    isRevealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onSelect: () -> Unit,
    onStartEdit: () -> Unit,
    onDelete: () -> Unit,
    editTitle: String,
    editCity: String,
    onEditTitleChange: (String) -> Unit,
    onEditCityChange: (String) -> Unit,
    onCancelEdit: () -> Unit,
    onSaveEdit: () -> Unit,
    palette: GlassPalette
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val deleteButtonWidth = 74.dp
    val gapWidth = 10.dp
    val revealPx = with(density) { (deleteButtonWidth + gapWidth).toPx() }
    val offsetX = remember(trip.id) { Animatable(0f) }

    LaunchedEffect(isRevealed, isEditing, revealPx) {
        val target = if (isRevealed && !isEditing) -revealPx else 0f
        offsetX.animateTo(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
        )
    }

    val shape = RoundedCornerShape(16.dp)
    val revealProgress = (-offsetX.value / revealPx).coerceIn(0f, 1f)

    // IntrinsicSize.Min lets the standalone Delete pill match the card height with a crisp 10dp gap,
    // and clipToBounds() keeps horizontal drag & overshoot strictly inside the modal's content padding.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clipToBounds()
    ) {
        if (!isEditing && revealProgress > 0.02f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(deleteButtonWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        alpha = revealProgress
                        val s = 0.86f + 0.14f * revealProgress
                        scaleX = s
                        scaleY = s
                    }
                    .clip(shape)
                    .background(Color(0xFFEF4444))
                    .clickable(enabled = revealProgress > 0.45f) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDelete()
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = TripIcons.DeleteOutline,
                        contentDescription = "删除行程",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "删除",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .clip(shape)
                .background(
                    if (palette.isDark) Color(0xFF1E293B)
                    else Color.White
                )
                .border(
                    width = if (isCurrent) 1.2.dp else 0.75.dp,
                    color = if (isCurrent) palette.accentBlue else palette.innerTileBorder,
                    shape = shape
                )
                .then(
                    if (!isEditing) {
                        Modifier.pointerInput(trip.id, revealPx, isRevealed) {
                            var dragOffset = 0f
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    dragOffset = offsetX.value
                                },
                                onDragEnd = {
                                    val shouldOpen = dragOffset < -revealPx * 0.36f
                                    if (shouldOpen != isRevealed) {
                                        if (shouldOpen) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onRevealChange(shouldOpen)
                                    } else {
                                        coroutineScope.launch {
                                            offsetX.animateTo(
                                                targetValue = if (shouldOpen) -revealPx else 0f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.78f,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            )
                                        }
                                    }
                                },
                                onDragCancel = {
                                    coroutineScope.launch {
                                        offsetX.animateTo(if (isRevealed) -revealPx else 0f)
                                    }
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffset = (dragOffset + dragAmount).coerceIn(-revealPx * 1.15f, 0f)
                                    val snapped = dragOffset
                                    coroutineScope.launch { offsetX.snapTo(snapped) }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .clickable(enabled = !isEditing) {
                    if (isRevealed) {
                        onRevealChange(false)
                    } else {
                        onSelect()
                    }
                }
        ) {
            if (isEditing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPillInput(
                            value = editTitle,
                            onValueChange = onEditTitleChange,
                            placeholder = "行程名称",
                            palette = palette,
                            modifier = Modifier.weight(1.5f)
                        )
                        GlassPillInput(
                            value = editCity,
                            onValueChange = onEditCityChange,
                            placeholder = "城市",
                            palette = palette,
                            showClearButton = false,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftActionChip("取消", palette, onClick = onCancelEdit)
                        Spacer(modifier = Modifier.width(8.dp))
                        SoftActionChip("保存", palette, onClick = onSaveEdit)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(trip.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = palette.textPrimary)
                        Text(
                            text = "${trip.city} · ${trip.travelers.size}人 · ${trip.stops.size}个途经点",
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(palette.textPrimary.copy(alpha = 0.06f))
                                .clickable { onStartEdit() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "重命名行程",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (isCurrent) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = palette.accentBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsSheet(
    customWebKey: String,
    hasBuildAndroidKey: Boolean,
    hasBuildWebKey: Boolean,
    forceDemoRouting: Boolean,
    forceDemoMap: Boolean,
    isDarkMap: Boolean,
    isAmapAppInstalled: Boolean,
    signingSha1: String,
    palette: GlassPalette,
    onCopySha1: (String) -> Unit,
    onSaveWebKey: (String) -> Unit,
    onToggleDemoRouting: () -> Unit,
    onToggleDemoMap: () -> Unit,
    onToggleDarkMap: () -> Unit,
    onDismiss: () -> Unit
) {
    var keyInput by rememberSaveable(customWebKey) { mutableStateOf(customWebKey) }
    val agslActive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val themeOptions = remember { listOf("日间浅色", "夜间深色") }

    GlassBottomModalSheet(
        title = "外观主题与高德设置",
        subtitle = if (agslActive) "Android ${Build.VERSION.RELEASE} · 高帧原生底图 + 轻透磨砂材质" else "兼容磨砂模式",
        palette = palette,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "地图与界面主题",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                GlassSegmentedLens(
                    options = themeOptions,
                    selectedIndex = if (isDarkMap) 1 else 0,
                    onSelect = { idx ->
                        val wantDark = idx == 1
                        if (wantDark != isDarkMap) onToggleDarkMap()
                    },
                    modifier = Modifier.width(164.dp),
                    height = 32.dp,
                    cornerRadius = 16.dp,
                    activeTint = palette.accentBlue,
                    isDark = palette.isDark
                ) { label, selected ->
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            if (palette.isDark) Color(0xFF0F172A) else Color.White
                        } else palette.textSecondary
                    )
                }
            }

            GlassInnerTile(palette = palette, cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (hasBuildAndroidKey) "🗺️ 高德 Android 底图 Key：已内置" else "🗺️ 高德 Android 底图 Key：未填（当前为矢量演示底图）",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    val webKeyStatus = when {
                        forceDemoRouting -> "已手动切换为离线演示算路"
                        customWebKey.isNotBlank() -> "自定义 Key 已生效"
                        hasBuildWebKey -> "已内置构建期 Key（实时生效）"
                        else -> "未配置（离线估算模式）"
                    }
                    Text(
                        text = "🧭 高德 Web 服务 Key：$webKeyStatus",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                    Text(
                        text = if (isAmapAppInstalled) "🚗 高德地图 App：已安装（支持一键原生导航）" else "🚗 高德地图 App：未安装（导航将自动打开高德网页版）",
                        fontSize = 12.sp,
                        color = palette.textSecondary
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
                placeholder = if (hasBuildWebKey) {
                    "留空则继续使用内置 Key，或粘贴新 Key 覆盖"
                } else {
                    "粘贴高德「Web服务」Key（留空用演示数据）"
                },
                palette = palette
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasBuildWebKey || customWebKey.isNotBlank()) {
                    SoftActionChip(
                        if (forceDemoRouting) "恢复高德实时算路" else "临时切离线演示算路",
                        palette
                    ) {
                        onToggleDemoRouting()
                    }
                }
                if (hasBuildAndroidKey) {
                    SoftActionChip(
                        if (forceDemoMap) "切回高德实时底图" else "临时查看演示矢量底图",
                        palette
                    ) {
                        onToggleDemoMap()
                    }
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

@Composable
fun CreateTripPromptSheet(
    defaultCity: String = "广州",
    canDismiss: Boolean,
    palette: GlassPalette,
    onCreate: (title: String, city: String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable(defaultCity) { mutableStateOf(defaultCity.ifBlank { "广州" }) }
    val popularCities = remember { listOf("广州", "深圳", "上海", "北京", "杭州", "成都") }

    GlassBottomModalSheet(
        title = "创建新的旅行规划",
        subtitle = "填写行程名称与目的地城市，先设出发起点再规划路线",
        palette = palette,
        canDismiss = canDismiss,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "选择或输入目的地城市：",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                popularCities.forEach { presetCity ->
                    val selected = city.trim() == presetCity
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) palette.accentBlue
                                else palette.textPrimary.copy(alpha = if (palette.isDark) 0.12f else 0.06f)
                            )
                            .clickable { city = presetCity }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = presetCity,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) {
                                if (palette.isDark) Color(0xFF0F172A) else Color.White
                            } else palette.textSecondary
                        )
                    }
                }
            }

            GlassPillInput(
                value = city,
                onValueChange = { city = it },
                placeholder = "输入任意城市（如：长沙 / 厦门 / 重庆 / 丽江）",
                palette = palette
            )

            GlassPillInput(
                value = title,
                onValueChange = { title = it },
                placeholder = "行程名称（如：周末广州双人游，留空自动命名）",
                palette = palette
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9))))
                    .clickable {
                        val targetCity = city.trim().ifBlank { "广州" }
                        val targetTitle = title.trim().ifBlank { "${targetCity}同行计划" }
                        onCreate(targetTitle, targetCity)
                    }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("创建并开始规划", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
