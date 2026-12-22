package com.tripmap.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tripmap.app.data.AmapWebServiceClient
import com.tripmap.app.data.GuangzhouDemoData
import com.tripmap.app.data.LocalAppState
import com.tripmap.app.data.LocalTripRepository
import com.tripmap.app.engine.ScheduleCalculator
import com.tripmap.app.engine.TripScheduleResult
import com.tripmap.app.engine.TripShareCodec
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LegType
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.TravelerColorPalette
import com.tripmap.app.model.Trip
import com.tripmap.app.model.TripStop
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import java.util.UUID

data class TripUiState(
    val trips: List<Trip> = emptyList(),
    val activeTrip: Trip = GuangzhouDemoData.createDefaultGuangzhouTrip(),
    val legsById: Map<String, ComputedLeg> = emptyMap(),
    val schedule: TripScheduleResult = ScheduleCalculator.calculate(GuangzhouDemoData.createDefaultGuangzhouTrip(), emptyMap()),
    val selectedTravelerId: String? = null,
    val selectedLegId: String? = null,
    val isRouting: Boolean = false,
    val customWebServiceKey: String = "",
    val effectiveWebServiceKey: String = "",
    val hasBuildWebServiceKey: Boolean = false,
    val forceDemoRouting: Boolean = false,
    val isDarkMap: Boolean = false,
    val forceDemoMap: Boolean = false,
    val poiResults: List<PoiPlace> = GuangzhouDemoData.guangzhouPoiPresets,
    val isSearchingPoi: Boolean = false,
    val statusBanner: String? = null
)

class TripViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = LocalTripRepository(application.applicationContext)
    private val amapClient = AmapWebServiceClient(repository)

    private var appState: LocalAppState = repository.loadAppState()

    private val _uiState = MutableStateFlow(buildInitialUiState())
    val uiState: StateFlow<TripUiState> = _uiState.asStateFlow()

    private var routingJob: Job? = null
    private var poiSearchJob: Job? = null

    init {
        recomputeMissingLegs(forceRefresh = false)
    }

    private fun buildInitialUiState(): TripUiState {
        val active = appState.trips.firstOrNull { it.id == appState.activeTripId }
            ?: appState.trips.first()
        val effectiveKey = repository.getEffectiveWebServiceKey(appState)
        return TripUiState(
            trips = appState.trips,
            activeTrip = active,
            schedule = ScheduleCalculator.calculate(active, emptyMap()),
            customWebServiceKey = appState.customWebServiceKey,
            effectiveWebServiceKey = effectiveKey,
            hasBuildWebServiceKey = repository.hasBuildTimeWebServiceKey(),
            forceDemoRouting = appState.forceDemoRouting,
            poiResults = GuangzhouDemoData.presetsForCity(active.city)
        )
    }

    fun selectTrip(tripId: String) {
        val target = appState.trips.firstOrNull { it.id == tripId } ?: return
        appState = appState.copy(activeTripId = target.id)
        repository.saveAppState(appState)
        _uiState.update {
            it.copy(
                activeTrip = target,
                legsById = emptyMap(),
                selectedTravelerId = null,
                selectedLegId = null,
                poiResults = GuangzhouDemoData.presetsForCity(target.city),
                schedule = ScheduleCalculator.calculate(target, emptyMap())
            )
        }
        recomputeMissingLegs(forceRefresh = false)
    }

    fun createNewTrip(title: String, city: String) {
        val newTrip = GuangzhouDemoData.createStarterTrip(title, city)
        val updatedTrips = appState.trips + newTrip
        appState = appState.copy(trips = updatedTrips, activeTripId = newTrip.id)
        repository.saveAppState(appState)
        _uiState.update {
            it.copy(
                trips = updatedTrips,
                activeTrip = newTrip,
                legsById = emptyMap(),
                selectedTravelerId = null,
                selectedLegId = null,
                poiResults = GuangzhouDemoData.presetsForCity(newTrip.city),
                schedule = ScheduleCalculator.calculate(newTrip, emptyMap()),
                statusBanner = "已创建新行程「${newTrip.title}」"
            )
        }
        recomputeMissingLegs(forceRefresh = false)
    }

    fun renameTrip(tripId: String, newTitle: String, newCity: String) {
        val existing = appState.trips.firstOrNull { it.id == tripId } ?: return
        val cleanTitle = newTitle.trim().ifBlank { existing.title }
        val cleanCity = newCity.trim().ifBlank { existing.city }
        val cityChanged = cleanCity != existing.city
        val renamed = existing.copy(title = cleanTitle, city = cleanCity)
        if (renamed == existing) return

        val updatedTrips = appState.trips.map { if (it.id == tripId) renamed else it }
        appState = appState.copy(trips = updatedTrips)
        repository.saveAppState(appState)

        val isActive = _uiState.value.activeTrip.id == tripId
        _uiState.update { state ->
            state.copy(
                trips = updatedTrips,
                activeTrip = if (isActive) renamed else state.activeTrip,
                poiResults = if (isActive && cityChanged) GuangzhouDemoData.presetsForCity(cleanCity) else state.poiResults,
                statusBanner = "已更新行程「$cleanTitle」"
            )
        }
        if (isActive && cityChanged) {
            recomputeMissingLegs(forceRefresh = true)
        }
    }

    fun deleteTrip(tripId: String) {
        if (appState.trips.size <= 1) return
        val target = appState.trips.firstOrNull { it.id == tripId } ?: return
        val remaining = appState.trips.filterNot { it.id == tripId }
        val deletingActive = _uiState.value.activeTrip.id == tripId
        val nextActive = if (deletingActive) remaining.first() else _uiState.value.activeTrip

        appState = appState.copy(trips = remaining, activeTripId = nextActive.id)
        repository.saveAppState(appState)

        _uiState.update { state ->
            if (deletingActive) {
                state.copy(
                    trips = remaining,
                    activeTrip = nextActive,
                    legsById = emptyMap(),
                    selectedTravelerId = null,
                    selectedLegId = null,
                    poiResults = GuangzhouDemoData.presetsForCity(nextActive.city),
                    schedule = ScheduleCalculator.calculate(nextActive, emptyMap()),
                    statusBanner = "已删除行程「${target.title}」"
                )
            } else {
                state.copy(
                    trips = remaining,
                    statusBanner = "已删除行程「${target.title}」"
                )
            }
        }
        if (deletingActive) {
            recomputeMissingLegs(forceRefresh = false)
        }
    }

    fun setTimeMode(mode: TimeScheduleMode) {
        updateActiveTrip { it.copy(timeMode = mode) }
    }

    fun adjustTargetMeetTime(deltaMinutes: Int) {
        updateActiveTrip { trip ->
            val next = (trip.targetMeetMinuteOfDay + deltaMinutes).coerceIn(5 * 60, 23 * 60 + 45)
            trip.copy(targetMeetMinuteOfDay = next)
        }
    }

    fun adjustBufferMinutes(deltaMinutes: Int) {
        updateActiveTrip { trip ->
            trip.copy(bufferMinutes = (trip.bufferMinutes + deltaMinutes).coerceIn(0, 30))
        }
    }

    fun selectTravelerFilter(travelerId: String?) {
        _uiState.update {
            val next = if (it.selectedTravelerId == travelerId) null else travelerId
            it.copy(selectedTravelerId = next, selectedLegId = null)
        }
    }

    fun selectLegFocus(legId: String?) {
        _uiState.update {
            it.copy(selectedLegId = legId, selectedTravelerId = null)
        }
    }

    fun cycleTravelerMode(travelerId: String, mode: TransportMode) {
        updateActiveTrip(recomputeLegs = true) { trip ->
            val firstStopId = trip.stops.firstOrNull()?.id
            val legKey = firstStopId?.let { trip.approachLegKey(travelerId, it) }
            trip.copy(
                travelers = trip.travelers.map { t ->
                    if (t.id == travelerId) t.copy(mode = mode) else t
                },
                selectedOptionIndices = if (legKey != null) trip.selectedOptionIndices - legKey else trip.selectedOptionIndices
            )
        }
    }

    fun adjustTravelerDepartTime(travelerId: String, deltaMinutes: Int) {
        updateActiveTrip { trip ->
            trip.copy(
                travelers = trip.travelers.map { t ->
                    if (t.id == travelerId) {
                        t.copy(departMinuteOfDay = (t.departMinuteOfDay + deltaMinutes).coerceIn(4 * 60, 23 * 60 + 45))
                    } else t
                }
            )
        }
    }

    fun addOrUpdateTraveler(
        existingId: String?,
        name: String,
        origin: PoiPlace,
        mode: TransportMode,
        colorHex: Long,
        departMinute: Int
    ) {
        val clampedDepart = departMinute.coerceIn(4 * 60, 23 * 60 + 45)
        updateActiveTrip(recomputeLegs = true) { trip ->
            if (existingId != null) {
                val firstStopId = trip.stops.firstOrNull()?.id
                val legKey = firstStopId?.let { trip.approachLegKey(existingId, it) }
                trip.copy(
                    travelers = trip.travelers.map { t ->
                        if (t.id == existingId) {
                            t.copy(
                                name = name.ifBlank { t.name },
                                origin = origin,
                                mode = mode,
                                colorHex = colorHex,
                                departMinuteOfDay = clampedDepart
                            )
                        } else t
                    },
                    selectedOptionIndices = if (legKey != null) trip.selectedOptionIndices - legKey else trip.selectedOptionIndices
                )
            } else {
                val color = colorHex.takeIf { it != 0L }
                    ?: TravelerColorPalette[trip.travelers.size % TravelerColorPalette.size]
                val newTraveler = Traveler(
                    id = "trav_${UUID.randomUUID().toString().take(8)}",
                    name = name.ifBlank { "成员${trip.travelers.size + 1}" },
                    colorHex = color,
                    origin = origin,
                    mode = mode,
                    departMinuteOfDay = clampedDepart
                )
                trip.copy(travelers = trip.travelers + newTraveler)
            }
        }
    }

    fun removeTraveler(travelerId: String) {
        updateActiveTrip(recomputeLegs = true) { trip ->
            if (trip.travelers.size <= 1) return@updateActiveTrip trip
            trip.copy(
                travelers = trip.travelers.filterNot { it.id == travelerId },
                selectedOptionIndices = trip.selectedOptionIndices.filterKeys { !it.startsWith("approach:$travelerId->") }
            )
        }
    }

    fun setSharedLegMode(fromStopId: String, toStopId: String, mode: TransportMode) {
        updateActiveTrip(recomputeLegs = true) { trip ->
            val key = trip.sharedLegKey(fromStopId, toStopId)
            trip.copy(
                sharedLegModes = trip.sharedLegModes + (key to mode),
                selectedOptionIndices = trip.selectedOptionIndices - key
            )
        }
    }

    fun selectTransitOption(legId: String, optionIndex: Int) {
        val currentLeg = _uiState.value.legsById[legId] ?: return
        val updatedLeg = applyTransitOption(currentLeg, optionIndex) ?: return

        val updatedTrip = _uiState.value.activeTrip.copy(
            selectedOptionIndices = _uiState.value.activeTrip.selectedOptionIndices + (legId to optionIndex)
        )
        val updatedTrips = appState.trips.map { if (it.id == updatedTrip.id) updatedTrip else it }
        appState = appState.copy(trips = updatedTrips, activeTripId = updatedTrip.id)
        repository.saveAppState(appState)

        _uiState.update { state ->
            val newLegs = state.legsById + (legId to updatedLeg)
            state.copy(
                trips = updatedTrips,
                activeTrip = updatedTrip,
                legsById = newLegs,
                schedule = ScheduleCalculator.calculate(updatedTrip, newLegs)
            )
        }
    }

    fun adjustStopStay(stopId: String, deltaMinutes: Int) {
        updateActiveTrip { trip ->
            trip.copy(
                stops = trip.stops.map { s ->
                    if (s.id == stopId) s.copy(stayMinutes = (s.stayMinutes + deltaMinutes).coerceIn(15, 480))
                    else s
                }
            )
        }
    }

    fun moveStop(index: Int, direction: Int) {
        val targetIdx = index + direction
        updateActiveTrip(recomputeLegs = true) { trip ->
            if (index !in trip.stops.indices || targetIdx !in trip.stops.indices) return@updateActiveTrip trip
            val mutable = trip.stops.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(targetIdx, item)
            trip.copy(stops = mutable)
        }
    }

    fun addStop(place: PoiPlace, stayMinutes: Int = 90) {
        updateActiveTrip(recomputeLegs = true) { trip ->
            val newStop = TripStop(
                id = "stop_${UUID.randomUUID().toString().take(8)}",
                name = place.name,
                address = place.address,
                point = place.point,
                stayMinutes = stayMinutes
            )
            trip.copy(stops = trip.stops + newStop)
        }
    }

    fun removeStop(stopId: String) {
        updateActiveTrip(recomputeLegs = true) { trip ->
            if (trip.stops.size <= 1) return@updateActiveTrip trip
            trip.copy(stops = trip.stops.filterNot { it.id == stopId })
        }
    }

    fun searchPoi(keyword: String) {
        poiSearchJob?.cancel()
        poiSearchJob = viewModelScope.launch {
            if (keyword.isNotBlank()) delay(380) // Protect 5,000/month AMap search quota
            _uiState.update { it.copy(isSearchingPoi = true) }
            val results = amapClient.searchPoi(
                keyword = keyword,
                city = _uiState.value.activeTrip.city,
                webServiceKey = _uiState.value.effectiveWebServiceKey
            )
            _uiState.update { it.copy(poiResults = results, isSearchingPoi = false) }
        }
    }

    fun exportShareCode(): String = TripShareCodec.encode(_uiState.value.activeTrip)

    fun importShareCode(raw: String): Result<Trip> {
        val result = TripShareCodec.decode(raw)
        result.onSuccess { imported ->
            val updatedTrips = appState.trips + imported
            appState = appState.copy(trips = updatedTrips, activeTripId = imported.id)
            repository.saveAppState(appState)
            _uiState.update {
                it.copy(
                    trips = updatedTrips,
                    activeTrip = imported,
                    legsById = emptyMap(),
                    selectedTravelerId = null,
                    selectedLegId = null,
                    poiResults = GuangzhouDemoData.presetsForCity(imported.city),
                    schedule = ScheduleCalculator.calculate(imported, emptyMap()),
                    statusBanner = "成功导入行程「${imported.title}」"
                )
            }
            recomputeMissingLegs(forceRefresh = false)
        }
        return result
    }

    fun saveCustomWebServiceKey(key: String) {
        val trimmed = key.trim()
        val disableLive = trimmed.isEmpty() && !repository.hasBuildTimeWebServiceKey()
        appState = appState.copy(
            customWebServiceKey = trimmed,
            forceDemoRouting = if (trimmed.isNotEmpty()) false else appState.forceDemoRouting && !disableLive
        )
        repository.saveAppState(appState)
        repository.clearRouteCache()
        val effective = repository.getEffectiveWebServiceKey(appState)
        _uiState.update {
            it.copy(
                customWebServiceKey = appState.customWebServiceKey,
                effectiveWebServiceKey = effective,
                forceDemoRouting = appState.forceDemoRouting,
                legsById = emptyMap(),
                statusBanner = if (effective.isNotBlank()) "已启用高德实时路径规划与搜索" else "已切回离线演示模式"
            )
        }
        recomputeMissingLegs(forceRefresh = true)
    }

    fun toggleDemoRoutingOverride() {
        val nextForceDemo = !appState.forceDemoRouting
        appState = appState.copy(forceDemoRouting = nextForceDemo)
        repository.saveAppState(appState)
        val effective = repository.getEffectiveWebServiceKey(appState)
        _uiState.update {
            it.copy(
                forceDemoRouting = nextForceDemo,
                effectiveWebServiceKey = effective,
                legsById = emptyMap(),
                statusBanner = if (effective.isNotBlank()) "已恢复高德实时算路" else "已切换为离线演示算路"
            )
        }
        recomputeMissingLegs(forceRefresh = true)
    }

    fun toggleDemoMapOverride() {
        _uiState.update { it.copy(forceDemoMap = !it.forceDemoMap) }
    }

    fun toggleDarkMap() {
        _uiState.update { it.copy(isDarkMap = !it.isDarkMap) }
    }

    fun setStopStayMinutes(stopId: String, stayMinutes: Int) {
        updateActiveTrip { trip ->
            trip.copy(
                stops = trip.stops.map { s ->
                    if (s.id == stopId) s.copy(stayMinutes = stayMinutes.coerceIn(15, 480)) else s
                }
            )
        }
    }

    fun refreshAllRoutes() {
        repository.clearRouteCache()
        _uiState.update { it.copy(legsById = emptyMap()) }
        recomputeMissingLegs(forceRefresh = true)
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun updateActiveTrip(
        recomputeLegs: Boolean = false,
        transform: (Trip) -> Trip
    ) {
        val current = _uiState.value.activeTrip
        val updated = transform(current)
        if (updated == current) return

        val updatedTrips = appState.trips.map { if (it.id == updated.id) updated else it }
        appState = appState.copy(trips = updatedTrips, activeTripId = updated.id)
        repository.saveAppState(appState)

        val validLegKeys = computeValidLegKeys(updated)
        val validTravelerIds = updated.travelers.mapTo(hashSetOf()) { it.id }

        _uiState.update { state ->
            val filteredLegs = state.legsById.filterKeys { it in validLegKeys }
            val nextSelectedTraveler = state.selectedTravelerId?.takeIf { it in validTravelerIds }
            val nextSelectedLeg = state.selectedLegId?.takeIf { it in validLegKeys }
            state.copy(
                trips = updatedTrips,
                activeTrip = updated,
                legsById = filteredLegs,
                selectedTravelerId = nextSelectedTraveler,
                selectedLegId = nextSelectedLeg,
                schedule = ScheduleCalculator.calculate(updated, filteredLegs)
            )
        }
        if (recomputeLegs) {
            recomputeMissingLegs(forceRefresh = false)
        }
    }

    private fun recomputeMissingLegs(forceRefresh: Boolean) {
        routingJob?.cancel()
        routingJob = viewModelScope.launch {
            val trip = _uiState.value.activeTrip
            val key = _uiState.value.effectiveWebServiceKey
            val snapshotExisting = if (forceRefresh) emptyMap() else _uiState.value.legsById
            val firstStop = trip.stops.firstOrNull()
            if (firstStop == null) {
                _uiState.update { state ->
                    if (state.activeTrip.id != trip.id) state
                    else state.copy(
                        legsById = emptyMap(),
                        schedule = ScheduleCalculator.calculate(state.activeTrip, emptyMap()),
                        isRouting = false
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isRouting = true) }

            val computed: Map<String, ComputedLeg> = supervisorScope {
                val tasks = buildList {
                    // Approach legs (each traveler -> Stop 1)
                    trip.travelers.forEach { traveler ->
                        val legId = trip.approachLegKey(traveler.id, firstStop.id)
                        val prev = snapshotExisting[legId]
                        val unchanged = prev != null &&
                            prev.mode == traveler.mode &&
                            prev.fromPoint == traveler.origin.point &&
                            prev.toPoint == firstStop.point &&
                            prev.fromName == traveler.origin.name &&
                            prev.toName == firstStop.name
                        if (!unchanged) {
                            add(async {
                                runCatching {
                                    val leg = amapClient.computeLeg(
                                        legId = legId,
                                        legType = LegType.APPROACH,
                                        travelerId = traveler.id,
                                        fromName = traveler.origin.name,
                                        fromPoint = traveler.origin.point,
                                        toName = firstStop.name,
                                        toPoint = firstStop.point,
                                        mode = traveler.mode,
                                        city = trip.city,
                                        webServiceKey = key,
                                        forceRefresh = forceRefresh
                                    )
                                    val savedOpt = trip.selectedOptionIndices[legId]
                                    val resolved = if (savedOpt != null) applyTransitOption(leg, savedOpt) ?: leg else leg
                                    legId to resolved
                                }.getOrNull()
                            })
                        }
                    }

                    // Shared legs (Stop i -> Stop i+1)
                    for (i in 0 until trip.stops.lastIndex) {
                        val from = trip.stops[i]
                        val to = trip.stops[i + 1]
                        val legId = trip.sharedLegKey(from.id, to.id)
                        val mode = trip.sharedLegModes[legId] ?: TransportMode.TRANSIT
                        val prev = snapshotExisting[legId]
                        val unchanged = prev != null &&
                            prev.mode == mode &&
                            prev.fromPoint == from.point &&
                            prev.toPoint == to.point &&
                            prev.fromName == from.name &&
                            prev.toName == to.name
                        if (!unchanged) {
                            add(async {
                                runCatching {
                                    val leg = amapClient.computeLeg(
                                        legId = legId,
                                        legType = LegType.SHARED,
                                        travelerId = null,
                                        fromName = from.name,
                                        fromPoint = from.point,
                                        toName = to.name,
                                        toPoint = to.point,
                                        mode = mode,
                                        city = trip.city,
                                        webServiceKey = key,
                                        forceRefresh = forceRefresh
                                    )
                                    val savedOpt = trip.selectedOptionIndices[legId]
                                    val resolved = if (savedOpt != null) applyTransitOption(leg, savedOpt) ?: leg else leg
                                    legId to resolved
                                }.getOrNull()
                            })
                        }
                    }
                }
                tasks.awaitAll().filterNotNull().toMap()
            }

            _uiState.update { state ->
                // Guard against stale async completion after user switched trips
                if (state.activeTrip.id != trip.id) {
                    return@update state.copy(isRouting = false)
                }
                val validKeys = computeValidLegKeys(state.activeTrip)
                val baseLegs = if (forceRefresh) emptyMap() else state.legsById
                val merged = (baseLegs + computed).filterKeys { it in validKeys }.mapValues { (legId, leg) ->
                    val savedOpt = state.activeTrip.selectedOptionIndices[legId]
                    if (savedOpt != null && savedOpt != leg.selectedOptionIndex) {
                        applyTransitOption(leg, savedOpt) ?: leg
                    } else {
                        leg
                    }
                }
                state.copy(
                    legsById = merged,
                    schedule = ScheduleCalculator.calculate(state.activeTrip, merged),
                    isRouting = false
                )
            }
        }
    }

    private fun applyTransitOption(leg: ComputedLeg, optionIndex: Int): ComputedLeg? {
        val option = leg.transitOptions.getOrNull(optionIndex) ?: return null
        return leg.copy(
            durationSec = option.durationSec,
            distanceMeters = option.distanceMeters,
            costYuan = option.costYuan,
            summary = option.summary,
            polyline = option.polyline,
            steps = option.steps,
            selectedOptionIndex = optionIndex
        )
    }

    private fun computeValidLegKeys(trip: Trip): Set<String> {
        val firstStop = trip.stops.firstOrNull() ?: return emptySet()
        return buildSet {
            trip.travelers.forEach { add(trip.approachLegKey(it.id, firstStop.id)) }
            for (i in 0 until trip.stops.lastIndex) {
                add(trip.sharedLegKey(trip.stops[i].id, trip.stops[i + 1].id))
            }
        }
    }
}
