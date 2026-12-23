package com.tripmap.app.engine

import androidx.compose.runtime.Immutable
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.Trip
import com.tripmap.app.model.TripStop
import java.util.Locale
import kotlin.math.ceil

@Immutable
data class TravelerSchedule(
    val traveler: Traveler,
    val leg: ComputedLeg?,
    val departMinute: Int,
    val arriveMinute: Int,
    val waitMinutes: Int,
    val isEarliest: Boolean,
    val isLatest: Boolean
)

@Immutable
data class StopSchedule(
    val index: Int,
    val stop: TripStop,
    val incomingLeg: ComputedLeg?,
    val arriveMinute: Int,
    val leaveMinute: Int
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

        val rawTravelers = trip.travelers.map { traveler ->
            val key = trip.approachLegKey(traveler.id, firstStop.id)
            val leg = legsById[key]
            val durationMin = leg?.let { ceil(it.durationSec / 60.0).toInt().coerceAtLeast(1) } ?: 25
            when (trip.timeMode) {
                TimeScheduleMode.FORWARD -> {
                    val dep = traveler.departMinuteOfDay
                    val arr = dep + durationMin
                    Triple(traveler, leg, dep to arr)
                }
                TimeScheduleMode.BACKWARD -> {
                    val arr = trip.targetMeetMinuteOfDay
                    val dep = arr - durationMin - trip.bufferMinutes
                    Triple(traveler, leg, dep to arr)
                }
            }
        }

        val meetMinute = when (trip.timeMode) {
            TimeScheduleMode.FORWARD -> rawTravelers.maxOfOrNull { it.third.second } ?: trip.targetMeetMinuteOfDay
            TimeScheduleMode.BACKWARD -> trip.targetMeetMinuteOfDay
        }

        val minArrival = rawTravelers.minOfOrNull { it.third.second } ?: meetMinute
        val maxArrival = rawTravelers.maxOfOrNull { it.third.second } ?: meetMinute

        val travelerSchedules = rawTravelers.map { (traveler, leg, times) ->
            val (dep, arr) = times
            val wait = (meetMinute - arr).coerceAtLeast(0)
            TravelerSchedule(
                traveler = traveler,
                leg = leg,
                departMinute = dep,
                arriveMinute = arr,
                waitMinutes = wait,
                isEarliest = rawTravelers.size > 1 && arr == minArrival && wait > 0,
                isLatest = rawTravelers.size > 1 && arr == maxArrival && maxArrival > minArrival
            )
        }

        val travelerCount = trip.travelers.size.coerceAtLeast(1)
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
                val travelMin = incomingLeg?.let { ceil(it.durationSec / 60.0).toInt().coerceAtLeast(1) } ?: 15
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
                    leaveMinute = leave
                )
            )
        }

        val hasPendingLegs = travelerSchedules.any { it.leg == null } ||
            stopSchedules.drop(1).any { it.incomingLeg == null }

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
}
