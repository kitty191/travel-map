package com.tripmap.app.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.tripmap.app.TripMapApplication
import com.tripmap.app.data.AmapWebServiceClient
import com.tripmap.app.data.GuangzhouDemoData
import com.tripmap.app.data.LocalAppState
import com.tripmap.app.data.LocalTripRepository
import com.tripmap.app.data.RouteFetchResult
import com.tripmap.app.data.RoutingClient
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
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
    val lastRoutingError: String? = null,
    val poiResults: List<PoiPlace> = GuangzhouDemoData.guangzhouPoiPresets,
    val isSearchingPoi: Boolean = false,
    val showCreateTripPrompt: Boolean = false,
    val statusBanner: String? = null
)

class TripViewModel(
    private val repository: LocalTripRepository,
    private val routingClient: RoutingClient = AmapWebServiceClient(repository),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val customScope: CoroutineScope? = null,
    private val poiDebounceMs: Long = 380L
) : ViewModel() {

    constructor(application: Application) : this(
        repository = LocalTripRepository(application.applicationContext)
    )

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private var appState: LocalAppState = buildBootstrapAppState()
    private var isStateLoaded: Boolean = false
    private val pendingMutations = mutableListOf<(LocalAppState) -> LocalAppState>()
    private var pendingClearRouteCache: Boolean = false
    private var routingGeneration: Long = 0L
    private var poiSearchGeneration: Long = 0L

    private val _uiState = MutableStateFlow(buildUiStateFromAppState(appState))
    val uiState: StateFlow<TripUiState> = _uiState.asStateFlow()

    private var routingJob: Job? = null
    private var poiSearchJob: Job? = null

    private fun cancelActivePoiSearch() {
        poiSearchGeneration++
        poiSearchJob?.cancel()
        poiSearchJob = null
    }

    init {
        scope.launch {
            val loaded = repository.loadInitialStateAsync(ioDispatcher)
            val hadPendingMutations = pendingMutations.isNotEmpty()
            val needClearCache = pendingClearRouteCache

            var merged = loaded
            pendingMutations.forEach { transform ->
                merged = transform(merged)
            }
            pendingMutations.clear()
            pendingClearRouteCache = false

            appState = merged
            isStateLoaded = true

            if (needClearCache) {
                repository.clearRouteCache()
            }
            if (hadPendingMutations) {
                repository.saveAppState(merged)
            }

            val noSavedTrips = merged.trips.isEmpty()
            val active = if (noSavedTrips) {
                GuangzhouDemoData.createBlankTrip(title = "待创建行程", city = "广州")
            } else {
                merged.trips.firstOrNull { it.id == merged.activeTripId } ?: merged.trips.first()
            }
            val effectiveKey = repository.getEffectiveWebServiceKey(merged)
            val validLegKeys = computeValidLegKeys(active)
            _uiState.update { prev ->
                prev.copy(
                    trips = merged.trips,
                    activeTrip = active,
                    legsById = emptyMap(),
                    selectedTravelerId = prev.selectedTravelerId?.takeIf { sel -> active.travelers.any { it.id == sel } },
                    selectedLegId = prev.selectedLegId?.takeIf { it in validLegKeys },
                    schedule = ScheduleCalculator.calculate(active, emptyMap()),
                    customWebServiceKey = merged.customWebServiceKey,
                    effectiveWebServiceKey = effectiveKey,
                    hasBuildWebServiceKey = repository.hasBuildTimeWebServiceKey(),
                    forceDemoRouting = merged.forceDemoRouting,
                    isDarkMap = merged.isDarkMap,
                    forceDemoMap = merged.forceDemoMap,
                    lastRoutingError = null,
                    showCreateTripPrompt = noSavedTrips,
                    poiResults = if (prev.isSearchingPoi) prev.poiResults else GuangzhouDemoData.presetsForCity(active.city)
                )
            }
            if (!noSavedTrips) {
                recomputeMissingLegs(forceRefresh = needClearCache)
            }
        }
    }

    /**
     * Applies a state mutation safely across the cold-start window:
     * - Before disk state has loaded: queues the transform in [pendingMutations] and updates
     *   in-memory [appState] for immediate UI feedback WITHOUT writing bootstrap state to disk.
     * - After disk state has loaded: applies and persists atomically via [repository].
     */
    private fun commitAppStateMutation(
        clearCache: Boolean = false,
        mutation: (LocalAppState) -> LocalAppState
    ): Boolean {
        val next = mutation(appState)
        if (!isStateLoaded) {
            pendingMutations += mutation
            if (clearCache) {
                pendingClearRouteCache = true
            }
            appState = next
            return true
        }

        if (next == appState && !clearCache) {
            return false
        }
        appState = next
        if (clearCache) {
            repository.clearRouteCache()
        }
        repository.saveAppState(appState)
        return true
    }

    private fun buildBootstrapAppState(): LocalAppState {
        val defaultTrip = GuangzhouDemoData.createDefaultGuangzhouTrip()
        return LocalAppState(
            trips = listOf(defaultTrip),
            activeTripId = defaultTrip.id
        )
    }

    private fun buildUiStateFromAppState(source: LocalAppState): TripUiState {
        val noSavedTrips = source.trips.isEmpty()
        val active = if (noSavedTrips) {
            GuangzhouDemoData.createBlankTrip(title = "待创建行程", city = "广州")
        } else {
            source.trips.firstOrNull { it.id == source.activeTripId } ?: source.trips.first()
        }
        val effectiveKey = repository.getEffectiveWebServiceKey(source)
        return TripUiState(
            trips = source.trips,
            activeTrip = active,
            schedule = ScheduleCalculator.calculate(active, emptyMap()),
            customWebServiceKey = source.customWebServiceKey,
            effectiveWebServiceKey = effectiveKey,
            hasBuildWebServiceKey = repository.hasBuildTimeWebServiceKey(),
            forceDemoRouting = source.forceDemoRouting,
            isDarkMap = source.isDarkMap,
            forceDemoMap = source.forceDemoMap,
            showCreateTripPrompt = noSavedTrips,
            poiResults = GuangzhouDemoData.presetsForCity(active.city)
        )
    }

    fun dismissCreateTripPrompt() {
        if (_uiState.value.trips.isNotEmpty()) {
            _uiState.update { it.copy(showCreateTripPrompt = false) }
        }
    }

    fun selectTrip(tripId: String) {
        if (isStateLoaded && appState.trips.none { it.id == tripId }) return
        commitAppStateMutation { s ->
            if (s.trips.any { it.id == tripId }) s.copy(activeTripId = tripId) else s
        }
        val target = appState.trips.firstOrNull { it.id == appState.activeTripId } ?: return
        routingJob?.cancel()
        routingGeneration++
        cancelActivePoiSearch()
        _uiState.update {
            it.copy(
                activeTrip = target,
                legsById = emptyMap(),
                selectedTravelerId = null,
                selectedLegId = null,
                lastRoutingError = null,
                isRouting = false,
                isSearchingPoi = false,
                showCreateTripPrompt = false,
                poiResults = GuangzhouDemoData.presetsForCity(target.city),
                schedule = ScheduleCalculator.calculate(target, emptyMap())
            )
        }
        recomputeMissingLegs(forceRefresh = false)
    }

    fun createNewTrip(title: String, city: String) {
        val newTrip = GuangzhouDemoData.createBlankTrip(title, city)
        commitAppStateMutation { s ->
            val deduped = s.trips.filterNot { it.id == newTrip.id }
            s.copy(
                trips = deduped + newTrip,
                activeTripId = newTrip.id,
                hasInitializedUserTrips = true
            )
        }
        routingJob?.cancel()
        routingGeneration++
        cancelActivePoiSearch()
        _uiState.update {
            it.copy(
                trips = appState.trips,
                activeTrip = newTrip,
                legsById = emptyMap(),
                selectedTravelerId = null,
                selectedLegId = null,
                lastRoutingError = null,
                isRouting = false,
                isSearchingPoi = false,
                showCreateTripPrompt = false,
                poiResults = GuangzhouDemoData.presetsForCity(newTrip.city),
                schedule = ScheduleCalculator.calculate(newTrip, emptyMap()),
                statusBanner = "已创建新行程「${newTrip.title}」，先设置出发起点吧"
            )
        }
        recomputeMissingLegs(forceRefresh = false)
    }

    fun renameTrip(tripId: String, newTitle: String, newCity: String) {
        val existing = appState.trips.firstOrNull { it.id == tripId }
        if (isStateLoaded && existing == null) return
        val oldCity = existing?.city

        val changed = commitAppStateMutation { s ->
            s.copy(
                trips = s.trips.map { t ->
                    if (t.id == tripId) {
                        t.copy(
                            title = newTitle.trim().ifBlank { t.title },
                            city = newCity.trim().ifBlank { t.city }
                        )
                    } else t
                }
            )
        }
        if (!changed) return

        val renamed = appState.trips.firstOrNull { it.id == tripId } ?: return
        val cityChanged = oldCity != renamed.city
        val isActive = _uiState.value.activeTrip.id == tripId

        if (isActive && cityChanged) {
            cancelActivePoiSearch()
        }
        _uiState.update { state ->
            state.copy(
                trips = appState.trips,
                activeTrip = if (isActive) renamed else state.activeTrip,
                isSearchingPoi = if (isActive && cityChanged) false else state.isSearchingPoi,
                poiResults = if (isActive && cityChanged) GuangzhouDemoData.presetsForCity(renamed.city) else state.poiResults,
                statusBanner = "已更新行程「${renamed.title}」"
            )
        }
        if (isActive && cityChanged) {
            recomputeMissingLegs(forceRefresh = true)
        }
    }

    fun deleteTrip(tripId: String) {
        if (isStateLoaded && appState.trips.none { it.id == tripId }) return
        val targetTrip = appState.trips.firstOrNull { it.id == tripId }
        val targetTitle = targetTrip?.title ?: "行程"
        val fallbackCity = targetTrip?.city ?: "广州"
        val deletingActive = _uiState.value.activeTrip.id == tripId

        val changed = commitAppStateMutation { s ->
            if (s.trips.none { it.id == tripId }) {
                s
            } else {
                val remaining = s.trips.filterNot { it.id == tripId }
                if (remaining.isEmpty()) {
                    s.copy(
                        trips = emptyList(),
                        activeTripId = null,
                        hasInitializedUserTrips = true
                    )
                } else {
                    val nextActiveId = if (s.activeTripId == tripId) remaining.first().id else s.activeTripId
                    s.copy(
                        trips = remaining,
                        activeTripId = nextActiveId,
                        hasInitializedUserTrips = true
                    )
                }
            }
        }
        if (!changed) return

        val remaining = appState.trips
        if (remaining.isEmpty()) {
            routingJob?.cancel()
            routingGeneration++
            cancelActivePoiSearch()
            val placeholder = GuangzhouDemoData.createBlankTrip(title = "待创建行程", city = fallbackCity)
            _uiState.update { state ->
                state.copy(
                    trips = emptyList(),
                    activeTrip = placeholder,
                    legsById = emptyMap(),
                    selectedTravelerId = null,
                    selectedLegId = null,
                    lastRoutingError = null,
                    isRouting = false,
                    isSearchingPoi = false,
                    showCreateTripPrompt = true,
                    poiResults = GuangzhouDemoData.presetsForCity(fallbackCity),
                    schedule = ScheduleCalculator.calculate(placeholder, emptyMap()),
                    statusBanner = "已删除「$targetTitle」，请创建你的新行程"
                )
            }
            return
        }

        val nextActive = remaining.firstOrNull { it.id == appState.activeTripId } ?: remaining.first()
        if (deletingActive) {
            routingJob?.cancel()
            routingGeneration++
            cancelActivePoiSearch()
        }
        _uiState.update { state ->
            if (deletingActive) {
                state.copy(
                    trips = remaining,
                    activeTrip = nextActive,
                    legsById = emptyMap(),
                    selectedTravelerId = null,
                    selectedLegId = null,
                    lastRoutingError = null,
                    isRouting = false,
                    isSearchingPoi = false,
                    showCreateTripPrompt = false,
                    poiResults = GuangzhouDemoData.presetsForCity(nextActive.city),
                    schedule = ScheduleCalculator.calculate(nextActive, emptyMap()),
                    statusBanner = "已删除行程「$targetTitle」"
                )
            } else {
                state.copy(
                    trips = remaining,
                    showCreateTripPrompt = false,
                    statusBanner = "已删除行程「$targetTitle」"
                )
            }
        }
        if (deletingActive && nextActive.stops.isNotEmpty()) {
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
        val newTravelerId = "trav_${UUID.randomUUID().toString().take(8)}"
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
                    id = newTravelerId,
                    name = name.ifBlank { "成员${trip.travelers.size + 1}" },
                    colorHex = color,
                    origin = origin,
                    mode = mode,
                    departMinuteOfDay = clampedDepart
                )
                trip.copy(travelers = trip.travelers.filterNot { it.id == newTravelerId } + newTraveler)
            }
        }
    }

    fun setInitialOrigin(place: PoiPlace) {
        addOrUpdateTraveler(
            existingId = null,
            name = "我",
            origin = place,
            mode = TransportMode.TRANSIT,
            colorHex = TravelerColorPalette[0],
            departMinute = 9 * 60 + 30
        )
        _uiState.update {
            it.copy(statusBanner = "已设出发起点「${place.name}」，可继续添加途经点、同伴或汇合点")
        }
    }

    fun removeTraveler(travelerId: String) {
        val removedName = _uiState.value.activeTrip.travelers.firstOrNull { it.id == travelerId }?.name
        updateActiveTrip(recomputeLegs = true) { trip ->
            if (trip.travelers.none { it.id == travelerId }) return@updateActiveTrip trip
            trip.copy(
                travelers = trip.travelers.filterNot { it.id == travelerId },
                selectedOptionIndices = trip.selectedOptionIndices.filterKeys { !it.startsWith("approach:$travelerId->") }
            )
        }
        if (removedName != null) {
            _uiState.update { it.copy(statusBanner = "已移除成员「$removedName」") }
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

        commitAppStateMutation { s ->
            val activeId = s.activeTripId ?: s.trips.firstOrNull()?.id
            s.copy(
                trips = s.trips.map { t ->
                    if (t.id == activeId) {
                        t.copy(selectedOptionIndices = t.selectedOptionIndices + (legId to optionIndex))
                    } else t
                }
            )
        }

        val updatedTrip = appState.trips.firstOrNull { it.id == appState.activeTripId } ?: appState.trips.first()
        _uiState.update { state ->
            val newLegs = state.legsById + (legId to updatedLeg)
            state.copy(
                trips = appState.trips,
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
                    if (s.id == stopId) s.copy(stayMinutes = (s.stayMinutes + deltaMinutes).coerceIn(0, 480))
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

    /**
     * Sets or updates the group meeting point (Stop 0).
     * - Supports picking a specific traveler's starting point (`stayMinutes = 0` -> meet up and immediately
     *   set off together toward the scenic stops!) or any custom rendezvous location / first attraction.
     * - If Stop 0 was previously a real scenic attraction (`stayMinutes > 0`) and not already a traveler's
     *   origin, setting a 0-min meetup point prepends it in front of Stop 0 so the scenic attraction is
     *   preserved as the first destination they visit together after meeting up.
     */
    fun setMeetingPoint(place: PoiPlace, stayMinutes: Int = 0, note: String = "") {
        val clampedStay = stayMinutes.coerceIn(0, 480)
        val cleanNote = note.trim()
        val newMeetStopId = "stop_${UUID.randomUUID().toString().take(8)}"

        updateActiveTrip(recomputeLegs = true) { trip ->
            if (trip.stops.isEmpty()) {
                val meetStop = TripStop(
                    id = newMeetStopId,
                    name = place.name,
                    address = place.address,
                    point = place.point,
                    stayMinutes = clampedStay,
                    note = cleanNote
                )
                trip.copy(stops = listOf(meetStop))
            } else {
                val first = trip.stops.first()
                // Idempotent when selecting the exact same spot as current Stop 0: keep legs & selected options intact
                if (ScheduleCalculator.isSameSpot(first.point, first.name, place.point, place.name)) {
                    val updatedFirst = first.copy(
                        stayMinutes = clampedStay,
                        note = cleanNote.ifEmpty { first.note }
                    )
                    return@updateActiveTrip if (updatedFirst == first) trip
                    else trip.copy(stops = listOf(updatedFirst) + trip.stops.drop(1))
                }

                val firstWasPureMeetup = first.stayMinutes == 0 ||
                    trip.travelers.any { t ->
                        ScheduleCalculator.isSameSpot(t.origin.point, t.origin.name, first.point, first.name)
                    }

                if (firstWasPureMeetup || clampedStay > 0) {
                    val tailStops = trip.stops.drop(1)
                    val matchedNext = tailStops.firstOrNull()?.takeIf {
                        ScheduleCalculator.isSameSpot(it.point, it.name, place.point, place.name)
                    }

                    if (matchedNext != null) {
                        // Reuse Stop 1's ID so existing sharedLegModes & options for Stop 1 -> Stop 2 stay intact
                        val promotedFirst = matchedNext.copy(
                            name = place.name.ifBlank { matchedNext.name },
                            address = place.address.ifBlank { matchedNext.address },
                            point = place.point,
                            stayMinutes = clampedStay,
                            note = cleanNote
                        )
                        val remainingTail = tailStops.drop(1)
                        val extraDupIds = remainingTail
                            .filter { ScheduleCalculator.isSameSpot(it.point, it.name, promotedFirst.point, promotedFirst.name) }
                            .mapTo(hashSetOf()) { it.id }
                        val finalTail = remainingTail.filterNot { it.id in extraDupIds }
                        val prunedIds = extraDupIds + first.id
                        trip.copy(
                            stops = listOf(promotedFirst) + finalTail,
                            sharedLegModes = trip.sharedLegModes.filterKeys { key ->
                                prunedIds.none { id -> key.contains(id) }
                            },
                            selectedOptionIndices = trip.selectedOptionIndices.filterKeys { key ->
                                prunedIds.none { id -> key.contains(id) } && !key.startsWith("approach:")
                            }
                        )
                    } else {
                        val replacedFirst = first.copy(
                            name = place.name.ifBlank { first.name },
                            address = place.address.ifBlank { first.address },
                            point = place.point,
                            stayMinutes = clampedStay,
                            note = cleanNote
                        )
                        val extraDupIds = tailStops
                            .filter { ScheduleCalculator.isSameSpot(it.point, it.name, replacedFirst.point, replacedFirst.name) }
                            .mapTo(hashSetOf()) { it.id }
                        val finalTail = tailStops.filterNot { it.id in extraDupIds }
                        trip.copy(
                            stops = listOf(replacedFirst) + finalTail,
                            sharedLegModes = if (extraDupIds.isNotEmpty()) {
                                trip.sharedLegModes.filterKeys { key -> extraDupIds.none { id -> key.contains(id) } }
                            } else trip.sharedLegModes,
                            selectedOptionIndices = trip.selectedOptionIndices.filterKeys { key ->
                                !key.contains(first.id) && extraDupIds.none { id -> key.contains(id) }
                            }
                        )
                    }
                } else {
                    val prepended = TripStop(
                        id = newMeetStopId,
                        name = place.name,
                        address = place.address,
                        point = place.point,
                        stayMinutes = 0,
                        note = cleanNote
                    )
                    val duplicateIds = trip.stops
                        .filter { ScheduleCalculator.isSameSpot(it.point, it.name, place.point, place.name) }
                        .mapTo(hashSetOf()) { it.id }
                    val dedupedExisting = trip.stops.filterNot { it.id in duplicateIds }
                    trip.copy(
                        stops = listOf(prepended) + dedupedExisting,
                        sharedLegModes = if (duplicateIds.isNotEmpty()) {
                            trip.sharedLegModes.filterKeys { key -> duplicateIds.none { id -> key.contains(id) } }
                        } else trip.sharedLegModes,
                        selectedOptionIndices = if (duplicateIds.isNotEmpty()) {
                            trip.selectedOptionIndices.filterKeys { key -> duplicateIds.none { id -> key.contains(id) } }
                        } else trip.selectedOptionIndices
                    )
                }
            }
        }
    }

    fun addStop(place: PoiPlace, stayMinutes: Int = 90) {
        val newStop = TripStop(
            id = "stop_${UUID.randomUUID().toString().take(8)}",
            name = place.name,
            address = place.address,
            point = place.point,
            stayMinutes = stayMinutes.coerceIn(0, 480)
        )
        updateActiveTrip(recomputeLegs = true) { trip ->
            trip.copy(stops = trip.stops.filterNot { it.id == newStop.id } + newStop)
        }
    }

    fun updateStop(
        stopId: String,
        newPlace: PoiPlace,
        note: String,
        stayMinutes: Int
    ) {
        val existingStop = _uiState.value.activeTrip.stops.firstOrNull { it.id == stopId } ?: return
        val clampedStay = stayMinutes.coerceIn(0, 480)
        val cleanNote = note.trim()
        val placeChanged = existingStop.point != newPlace.point || existingStop.name != newPlace.name

        updateActiveTrip(recomputeLegs = placeChanged) { trip ->
            val updatedStops = trip.stops.map { s ->
                if (s.id == stopId) {
                    s.copy(
                        name = newPlace.name.ifBlank { s.name },
                        address = newPlace.address.ifBlank { s.address },
                        point = newPlace.point,
                        stayMinutes = clampedStay,
                        note = cleanNote
                    )
                } else {
                    s
                }
            }
            val cleanedOptions = if (placeChanged) {
                trip.selectedOptionIndices.filterKeys { key -> !key.contains(stopId) }
            } else {
                trip.selectedOptionIndices
            }
            trip.copy(
                stops = updatedStops,
                selectedOptionIndices = cleanedOptions
            )
        }
    }

    fun removeStop(stopId: String) {
        updateActiveTrip(recomputeLegs = true) { trip ->
            if (trip.stops.none { it.id == stopId }) return@updateActiveTrip trip
            trip.copy(
                stops = trip.stops.filterNot { it.id == stopId },
                sharedLegModes = trip.sharedLegModes.filterKeys { !it.contains(stopId) },
                selectedOptionIndices = trip.selectedOptionIndices.filterKeys { !it.contains(stopId) }
            )
        }
    }

    fun searchPoi(keyword: String) {
        val gen = ++poiSearchGeneration
        poiSearchJob?.cancel()
        poiSearchJob = null
        if (keyword.isBlank()) {
            val presets = GuangzhouDemoData.presetsForCity(_uiState.value.activeTrip.city)
            _uiState.update { it.copy(poiResults = presets, isSearchingPoi = false) }
            return
        }
        val targetTripId = _uiState.value.activeTrip.id
        val targetCity = _uiState.value.activeTrip.city
        val targetKey = _uiState.value.effectiveWebServiceKey
        poiSearchJob = scope.launch {
            if (poiDebounceMs > 0L) delay(poiDebounceMs)
            _uiState.update { state ->
                if (gen != poiSearchGeneration || state.activeTrip.id != targetTripId) state
                else state.copy(isSearchingPoi = true)
            }
            val result = routingClient.searchPoi(
                keyword = keyword,
                city = targetCity,
                webServiceKey = targetKey
            )
            _uiState.update { state ->
                if (gen != poiSearchGeneration || state.activeTrip.id != targetTripId) {
                    state
                } else {
                    state.copy(
                        poiResults = result.places,
                        isSearchingPoi = false,
                        statusBanner = result.liveErrorMessage ?: state.statusBanner
                    )
                }
            }
        }
    }

    fun exportShareCode(): String = TripShareCodec.encode(_uiState.value.activeTrip)

    fun importShareCode(raw: String): Result<Trip> {
        val result = TripShareCodec.decode(raw)
        result.onSuccess { imported ->
            commitAppStateMutation { s ->
                val deduped = s.trips.filterNot { it.id == imported.id }
                s.copy(
                    trips = deduped + imported,
                    activeTripId = imported.id,
                    hasInitializedUserTrips = true
                )
            }
            routingJob?.cancel()
            routingGeneration++
            cancelActivePoiSearch()
            _uiState.update {
                it.copy(
                    trips = appState.trips,
                    activeTrip = imported,
                    legsById = emptyMap(),
                    selectedTravelerId = null,
                    selectedLegId = null,
                    lastRoutingError = null,
                    isRouting = false,
                    isSearchingPoi = false,
                    showCreateTripPrompt = false,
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
        commitAppStateMutation(clearCache = true) { s ->
            s.copy(
                customWebServiceKey = trimmed,
                forceDemoRouting = if (trimmed.isNotEmpty()) false else s.forceDemoRouting && !disableLive
            )
        }
        val effective = repository.getEffectiveWebServiceKey(appState)
        _uiState.update {
            it.copy(
                customWebServiceKey = appState.customWebServiceKey,
                effectiveWebServiceKey = effective,
                forceDemoRouting = appState.forceDemoRouting,
                legsById = emptyMap(),
                lastRoutingError = null,
                statusBanner = if (effective.isNotBlank()) "已启用高德实时路径规划与搜索" else "已切回离线演示模式"
            )
        }
        recomputeMissingLegs(forceRefresh = true)
    }

    fun toggleDemoRoutingOverride() {
        commitAppStateMutation { s ->
            s.copy(forceDemoRouting = !s.forceDemoRouting)
        }
        val effective = repository.getEffectiveWebServiceKey(appState)
        _uiState.update {
            it.copy(
                forceDemoRouting = appState.forceDemoRouting,
                effectiveWebServiceKey = effective,
                legsById = emptyMap(),
                lastRoutingError = null,
                statusBanner = if (effective.isNotBlank()) "已恢复高德实时算路" else "已切换为离线演示算路"
            )
        }
        recomputeMissingLegs(forceRefresh = true)
    }

    fun toggleDemoMapOverride() {
        commitAppStateMutation { s ->
            s.copy(forceDemoMap = !s.forceDemoMap)
        }
        _uiState.update { it.copy(forceDemoMap = appState.forceDemoMap) }
    }

    fun toggleDarkMap() {
        commitAppStateMutation { s ->
            s.copy(isDarkMap = !s.isDarkMap)
        }
        _uiState.update { it.copy(isDarkMap = appState.isDarkMap) }
    }

    fun setStopStayMinutes(stopId: String, stayMinutes: Int) {
        updateActiveTrip { trip ->
            trip.copy(
                stops = trip.stops.map { s ->
                    if (s.id == stopId) s.copy(stayMinutes = stayMinutes.coerceIn(0, 480)) else s
                }
            )
        }
    }

    fun refreshAllRoutes() {
        if (!isStateLoaded) {
            pendingClearRouteCache = true
            return
        }
        repository.clearRouteCache()
        _uiState.update { it.copy(legsById = emptyMap(), lastRoutingError = null) }
        recomputeMissingLegs(forceRefresh = true)
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    public override fun onCleared() {
        super.onCleared()
        routingJob?.cancel()
        poiSearchJob?.cancel()
        customScope?.cancel()
        repository.close()
    }

    private fun sanitizeTripLegMaps(trip: Trip): Trip {
        val validSharedKeys = buildSet {
            for (i in 0 until trip.stops.lastIndex) {
                add(trip.sharedLegKey(trip.stops[i].id, trip.stops[i + 1].id))
            }
        }
        val validAllKeys = computeValidLegKeys(trip)
        val cleanedModes = if (trip.sharedLegModes.keys.all { it in validSharedKeys }) {
            trip.sharedLegModes
        } else {
            trip.sharedLegModes.filterKeys { it in validSharedKeys }
        }
        val cleanedOptions = if (trip.selectedOptionIndices.keys.all { it in validAllKeys }) {
            trip.selectedOptionIndices
        } else {
            trip.selectedOptionIndices.filterKeys { it in validAllKeys }
        }
        return if (cleanedModes === trip.sharedLegModes && cleanedOptions === trip.selectedOptionIndices) {
            trip
        } else {
            trip.copy(
                sharedLegModes = cleanedModes,
                selectedOptionIndices = cleanedOptions
            )
        }
    }

    private fun updateActiveTrip(
        recomputeLegs: Boolean = false,
        transform: (Trip) -> Trip
    ) {
        if (isStateLoaded && appState.trips.isEmpty()) return
        val current = _uiState.value.activeTrip
        if (isStateLoaded && sanitizeTripLegMaps(transform(current)) == current) return

        val changed = commitAppStateMutation { s ->
            val activeId = s.activeTripId ?: s.trips.firstOrNull()?.id ?: return@commitAppStateMutation s
            s.copy(
                trips = s.trips.map { t ->
                    if (t.id == activeId) sanitizeTripLegMaps(transform(t)) else t
                }
            )
        }
        if (!changed || appState.trips.isEmpty()) return

        val updated = appState.trips.firstOrNull { it.id == appState.activeTripId } ?: appState.trips.first()
        val validLegKeys = computeValidLegKeys(updated)
        val validTravelerIds = updated.travelers.mapTo(hashSetOf()) { it.id }

        _uiState.update { state ->
            val filteredLegs = filterMatchingLegs(updated, state.legsById)
            val nextSelectedTraveler = state.selectedTravelerId?.takeIf { it in validTravelerIds }
            val nextSelectedLeg = state.selectedLegId?.takeIf { it in validLegKeys }
            state.copy(
                trips = appState.trips,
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
        if (!isStateLoaded) return
        routingJob?.cancel()
        val generation = ++routingGeneration
        routingJob = scope.launch {
            val trip = _uiState.value.activeTrip
            val key = _uiState.value.effectiveWebServiceKey
            val snapshotExisting = if (forceRefresh) emptyMap() else _uiState.value.legsById
            val firstStop = trip.stops.firstOrNull()
            if (firstStop == null) {
                _uiState.update { state ->
                    if (generation != routingGeneration || state.activeTrip.id != trip.id) state
                    else state.copy(
                        legsById = emptyMap(),
                        lastRoutingError = null,
                        schedule = ScheduleCalculator.calculate(state.activeTrip, emptyMap()),
                        isRouting = false
                    )
                }
                return@launch
            }

            _uiState.update { state ->
                if (generation != routingGeneration || state.activeTrip.id != trip.id) state
                else state.copy(isRouting = true)
            }

            val fetchResults: List<Pair<String, RouteFetchResult>> = supervisorScope {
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
                                    val res = routingClient.computeLeg(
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
                                    val resolvedLeg = if (savedOpt != null) applyTransitOption(res.leg, savedOpt) ?: res.leg else res.leg
                                    legId to res.copy(leg = resolvedLeg)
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
                                    val res = routingClient.computeLeg(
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
                                    val resolvedLeg = if (savedOpt != null) applyTransitOption(res.leg, savedOpt) ?: res.leg else res.leg
                                    legId to res.copy(leg = resolvedLeg)
                                }.getOrNull()
                            })
                        }
                    }
                }
                tasks.awaitAll().filterNotNull()
            }

            val computedLegs = fetchResults.associate { it.first to it.second.leg }
            val batchError = fetchResults.firstNotNullOfOrNull { it.second.liveErrorMessage }

            _uiState.update { state ->
                // Guard against stale async completion after user switched trips or started a newer routing batch
                if (generation != routingGeneration || state.activeTrip.id != trip.id) {
                    return@update state
                }
                val validKeys = computeValidLegKeys(state.activeTrip)
                val baseLegs = if (forceRefresh) emptyMap() else state.legsById
                val merged = (baseLegs + computedLegs).filterKeys { it in validKeys }.mapValues { (legId, leg) ->
                    val savedOpt = state.activeTrip.selectedOptionIndices[legId]
                    if (savedOpt != null && savedOpt != leg.selectedOptionIndex) {
                        applyTransitOption(leg, savedOpt) ?: leg
                    } else {
                        leg
                    }
                }
                val realComputedLegs = computedLegs.values.filter { it.distanceMeters > 0 || it.durationSec > 0 }
                val updatedError = when {
                    key.isBlank() -> null
                    batchError != null -> batchError
                    realComputedLegs.any { it.isLiveAmapData } -> null
                    else -> state.lastRoutingError
                }
                state.copy(
                    legsById = merged,
                    schedule = ScheduleCalculator.calculate(state.activeTrip, merged),
                    isRouting = false,
                    lastRoutingError = updatedError,
                    statusBanner = batchError ?: state.statusBanner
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

    private fun filterMatchingLegs(
        trip: Trip,
        legsById: Map<String, ComputedLeg>
    ): Map<String, ComputedLeg> {
        val firstStop = trip.stops.firstOrNull() ?: return emptyMap()
        val result = LinkedHashMap<String, ComputedLeg>(legsById.size)
        trip.travelers.forEach { traveler ->
            val legId = trip.approachLegKey(traveler.id, firstStop.id)
            val prev = legsById[legId]
            if (prev != null &&
                prev.mode == traveler.mode &&
                prev.fromPoint == traveler.origin.point &&
                prev.toPoint == firstStop.point &&
                prev.fromName == traveler.origin.name &&
                prev.toName == firstStop.name
            ) {
                result[legId] = prev
            }
        }
        for (i in 0 until trip.stops.lastIndex) {
            val from = trip.stops[i]
            val to = trip.stops[i + 1]
            val legId = trip.sharedLegKey(from.id, to.id)
            val expectedMode = trip.sharedLegModes[legId] ?: TransportMode.TRANSIT
            val prev = legsById[legId]
            if (prev != null &&
                prev.mode == expectedMode &&
                prev.fromPoint == from.point &&
                prev.toPoint == to.point &&
                prev.fromName == from.name &&
                prev.toName == to.name
            ) {
                result[legId] = prev
            }
        }
        return result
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

    companion object {
        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val app = extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                    ?: TripMapApplication.instance
                return TripViewModel(app) as T
            }
        }
    }
}
