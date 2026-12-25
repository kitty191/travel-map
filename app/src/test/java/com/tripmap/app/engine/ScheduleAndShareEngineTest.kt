package com.tripmap.app.engine

import com.tripmap.app.data.GuangzhouDemoData
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.LegType
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.navigation.TripMapImageExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream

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
    fun groupCostAccountsForPerPersonTransitAndSharedTaxi() {
        val trip = GuangzhouDemoData.createDefaultGuangzhouTrip() // 3 travelers, 4 stops
        val s = trip.stops
        val legs = mapOf(
            // Approach legs: 4 + 20 + 2 = 26 yuan
            trip.approachLegKey(trip.travelers[0].id, s[0].id) to fakeLeg("a1", LegType.APPROACH, 1200, TransportMode.TRANSIT, 4.0),
            trip.approachLegKey(trip.travelers[1].id, s[0].id) to fakeLeg("a2", LegType.APPROACH, 1200, TransportMode.DRIVING, 20.0),
            trip.approachLegKey(trip.travelers[2].id, s[0].id) to fakeLeg("a3", LegType.APPROACH, 1200, TransportMode.RIDING, 2.0),
            // Shared legs: driving (1 car = 18), walking (0), transit (3 * 5 = 15) => 33 yuan
            trip.sharedLegKey(s[0].id, s[1].id) to fakeLeg("s1", LegType.SHARED, 600, TransportMode.DRIVING, 18.0),
            trip.sharedLegKey(s[1].id, s[2].id) to fakeLeg("s2", LegType.SHARED, 600, TransportMode.WALKING, 0.0),
            trip.sharedLegKey(s[2].id, s[3].id) to fakeLeg("s3", LegType.SHARED, 900, TransportMode.TRANSIT, 5.0)
        )

        val result = ScheduleCalculator.calculate(trip, legs)
        assertFalse(result.hasPendingLegs)
        assertEquals(59.0, result.totalEstimatedCostYuan, 0.01)
        assertEquals(59.0 / 3.0, result.perPersonEstimatedCostYuan, 0.01)
    }

    @Test
    fun emptyStopsAndMultiDayFormattingWorkCleanly() {
        val emptyTrip = GuangzhouDemoData.createDefaultGuangzhouTrip().copy(stops = emptyList())
        val res = ScheduleCalculator.calculate(emptyTrip, emptyMap())
        assertTrue(res.stopSchedules.isEmpty())
        assertTrue(res.travelerSchedules.isEmpty())

        assertEquals("00:00", ScheduleCalculator.formatMinuteOfDay(0))
        assertEquals("10:30", ScheduleCalculator.formatMinuteOfDay(10 * 60 + 30))
        assertEquals("+1天 00:15", ScheduleCalculator.formatMinuteOfDay(24 * 60 + 15))
        assertEquals("+2天 01:30", ScheduleCalculator.formatMinuteOfDay(2 * 1440 + 90))
        assertEquals("+3天 00:05", ScheduleCalculator.formatMinuteOfDay(3 * 1440 + 5))
        assertEquals("前一天 23:45", ScheduleCalculator.formatMinuteOfDay(-15))
        assertEquals("前一天 00:00", ScheduleCalculator.formatMinuteOfDay(-1440))
        assertEquals("前2天 23:59", ScheduleCalculator.formatMinuteOfDay(-1441))
        assertEquals("前3天 23:30", ScheduleCalculator.formatMinuteOfDay(-2 * 1440 - 30))
        assertEquals("3.2 km", ScheduleCalculator.formatDistance(3200))
    }

    @Test
    fun shareCodeRoundTripPreservesTripContentAndSelectedOptions() {
        val trip = GuangzhouDemoData.createDefaultGuangzhouTrip().copy(
            selectedOptionIndices = mapOf("stop_shamian->stop_canton_tower" to 1)
        )
        val code = TripShareCodec.encode(trip)
        assertTrue(code.startsWith("TRIP1://"))

        val decoded = TripShareCodec.decode(code).getOrThrow()
        assertEquals(trip.city, decoded.city)
        assertEquals(trip.travelers.size, decoded.travelers.size)
        assertEquals(trip.stops.size, decoded.stops.size)
        assertEquals(trip.targetMeetMinuteOfDay, decoded.targetMeetMinuteOfDay)
        assertEquals(1, decoded.selectedOptionIndices["stop_shamian->stop_canton_tower"])
    }

    @Test
    fun shareCodeExtractsFromNoisyWeChatMessageWithPunctuationAndLineWraps() {
        val trip = GuangzhouDemoData.createDefaultGuangzhouTrip()
        val code = TripShareCodec.encode(trip)

        // Case 1: embedded with Chinese punctuation directly attached at end
        val noisy = "周末行程我排好了，复制下面口令打开TripMap：\n${code}，大家看看时间合适不！"
        val decoded1 = TripShareCodec.decode(noisy).getOrThrow()
        assertEquals(trip.stops.size, decoded1.stops.size)

        // Case 2: line-wrapped token
        val half = code.length / 2
        val wrapped = "行程口令：\n${code.substring(0, half)}\n${code.substring(half)}  快看"
        val decoded2 = TripShareCodec.decode(wrapped).getOrThrow()
        assertEquals(trip.travelers.size, decoded2.travelers.size)
    }

    @Test
    fun shareCodecRejectsZipBombAndInvalidTrips() {
        // Construct a highly compressible 400KB payload (exceeds 256KB limit)
        val oversizedJson = "{\"padding\":\"" + "A".repeat(400_000) + "\"}"
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(oversizedJson.toByteArray(Charsets.UTF_8)) }
        val bombToken = "TRIP1://" + Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray())
        assertTrue(TripShareCodec.decode(bombToken).isFailure)

        // Reject invalid coordinates
        val badTrip = GuangzhouDemoData.createDefaultGuangzhouTrip().let { t ->
            t.copy(stops = listOf(t.stops.first().copy(point = LatLngPoint(999.0, 113.2))))
        }
        val badCode = TripShareCodec.encode(badTrip)
        assertTrue(TripShareCodec.decode(badCode).isFailure)

        // Reject empty stops & verify canEncode precondition matches decode validation
        val emptyStopTrip = GuangzhouDemoData.createDefaultGuangzhouTrip().copy(stops = emptyList())
        assertFalse(TripShareCodec.canEncode(emptyStopTrip))
        assertTrue(TripShareCodec.decode(TripShareCodec.encode(emptyStopTrip)).isFailure)

        val emptyTravelerTrip = GuangzhouDemoData.createDefaultGuangzhouTrip().copy(travelers = emptyList())
        assertFalse(TripShareCodec.canEncode(emptyTravelerTrip))
        assertTrue(TripShareCodec.decode(TripShareCodec.encode(emptyTravelerTrip)).isFailure)

        assertTrue(TripShareCodec.canEncode(GuangzhouDemoData.createDefaultGuangzhouTrip()))
    }

    @Test
    fun shareableRouteMapChainContainsOrderedStopsWithZeroTimestamps() {
        val trip = GuangzhouDemoData.createDefaultGuangzhouTrip()
        val chain = TripMapImageExporter.buildRouteChainText(trip)
        assertTrue(chain.contains("① ${trip.stops[0].name}"))
        assertTrue(chain.contains("② ${trip.stops[1].name}"))
        assertTrue(chain.contains("→"))
        assertFalse("Route map legend must not contain clock timestamps", chain.contains(":"))
        assertFalse("Route map legend must not contain minute durations", chain.contains("分钟"))
        assertFalse("Route map legend must not contain hour durations", chain.contains("小时"))
    }

    @Test
    fun labelCollisionPlacerSeparatesNearbyStopsInsideBounds() {
        val bounds = TripMapImageExporter.Box2D(left = 16f, top = 16f, right = 940f, bottom = 844f)
        val anchors = listOf(
            420f to 410f,
            432f to 418f,
            426f to 424f
        )
        val occupied = mutableListOf<TripMapImageExporter.Box2D>()
        anchors.forEach { (ax, ay) ->
            occupied.add(TripMapImageExporter.Box2D(ax - 15f, ay - 15f, ax + 15f, ay + 15f))
        }
        val placedLabels = mutableListOf<TripMapImageExporter.Box2D>()
        anchors.forEach { (ax, ay) ->
            val box = TripMapImageExporter.findBestNonOverlappingBox(
                anchorX = ax,
                anchorY = ay,
                width = 180f,
                height = 48f,
                bounds = bounds,
                occupied = occupied,
                gap = 20f,
                pad = 8f
            )
            assertTrue("Label left out of bounds: $box", box.left >= bounds.left - 0.01f)
            assertTrue("Label top out of bounds: $box", box.top >= bounds.top - 0.01f)
            assertTrue("Label right out of bounds: $box", box.right <= bounds.right + 0.01f)
            assertTrue("Label bottom out of bounds: $box", box.bottom <= bounds.bottom + 0.01f)
            placedLabels.add(box)
            occupied.add(box)
        }
        for (i in placedLabels.indices) {
            for (j in i + 1 until placedLabels.size) {
                val overlap = TripMapImageExporter.overlapArea(placedLabels[i], placedLabels[j])
                assertEquals(
                    "Nearby stop labels $i and $j must not overlap: ${placedLabels[i]} vs ${placedLabels[j]}",
                    0f,
                    overlap,
                    0.01f
                )
            }
        }
    }

    @Test
    fun firstGraphemeAndShareCodecOrphanPruningWorkSafely() {
        assertEquals("😎", ScheduleCalculator.firstGrapheme("😎阿杰"))
        assertEquals("🐱", ScheduleCalculator.firstGrapheme("  🐱小美 "))
        assertEquals("张", ScheduleCalculator.firstGrapheme("张三"))
        assertEquals("?", ScheduleCalculator.firstGrapheme("   "))
        assertEquals("😎阿杰…", ScheduleCalculator.takeGraphemes("😎阿杰去广州", 3, "…"))
        assertEquals("陈家祠", ScheduleCalculator.takeGraphemes("陈家祠", 5, "…"))

        val base = GuangzhouDemoData.createDefaultGuangzhouTrip()
        val validShared = base.sharedLegKey(base.stops[0].id, base.stops[1].id)
        val validApproach = base.approachLegKey(base.travelers[0].id, base.stops[0].id)
        val dirtyTrip = base.copy(
            sharedLegModes = base.sharedLegModes + ("orphan_a->orphan_b" to TransportMode.DRIVING),
            selectedOptionIndices = mapOf(
                validShared to 1,
                validApproach to 1,
                "approach:deleted_trav->${base.stops[0].id}" to 2,
                "orphan_a->orphan_b" to 0
            )
        )
        val decoded = TripShareCodec.decode(TripShareCodec.encode(dirtyTrip)).getOrThrow()
        assertFalse(decoded.sharedLegModes.containsKey("orphan_a->orphan_b"))
        assertTrue(decoded.sharedLegModes.containsKey(validShared))
        assertEquals(setOf(validShared, validApproach), decoded.selectedOptionIndices.keys)
    }

    @Test
    fun soloBackwardTripOmitsGroupBufferAndPropagatesPendingTimes() {
        val base = GuangzhouDemoData.createDefaultGuangzhouTrip()
        val soloTrip = base.copy(
            travelers = listOf(base.travelers.first()),
            timeMode = TimeScheduleMode.BACKWARD,
            targetMeetMinuteOfDay = 10 * 60 + 30,
            bufferMinutes = 10
        )
        val s = soloTrip.stops
        // Approach leg = 30m, Stop 0->1 leg MISSING, Stop 1->2 leg present
        val partialLegs = mapOf(
            soloTrip.approachLegKey(soloTrip.travelers[0].id, s[0].id) to fakeLeg("a1", LegType.APPROACH, 30 * 60),
            soloTrip.sharedLegKey(s[1].id, s[2].id) to fakeLeg("s2", LegType.SHARED, 15 * 60)
        )

        val backwardRes = ScheduleCalculator.calculate(soloTrip, partialLegs)
        // Solo backward trip must NOT subtract group buffer (10:30 - 30m = 10:00, not 09:50)
        assertEquals(10 * 60, backwardRes.travelerSchedules[0].departMinute)
        // Stop 0 time is known (user target 10:30), Stop 1 is pending, and Stop 2 inherits pending!
        assertFalse(backwardRes.stopSchedules[0].isTimePending)
        assertTrue(backwardRes.stopSchedules[1].isTimePending)
        assertTrue(backwardRes.stopSchedules[2].isTimePending)

        // Forward mode with missing approach leg marks Stop 0 AND all downstream stops pending
        val forwardPendingRes = ScheduleCalculator.calculate(
            soloTrip.copy(timeMode = TimeScheduleMode.FORWARD),
            emptyMap()
        )
        assertTrue(forwardPendingRes.stopSchedules.all { it.isTimePending })
    }

    private fun fakeLeg(
        id: String,
        type: LegType,
        durationSec: Int,
        mode: TransportMode = TransportMode.TRANSIT,
        costYuan: Double = 4.0
    ): ComputedLeg {
        val pt = GuangzhouDemoData.guangzhouPoiPresets.first().point
        return ComputedLeg(
            id = id,
            legType = type,
            fromName = "A",
            fromPoint = pt,
            toName = "B",
            toPoint = pt,
            mode = mode,
            durationSec = durationSec,
            distanceMeters = 5000,
            costYuan = costYuan,
            summary = "test",
            polyline = listOf(pt, pt),
            steps = emptyList()
        )
    }
}
