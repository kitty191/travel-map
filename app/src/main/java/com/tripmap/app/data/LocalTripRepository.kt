package com.tripmap.app.data

import android.content.Context
import com.tripmap.app.BuildConfig
import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.Trip
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@Serializable
data class LocalAppState(
    val trips: List<Trip> = emptyList(),
    val activeTripId: String? = null,
    val customWebServiceKey: String = "",
    val forceDemoRouting: Boolean = false
)

@Serializable
data class CachedRouteEntry(
    val cacheKey: String,
    val savedAtEpochMs: Long,
    val leg: ComputedLeg
)

class LocalTripRepository(
    baseDir: File,
    private val buildWebServiceKey: String = BuildConfig.AMAP_WEB_SERVICE_KEY.trim()
) {
    constructor(context: Context) : this(context.filesDir)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val stateFile = File(baseDir, "tripmap_state_v1.json")
    private val routeCacheFile = File(baseDir, "tripmap_route_cache_v1.json")

    private val routeCacheMemory = ConcurrentHashMap<String, CachedRouteEntry>()

    private val stateWriteLock = Any()
    private val cacheWriteLock = Any()

    private val pendingState = AtomicReference<LocalAppState?>(null)
    private val stateWriteScheduled = AtomicBoolean(false)
    private val cacheWriteScheduled = AtomicBoolean(false)

    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tripmap-storage-io").apply { isDaemon = true }
    }

    init {
        loadRouteCache()
    }

    fun loadAppState(): LocalAppState {
        synchronized(stateWriteLock) {
            if (!stateFile.exists()) {
                val defaultTrip = GuangzhouDemoData.createDefaultGuangzhouTrip()
                val initial = LocalAppState(
                    trips = listOf(defaultTrip),
                    activeTripId = defaultTrip.id
                )
                writeFileAtomically(stateFile, json.encodeToString(initial))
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
    }

    fun saveAppState(state: LocalAppState) {
        pendingState.set(state)
        if (stateWriteScheduled.compareAndSet(false, true)) {
            ioExecutor.execute {
                while (true) {
                    stateWriteScheduled.set(false)
                    val snapshot = pendingState.getAndSet(null) ?: break
                    synchronized(stateWriteLock) {
                        runCatching {
                            writeFileAtomically(stateFile, json.encodeToString(snapshot))
                        }
                    }
                    if (pendingState.get() == null) break
                }
            }
        }
    }

    fun hasBuildTimeWebServiceKey(): Boolean = buildWebServiceKey.isNotEmpty()

    fun getEffectiveWebServiceKey(state: LocalAppState): String {
        if (state.forceDemoRouting) return ""
        val custom = state.customWebServiceKey.trim()
        return custom.ifEmpty { buildWebServiceKey }
    }

    fun getCachedRoute(cacheKey: String, maxAgeMs: Long = 24L * 3600L * 1000L): ComputedLeg? {
        val entry = routeCacheMemory[cacheKey] ?: return null
        if (System.currentTimeMillis() - entry.savedAtEpochMs > maxAgeMs) {
            routeCacheMemory.remove(cacheKey, entry)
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
        schedulePersistRouteCache()
    }

    fun clearRouteCache() {
        routeCacheMemory.clear()
        ioExecutor.execute {
            synchronized(cacheWriteLock) {
                runCatching { routeCacheFile.delete() }
            }
        }
    }

    internal fun awaitPendingWritesForTest(timeoutMs: Long = 5000L) {
        ioExecutor.submit {}.get(timeoutMs, TimeUnit.MILLISECONDS)
    }

    private fun loadRouteCache() {
        synchronized(cacheWriteLock) {
            if (!routeCacheFile.exists()) return
            runCatching {
                val list = json.decodeFromString<List<CachedRouteEntry>>(routeCacheFile.readText(Charsets.UTF_8))
                list.forEach { routeCacheMemory[it.cacheKey] = it }
            }
        }
    }

    private fun schedulePersistRouteCache() {
        if (cacheWriteScheduled.compareAndSet(false, true)) {
            ioExecutor.execute {
                cacheWriteScheduled.set(false)
                synchronized(cacheWriteLock) {
                    runCatching {
                        val snapshot = routeCacheMemory.values.toList()
                            .sortedByDescending { it.savedAtEpochMs }
                            .take(120)
                        writeFileAtomically(routeCacheFile, json.encodeToString(snapshot))
                    }
                }
            }
        }
    }

    private fun writeFileAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.${Thread.currentThread().id}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }
}
