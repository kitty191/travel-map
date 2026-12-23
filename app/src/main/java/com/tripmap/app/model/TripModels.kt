package com.tripmap.app.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class LatLngPoint(
    val lat: Double,
    val lng: Double
)

@Serializable
enum class TransportMode(
    val label: String,
    val shortLabel: String,
    val amapSchemeType: Int,
    val amapWebMode: String
) {
    TRANSIT("公交地铁", "地铁", 1, "bus"),
    DRIVING("驾车打车", "打车", 0, "car"),
    WALKING("步行", "步行", 2, "walk"),
    RIDING("骑行", "骑行", 3, "ride")
}

@Serializable
enum class TimeScheduleMode(val label: String) {
    FORWARD("各自出发"),
    BACKWARD("约定会合")
}

@Serializable
enum class LegType {
    APPROACH,
    SHARED
}

@Immutable
@Serializable
data class PoiPlace(
    val id: String,
    val name: String,
    val address: String,
    val point: LatLngPoint
)

@Immutable
@Serializable
data class Traveler(
    val id: String,
    val name: String,
    val colorHex: Long,
    val origin: PoiPlace,
    val mode: TransportMode = TransportMode.TRANSIT,
    val departMinuteOfDay: Int = 9 * 60 + 30
)

@Immutable
@Serializable
data class TripStop(
    val id: String,
    val name: String,
    val address: String,
    val point: LatLngPoint,
    val stayMinutes: Int = 90,
    val note: String = ""
)

@Immutable
@Serializable
data class RouteStep(
    val instruction: String,
    val modeHint: String = "",
    val distanceMeters: Int = 0,
    val durationSec: Int = 0
)

@Immutable
@Serializable
data class TransitPlanOption(
    val label: String,
    val summary: String,
    val durationSec: Int,
    val distanceMeters: Int,
    val walkingMeters: Int,
    val costYuan: Double,
    val polyline: List<LatLngPoint>,
    val steps: List<RouteStep>
)

@Immutable
@Serializable
data class ComputedLeg(
    val id: String,
    val legType: LegType,
    val travelerId: String? = null,
    val fromName: String,
    val fromPoint: LatLngPoint,
    val toName: String,
    val toPoint: LatLngPoint,
    val mode: TransportMode,
    val durationSec: Int,
    val distanceMeters: Int,
    val costYuan: Double,
    val summary: String,
    val polyline: List<LatLngPoint>,
    val steps: List<RouteStep>,
    val transitOptions: List<TransitPlanOption> = emptyList(),
    val selectedOptionIndex: Int = 0,
    val isLiveAmapData: Boolean = false
)

@Immutable
@Serializable
data class Trip(
    val id: String,
    val title: String,
    val city: String = "广州",
    val timeMode: TimeScheduleMode = TimeScheduleMode.BACKWARD,
    val targetMeetMinuteOfDay: Int = 10 * 60 + 30,
    val bufferMinutes: Int = 5,
    val travelers: List<Traveler>,
    val stops: List<TripStop>,
    val sharedLegModes: Map<String, TransportMode> = emptyMap(),
    val selectedOptionIndices: Map<String, Int> = emptyMap()
) {
    fun sharedLegKey(fromStopId: String, toStopId: String): String = "$fromStopId->$toStopId"

    fun approachLegKey(travelerId: String, firstStopId: String): String = "approach:$travelerId->$firstStopId"
}

val TravelerColorPalette = listOf(
    0xFFFF5A5F, // Coral Red
    0xFF2563EB, // Cobalt Blue
    0xFF10B981, // Emerald Green
    0xFFF59E0B, // Amber Orange
    0xFF8B5CF6, // Vivid Violet
    0xFF06B6D4  // Cyan Teal
)
