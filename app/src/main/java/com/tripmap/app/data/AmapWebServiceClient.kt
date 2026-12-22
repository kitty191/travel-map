package com.tripmap.app.data

import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.LegType
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.RouteStep
import com.tripmap.app.model.TransitPlanOption
import com.tripmap.app.model.TransportMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class AmapWebServiceClient(
    private val repository: LocalTripRepository
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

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
    ): ComputedLeg = withContext(Dispatchers.IO) {
        val cacheKey = buildCacheKey(fromPoint, toPoint, mode, webServiceKey.isNotBlank())
        if (!forceRefresh) {
            repository.getCachedRoute(cacheKey)?.let { cached ->
                return@withContext cached.copy(
                    id = legId,
                    legType = legType,
                    travelerId = travelerId,
                    fromName = fromName,
                    toName = toName
                )
            }
        }

        if (webServiceKey.isNotBlank()) {
            val live = runCatching {
                fetchLiveAmapRoute(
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
            }.getOrNull()

            if (live != null) {
                repository.putCachedRoute(cacheKey, live)
                return@withContext live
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
            mode = mode
        )
        repository.putCachedRoute(cacheKey, simulated)
        simulated
    }

    suspend fun searchPoi(
        keyword: String,
        city: String,
        webServiceKey: String
    ): List<PoiPlace> = withContext(Dispatchers.IO) {
        val query = keyword.trim()
        val localMatches = GuangzhouDemoData.guangzhouPoiPresets.filter {
            query.isEmpty() ||
                it.name.contains(query, ignoreCase = true) ||
                it.address.contains(query, ignoreCase = true)
        }

        if (webServiceKey.isBlank() || query.isEmpty()) {
            return@withContext localMatches
        }

        val remote = runCatching {
            val url = "https://restapi.amap.com/v5/place/text".toHttpUrl().newBuilder()
                .addQueryParameter("key", webServiceKey)
                .addQueryParameter("keywords", query)
                .addQueryParameter("region", city)
                .addQueryParameter("city_limit", "true")
                .addQueryParameter("page_size", "12")
                .build()

            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                val root = JSONObject(body)
                if (root.optString("status") != "1") return@use emptyList()
                val pois = root.optJSONArray("pois") ?: return@use emptyList()
                buildList {
                    for (i in 0 until pois.length()) {
                        val obj = pois.optJSONObject(i) ?: continue
                        val loc = obj.optString("location").split(",")
                        if (loc.size != 2) continue
                        val lng = loc[0].toDoubleOrNull() ?: continue
                        val lat = loc[1].toDoubleOrNull() ?: continue
                        add(
                            PoiPlace(
                                id = obj.optString("id").ifEmpty { "poi_${i}_${System.currentTimeMillis()}" },
                                name = obj.optString("name"),
                                address = obj.optString("address").ifEmpty {
                                    obj.optString("adname", city)
                                },
                                point = LatLngPoint(lat = lat, lng = lng)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

        remote.ifEmpty { localMatches }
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
    ): ComputedLeg? {
        val origin = "${fromPoint.lng},${fromPoint.lat}"
        val destination = "${toPoint.lng},${toPoint.lat}"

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

            TransportMode.TRANSIT -> "https://restapi.amap.com/v5/direction/transit/integrated".toHttpUrl().newBuilder()
                .addQueryParameter("key", key)
                .addQueryParameter("origin", origin)
                .addQueryParameter("destination", destination)
                .addQueryParameter("city1", cityCodeFor(city))
                .addQueryParameter("city2", cityCodeFor(city))
                .addQueryParameter("show_fields", "cost,polyline")
                .build()
        }

        val request = Request.Builder().url(url).get().build()
        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            val root = JSONObject(body)
            if (root.optString("status") != "1") return null
            val route = root.optJSONObject("route") ?: return null

            return if (mode == TransportMode.TRANSIT) {
                parseTransitRoute(legId, legType, travelerId, fromName, fromPoint, toName, toPoint, route)
            } else {
                parseSimplePathRoute(legId, legType, travelerId, fromName, fromPoint, toName, toPoint, mode, route)
            }
        }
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
        route: JSONObject
    ): ComputedLeg? {
        val paths = route.optJSONArray("paths") ?: return null
        val path = paths.optJSONObject(0) ?: return null
        val distance = path.optString("distance").toDoubleOrNull()?.roundToInt() ?: 0
        val costObj = path.optJSONObject("cost")
        val duration = costObj?.optString("duration")?.toDoubleOrNull()?.roundToInt()
            ?: path.optString("duration").toDoubleOrNull()?.roundToInt()
            ?: estimateDurationSec(distance, mode)
        val taxiCost = route.optString("taxi_cost").toDoubleOrNull()
            ?: if (mode == TransportMode.DRIVING) estimateTaxiYuan(distance) else 0.0

        val stepsArray = path.optJSONArray("steps") ?: JSONArray()
        val points = mutableListOf<LatLngPoint>()
        val steps = mutableListOf<RouteStep>()

        for (i in 0 until stepsArray.length()) {
            val s = stepsArray.optJSONObject(i) ?: continue
            val polyStr = extractPolylineString(s)
            points.addAll(parsePolyline(polyStr))
            steps.add(
                RouteStep(
                    instruction = s.optString("instruction").ifEmpty { "沿推荐路线前行" },
                    modeHint = mode.shortLabel,
                    distanceMeters = s.optString("step_distance").toDoubleOrNull()?.roundToInt() ?: 0,
                    durationSec = s.optJSONObject("cost")?.optString("duration")?.toDoubleOrNull()?.roundToInt() ?: 0
                )
            )
        }

        val finalPoints = if (points.size >= 2) downsample(points, 80) else interpolateCurvedPath(fromPoint, toPoint, 0.08)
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
            steps = steps.take(18),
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
        route: JSONObject
    ): ComputedLeg? {
        val transits = route.optJSONArray("transits") ?: return null
        if (transits.length() == 0) return null

        val options = mutableListOf<TransitPlanOption>()
        val labels = listOf("推荐最快", "备选方案2", "少步行方案")

        for (tIdx in 0 until minOf(transits.length(), 3)) {
            val tObj = transits.optJSONObject(tIdx) ?: continue
            val costObj = tObj.optJSONObject("cost")
            val duration = costObj?.optString("duration")?.toDoubleOrNull()?.roundToInt() ?: 1800
            val fee = costObj?.optString("transit_fee")?.toDoubleOrNull() ?: 4.0
            val distance = tObj.optString("distance").toDoubleOrNull()?.roundToInt() ?: 5000
            val walkingDist = tObj.optString("walking_distance").toDoubleOrNull()?.roundToInt() ?: 500

            val segments = tObj.optJSONArray("segments") ?: JSONArray()
            val poly = mutableListOf<LatLngPoint>()
            val steps = mutableListOf<RouteStep>()
            val lineNames = mutableListOf<String>()

            for (sIdx in 0 until segments.length()) {
                val seg = segments.optJSONObject(sIdx) ?: continue
                seg.optJSONObject("walking")?.let { walk ->
                    val wDist = walk.optString("distance").toDoubleOrNull()?.roundToInt() ?: 0
                    val wSteps = walk.optJSONArray("steps") ?: JSONArray()
                    for (k in 0 until wSteps.length()) {
                        val ws = wSteps.optJSONObject(k) ?: continue
                        poly.addAll(parsePolyline(extractPolylineString(ws)))
                    }
                    if (wDist > 20) {
                        steps.add(RouteStep("步行约 ${wDist} 米", "步行", wDist, wDist))
                    }
                }
                seg.optJSONObject("bus")?.optJSONArray("buslines")?.optJSONObject(0)?.let { bus ->
                    val lineName = bus.optString("name").substringBefore("(").trim()
                    val depStop = bus.optJSONObject("departure_stop")?.optString("name").orEmpty()
                    val arrStop = bus.optJSONObject("arrival_stop")?.optString("name").orEmpty()
                    val viaNum = bus.optString("via_num").toIntOrNull()?.plus(1) ?: 1
                    val bDist = bus.optString("distance").toDoubleOrNull()?.roundToInt() ?: 0
                    val bDur = bus.optJSONObject("cost")?.optString("duration")?.toDoubleOrNull()?.roundToInt() ?: 0
                    poly.addAll(parsePolyline(extractPolylineString(bus)))
                    if (lineName.isNotEmpty()) lineNames.add(lineName)
                    steps.add(
                        RouteStep(
                            instruction = "乘坐 $lineName（$depStop 上车 → $arrStop 下车，共 ${viaNum} 站）",
                            modeHint = "公交地铁",
                            distanceMeters = bDist,
                            durationSec = bDur
                        )
                    )
                }
            }

            val summary = if (lineNames.isNotEmpty()) {
                lineNames.joinToString(" → ")
            } else {
                "公共交通换乘"
            }

            options.add(
                TransitPlanOption(
                    label = labels.getOrElse(tIdx) { "方案${tIdx + 1}" },
                    summary = summary,
                    durationSec = duration.coerceAtLeast(180),
                    distanceMeters = distance,
                    walkingMeters = walkingDist,
                    costYuan = fee,
                    polyline = if (poly.size >= 2) downsample(poly, 80) else interpolateCurvedPath(fromPoint, toPoint, 0.12),
                    steps = steps.ifEmpty { listOf(RouteStep("按推荐公共交通路线前往 $toName", "地铁", distance, duration)) }
                )
            )
        }

        val first = options.firstOrNull() ?: return null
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

    private fun buildSimulatedRoute(
        legId: String,
        legType: LegType,
        travelerId: String?,
        fromName: String,
        fromPoint: LatLngPoint,
        toName: String,
        toPoint: LatLngPoint,
        mode: TransportMode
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
            val lineA = inferGuangzhouMetroLine(fromName, toName)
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
                RouteStep("沿内环路/中山大道顺畅行驶（演示估算）", "打车", distanceMeters / 2, durationSec / 2),
                RouteStep("抵达 $toName 附近下客点", "到达", distanceMeters / 6, durationSec / 6)
            )
            TransportMode.WALKING -> listOf(
                RouteStep("从 $fromName 沿骑楼步行道出发", "步行", distanceMeters / 2, durationSec / 2),
                RouteStep("穿过沿江绿道直达 $toName", "步行", distanceMeters / 2, durationSec / 2)
            )
            TransportMode.RIDING -> listOf(
                RouteStep("扫码解锁共享单车，从 $fromName 沿非机动车道骑行", "骑行", distanceMeters / 2, durationSec / 2),
                RouteStep("沿林荫绿道骑行至 $toName 停放区", "骑行", distanceMeters / 2, durationSec / 2)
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

    private fun inferGuangzhouMetroLine(fromName: String, toName: String): String = when {
        fromName.contains("南站") -> "地铁2号线 → 1号线"
        fromName.contains("机场") -> "地铁3号线北延段"
        fromName.contains("东站") -> "地铁1号线"
        toName.contains("广州塔") || fromName.contains("广州塔") -> "地铁1号线 → 3号线"
        fromName.contains("珠江") -> "地铁5号线 → 1号线"
        else -> "广州地铁1号线"
    }

    private fun buildCacheKey(from: LatLngPoint, to: LatLngPoint, mode: TransportMode, isLive: Boolean): String {
        val fLat = "%.4f".format(from.lat)
        val fLng = "%.4f".format(from.lng)
        val tLat = "%.4f".format(to.lat)
        val tLng = "%.4f".format(to.lng)
        return "${if (isLive) "live" else "sim"}:$fLat,$fLng->$tLat,$tLng:${mode.name}"
    }

    private fun extractPolylineString(obj: JSONObject): String {
        val raw = obj.opt("polyline") ?: return ""
        return when (raw) {
            is String -> raw
            is JSONObject -> raw.optString("polyline", "")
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

    private fun cityCodeFor(city: String): String = when {
        city.contains("广州") -> "020"
        city.contains("深圳") -> "0755"
        city.contains("北京") -> "010"
        city.contains("上海") -> "021"
        city.contains("杭州") -> "0571"
        city.contains("成都") -> "028"
        city.contains("重庆") -> "023"
        else -> "020"
    }
}
