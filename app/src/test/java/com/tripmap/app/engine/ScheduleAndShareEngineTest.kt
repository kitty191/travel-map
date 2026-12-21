package com.tripmap.app.engine

import com.tripmap.app.data.GuangzhouDemoData
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LegType
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleAndShareEngineTest {

    @Test
    fun backwardModeCalculatesLatestDepartureWithBuffer() {
        val trip = GuangzhouDemoData.createDefaultGuangzhouTrip().copy(
            timeMode = TimeScheduleMode.BACKWARD,
            targetMeetMinuteOfDay = 10 * 60 + 30, // 10:30
            bufferMinutes = 5
        )
        val firstStop = trip.stops.first()
        val legs = mapOf(
            trip.approachLegKey(trip.travelers[0].id, firstStop.id) to fakeLeg(
                trip.approachLegKey(trip.travelers[0].id, firstStop.id),
                LegType.APPROACH,
                durationSec = 45 * 60
            ),
            trip.approachLegKey(trip.travelers[1].id, firstStop.id) to fakeLeg(
                trip.approachLegKey(trip.travelers[1].id, firstStop.id),
                LegType.APPROACH,
                durationSec = 30 * 60
            ),
            trip.approachLegKey(trip.travelers[2].id, firstStop.id) to fakeLeg(
                trip.approachLegKey(trip.travelers[2].id, firstStop.id),
                LegType.APPROACH,
                durationSec = 20 * 60
            )
        )

        val result = ScheduleCalculator.calculate(trip, legs)
        assertEquals(10 * 60 + 30, result.meetMinute)
        assertEquals(9 * 60 + 40, result.travelerSchedules[0].departMinute) // 10:30 - 45 - 5 = 09:40
        assertEquals(9 * 60 + 55, result.travelerSchedules[1].departMinute) // 10:30 - 30 - 5 = 09:55
        assertEquals(10 * 60 + 5, result.travelerSchedules[2].departMinute) // 10:30 - 20 - 5 = 10:05
        assertEquals(0, result.maxWaitMinutes)
    }

    @Test
    fun forwardModeComputesMaxArrivalMeetingAndWaitingMinutes() {
        val base = GuangzhouDemoData.createDefaultGuangzhouTrip()
        val trip = base.copy(
            timeMode = TimeScheduleMode.FORWARD,
            travelers = listOf(
                base.travelers[0].copy(departMinuteOfDay = 9 * 60),     // +40m => 09:40
                base.travelers[1].copy(departMinuteOfDay = 9 * 60 + 20) // +45m => 10:05
            )
        )
        val firstStop = trip.stops.first()
        val legs = mapOf(
            trip.approachLegKey(trip.travelers[0].id, firstStop.id) to fakeLeg("a", LegType.APPROACH, 40 * 60),
            trip.approachLegKey(trip.travelers[1].id, firstStop.id) to fakeLeg("b", LegType.APPROACH, 45 * 60)
        )

        val result = ScheduleCalculator.calculate(trip, legs)
        assertEquals(10 * 60 + 5, result.meetMinute)
        assertEquals(25, result.maxWaitMinutes)
        assertEquals(25, result.travelerSchedules[0].waitMinutes)
        assertEquals(0, result.travelerSchedules[1].waitMinutes)
    }

    @Test
    fun shareCodeRoundTripPreservesTripContent() {
        val trip = GuangzhouDemoData.createDefaultGuangzhouTrip()
        val code = TripShareCodec.encode(trip)
        assertTrue(code.startsWith("TRIP1://"))

        val decoded = TripShareCodec.decode(code).getOrThrow()
        assertEquals(trip.city, decoded.city)
        assertEquals(trip.travelers.size, decoded.travelers.size)
        assertEquals(trip.stops.size, decoded.stops.size)
        assertEquals(trip.targetMeetMinuteOfDay, decoded.targetMeetMinuteOfDay)
    }

    private fun fakeLeg(id: String, type: LegType, durationSec: Int): ComputedLeg {
        val pt = GuangzhouDemoData.guangzhouPoiPresets.first().point
        return ComputedLeg(
            id = id,
            legType = type,
            fromName = "A",
            fromPoint = pt,
            toName = "B",
            toPoint = pt,
            mode = TransportMode.TRANSIT,
            durationSec = durationSec,
            distanceMeters = 5000,
            costYuan = 4.0,
            summary = "test",
            polyline = listOf(pt, pt),
            steps = emptyList()
        )
    }
}
