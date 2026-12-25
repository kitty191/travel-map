package com.tripmap.app.ui

import com.tripmap.app.data.AmapWebServiceClient
import com.tripmap.app.data.GuangzhouDemoData
import com.tripmap.app.data.LocalAppState
import com.tripmap.app.data.LocalTripRepository
import com.tripmap.app.data.PoiSearchResult
import com.tripmap.app.data.RouteFetchResult
import com.tripmap.app.data.RoutingClient
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.LegType
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.RouteStep
import com.tripmap.app.model.TransitPlanOption
import com.tripmap.app.model.TransportMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

class TripViewModelTest {

    private class FakeRoutingClient : RoutingClient {
        var forcedErrorMessage: String? = null
        var isLiveResponse: Boolean = true
        var gateForCity: Pair<String, CompletableDeferred<Unit>>? = null
        val computeCallCount = AtomicInteger(0)

        override suspend fun computeLeg(
            legId: String,
            legType: LegType,
            travelerId: String?,
            fromName: String,
            fromPoint: LatLngPoint,
            toName: String,
            toPoint: LatLngPoint,
            mode: TransportMode,
            city: String,
            webServiceKey: String,
            forceRefresh: Boolean
        ): RouteFetchResult {
            computeCallCount.incrementAndGet()
            gateForCity?.let { (gatedCity, gate) ->
                if (city == gatedCity) {
                    gate.await()
                }
            }

            val err = if (webServiceKey.isNotBlank()) forcedErrorMessage else null
            val live = webServiceKey.isNotBlank() && err == null && isLiveResponse

            val opt0 = TransitPlanOption(
                label = "推荐方案",
                summary = "地铁1号线",
                durationSec = 1800,
                distanceMeters = 8000,
                walkingMeters = 450,
                costYuan = 4.0,
                polyline = listOf(fromPoint, toPoint),
                steps = listOf(RouteStep("乘坐地铁1号线", "地铁", 8000, 1800))
            )
            val opt1 = TransitPlanOption(
                label = "少步行",
                summary = "101路 / 105路",
                durationSec = 2400,
                distanceMeters = 8600,
                walkingMeters = 160,
                costYuan = 2.0,
                polyline = listOf(fromPoint, toPoint),
                steps = listOf(RouteStep("乘坐 101路 / 105路", "公交", 8600, 2400))
            )

            val leg = ComputedLeg(
                id = legId,
                legType = legType,
                travelerId = travelerId,
                fromName = fromName,
                fromPoint = fromPoint,
                toName = toName,
                toPoint = toPoint,
                mode = mode,
                durationSec = opt0.durationSec,
                distanceMeters = opt0.distanceMeters,
                costYuan = if (mode == TransportMode.DRIVING) 22.0 else opt0.costYuan,
                summary = if (mode == TransportMode.TRANSIT) opt0.summary else "推荐路线",
                polyline = listOf(fromPoint, toPoint),
                steps = opt0.steps,
                transitOptions = if (mode == TransportMode.TRANSIT) listOf(opt0, opt1) else emptyList(),
                selectedOptionIndex = 0,
                isLiveAmapData = live
            )
            return RouteFetchResult(leg = leg, liveErrorMessage = err)
        }

        override suspend fun searchPoi(
            keyword: String,
            city: String,
            webServiceKey: String
        ): PoiSearchResult {
            val matches = GuangzhouDemoData.presetsForCity(city).filter {
                it.name.contains(keyword, ignoreCase = true)
            }
            return PoiSearchResult(places = matches, liveErrorMessage = forcedErrorMessage)
        }
    }

    private fun createTestViewModel(
        repo: LocalTripRepository,
        fakeClient: RoutingClient
    ): TripViewModel {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        return TripViewModel(
            repository = repo,
            routingClient = fakeClient,
            ioDispatcher = Dispatchers.Unconfined,
            customScope = scope,
            poiDebounceMs = 0L
        )
    }

    @Test
    fun amapError10009SurfacesSingleChineseBannerAndMarksLegsDegraded() {
        val tmpDir = Files.createTempDirectory("vm_test_10009").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "wrong_android_platform_key")
            val fakeClient = FakeRoutingClient().apply {
                forcedErrorMessage = AmapWebServiceClient.mapAmapErrorMessage("10009", "USERKEY_PLAT_NOMATCH")
                isLiveResponse = false
            }

            val vm = createTestViewModel(repo, fakeClient)
            val state = vm.uiState.value

            assertEquals("高德 Key 平台不匹配，请填写「Web服务」类型 Key", state.statusBanner)
            assertEquals("高德 Key 平台不匹配，请填写「Web服务」类型 Key", state.lastRoutingError)
            assertTrue(state.legsById.isNotEmpty())
            assertTrue(state.legsById.values.all { !it.isLiveAmapData })

            vm.onCleared()
            assertTrue(repo.isClosedForTest())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun removeAllStopsAllowsEmptyListAndUpdateFirstStopTriggersIncrementalRecompute() {
        val tmpDir = Files.createTempDirectory("vm_test_stops").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val fakeClient = FakeRoutingClient()
            val vm = createTestViewModel(repo, fakeClient)

            // Delete ALL stops down to empty list (no single-stop dead-end)
            val initialIds = vm.uiState.value.activeTrip.stops.map { it.id }
            assertEquals(4, initialIds.size)
            initialIds.forEach { vm.removeStop(it) }

            assertTrue(vm.uiState.value.activeTrip.stops.isEmpty())
            assertTrue(vm.uiState.value.legsById.isEmpty())
            assertTrue(vm.uiState.value.schedule.stopSchedules.isEmpty())

            // Re-add 2 stops
            val presetA = GuangzhouDemoData.guangzhouPoiPresets[0] // 陈家祠
            val presetB = GuangzhouDemoData.guangzhouPoiPresets[1] // 永庆坊
            val presetReplacement = GuangzhouDemoData.guangzhouPoiPresets[3] // 广州塔
            vm.addStop(presetA, stayMinutes = 60)
            vm.addStop(presetB, stayMinutes = 90)
            assertEquals(2, vm.uiState.value.activeTrip.stops.size)

            val firstStopId = vm.uiState.value.activeTrip.stops.first().id
            val firstTravelerId = vm.uiState.value.activeTrip.travelers.first().id
            val approachKey = vm.uiState.value.activeTrip.approachLegKey(firstTravelerId, firstStopId)
            vm.selectTransitOption(approachKey, 1)
            assertEquals(1, vm.uiState.value.activeTrip.selectedOptionIndices[approachKey])

            // Note-only & stayMinutes-only edit must NOT trigger network recomputation
            val callsBeforeNoteEdit = fakeClient.computeCallCount.get()
            vm.updateStop(
                stopId = firstStopId,
                newPlace = PoiPlace(firstStopId, presetA.name, presetA.address, presetA.point),
                note = "地铁D口集合",
                stayMinutes = 75
            )
            assertEquals(callsBeforeNoteEdit, fakeClient.computeCallCount.get())
            assertEquals("地铁D口集合", vm.uiState.value.activeTrip.stops.first().note)
            assertEquals(75, vm.uiState.value.activeTrip.stops.first().stayMinutes)

            // Replacing Stop 1 location must prune stale selectedOptionIndices and trigger recomputation
            vm.updateStop(
                stopId = firstStopId,
                newPlace = presetReplacement,
                note = "改到广州塔集合",
                stayMinutes = 120
            )
            assertTrue(fakeClient.computeCallCount.get() > callsBeforeNoteEdit)
            assertEquals("广州塔", vm.uiState.value.activeTrip.stops.first().name)
            assertNull(vm.uiState.value.activeTrip.selectedOptionIndices[approachKey])
            assertEquals("广州塔", vm.uiState.value.legsById[approachKey]?.toName)

            vm.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun transitOptionSelectionPersistsAcrossColdReloadAndRecompute() {
        val tmpDir = Files.createTempDirectory("vm_test_transit_opt").toFile()
        try {
            val repo1 = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val fakeClient = FakeRoutingClient()
            val vm1 = createTestViewModel(repo1, fakeClient)

            val trip = vm1.uiState.value.activeTrip
            val sharedTransitKey = trip.sharedLegKey(trip.stops[2].id, trip.stops[3].id)
            assertEquals(0, vm1.uiState.value.legsById[sharedTransitKey]?.selectedOptionIndex)

            // Switch to option 1 ("少步行", 2400s)
            vm1.selectTransitOption(sharedTransitKey, 1)
            assertEquals(1, vm1.uiState.value.legsById[sharedTransitKey]?.selectedOptionIndex)
            assertEquals(2400, vm1.uiState.value.legsById[sharedTransitKey]?.durationSec)
            assertEquals("101路 / 105路", vm1.uiState.value.legsById[sharedTransitKey]?.summary)

            // Toggle dark map as well and flush to disk
            vm1.toggleDarkMap()
            repo1.awaitPendingWritesForTest()
            vm1.onCleared()

            // Simulate app restart with a brand-new Repository & ViewModel
            val repo2 = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val vm2 = createTestViewModel(repo2, FakeRoutingClient())

            assertTrue(vm2.uiState.value.isDarkMap)
            assertEquals(1, vm2.uiState.value.activeTrip.selectedOptionIndices[sharedTransitKey])
            assertEquals(1, vm2.uiState.value.legsById[sharedTransitKey]?.selectedOptionIndex)
            assertEquals(2400, vm2.uiState.value.legsById[sharedTransitKey]?.durationSec)

            vm2.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun rapidTripSwitchDiscardsStaleInFlightRoutingResults() = runBlocking {
        val tmpDir = Files.createTempDirectory("vm_test_race").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val gzGate = CompletableDeferred<Unit>()
            val fakeClient = FakeRoutingClient().apply {
                gateForCity = "广州" to gzGate
            }

            // Cold start begins routing Guangzhou trip, suspended on gzGate
            val vm = createTestViewModel(repo, fakeClient)
            assertEquals("广州", vm.uiState.value.activeTrip.city)
            assertTrue(vm.uiState.value.isRouting)

            // User rapidly creates and switches to a Shenzhen trip (blank trip cancels Guangzhou routing immediately)
            vm.createNewTrip("深圳快闪", "深圳")
            val szTripId = vm.uiState.value.activeTrip.id
            assertEquals("深圳", vm.uiState.value.activeTrip.city)
            assertFalse(vm.uiState.value.isRouting)

            // Add Shenzhen traveler + stop -> completes immediately without waiting on gzGate
            val szPresets = GuangzhouDemoData.presetsForCity("深圳")
            vm.addOrUpdateTraveler(null, "阿杰", szPresets[0], TransportMode.TRANSIT, 0xFF2563EB, 9 * 60 + 30)
            vm.addStop(szPresets[2], stayMinutes = 90)
            assertFalse(vm.uiState.value.isRouting)
            assertTrue(vm.uiState.value.legsById.isNotEmpty())

            // Release the old Guangzhou gate with an injected error; stale batch must be ignored
            fakeClient.forcedErrorMessage = "STALE_GZ_ERROR"
            gzGate.complete(Unit)

            assertEquals(szTripId, vm.uiState.value.activeTrip.id)
            assertNull(vm.uiState.value.lastRoutingError)
            assertFalse(vm.uiState.value.legsById.keys.any { it.contains("stop_chenjiaci") })

            vm.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private class PausableDispatcher : CoroutineDispatcher() {
        private val queue = ConcurrentLinkedQueue<Runnable>()
        @Volatile
        private var passthrough = false

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (passthrough) {
                block.run()
            } else {
                queue.add(block)
            }
        }

        fun releaseAndDrainAll() {
            passthrough = true
            while (true) {
                val next = queue.poll() ?: break
                next.run()
            }
        }
    }

    @Test
    fun blankPoiSearchSynchronouslyResetsToCityPresets() {
        val tmpDir = Files.createTempDirectory("vm_test_poi_sync").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val vm = createTestViewModel(repo, FakeRoutingClient())

            vm.searchPoi("完全不存在的地点XYZ")
            assertTrue(vm.uiState.value.poiResults.isEmpty())

            // Blank search must synchronously restore city presets without coroutine race
            vm.searchPoi("")
            assertEquals(GuangzhouDemoData.guangzhouPoiPresets, vm.uiState.value.poiResults)
            assertFalse(vm.uiState.value.isSearchingPoi)

            vm.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun earlyMutationBeforeColdStartCompletesPreservesSavedTripsAndKeyOnDisk() {
        val tmpDir = Files.createTempDirectory("vm_test_cold_start_race").toFile()
        try {
            // 1. Pre-populate disk with 2 custom trips + custom Web Service Key
            val tripGz = GuangzhouDemoData.createDefaultGuangzhouTrip().copy(
                id = "trip_saved_gz",
                title = "广州早茶慢游"
            )
            val tripSz = GuangzhouDemoData.createStarterTrip("深圳海湾周末", "深圳").copy(
                id = "trip_saved_sz"
            )
            val seedRepo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            seedRepo.saveAppState(
                LocalAppState(
                    trips = listOf(tripGz, tripSz),
                    activeTripId = tripSz.id,
                    customWebServiceKey = "persisted_user_web_key_999",
                    isDarkMap = false
                )
            )
            seedRepo.awaitPendingWritesForTest()
            seedRepo.close()

            // 2. Start ViewModel with loadInitialStateAsync() suspended on PausableDispatcher
            val pausedIo = PausableDispatcher()
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val fakeClient = FakeRoutingClient()
            val vm = TripViewModel(
                repository = repo,
                routingClient = fakeClient,
                ioDispatcher = pausedIo,
                customScope = scope,
                poiDebounceMs = 0L
            )

            // 3. User clicks toggleDarkMap() BEFORE cold-start disk read finishes
            vm.toggleDarkMap()
            assertTrue(vm.uiState.value.isDarkMap)
            repo.awaitPendingWritesForTest()

            // Verify bootstrap state was NEVER written to disk while load was pending
            val diskDuringPause = LocalTripRepository(tmpDir, buildWebServiceKey = "").let { inspector ->
                val snap = inspector.loadAppState()
                inspector.close()
                snap
            }
            assertEquals(2, diskDuringPause.trips.size)
            assertEquals("persisted_user_web_key_999", diskDuringPause.customWebServiceKey)
            assertFalse(diskDuringPause.isDarkMap)

            // 4. Release cold-start disk read: pending toggleDarkMap() must merge onto loaded disk state
            pausedIo.releaseAndDrainAll()
            repo.awaitPendingWritesForTest()

            val mergedUi = vm.uiState.value
            assertEquals(2, mergedUi.trips.size)
            assertEquals(tripSz.id, mergedUi.activeTrip.id)
            assertEquals("persisted_user_web_key_999", mergedUi.customWebServiceKey)
            assertEquals("persisted_user_web_key_999", mergedUi.effectiveWebServiceKey)
            assertTrue(mergedUi.isDarkMap)
            assertTrue(mergedUi.legsById.isNotEmpty())

            vm.onCleared()

            // 5. Verify merged result persisted cleanly to disk
            val verifyRepo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val finalDisk = verifyRepo.loadAppState()
            verifyRepo.close()

            assertEquals(2, finalDisk.trips.size)
            assertEquals(tripSz.id, finalDisk.activeTripId)
            assertEquals("persisted_user_web_key_999", finalDisk.customWebServiceKey)
            assertTrue(finalDisk.isDarkMap)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun inPlaceOriginAndStopEditImmediatelyDropsStaleLegsWhileRecomputing() {
        val tmpDir = Files.createTempDirectory("vm_test_stale_legs").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val fakeClient = FakeRoutingClient()
            val vm = createTestViewModel(repo, fakeClient)

            val initialTrip = vm.uiState.value.activeTrip
            val firstTraveler = initialTrip.travelers.first()
            val firstStop = initialTrip.stops.first()
            val secondStop = initialTrip.stops[1]
            val approachKey = initialTrip.approachLegKey(firstTraveler.id, firstStop.id)
            val shared12Key = initialTrip.sharedLegKey(firstStop.id, secondStop.id)
            val shared23Key = initialTrip.sharedLegKey(secondStop.id, initialTrip.stops[2].id)
            assertNotNull(vm.uiState.value.legsById[approachKey])
            assertNotNull(vm.uiState.value.legsById[shared12Key])
            assertNotNull(vm.uiState.value.legsById[shared23Key])

            // Suspend next Guangzhou route fetch to observe intermediate state right after in-place edits
            val gate1 = CompletableDeferred<Unit>()
            fakeClient.gateForCity = "广州" to gate1

            // 1. In-place edit traveler origin (same traveler.id) must immediately evict only that traveler's stale leg
            val airportPoi = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_baiyun_airport" }
            vm.addOrUpdateTraveler(
                existingId = firstTraveler.id,
                name = firstTraveler.name,
                origin = airportPoi,
                mode = firstTraveler.mode,
                colorHex = firstTraveler.colorHex,
                departMinute = firstTraveler.departMinuteOfDay
            )
            assertNull("Stale approach leg must be dropped immediately during recompute", vm.uiState.value.legsById[approachKey])
            assertNotNull("Unrelated shared legs must remain intact", vm.uiState.value.legsById[shared12Key])
            assertTrue(vm.uiState.value.schedule.hasPendingLegs)

            gate1.complete(Unit)
            assertEquals(airportPoi.name, vm.uiState.value.legsById[approachKey]?.fromName)
            assertFalse(vm.uiState.value.schedule.hasPendingLegs)

            // 2. In-place replace Stop 1 (same stop.id) must immediately evict approach legs + stop1->stop2 leg, keeping stop2->stop3
            val gate2 = CompletableDeferred<Unit>()
            fakeClient.gateForCity = "广州" to gate2
            val newStop1Place = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_beijing_road" }
            vm.updateStop(
                stopId = firstStop.id,
                newPlace = newStop1Place,
                note = "改到北京路集合",
                stayMinutes = 90
            )
            assertNull(vm.uiState.value.legsById[approachKey])
            assertNull(vm.uiState.value.legsById[shared12Key])
            assertNotNull("Unaffected downstream leg stop2->stop3 must stay cached in state", vm.uiState.value.legsById[shared23Key])

            gate2.complete(Unit)
            assertEquals(newStop1Place.name, vm.uiState.value.legsById[approachKey]?.toName)
            assertEquals(newStop1Place.name, vm.uiState.value.legsById[shared12Key]?.fromName)

            vm.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun deleteSoleDefaultTripPromptsNewTripCreationAndPersistsFriendOriginMeetupAcrossReopen() {
        val tmpDir = Files.createTempDirectory("vm_test_delete_sole_trip").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val vm = createTestViewModel(repo, FakeRoutingClient())

            val defaultTrip = vm.uiState.value.activeTrip
            assertEquals(1, vm.uiState.value.trips.size)
            assertFalse(vm.uiState.value.showCreateTripPrompt)

            // 1. Deleting the sole default example trip must empty saved trips and pop up CreateTripPromptSheet
            vm.deleteTrip(defaultTrip.id)
            repo.awaitPendingWritesForTest()

            assertTrue(vm.uiState.value.trips.isEmpty())
            assertTrue(vm.uiState.value.showCreateTripPrompt)
            assertTrue(vm.uiState.value.legsById.isEmpty())
            vm.onCleared()

            // 2. Reopening before creating a trip must NOT resurrect Zhang San and must keep prompting creation
            val repo2 = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val vm2 = createTestViewModel(repo2, FakeRoutingClient())
            assertTrue(vm2.uiState.value.trips.isEmpty())
            assertTrue(vm2.uiState.value.showCreateTripPrompt)

            // 3. Create a brand-new trip -> must be clean blank (0 fake travelers, 0 fake stops)
            vm2.createNewTrip("广州双人会合游", "广州")
            assertFalse(vm2.uiState.value.showCreateTripPrompt)
            assertEquals(1, vm2.uiState.value.trips.size)
            assertEquals("广州双人会合游", vm2.uiState.value.activeTrip.title)
            assertTrue(vm2.uiState.value.activeTrip.travelers.isEmpty())
            assertTrue(vm2.uiState.value.activeTrip.stops.isEmpty())

            // 4. First set initial origin in 1 tap, then add Person B, meet at Person B's origin (0m stay), then go to Chen Clan Academy
            val southStation = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_south_station" }
            val friendHotel = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_zhujiang_hotel" }
            val chenClan = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_chenjiaci" }

            vm2.setInitialOrigin(southStation)
            assertEquals(1, vm2.uiState.value.activeTrip.travelers.size)
            assertEquals("我", vm2.uiState.value.activeTrip.travelers.first().name)
            vm2.addOrUpdateTraveler(null, "朋友", friendHotel, TransportMode.TRANSIT, 0xFF2563EB, 9 * 60 + 30)
            vm2.setMeetingPoint(place = friendHotel, stayMinutes = 0, note = "去朋友酒店汇合即出发")
            vm2.addStop(place = chenClan, stayMinutes = 90)
            repo2.awaitPendingWritesForTest()

            val sched = vm2.uiState.value.schedule
            val mySched = sched.travelerSchedules.first { it.traveler.name == "我" }
            val friendSched = sched.travelerSchedules.first { it.traveler.name == "朋友" }
            assertFalse(mySched.isAtOriginMeetPoint)
            assertTrue(friendSched.isAtOriginMeetPoint)
            // Target meet 10:30, buffer 5m: Friend is already at meet point (10:30, no buffer subtracted!), I depart at 10:30 - 30 - 5 = 09:55
            assertEquals(10 * 60 + 30, friendSched.departMinute)
            assertEquals(9 * 60 + 55, mySched.departMinute)
            // Stop 0 (Friend's hotel) has 0 stay: arrive 10:30, leave 10:30 -> Stop 1 (Chen Clan) arrives 10:30 + 30 = 11:00
            assertEquals(10 * 60 + 30, sched.stopSchedules[0].arriveMinute)
            assertEquals(10 * 60 + 30, sched.stopSchedules[0].leaveMinute)
            assertEquals(11 * 60, sched.stopSchedules[1].arriveMinute)

            val savedTripId = vm2.uiState.value.activeTrip.id
            vm2.onCleared()

            // 5. Reopening the app next time must automatically restore the user's last trip without prompting creation
            val repo3 = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val vm3 = createTestViewModel(repo3, FakeRoutingClient())
            assertFalse(vm3.uiState.value.showCreateTripPrompt)
            assertEquals(savedTripId, vm3.uiState.value.activeTrip.id)
            assertEquals("广州双人会合游", vm3.uiState.value.activeTrip.title)
            assertEquals(2, vm3.uiState.value.activeTrip.travelers.size)
            assertEquals(2, vm3.uiState.value.activeTrip.stops.size)

            // 6. Removing companions directly (including down to 0) works cleanly with banner confirmation
            val friendId = vm3.uiState.value.activeTrip.travelers.first { it.name == "朋友" }.id
            vm3.removeTraveler(friendId)
            assertEquals(1, vm3.uiState.value.activeTrip.travelers.size)
            assertEquals("已移除成员「朋友」", vm3.uiState.value.statusBanner)
            vm3.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun deleteActiveRoutingTripResetsSpinnerAndSetMeetingPointDeduplicates() {
        val tmpDir = Files.createTempDirectory("vm_test_del_routing_and_dedup").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val gzGate = CompletableDeferred<Unit>()
            val fakeClient = FakeRoutingClient().apply {
                gateForCity = "广州" to gzGate
            }
            val vm = createTestViewModel(repo, fakeClient)
            val gzTripId = vm.uiState.value.activeTrip.id
            assertTrue(vm.uiState.value.isRouting)

            // Create a blank Shenzhen trip, then switch back to Guangzhou so Guangzhou is active & mid-routing
            vm.createNewTrip("深圳空行程", "深圳")
            val blankSzId = vm.uiState.value.activeTrip.id
            vm.selectTrip(gzTripId)
            assertTrue(vm.uiState.value.isRouting)

            // Delete the actively-routing Guangzhou trip -> switches to blank Shenzhen trip and must clear isRouting!
            vm.deleteTrip(gzTripId)
            assertEquals(blankSzId, vm.uiState.value.activeTrip.id)
            assertFalse("Deleting active mid-routing trip must stop loading spinner", vm.uiState.value.isRouting)
            gzGate.complete(Unit)

            // Verify setMeetingPoint deduplication & idempotency AND preservation of Stop 1 -> Stop 2 sharedLegModes
            val szPresets = GuangzhouDemoData.presetsForCity("深圳")
            vm.setInitialOrigin(szPresets[0]) // 深圳北站
            vm.addOrUpdateTraveler(null, "同伴", szPresets[1], TransportMode.TRANSIT, 0xFF2563EB, 9 * 60 + 30) // 福田站
            vm.setMeetingPoint(szPresets[1], stayMinutes = 0, note = "福田站碰头")
            vm.addStop(szPresets[2], stayMinutes = 90) // 南头古城
            vm.addStop(szPresets[3], stayMinutes = 120) // 深圳湾公园
            assertEquals(listOf("福田站", "南头古城", "深圳湾公园"), vm.uiState.value.activeTrip.stops.map { it.name })

            val stopAId = vm.uiState.value.activeTrip.stops[1].id
            val stopBId = vm.uiState.value.activeTrip.stops[2].id
            vm.setSharedLegMode(stopAId, stopBId, TransportMode.DRIVING)
            assertEquals(TransportMode.DRIVING, vm.uiState.value.activeTrip.sharedLegModes["$stopAId->$stopBId"])

            // Replacing meet point with existing Stop 1 (南头古城) must deduplicate consecutive stops AND preserve A->B DRIVING!
            vm.setMeetingPoint(szPresets[2], stayMinutes = 90, note = "改到南头古城碰头")
            assertEquals(listOf("南头古城", "深圳湾公园"), vm.uiState.value.activeTrip.stops.map { it.name })
            val newStopAId = vm.uiState.value.activeTrip.stops[0].id
            val newStopBId = vm.uiState.value.activeTrip.stops[1].id
            assertEquals(
                "Promoting Stop 1 to meeting point must preserve Stop 1 -> Stop 2 transport mode",
                TransportMode.DRIVING,
                vm.uiState.value.activeTrip.sharedLegModes["$newStopAId->$newStopBId"]
            )

            // Prepending a 0-min meetup point that already appears later in stops must deduplicate it
            vm.addStop(szPresets[0], stayMinutes = 60) // [南头古城, 深圳湾公园, 深圳北站]
            vm.setMeetingPoint(szPresets[0], stayMinutes = 0, note = "先在深圳北站碰头")
            assertEquals(listOf("深圳北站", "南头古城", "深圳湾公园"), vm.uiState.value.activeTrip.stops.map { it.name })

            // Calling setMeetingPoint again with same Stop 0 & same params must be a clean no-op
            val approachKey = vm.uiState.value.activeTrip.approachLegKey(
                vm.uiState.value.activeTrip.travelers.first().id,
                vm.uiState.value.activeTrip.stops.first().id
            )
            vm.selectTransitOption(approachKey, 1)
            assertEquals(1, vm.uiState.value.activeTrip.selectedOptionIndices[approachKey])
            vm.setMeetingPoint(szPresets[0], stayMinutes = 0, note = "先在深圳北站碰头")
            assertEquals(1, vm.uiState.value.activeTrip.selectedOptionIndices[approachKey])

            vm.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun zeroDistanceOriginMeetupDoesNotMaskInvalidAmapKeyError() = runBlocking {
        val tmpDir = Files.createTempDirectory("vm_test_zero_leg_error_mask").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "wrong_android_key")
            val errMsg = AmapWebServiceClient.mapAmapErrorMessage("10009", "USERKEY_PLAT_NOMATCH")
            val realClient = AmapWebServiceClient(repo)
            val hybridClient = object : RoutingClient {
                override suspend fun computeLeg(
                    legId: String,
                    legType: LegType,
                    travelerId: String?,
                    fromName: String,
                    fromPoint: LatLngPoint,
                    toName: String,
                    toPoint: LatLngPoint,
                    mode: TransportMode,
                    city: String,
                    webServiceKey: String,
                    forceRefresh: Boolean
                ): RouteFetchResult {
                    // Use real AmapWebServiceClient for 0m short-circuit; simulate 10009 failure for non-zero legs
                    if (fromPoint == toPoint) {
                        return realClient.computeLeg(
                            legId, legType, travelerId, fromName, fromPoint, toName, toPoint,
                            mode, city, webServiceKey, forceRefresh
                        )
                    }
                    val degraded = realClient.buildSimulatedRoute(
                        legId, legType, travelerId, fromName, fromPoint, toName, toPoint, mode, city
                    )
                    return RouteFetchResult(leg = degraded, liveErrorMessage = errMsg)
                }

                override suspend fun searchPoi(keyword: String, city: String, webServiceKey: String): PoiSearchResult {
                    return PoiSearchResult(emptyList(), errMsg)
                }
            }

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val vm = TripViewModel(
                repository = repo,
                routingClient = hybridClient,
                ioDispatcher = Dispatchers.Unconfined,
                customScope = scope,
                poiDebounceMs = 0L
            )

            vm.createNewTrip("同起点汇合报错测试", "广州")
            val south = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_south_station" }
            val east = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_east_station" }
            val chen = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_chenjiaci" }

            vm.setInitialOrigin(south)
            vm.addOrUpdateTraveler(null, "朋友", east, TransportMode.TRANSIT, 0xFF2563EB, 9 * 60 + 30)
            // Meet right at Friend's origin (0m zeroLeg) then travel to Chen Clan Academy
            vm.setMeetingPoint(east, stayMinutes = 0, note = "去朋友起点汇合")
            vm.addStop(chen, stayMinutes = 90)

            // Wait for realClient.computeLeg's Dispatchers.IO hop to complete
            withTimeout(3000L) {
                while (vm.uiState.value.isRouting || vm.uiState.value.legsById.size < 3) {
                    delay(10L)
                }
            }

            val state = vm.uiState.value
            val zeroLegs = state.legsById.values.filter { it.distanceMeters == 0 && it.durationSec == 0 }
            val realLegs = state.legsById.values.filter { it.distanceMeters > 0 || it.durationSec > 0 }
            assertEquals("Expected 1 zero-distance origin meetup leg", 1, zeroLegs.size)
            assertEquals("Expected 2 real non-zero legs (approach + shared)", 2, realLegs.size)
            assertTrue("No leg (including 0m short-circuit) may report isLiveAmapData=true", state.legsById.values.none { it.isLiveAmapData })
            assertEquals(errMsg, state.lastRoutingError)
            assertEquals(errMsg, state.statusBanner)

            // Verify day/night theme toggles cleanly both ways and persists across restarts
            assertFalse(vm.uiState.value.isDarkMap)
            vm.toggleDarkMap()
            assertTrue(vm.uiState.value.isDarkMap)
            vm.toggleDarkMap()
            assertFalse(vm.uiState.value.isDarkMap)
            vm.toggleDarkMap()
            assertTrue(vm.uiState.value.isDarkMap)
            repo.awaitPendingWritesForTest()

            vm.onCleared()

            val reloadedRepo = LocalTripRepository(tmpDir, buildWebServiceKey = "wrong_android_key")
            assertTrue(reloadedRepo.loadAppState().isDarkMap)
            reloadedRepo.close()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun moveStopPrunesOrphanedLegKeysAndCancelledPoiSearchDoesNotOverwritePresets() = runBlocking {
        val tmpDir = Files.createTempDirectory("vm_test_move_stop_and_poi_cancel").toFile()
        try {
            val poiGate = CompletableDeferred<Unit>()
            val baseFake = FakeRoutingClient()
            val gatedPoiClient = object : RoutingClient by baseFake {
                override suspend fun searchPoi(keyword: String, city: String, webServiceKey: String): PoiSearchResult {
                    poiGate.await()
                    return PoiSearchResult(
                        places = listOf(PoiPlace("remote_1", "延迟返回的旧搜索结果", city, LatLngPoint(23.11, 113.25))),
                        liveErrorMessage = null
                    )
                }
            }
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "valid_web_key")
            val vm = createTestViewModel(repo, gatedPoiClient)

            // 1. Verify moveStop prunes stale approach & non-adjacent shared keys
            val trip0 = vm.uiState.value.activeTrip // [stop0, stop1, stop2, stop3]
            val s0 = trip0.stops[0].id
            val s1 = trip0.stops[1].id
            val s2 = trip0.stops[2].id
            val trav0 = trip0.travelers[0].id
            val oldApproachKey = trip0.approachLegKey(trav0, s0)
            vm.selectTransitOption(oldApproachKey, 1)
            assertEquals(1, vm.uiState.value.activeTrip.selectedOptionIndices[oldApproachKey])
            assertTrue(vm.uiState.value.activeTrip.sharedLegModes.containsKey("$s0->$s1"))
            assertTrue(vm.uiState.value.activeTrip.sharedLegModes.containsKey("$s1->$s2"))

            // Swap Stop 0 and Stop 1 -> new order [s1, s0, s2, s3]
            vm.moveStop(0, +1)
            val reordered = vm.uiState.value.activeTrip
            assertEquals(listOf(s1, s0), reordered.stops.take(2).map { it.id })
            assertFalse("Stale approach option to old Stop 0 must be pruned", reordered.selectedOptionIndices.containsKey(oldApproachKey))
            assertFalse("Non-adjacent old s0->s1 mode must be pruned", reordered.sharedLegModes.containsKey("$s0->$s1"))
            assertFalse("Non-adjacent old s1->s2 mode must be pruned", reordered.sharedLegModes.containsKey("$s1->$s2"))
            // Unaffected downstream adjacent pair s2->s3 stays preserved!
            val s3 = trip0.stops[3].id
            assertTrue(reordered.sharedLegModes.containsKey("$s2->$s3"))

            // 2. Start in-flight POI search, then immediately clear input ("") before network completes
            vm.searchPoi("广州塔")
            assertTrue(vm.uiState.value.isSearchingPoi)
            vm.searchPoi("")
            assertFalse(vm.uiState.value.isSearchingPoi)
            val defaultPresetCount = GuangzhouDemoData.presetsForCity("广州").size
            assertEquals(defaultPresetCount, vm.uiState.value.poiResults.size)

            // Even after releasing the gate, cancelled search must NOT overwrite cleared presets or set error banner
            poiGate.complete(Unit)
            assertEquals(defaultPresetCount, vm.uiState.value.poiResults.size)
            assertEquals(null, vm.uiState.value.statusBanner)

            vm.onCleared()
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
