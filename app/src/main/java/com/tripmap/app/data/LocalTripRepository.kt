package com.tripmap.app.data

import android.content.Context
import com.tripmap.app.BuildConfig
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.Trip
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class LocalAppState(
    val trips: List<Trip> = emptyList(),
    val activeTripId: String? = null,
    val customWebServiceKey: String = ""
)

@Serializable
data class CachedRouteEntry(
    val cacheKey: String,
    val savedAtEpochMs: Long,
    val leg: ComputedLeg
)

class LocalTripRepository(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val stateFile = File(context.filesDir, "tripmap_state_v1.json")
    private val routeCacheFile = File(context.filesDir, "tripmap_route_cache_v1.json")

    private val routeCacheMemory = mutableMapOf<String, CachedRouteEntry>()

    init {
        loadRouteCache()
    }

    fun loadAppState(): LocalAppState {
        if (!stateFile.exists()) {
            val defaultTrip = GuangzhouDemoData.createDefaultGuangzhouTrip()
            val initial = LocalAppState(
                trips = listOf(defaultTrip),
                activeTripId = defaultTrip.id
            )
            saveAppState(initial)
            return initial
        }
        return runCatching {
            val loaded = json.decodeFromString<LocalAppState>(stateFile.readText(Charsets.UTF_8))
            if (loaded.trips.isEmpty()) {
                val defaultTrip = GuangzhouDemoData.createDefaultGuangzhouTrip()
                loaded.copy(trips = listOf(defaultTrip), activeTripId = defaultTrip.id)
            } else {
                loaded
            }
        }.getOrElse {
            val defaultTrip = GuangzhouDemoData.createDefaultGuangzhouTrip()
            LocalAppState(trips = listOf(defaultTrip), activeTripId = defaultTrip.id)
        }
    }

    fun saveAppState(state: LocalAppState) {
        runCatching {
            val tmp = File(stateFile.parentFile, "${stateFile.name}.tmp")
            tmp.writeText(json.encodeToString(state), Charsets.UTF_8)
            tmp.renameTo(stateFile)
        }
    }

    fun getEffectiveWebServiceKey(state: LocalAppState): String {
        val custom = state.customWebServiceKey.trim()
        return custom.ifEmpty { BuildConfig.AMAP_WEB_SERVICE_KEY.trim() }
    }

    fun getCachedRoute(cacheKey: String, maxAgeMs: Long = 24L * 3600L * 1000L): ComputedLeg? {
        val entry = routeCacheMemory[cacheKey] ?: return null
        if (System.currentTimeMillis() - entry.savedAtEpochMs > maxAgeMs) {
            routeCacheMemory.remove(cacheKey)
            return null
        }
        return entry.leg
    }

    fun putCachedRoute(cacheKey: String, leg: ComputedLeg) {
        routeCacheMemory[cacheKey] = CachedRouteEntry(
            cacheKey = cacheKey,
            savedAtEpochMs = System.currentTimeMillis(),
            leg = leg
        )
        persistRouteCache()
    }

    fun clearRouteCache() {
        routeCacheMemory.clear()
        runCatching { routeCacheFile.delete() }
    }

    private fun loadRouteCache() {
        if (!routeCacheFile.exists()) return
        runCatching {
            val list = json.decodeFromString<List<CachedRouteEntry>>(routeCacheFile.readText(Charsets.UTF_8))
            list.forEach { routeCacheMemory[it.cacheKey] = it }
        }
    }

    private fun persistRouteCache() {
        runCatching {
            val trimmed = routeCacheMemory.values
                .sortedByDescending { it.savedAtEpochMs }
                .take(120)
            val tmp = File(routeCacheFile.parentFile, "${routeCacheFile.name}.tmp")
            tmp.writeText(json.encodeToString(trimmed), Charsets.UTF_8)
            tmp.renameTo(routeCacheFile)
        }
    }
}
