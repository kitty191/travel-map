package com.tripmap.app.engine

import androidx.compose.runtime.Immutable
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.Trip
import com.tripmap.app.model.TripStop
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Immutable
data class TravelerSchedule(
    val traveler: Traveler,
    val leg: ComputedLeg?,
    val departMinute: Int,
    val arriveMinute: Int,
    val waitMinutes: Int,
    val isEarliest: Boolean,
    val isLatest: Boolean,
    val isAtOriginMeetPoint: Boolean = false
)

@Immutable
data class StopSchedule(
    val index: Int,
    val stop: TripStop,
    val incomingLeg: ComputedLeg?,
    val arriveMinute: Int,
    val leaveMinute: Int,
    val isTimePending: Boolean = false
)

@Immutable
data class TripScheduleResult(
    val travelerSchedules: List<TravelerSchedule>,
    val stopSchedules: List<StopSchedule>,
    val meetMinute: Int,
    val maxWaitMinutes: Int,
    val earliestTravelerName: String?,
    val latestTravelerName: String?,
    val totalEndMinute: Int,
    val totalSharedDistanceMeters: Int,
    val totalEstimatedCostYuan: Double,
    val perPersonEstimatedCostYuan: Double = totalEstimatedCostYuan,
    val hasPendingLegs: Boolean = false
)

object ScheduleCalculator {

    private data class RawTravelerTiming(
        val traveler: Traveler,
        val leg: ComputedLeg?,
        val departMinute: Int,
        val arriveMinute: Int,
        val isAtOriginMeetPoint: Boolean
    )

    fun calculate(trip: Trip, legsById: Map<String, ComputedLeg>): TripScheduleResult {
        val firstStop = trip.stops.firstOrNull()
        if (firstStop == null) {
            return TripScheduleResult(
                travelerSchedules = emptyList(),
                stopSchedules = emptyList(),
                meetMinute = trip.targetMeetMinuteOfDay,
                maxWaitMinutes = 0,
                earliestTravelerName = null,
                latestTravelerName = null,
                totalEndMinute = trip.targetMeetMinuteOfDay,
                totalSharedDistanceMeters = 0,
                totalEstimatedCostYuan = 0.0,
                perPersonEstimatedCostYuan = 0.0,
                hasPendingLegs = false
            )
        }

        val effectiveBufferMinutes = if (trip.travelers.size <= 1) 0 else trip.bufferMinutes
        val rawTravelers = trip.travelers.map { traveler ->
            val key = trip.approachLegKey(traveler.id, firstStop.id)
            val leg = legsById[key]
            val sameOriginAsMeet = isSameSpot(
                traveler.origin.point,
                traveler.origin.name,
                firstStop.point,
                firstStop.name
            ) || (leg != null && leg.durationSec == 0 && leg.distanceMeters <= 80)

            val durationMin = when {
                sameOriginAsMeet -> 0
                leg != null -> ceil(leg.durationSec / 60.0).toInt().coerceAtLeast(1)
                else -> 25
            }
            when (trip.timeMode) {
                TimeScheduleMode.FORWARD -> {
                    val dep = traveler.departMinuteOfDay
                    val arr = dep + durationMin
                    RawTravelerTiming(traveler, leg, dep, arr, sameOriginAsMeet)
                }
                TimeScheduleMode.BACKWARD -> {
                    val arr = trip.targetMeetMinuteOfDay
                    val dep = if (sameOriginAsMeet) arr else arr - durationMin - effectiveBufferMinutes
                    RawTravelerTiming(traveler, leg, dep, arr, sameOriginAsMeet)
                }
            }
        }

        val meetMinute = when (trip.timeMode) {
            TimeScheduleMode.FORWARD -> rawTravelers.maxOfOrNull { it.arriveMinute } ?: trip.targetMeetMinuteOfDay
            TimeScheduleMode.BACKWARD -> trip.targetMeetMinuteOfDay
        }

        val minArrival = rawTravelers.minOfOrNull { it.arriveMinute } ?: meetMinute
        val maxArrival = rawTravelers.maxOfOrNull { it.arriveMinute } ?: meetMinute

        val travelerSchedules = rawTravelers.map { raw ->
            val wait = (meetMinute - raw.arriveMinute).coerceAtLeast(0)
            TravelerSchedule(
                traveler = raw.traveler,
                leg = raw.leg,
                departMinute = raw.departMinute,
                arriveMinute = raw.arriveMinute,
                waitMinutes = wait,
                isEarliest = rawTravelers.size > 1 && raw.arriveMinute == minArrival && wait > 0,
                isLatest = rawTravelers.size > 1 && raw.arriveMinute == maxArrival && maxArrival > minArrival,
                isAtOriginMeetPoint = raw.isAtOriginMeetPoint
            )
        }

        val travelerCount = trip.travelers.size.coerceAtLeast(1)
        val approachPending = travelerSchedules.any { !it.isAtOriginMeetPoint && it.leg == null }
        var runningStopPending = trip.timeMode == TimeScheduleMode.FORWARD && approachPending
        val stopSchedules = mutableListOf<StopSchedule>()
        var currentArrive = meetMinute
        var totalSharedDist = 0
        var totalGroupCost = travelerSchedules.sumOf { it.leg?.costYuan ?: 0.0 }

        trip.stops.forEachIndexed { idx, stop ->
            val incomingLeg = if (idx == 0) {
                null
            } else {
                val prevStop = trip.stops[idx - 1]
                legsById[trip.sharedLegKey(prevStop.id, stop.id)]
            }

            if (idx > 0) {
                if (incomingLeg == null) {
                    runningStopPending = true
                }
                val travelMin = when {
                    incomingLeg != null && incomingLeg.durationSec == 0 && incomingLeg.distanceMeters <= 80 -> 0
                    incomingLeg != null -> ceil(incomingLeg.durationSec / 60.0).toInt().coerceAtLeast(1)
                    else -> 15
                }
                currentArrive = stopSchedules[idx - 1].leaveMinute + travelMin
                totalSharedDist += incomingLeg?.distanceMeters ?: 0
                totalGroupCost += computeSharedGroupLegCost(incomingLeg, travelerCount)
            }

            val leave = currentArrive + stop.stayMinutes
            stopSchedules.add(
                StopSchedule(
                    index = idx,
                    stop = stop,
                    incomingLeg = incomingLeg,
                    arriveMinute = currentArrive,
                    leaveMinute = leave,
                    isTimePending = runningStopPending
                )
            )
        }

        val hasPendingLegs = approachPending || stopSchedules.drop(1).any { it.incomingLeg == null }

        return TripScheduleResult(
            travelerSchedules = travelerSchedules,
            stopSchedules = stopSchedules,
            meetMinute = meetMinute,
            maxWaitMinutes = travelerSchedules.maxOfOrNull { it.waitMinutes } ?: 0,
            earliestTravelerName = travelerSchedules.firstOrNull { it.isEarliest }?.traveler?.name,
            latestTravelerName = travelerSchedules.firstOrNull { it.isLatest }?.traveler?.name,
            totalEndMinute = stopSchedules.lastOrNull()?.leaveMinute ?: meetMinute,
            totalSharedDistanceMeters = totalSharedDist,
            totalEstimatedCostYuan = totalGroupCost,
            perPersonEstimatedCostYuan = totalGroupCost / travelerCount,
            hasPendingLegs = hasPendingLegs
        )
    }

    private fun computeSharedGroupLegCost(leg: ComputedLeg?, travelerCount: Int): Double {
        if (leg == null || leg.costYuan <= 0.0) return 0.0
        return when (leg.mode) {
            TransportMode.TRANSIT, TransportMode.RIDING -> leg.costYuan * travelerCount
            TransportMode.DRIVING -> leg.costYuan * ceil(travelerCount / 4.0).coerceAtLeast(1.0)
            TransportMode.WALKING -> 0.0
        }
    }

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val dayOffset = Math.floorDiv(minuteOfDay, 1440)
        val normalized = Math.floorMod(minuteOfDay, 1440)
        val h = normalized / 60
        val m = normalized % 60
        val prefix = when {
            dayOffset > 0 -> "+${dayOffset}天 "
            dayOffset == -1 -> "前一天 "
            dayOffset < -1 -> "前${-dayOffset}天 "
            else -> ""
        }
        return String.format(Locale.US, "%s%02d:%02d", prefix, h, m)
    }

    fun formatDurationMinutes(seconds: Int): String {
        if (seconds <= 0) return "原地等候"
        val mins = ceil(seconds / 60.0).toInt().coerceAtLeast(1)
        return if (mins >= 60) {
            val h = mins / 60
            val m = mins % 60
            if (m == 0) "${h}小时" else "${h}小时${m}分"
        } else {
            "${mins}分钟"
        }
    }

    fun formatDistance(meters: Int): String {
        return if (meters >= 1000) {
            String.format(Locale.US, "%.1f km", meters / 1000.0)
        } else {
            "${meters} m"
        }
    }

    /**
     * Safely extracts the first visible grapheme cluster (supporting Emoji surrogate pairs and
     * variation/ZWJ sequences) so avatar circles never display a broken UTF-16 half-surrogate box.
     */
    fun firstGrapheme(text: String, fallback: String = "?"): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return fallback
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(trimmed)
        val end = iterator.next()
        return if (end != BreakIterator.DONE && end > 0) {
            trimmed.substring(0, end)
        } else {
            val cpLen = Character.charCount(trimmed.codePointAt(0))
            trimmed.substring(0, cpLen.coerceAtMost(trimmed.length))
        }
    }

    /**
     * Truncates [text] to at most [maxGraphemes] visible grapheme clusters without splitting Emoji
     * surrogate pairs, appending [ellipsis] when truncated.
     */
    fun takeGraphemes(text: String, maxGraphemes: Int, ellipsis: String = ""): String {
        if (maxGraphemes <= 0 || text.isEmpty()) return ""
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        var count = 0
        var endIdx = iterator.next()
        while (endIdx != BreakIterator.DONE) {
            count++
            if (count == maxGraphemes) {
                return if (endIdx < text.length) text.substring(0, endIdx) + ellipsis else text
            }
            endIdx = iterator.next()
        }
        return text
    }

    internal fun isSameSpot(
        a: LatLngPoint,
        aName: String,
        b: LatLngPoint,
        bName: String
    ): Boolean {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val h = sinLat * sinLat +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sinLng * sinLng
        val meters = 2.0 * 6_371_000.0 * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
        if (meters <= 80.0) return true
        return aName.trim().isNotEmpty() && aName.trim() == bName.trim() && meters <= 220.0
    }
}
