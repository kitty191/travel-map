package com.tripmap.app.data

import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.LegType
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.RouteStep
import com.tripmap.app.model.TransitPlanOption
import com.tripmap.app.model.TransportMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class RouteFetchResult(
    val leg: ComputedLeg,
    val liveErrorMessage: String? = null
)

data class PoiSearchResult(
    val places: List<PoiPlace>,
    val liveErrorMessage: String? = null
)

interface RoutingClient {
    suspend fun computeLeg(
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
        forceRefresh: Boolean = false
    ): RouteFetchResult

    suspend fun searchPoi(
        keyword: String,
        city: String,
        webServiceKey: String
    ): PoiSearchResult
}

class AmapWebServiceClient(
    private val repository: LocalTripRepository
) : RoutingClient {

    private sealed interface LiveApiOutcome<out T> {
        data class Success<T>(val value: T) : LiveApiOutcome<T>
        data class Failure(val userMessage: String) : LiveApiOutcome<Nothing>
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // In-memory cache of coordinate grid -> AMap citycode to avoid repeated regeo calls
    private val resolvedCityCodeCache = ConcurrentHashMap<String, String>()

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
    ): RouteFetchResult = withContext(Dispatchers.IO) {
        val hasLiveKey = webServiceKey.isNotBlank()
        val straightMeters = haversineMeters(fromPoint, toPoint)
        val sameNamedSpot = fromName.trim().isNotEmpty() &&
            fromName.trim() == toName.trim() &&
            straightMeters <= 220.0

        // Same-origin / already-at-meeting-point short-circuit:
        // When Traveler A meets Traveler B right at Traveler B's origin, Traveler B is already at
        // the meeting point (0m / 0s). Calling AMap direction API with origin == destination fails
        // with status=0 / empty routes, so return a clean zero-duration leg immediately.
        if (straightMeters <= 80.0 || sameNamedSpot) {
            val zeroLeg = ComputedLeg(
                id = legId,
                legType = legType,
                travelerId = travelerId,
                fromName = fromName,
                fromPoint = fromPoint,
                toName = toName,
                toPoint = toPoint,
                mode = mode,
                durationSec = 0,
                distanceMeters = 0,
                costYuan = 0.0,
                summary = if (legType == LegType.APPROACH) "已在汇合点 · 原地等候" else "同地点无需换乘",
                polyline = listOf(fromPoint, toPoint),
                steps = listOf(
                    RouteStep(
                        instruction = if (legType == LegType.APPROACH) {
                            "当前起点即为汇合点，原地等候同伴即可"
                        } else {
                            "起终点位置相同，无需额外换乘"
                        },
                        modeHint = "原地",
                        distanceMeters = 0,
                        durationSec = 0
                    )
                ),
                transitOptions = emptyList(),
                selectedOptionIndex = 0,
                // Local 0m short-circuit does not query AMap API; never mask real API key errors as "live"
                isLiveAmapData = false
            )
            return@withContext RouteFetchResult(leg = zeroLeg, liveErrorMessage = null)
        }

        val cacheKey = buildCacheKey(fromPoint, toPoint, mode, isLive = true)

        if (hasLiveKey && !forceRefresh) {
            repository.getCachedRoute(cacheKey)?.let { cached ->
                return@withContext RouteFetchResult(
                    leg = cached.copy(
                        id = legId,
                        legType = legType,
                        travelerId = travelerId,
                        fromName = fromName,
                        toName = toName
                    ),
                    liveErrorMessage = null
                )
            }
        }

        var errorMessage: String? = null
        if (hasLiveKey) {
            when (
                val outcome = fetchLiveAmapRoute(
                    legId = legId,
                    legType = legType,
                    travelerId = travelerId,
                    fromName = fromName,
                    fromPoint = fromPoint,
                    toName = toName,
                    toPoint = toPoint,
                    mode = mode,
                    city = city,
                    key = webServiceKey
                )
            ) {
                is LiveApiOutcome.Success -> {
                    // Only persist verified live AMap responses so transient/config errors never poison 24h cache
                    repository.putCachedRoute(cacheKey, outcome.value)
                    return@withContext RouteFetchResult(leg = outcome.value, liveErrorMessage = null)
                }
                is LiveApiOutcome.Failure -> {
                    // For short-distance transit (< 1.2 km), AMap transit API often returns no bus/metro
                    // plans because walking directly is faster. Gracefully fall back to live walking route.
                    if (mode == TransportMode.TRANSIT && straightMeters < 1200.0) {
                        val walkOutcome = fetchLiveAmapRoute(
                            legId = legId,
                            legType = legType,
                            travelerId = travelerId,
                            fromName = fromName,
                            fromPoint = fromPoint,
                            toName = toName,
                            toPoint = toPoint,
                            mode = TransportMode.WALKING,
                            city = city,
                            key = webServiceKey
                        )
                        if (walkOutcome is LiveApiOutcome.Success) {
                            val adapted = walkOutcome.value.copy(
                                mode = TransportMode.TRANSIT,
                                summary = "距离较近 · 步行直达"
                            )
                            repository.putCachedRoute(cacheKey, adapted)
                            return@withContext RouteFetchResult(leg = adapted, liveErrorMessage = null)
                        }
                    }
                    errorMessage = outcome.userMessage
                }
            }
        }

        val simulated = buildSimulatedRoute(
            legId = legId,
            legType = legType,
            travelerId = travelerId,
            fromName = fromName,
            fromPoint = fromPoint,
            toName = toName,
            toPoint = toPoint,
            mode = mode,
            city = city
        )
        RouteFetchResult(leg = simulated, liveErrorMessage = errorMessage)
    }

    override suspend fun searchPoi(
        keyword: String,
        city: String,
        webServiceKey: String
    ): PoiSearchResult = withContext(Dispatchers.IO) {
        val query = keyword.trim()
        val presets = GuangzhouDemoData.presetsForCity(city)
        val localMatches = presets.filter {
            query.isEmpty() ||
                it.name.contains(query, ignoreCase = true) ||
                it.address.contains(query, ignoreCase = true)
        }

        if (webServiceKey.isBlank() || query.isEmpty()) {
            return@withContext PoiSearchResult(places = localMatches, liveErrorMessage = null)
        }

        try {
            val url = "https://restapi.amap.com/v5/place/text".toHttpUrl().newBuilder()
                .addQueryParameter("key", webServiceKey)
                .addQueryParameter("keywords", query)
                .addQueryParameter("region", city)
                .addQueryParameter("city_limit", "false")
                .addQueryParameter("page_size", "12")
                .build()

            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = mapAmapErrorMessage(
                        infocode = "",
                        info = "HTTP ${resp.code}"
                    )
                    return@withContext PoiSearchResult(places = localMatches, liveErrorMessage = err)
                }
                val body = resp.body?.string().orEmpty()
                val root = runCatching { jsonParser.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return@withContext PoiSearchResult(
                        places = localMatches,
                        liveErrorMessage = mapAmapErrorMessage("", "响应格式异常")
                    )

                if (root.str("status") != "1") {
                    val err = mapAmapErrorMessage(
                        infocode = root.str("infocode"),
                        info = root.str("info")
                    )
                    return@withContext PoiSearchResult(places = localMatches, liveErrorMessage = err)
                }

                val parsed = parsePoiSearchResponse(body, city)
                PoiSearchResult(
                    places = parsed.ifEmpty { localMatches },
                    liveErrorMessage = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = e.javaClass.simpleName.ifBlank { "网络异常" }
            PoiSearchResult(
                places = localMatches,
                liveErrorMessage = mapAmapErrorMessage("", reason)
            )
        }
    }

    internal fun parsePoiSearchResponse(body: String, fallbackCity: String): List<PoiPlace> {
        val root = runCatching { jsonParser.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        if (root.str("status") != "1") return emptyList()
        val pois = root.arr("pois") ?: return emptyList()
        return buildList {
            pois.forEachIndexed { idx, element ->
                val obj = element as? JsonObject ?: return@forEachIndexed
                val loc = obj.str("location").split(",")
                if (loc.size != 2) return@forEachIndexed
                val lng = loc[0].toDoubleOrNull() ?: return@forEachIndexed
                val lat = loc[1].toDoubleOrNull() ?: return@forEachIndexed
                add(
                    PoiPlace(
                        id = obj.str("id").ifEmpty { "poi_${idx}_${System.currentTimeMillis()}" },
                        name = obj.str("name"),
                        address = obj.str("address").ifEmpty {
                            obj.str("adname").ifEmpty { fallbackCity }
                        },
                        point = LatLngPoint(lat = lat, lng = lng)
                    )
                )
            }
        }
    }

    private fun fetchLiveAmapRoute(
        legId: String,
        legType: LegType,
        travelerId: String?,
        fromName: String,
        fromPoint: LatLngPoint,
        toName: String,
        toPoint: LatLngPoint,
        mode: TransportMode,
        city: String,
        key: String
    ): LiveApiOutcome<ComputedLeg> {
        return try {
            val origin = String.format(Locale.US, "%.6f,%.6f", fromPoint.lng, fromPoint.lat)
            val destination = String.format(Locale.US, "%.6f,%.6f", toPoint.lng, toPoint.lat)

            val url = when (mode) {
                TransportMode.DRIVING -> "https://restapi.amap.com/v5/direction/driving".toHttpUrl().newBuilder()
                    .addQueryParameter("key", key)
                    .addQueryParameter("origin", origin)
                    .addQueryParameter("destination", destination)
                    .addQueryParameter("show_fields", "cost,polyline")
                    .build()

                TransportMode.WALKING -> "https://restapi.amap.com/v5/direction/walking".toHttpUrl().newBuilder()
                    .addQueryParameter("key", key)
                    .addQueryParameter("origin", origin)
                    .addQueryParameter("destination", destination)
                    .addQueryParameter("show_fields", "cost,polyline")
                    .build()

                TransportMode.RIDING -> "https://restapi.amap.com/v5/direction/bicycling".toHttpUrl().newBuilder()
                    .addQueryParameter("key", key)
                    .addQueryParameter("origin", origin)
                    .addQueryParameter("destination", destination)
                    .addQueryParameter("show_fields", "cost,polyline")
                    .build()

                TransportMode.TRANSIT -> {
                    val staticCode = cityCodeFor(city)
                    val possiblyCrossCity = haversineMeters(fromPoint, toPoint) > 35_000.0
                    val city1 = if (staticCode != null && !possiblyCrossCity) {
                        staticCode
                    } else {
                        resolveCityCode(fromPoint, key) ?: staticCode ?: "020"
                    }
                    val city2 = if (staticCode != null && !possiblyCrossCity) {
                        staticCode
                    } else {
                        resolveCityCode(toPoint, key) ?: staticCode ?: city1
                    }
                    "https://restapi.amap.com/v5/direction/transit/integrated".toHttpUrl().newBuilder()
                        .addQueryParameter("key", key)
                        .addQueryParameter("origin", origin)
                        .addQueryParameter("destination", destination)
                        .addQueryParameter("city1", city1)
                        .addQueryParameter("city2", city2)
                        .addQueryParameter("show_fields", "cost,polyline")
                        .build()
                }
            }

            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return LiveApiOutcome.Failure(mapAmapErrorMessage("", "HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                val root = runCatching { jsonParser.parseToJsonElement(body).jsonObject }.getOrNull()
                    ?: return LiveApiOutcome.Failure(mapAmapErrorMessage("", "响应解析失败"))

                if (root.str("status") != "1") {
                    return LiveApiOutcome.Failure(
                        mapAmapErrorMessage(
                            infocode = root.str("infocode"),
                            info = root.str("info")
                        )
                    )
                }

                val parsed = parseDirectionResponse(
                    body = body,
                    legId = legId,
                    legType = legType,
                    travelerId = travelerId,
                    fromName = fromName,
                    fromPoint = fromPoint,
                    toName = toName,
                    toPoint = toPoint,
                    mode = mode
                )
                if (parsed != null) {
                    LiveApiOutcome.Success(parsed)
                } else {
                    LiveApiOutcome.Failure(mapAmapErrorMessage("", "未查询到可用路线"))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = e.javaClass.simpleName.ifBlank { "网络异常" }
            LiveApiOutcome.Failure(mapAmapErrorMessage("", reason))
        }
    }

    internal fun parseDirectionResponse(
        body: String,
        legId: String,
        legType: LegType,
        travelerId: String?,
        fromName: String,
        fromPoint: LatLngPoint,
        toName: String,
        toPoint: LatLngPoint,
        mode: TransportMode
    ): ComputedLeg? {
        val root = runCatching { jsonParser.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if (root.str("status") != "1") return null
        val route = root.obj("route") ?: return null
        return if (mode == TransportMode.TRANSIT) {
            parseTransitRoute(legId, legType, travelerId, fromName, fromPoint, toName, toPoint, route)
        } else {
            parseSimplePathRoute(legId, legType, travelerId, fromName, fromPoint, toName, toPoint, mode, route)
        }
    }

    private fun resolveCityCode(point: LatLngPoint, key: String): String? {
        val gridKey = String.format(Locale.US, "%.2f,%.2f", point.lat, point.lng)
        resolvedCityCodeCache[gridKey]?.let { return it }

        val code = runCatching {
            val url = "https://restapi.amap.com/v3/geocode/regeo".toHttpUrl().newBuilder()
                .addQueryParameter("key", key)
                .addQueryParameter("location", String.format(Locale.US, "%.6f,%.6f", point.lng, point.lat))
                .addQueryParameter("extensions", "base")
                .build()
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val root = jsonParser.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                if (root.str("status") != "1") return@use null
                val cityCode = root.obj("regeocode")
                    ?.obj("addressComponent")
                    ?.str("citycode")
                    .orEmpty()
                    .trim()
                cityCode.takeIf { it.isNotEmpty() && it != "[]" }
            }
        }.getOrNull()

        if (code != null) {
            resolvedCityCodeCache[gridKey] = code
        }
        return code
    }

    private fun parseSimplePathRoute(
        legId: String,
        legType: LegType,
        travelerId: String?,
        fromName: String,
        fromPoint: LatLngPoint,
        toName: String,
        toPoint: LatLngPoint,
        mode: TransportMode,
        route: JsonObject
    ): ComputedLeg? {
        val paths = route.arr("paths") ?: return null
        val path = paths.firstOrNull() as? JsonObject ?: return null
        val distance = path.str("distance").toDoubleOrNull()?.roundToInt() ?: 0
        val costObj = path.obj("cost")
        val duration = costObj?.str("duration")?.toDoubleOrNull()?.roundToInt()
            ?: path.str("duration").toDoubleOrNull()?.roundToInt()
            ?: estimateDurationSec(distance, mode)
        val taxiCost = route.str("taxi_cost").toDoubleOrNull()
            ?: if (mode == TransportMode.DRIVING) estimateTaxiYuan(distance) else 0.0

        val stepsArray = path.arr("steps")
        val points = mutableListOf<LatLngPoint>()
        val steps = mutableListOf<RouteStep>()

        stepsArray?.forEach { elem ->
            val s = elem as? JsonObject ?: return@forEach
            val polyStr = extractPolylineString(s)
            points.addAll(parsePolyline(polyStr))
            steps.add(
                RouteStep(
                    instruction = s.str("instruction").ifEmpty { "沿推荐路线前行" },
                    modeHint = mode.shortLabel,
                    distanceMeters = s.str("step_distance").toDoubleOrNull()?.roundToInt() ?: 0,
                    durationSec = s.obj("cost")?.str("duration")?.toDoubleOrNull()?.roundToInt()
                        ?: s.str("duration").toDoubleOrNull()?.roundToInt()
                        ?: 0
                )
            )
        }

        val finalPoints = if (points.size >= 2) downsample(points, 240) else interpolateCurvedPath(fromPoint, toPoint, 0.08)
        val summary = when (mode) {
            TransportMode.DRIVING -> "驾车/打车约 ¥${taxiCost.roundToInt()}"
            TransportMode.WALKING -> "步行直达"
            TransportMode.RIDING -> "骑行推荐路线"
            TransportMode.TRANSIT -> "公交地铁"
        }

        return ComputedLeg(
            id = legId,
            legType = legType,
            travelerId = travelerId,
            fromName = fromName,
            fromPoint = fromPoint,
            toName = toName,
            toPoint = toPoint,
            mode = mode,
            durationSec = duration.coerceAtLeast(60),
            distanceMeters = distance.coerceAtLeast(50),
            costYuan = taxiCost,
            summary = summary,
            polyline = finalPoints,
            steps = steps.take(24),
            isLiveAmapData = true
        )
    }

    private fun parseTransitRoute(
        legId: String,
        legType: LegType,
        travelerId: String?,
        fromName: String,
        fromPoint: LatLngPoint,
        toName: String,
        toPoint: LatLngPoint,
        route: JsonObject
    ): ComputedLeg? {
        val transits = route.arr("transits") ?: return null
        if (transits.isEmpty()) return null

        val rawOptions = mutableListOf<TransitPlanOption>()

        for (tIdx in 0 until minOf(transits.size, 3)) {
            val tObj = transits[tIdx] as? JsonObject ?: continue
            val costObj = tObj.obj("cost")
            val duration = costObj?.str("duration")?.toDoubleOrNull()?.roundToInt() ?: 1800
            val fee = costObj?.str("transit_fee")?.toDoubleOrNull() ?: 4.0
            val distance = tObj.str("distance").toDoubleOrNull()?.roundToInt() ?: 5000
            val walkingDist = tObj.str("walking_distance").toDoubleOrNull()?.roundToInt() ?: 500

            val segments = tObj.arr("segments")
            val poly = mutableListOf<LatLngPoint>()
            val steps = mutableListOf<RouteStep>()
            val lineNames = mutableListOf<String>()

            segments?.forEach { segElem ->
                val seg = segElem as? JsonObject ?: return@forEach
                seg.obj("walking")?.let { walk ->
                    val wDist = walk.str("distance").toDoubleOrNull()?.roundToInt() ?: 0
                    val wDur = walk.obj("cost")?.str("duration")?.toDoubleOrNull()?.roundToInt()
                        ?: (wDist / 1.25).roundToInt().coerceAtLeast(30)
                    walk.arr("steps")?.forEach { wsElem ->
                        val ws = wsElem as? JsonObject ?: return@forEach
                        poly.addAll(parsePolyline(extractPolylineString(ws)))
                    }
                    if (wDist > 20) {
                        steps.add(RouteStep("步行约 ${wDist} 米", "步行", wDist, wDur))
                    }
                }
                val buslinesArr = seg.obj("bus")?.arr("buslines")
                val primaryBus = buslinesArr?.firstOrNull() as? JsonObject
                if (primaryBus != null) {
                    val coLinearNames = buslinesArr.mapNotNull { elem ->
                        (elem as? JsonObject)?.str("name")?.substringBefore("(")?.trim()?.takeIf { it.isNotEmpty() }
                    }.distinct().take(3)
                    val lineName = coLinearNames.joinToString(" / ").ifEmpty {
                        primaryBus.str("name").substringBefore("(").trim()
                    }
                    val depObj = primaryBus.obj("departure_stop")
                    val arrObj = primaryBus.obj("arrival_stop")
                    val depStop = depObj?.str("name").orEmpty()
                    val arrStop = arrObj?.str("name").orEmpty()
                    val entrance = depObj?.obj("entrance")?.str("name").orEmpty()
                        .ifEmpty { seg.obj("entrance")?.str("name").orEmpty() }
                    val exit = arrObj?.obj("exit")?.str("name").orEmpty()
                        .ifEmpty { seg.obj("exit")?.str("name").orEmpty() }
                    val viaNum = primaryBus.str("via_num").toIntOrNull()?.plus(1) ?: 1
                    val bDist = primaryBus.str("distance").toDoubleOrNull()?.roundToInt() ?: 0
                    val bDur = primaryBus.obj("cost")?.str("duration")?.toDoubleOrNull()?.roundToInt() ?: 0
                    poly.addAll(parsePolyline(extractPolylineString(primaryBus)))
                    if (lineName.isNotEmpty()) lineNames.add(lineName)
                    val depLabel = if (entrance.isNotEmpty()) "$depStop($entrance)" else depStop
                    val arrLabel = if (exit.isNotEmpty()) "$arrStop($exit)" else arrStop
                    steps.add(
                        RouteStep(
                            instruction = "乘坐 $lineName（$depLabel 上车 → $arrLabel 下车，共 ${viaNum} 站）",
                            modeHint = "公交地铁",
                            distanceMeters = bDist,
                            durationSec = bDur
                        )
                    )
                }
                seg.obj("railway")?.let { rail ->
                    val railName = rail.str("name").trim()
                    val depStop = rail.obj("departure_stop")?.str("name").orEmpty()
                    val arrStop = rail.obj("arrival_stop")?.str("name").orEmpty()
                    val rDist = rail.str("distance").toDoubleOrNull()?.roundToInt() ?: 0
                    val rDur = rail.str("time").toDoubleOrNull()?.roundToInt()
                        ?: rail.obj("cost")?.str("duration")?.toDoubleOrNull()?.roundToInt()
                        ?: 0
                    if (railName.isNotEmpty()) lineNames.add(railName)
                    val depLoc = rail.obj("departure_stop")?.str("location").orEmpty()
                    val arrLoc = rail.obj("arrival_stop")?.str("location").orEmpty()
                    parsePolyline(listOf(depLoc, arrLoc).filter { it.isNotEmpty() }.joinToString(";")).let {
                        poly.addAll(it)
                    }
                    if (railName.isNotEmpty() || depStop.isNotEmpty()) {
                        steps.add(
                            RouteStep(
                                instruction = "乘坐铁路 ${railName.ifEmpty { "城际列车" }}（$depStop → $arrStop）",
                                modeHint = "铁路",
                                distanceMeters = rDist,
                                durationSec = rDur
                            )
                        )
                    }
                }
                seg.obj("taxi")?.let { taxi ->
                    val tDist = taxi.str("distance").toDoubleOrNull()?.roundToInt() ?: 0
                    val tDur = taxi.str("drivetime").toDoubleOrNull()?.roundToInt() ?: 0
                    if (tDist > 0) {
                        steps.add(RouteStep("打车衔接约 ${tDist} 米", "打车", tDist, tDur))
                    }
                }
            }

            val summary = if (lineNames.isNotEmpty()) {
                lineNames.joinToString(" → ")
            } else {
                "公共交通换乘"
            }

            rawOptions.add(
                TransitPlanOption(
                    label = "",
                    summary = summary,
                    durationSec = duration.coerceAtLeast(180),
                    distanceMeters = distance,
                    walkingMeters = walkingDist,
                    costYuan = fee,
                    polyline = if (poly.size >= 2) downsample(poly, 240) else interpolateCurvedPath(fromPoint, toPoint, 0.12),
                    steps = steps.ifEmpty { listOf(RouteStep("按推荐公共交通路线前往 $toName", "地铁", distance, duration)) }
                )
            )
        }

        if (rawOptions.isEmpty()) return null

        val minWalkIdx = if (rawOptions.size > 1) {
            rawOptions.indices.minByOrNull { rawOptions[it].walkingMeters }
        } else null

        val options = rawOptions.mapIndexed { idx, opt ->
            val label = when {
                idx == 0 -> "推荐方案"
                idx == minWalkIdx && opt.walkingMeters < rawOptions[0].walkingMeters -> "少步行"
                else -> "备选方案${idx + 1}"
            }
            opt.copy(label = label)
        }

        val first = options.first()
        return ComputedLeg(
            id = legId,
            legType = legType,
            travelerId = travelerId,
            fromName = fromName,
            fromPoint = fromPoint,
            toName = toName,
            toPoint = toPoint,
            mode = TransportMode.TRANSIT,
            durationSec = first.durationSec,
            distanceMeters = first.distanceMeters,
            costYuan = first.costYuan,
            summary = first.summary,
            polyline = first.polyline,
            steps = first.steps,
            transitOptions = options,
            selectedOptionIndex = 0,
            isLiveAmapData = true
        )
    }

    internal fun buildSimulatedRoute(
        legId: String,
        legType: LegType,
        travelerId: String?,
        fromName: String,
        fromPoint: LatLngPoint,
        toName: String,
        toPoint: LatLngPoint,
        mode: TransportMode,
        city: String = "广州"
    ): ComputedLeg {
        val straightMeters = haversineMeters(fromPoint, toPoint)
        val detourFactor = when (mode) {
            TransportMode.DRIVING -> 1.28
            TransportMode.TRANSIT -> 1.32
            TransportMode.RIDING -> 1.18
            TransportMode.WALKING -> 1.15
        }
        val distanceMeters = (straightMeters * detourFactor).roundToInt().coerceAtLeast(180)
        val durationSec = estimateDurationSec(distanceMeters, mode)
        val costYuan = when (mode) {
            TransportMode.DRIVING -> estimateTaxiYuan(distanceMeters)
            TransportMode.TRANSIT -> when {
                distanceMeters < 4000 -> 2.0
                distanceMeters < 12000 -> 4.0
                else -> 6.0
            }
            TransportMode.RIDING -> 1.5
            TransportMode.WALKING -> 0.0
        }

        val curvature = when (legType) {
            LegType.APPROACH -> ((legId.hashCode() % 5) - 2) * 0.055
            LegType.SHARED -> 0.09
        }
        val poly = interpolateCurvedPath(fromPoint, toPoint, curvature)

        if (mode == TransportMode.TRANSIT) {
            val lineA = inferSimulatedMetroLine(city, fromName, toName)
            val stopsCount = (distanceMeters / 1500).coerceIn(2, 12)
            val opt1 = TransitPlanOption(
                label = "推荐最快",
                summary = "$lineA · ${stopsCount}站",
                durationSec = durationSec,
                distanceMeters = distanceMeters,
                walkingMeters = 420,
                costYuan = costYuan,
                polyline = poly,
                steps = listOf(
                    RouteStep("从 $fromName 步行约 240 米至附近地铁站", "步行", 240, 210),
                    RouteStep("乘坐 $lineA（约 ${stopsCount} 站）直达 $toName 附近站口", "地铁", (distanceMeters - 420).coerceAtLeast(500), (durationSec - 380).coerceAtLeast(240)),
                    RouteStep("出站步行约 180 米抵达 $toName", "步行", 180, 170)
                )
            )
            val opt2 = TransitPlanOption(
                label = "少步行",
                summary = "公交直达线",
                durationSec = (durationSec * 1.18).roundToInt(),
                distanceMeters = (distanceMeters * 1.06).roundToInt(),
                walkingMeters = 190,
                costYuan = 2.0,
                polyline = interpolateCurvedPath(fromPoint, toPoint, -curvature - 0.06),
                steps = listOf(
                    RouteStep("步行 90 米至公交站", "步行", 90, 80),
                    RouteStep("乘坐市区公交直达 $toName 站", "公交", distanceMeters, durationSec),
                    RouteStep("下车步行 100 米到达 $toName", "步行", 100, 90)
                )
            )
            return ComputedLeg(
                id = legId,
                legType = legType,
                travelerId = travelerId,
                fromName = fromName,
                fromPoint = fromPoint,
                toName = toName,
                toPoint = toPoint,
                mode = mode,
                durationSec = opt1.durationSec,
                distanceMeters = opt1.distanceMeters,
                costYuan = opt1.costYuan,
                summary = opt1.summary,
                polyline = opt1.polyline,
                steps = opt1.steps,
                transitOptions = listOf(opt1, opt2),
                selectedOptionIndex = 0,
                isLiveAmapData = false
            )
        }

        val steps = when (mode) {
            TransportMode.DRIVING -> listOf(
                RouteStep("从 $fromName 出发驶入城市主干道", "打车", distanceMeters / 3, durationSec / 3),
                RouteStep("沿市区主干道顺畅行驶（演示估算）", "打车", distanceMeters / 2, durationSec / 2),
                RouteStep("抵达 $toName 附近下客点", "到达", distanceMeters / 6, durationSec / 6)
            )
            TransportMode.WALKING -> listOf(
                RouteStep("从 $fromName 沿步行道出发", "步行", distanceMeters / 2, durationSec / 2),
                RouteStep("沿街区步道直达 $toName", "步行", distanceMeters / 2, durationSec / 2)
            )
            TransportMode.RIDING -> listOf(
                RouteStep("扫码解锁共享单车，从 $fromName 沿非机动车道骑行", "骑行", distanceMeters / 2, durationSec / 2),
                RouteStep("沿绿道骑行至 $toName 停放区", "骑行", distanceMeters / 2, durationSec / 2)
            )
            TransportMode.TRANSIT -> emptyList()
        }

        val summary = when (mode) {
            TransportMode.DRIVING -> "预计打车 ¥${costYuan.roundToInt()}"
            TransportMode.WALKING -> "城市漫步直达"
            TransportMode.RIDING -> "共享单车绿道"
            TransportMode.TRANSIT -> "地铁换乘"
        }

        return ComputedLeg(
            id = legId,
            legType = legType,
            travelerId = travelerId,
            fromName = fromName,
            fromPoint = fromPoint,
            toName = toName,
            toPoint = toPoint,
            mode = mode,
            durationSec = durationSec,
            distanceMeters = distanceMeters,
            costYuan = costYuan,
            summary = summary,
            polyline = poly,
            steps = steps,
            isLiveAmapData = false
        )
    }

    private fun inferSimulatedMetroLine(city: String, fromName: String, toName: String): String {
        if (city.contains("广州")) {
            return when {
                fromName.contains("南站") -> "地铁2号线 → 1号线"
                fromName.contains("机场") -> "地铁3号线北延段"
                fromName.contains("东站") -> "地铁1号线"
                toName.contains("广州塔") || fromName.contains("广州塔") -> "地铁1号线 → 3号线"
                fromName.contains("珠江") -> "地铁5号线 → 1号线"
                else -> "广州地铁1号线"
            }
        }
        return "${city.ifBlank { "市区" }}地铁推荐线"
    }

    internal fun buildCacheKey(from: LatLngPoint, to: LatLngPoint, mode: TransportMode, isLive: Boolean): String {
        val fLat = String.format(Locale.US, "%.4f", from.lat)
        val fLng = String.format(Locale.US, "%.4f", from.lng)
        val tLat = String.format(Locale.US, "%.4f", to.lat)
        val tLng = String.format(Locale.US, "%.4f", to.lng)
        return "${if (isLive) "live" else "sim"}:$fLat,$fLng->$tLat,$tLng:${mode.name}"
    }

    private fun extractPolylineString(obj: JsonObject): String {
        val raw: JsonElement = obj["polyline"] ?: return ""
        return when (raw) {
            is JsonPrimitive -> raw.contentOrNull.orEmpty()
            is JsonObject -> raw.str("polyline")
            else -> ""
        }
    }

    private fun parsePolyline(polyStr: String): List<LatLngPoint> {
        if (polyStr.isBlank()) return emptyList()
        return polyStr.split(";").mapNotNull { pair ->
            val parts = pair.split(",")
            if (parts.size != 2) return@mapNotNull null
            val lng = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            val lat = parts[1].toDoubleOrNull() ?: return@mapNotNull null
            LatLngPoint(lat = lat, lng = lng)
        }
    }

    private fun downsample(points: List<LatLngPoint>, maxPoints: Int): List<LatLngPoint> {
        if (points.size <= maxPoints) return points
        val step = (points.size - 1).toDouble() / (maxPoints - 1)
        return List(maxPoints) { i ->
            points[(i * step).roundToInt().coerceIn(0, points.lastIndex)]
        }
    }

    private fun interpolateCurvedPath(
        from: LatLngPoint,
        to: LatLngPoint,
        curvature: Double,
        segments: Int = 20
    ): List<LatLngPoint> {
        val midLat = (from.lat + to.lat) / 2.0
        val midLng = (from.lng + to.lng) / 2.0
        val dLat = to.lat - from.lat
        val dLng = to.lng - from.lng
        val ctrlLat = midLat - dLng * curvature
        val ctrlLng = midLng + dLat * curvature
        return List(segments + 1) { i ->
            val t = i.toDouble() / segments
            val inv = 1.0 - t
            LatLngPoint(
                lat = inv * inv * from.lat + 2 * inv * t * ctrlLat + t * t * to.lat,
                lng = inv * inv * from.lng + 2 * inv * t * ctrlLng + t * t * to.lng
            )
        }
    }

    private fun haversineMeters(a: LatLngPoint, b: LatLngPoint): Double {
        val r = 6371000.0
        val dLat = (b.lat - a.lat) * PI / 180.0
        val dLng = (b.lng - a.lng) * PI / 180.0
        val lat1 = a.lat * PI / 180.0
        val lat2 = b.lat * PI / 180.0
        val sinDLat = sin(dLat / 2.0)
        val sinDLng = sin(dLng / 2.0)
        val h = sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLng * sinDLng
        return 2.0 * r * atan2(sqrt(h), sqrt(1.0 - h))
    }

    private fun estimateDurationSec(distanceMeters: Int, mode: TransportMode): Int {
        val speedMps = when (mode) {
            TransportMode.DRIVING -> 8.5
            TransportMode.TRANSIT -> 7.2
            TransportMode.RIDING -> 4.0
            TransportMode.WALKING -> 1.28
        }
        val overheadSec = when (mode) {
            TransportMode.TRANSIT -> 480
            TransportMode.DRIVING -> 240
            TransportMode.RIDING -> 90
            TransportMode.WALKING -> 0
        }
        return (distanceMeters / speedMps).roundToInt() + overheadSec
    }

    private fun estimateTaxiYuan(distanceMeters: Int): Double {
        val km = distanceMeters / 1000.0
        return if (km <= 3.0) 12.0 else (12.0 + (km - 3.0) * 2.8)
    }

    internal fun cityCodeFor(city: String): String? {
        val normalized = city.trim().removeSuffix("市")
        if (normalized.isEmpty()) return null
        return CITY_CODES.entries.firstOrNull { (name, _) ->
            normalized.contains(name)
        }?.value
    }

    private fun JsonObject.str(key: String): String {
        val elem = this[key] as? JsonPrimitive ?: return ""
        return elem.contentOrNull.orEmpty()
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    companion object {
        private val QUOTA_ERROR_CODES = setOf("10003", "10004", "10019", "10020", "10021")

        internal fun mapAmapErrorMessage(infocode: String, info: String): String {
            val code = infocode.trim()
            val detail = info.trim()
            return when {
                code == "10009" || detail.equals("USERKEY_PLAT_NOMATCH", ignoreCase = true) ->
                    "高德 Key 平台不匹配，请填写「Web服务」类型 Key"
                code == "10001" || detail.equals("INVALID_USER_KEY", ignoreCase = true) ->
                    "高德 Web 服务 Key 无效，请检查拼写"
                code in QUOTA_ERROR_CODES ->
                    "高德接口配额或并发已超限，已降级离线估算"
                else -> {
                    val reason = listOf(detail, code).filter { it.isNotEmpty() }.joinToString("/")
                        .ifEmpty { "网络或接口异常" }
                    "高德实时算路失败（$reason），已降级离线估算"
                }
            }
        }

        private val CITY_CODES: Map<String, String> = mapOf(
            "北京" to "010",
            "上海" to "021",
            "天津" to "022",
            "重庆" to "023",
            "广州" to "020",
            "深圳" to "0755",
            "杭州" to "0571",
            "南京" to "025",
            "武汉" to "027",
            "成都" to "028",
            "西安" to "029",
            "沈阳" to "024",
            "苏州" to "0512",
            "长沙" to "0731",
            "郑州" to "0371",
            "青岛" to "0532",
            "大连" to "0411",
            "宁波" to "0574",
            "厦门" to "0592",
            "福州" to "0591",
            "合肥" to "0551",
            "济南" to "0531",
            "哈尔滨" to "0451",
            "长春" to "0431",
            "昆明" to "0871",
            "贵阳" to "0851",
            "南宁" to "0771",
            "海口" to "0898",
            "三亚" to "0899",
            "珠海" to "0756",
            "佛山" to "0757",
            "东莞" to "0769",
            "中山" to "0760",
            "惠州" to "0752",
            "江门" to "0750",
            "汕头" to "0754",
            "湛江" to "0759",
            "肇庆" to "0758",
            "无锡" to "0510",
            "常州" to "0519",
            "徐州" to "0516",
            "南通" to "0513",
            "扬州" to "0514",
            "温州" to "0577",
            "嘉兴" to "0573",
            "绍兴" to "0575",
            "金华" to "0579",
            "台州" to "0576",
            "泉州" to "0595",
            "南昌" to "0791",
            "太原" to "0351",
            "石家庄" to "0311",
            "呼和浩特" to "0471",
            "兰州" to "0931",
            "银川" to "0951",
            "西宁" to "0971",
            "乌鲁木齐" to "0991",
            "拉萨" to "0891",
            "桂林" to "0773",
            "大理" to "0872",
            "丽江" to "0888",
            "洛阳" to "0379",
            "烟台" to "0535",
            "威海" to "0631",
            "香港" to "1852",
            "澳门" to "1853"
        )
    }
}
