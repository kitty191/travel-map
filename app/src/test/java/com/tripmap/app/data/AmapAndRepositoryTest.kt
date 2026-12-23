package com.tripmap.app.data

import com.tripmap.app.model.ComputedLeg
import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.LegType
import com.tripmap.app.model.TransportMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class AmapAndRepositoryTest {

    @Test
    fun parseTransitRouteHandlesNestedPolylineObjectsWalkDurationExitsRailwayAndCoLinearBuses() {
        val tmpDir = Files.createTempDirectory("tripmap_test_amap").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val client = AmapWebServiceClient(repo)

            val amapTransitJson = """
            {
              "status": "1",
              "route": {
                "transits": [
                  {
                    "distance": "12400",
                    "walking_distance": "650",
                    "cost": { "duration": "2400", "transit_fee": "5.0" },
                    "segments": [
                      {
                        "walking": {
                          "distance": "500",
                          "cost": { "duration": "390" },
                          "steps": [
                            { "polyline": { "polyline": "113.2690,22.9889;113.2680,22.9950" } }
                          ]
                        },
                        "bus": {
                          "buslines": [
                            {
                              "name": "101路(陈家祠方向)",
                              "via_num": "7",
                              "distance": "11900",
                              "cost": { "duration": "1800" },
                              "polyline": { "polyline": "113.2680,22.9950;113.2454,23.1257" },
                              "departure_stop": { "name": "广州南站", "entrance": { "name": "H口" } },
                              "arrival_stop": { "name": "陈家祠", "exit": { "name": "D口" } }
                            },
                            {
                              "name": "105路(中山八路方向)",
                              "via_num": "7",
                              "distance": "11900"
                            },
                            {
                              "name": "101路(区间车)",
                              "via_num": "7",
                              "distance": "11900"
                            },
                            {
                              "name": "208路(荔湾方向)",
                              "via_num": "7",
                              "distance": "11900"
                            },
                            {
                              "name": "夜36路(芳村方向)",
                              "via_num": "7",
                              "distance": "11900"
                            }
                          ]
                        }
                      }
                    ]
                  },
                  {
                    "distance": "13000",
                    "walking_distance": "280",
                    "cost": { "duration": "2850", "transit_fee": "4.0" },
                    "segments": [
                      {
                        "walking": {
                          "distance": "280",
                          "steps": [
                            { "polyline": "113.2690,22.9889;113.2685,22.9910" }
                          ]
                        },
                        "railway": {
                          "name": "G6502",
                          "distance": "12000",
                          "time": "1200",
                          "departure_stop": { "name": "广州南", "location": "113.2690,22.9889" },
                          "arrival_stop": { "name": "广州东", "location": "113.3249,23.1506" }
                        }
                      }
                    ]
                  }
                ]
              }
            }
            """.trimIndent()

            val from = LatLngPoint(22.9889, 113.2690)
            val to = LatLngPoint(23.1257, 113.2454)
            val leg = client.parseDirectionResponse(
                body = amapTransitJson,
                legId = "leg_test",
                legType = LegType.APPROACH,
                travelerId = "t1",
                fromName = "广州南站",
                fromPoint = from,
                toName = "陈家祠",
                toPoint = to,
                mode = TransportMode.TRANSIT
            )

            assertNotNull(leg)
            leg!!
            assertTrue(leg.isLiveAmapData)
            assertEquals(2400, leg.durationSec)
            assertEquals(5.0, leg.costYuan, 0.01)
            assertEquals(2, leg.transitOptions.size)
            assertEquals("推荐方案", leg.transitOptions[0].label)
            assertEquals("少步行", leg.transitOptions[1].label)

            // Verify co-linear buslines deduplicated and merged up to 3 lines
            assertEquals("101路 / 105路 / 208路", leg.summary)
            assertTrue(leg.steps[1].instruction.contains("101路 / 105路 / 208路"))
            assertFalse(leg.steps[1].instruction.contains("夜36路"))

            // Verify nested polyline parsed properly from primary bus + walking
            assertTrue(leg.polyline.size >= 3)
            // Verify walking duration uses cost.duration (390s), not raw meters (500)
            assertEquals(390, leg.steps[0].durationSec)
            // Verify entrance/exit included in subway instruction
            assertTrue(leg.steps[1].instruction.contains("H口"))
            assertTrue(leg.steps[1].instruction.contains("D口"))
            // Verify second option fallback walking duration (280 / 1.25 = 224s) and railway segment
            assertEquals(224, leg.transitOptions[1].steps[0].durationSec)
            assertTrue(leg.transitOptions[1].steps[1].instruction.contains("G6502"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun amapErrorCodeMappingProducesActionableChineseMessages() {
        assertEquals(
            "高德 Key 平台不匹配，请填写「Web服务」类型 Key",
            AmapWebServiceClient.mapAmapErrorMessage("10009", "USERKEY_PLAT_NOMATCH")
        )
        assertEquals(
            "高德 Web 服务 Key 无效，请检查拼写",
            AmapWebServiceClient.mapAmapErrorMessage("10001", "INVALID_USER_KEY")
        )
        assertEquals(
            "高德接口配额或并发已超限，已降级离线估算",
            AmapWebServiceClient.mapAmapErrorMessage("10003", "DAILY_QUERY_OVER_LIMIT")
        )
        assertEquals(
            "高德接口配额或并发已超限，已降级离线估算",
            AmapWebServiceClient.mapAmapErrorMessage("10021", "CUQPS_HAS_EXCEEDED_THE_LIMIT")
        )
        val generic = AmapWebServiceClient.mapAmapErrorMessage("20800", "OUT_OF_SERVICE")
        assertTrue(generic.contains("OUT_OF_SERVICE"))
        assertTrue(generic.contains("已降级离线估算"))
    }

    @Test
    fun cityCodeLookupCoversMajorCitiesAndReturnsNullForUnknown() {
        val tmpDir = Files.createTempDirectory("tripmap_test_city").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val client = AmapWebServiceClient(repo)
            assertEquals("020", client.cityCodeFor("广州市"))
            assertEquals("0755", client.cityCodeFor("深圳"))
            assertEquals("025", client.cityCodeFor("南京"))
            assertEquals("027", client.cityCodeFor("武汉市"))
            assertEquals("0592", client.cityCodeFor("厦门"))
            assertEquals("0757", client.cityCodeFor("佛山"))
            assertNull(client.cityCodeFor("未知小城"))
            repo.close()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun failedLiveFetchSurfacesErrorAndDoesNotPoisonLiveCacheKey() = runBlocking {
        val tmpDir = Files.createTempDirectory("tripmap_test_cache").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "")
            val client = AmapWebServiceClient(repo)
            val from = LatLngPoint(22.9889, 113.2690)
            val to = LatLngPoint(23.1257, 113.2454)

            val result = client.computeLeg(
                legId = "test_leg",
                legType = LegType.APPROACH,
                travelerId = "t1",
                fromName = "广州南站",
                fromPoint = from,
                toName = "陈家祠",
                toPoint = to,
                mode = TransportMode.DRIVING,
                city = "广州",
                webServiceKey = "fake_key_offline_test"
            )

            assertFalse(result.leg.isLiveAmapData)
            assertNotNull(result.liveErrorMessage)
            val liveCacheKey = client.buildCacheKey(from, to, TransportMode.DRIVING, isLive = true)
            assertNull("Simulated fallback must NOT be cached under live: key", repo.getCachedRoute(liveCacheKey))
            repo.close()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun repositoryAsyncLoadPersistsDarkMapAndHandlesConcurrentCacheWrites() = runBlocking {
        val tmpDir = Files.createTempDirectory("tripmap_test_concurrency").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "build_key_123")
            val initial = repo.loadInitialStateAsync()
            repo.saveAppState(initial.copy(isDarkMap = true, forceDemoMap = true))

            val threads = 12
            val perThread = 15
            val pool = Executors.newFixedThreadPool(threads)
            val latch = CountDownLatch(threads)
            val errors = AtomicInteger(0)

            val pt = LatLngPoint(23.1257, 113.2454)
            repeat(threads) { tIdx ->
                pool.submit {
                    try {
                        repeat(perThread) { i ->
                            val key = "live:t${tIdx}_$i"
                            val leg = ComputedLeg(
                                id = key,
                                legType = LegType.SHARED,
                                fromName = "A",
                                fromPoint = pt,
                                toName = "B",
                                toPoint = pt,
                                mode = TransportMode.DRIVING,
                                durationSec = 600 + i,
                                distanceMeters = 3000 + i,
                                costYuan = 15.0,
                                summary = "test",
                                polyline = listOf(pt, pt),
                                steps = emptyList(),
                                isLiveAmapData = true
                            )
                            repo.putCachedRoute(key, leg)
                            assertNotNull(repo.getCachedRoute(key))
                        }
                    } catch (_: Throwable) {
                        errors.incrementAndGet()
                    } finally {
                        latch.countDown()
                    }
                }
            }

            latch.await()
            pool.shutdown()
            repo.awaitPendingWritesForTest()
            repo.close()
            assertTrue(repo.isClosedForTest())

            assertEquals("Zero exceptions expected under concurrent cache writes", 0, errors.get())

            // Reload asynchronously in a fresh repository instance to verify JSON integrity & persisted map flags
            val reloaded = LocalTripRepository(tmpDir, buildWebServiceKey = "build_key_123")
            val loadedState = reloaded.loadInitialStateAsync()
            assertTrue(loadedState.isDarkMap)
            assertTrue(loadedState.forceDemoMap)
            assertEquals("build_key_123", reloaded.getEffectiveWebServiceKey(LocalAppState()))
            assertEquals("", reloaded.getEffectiveWebServiceKey(LocalAppState(forceDemoRouting = true)))

            // Verify TTL eviction
            val someKey = "live:t0_0"
            assertNull(reloaded.getCachedRoute(someKey, maxAgeMs = -1L))
            reloaded.close()
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun createStarterTripUsesTargetCityInsteadOfGuangzhouCoordinates() {
        val szTrip = GuangzhouDemoData.createStarterTrip("深圳周末游", "深圳")
        assertEquals("深圳", szTrip.city)
        assertTrue(szTrip.stops.all { it.point.lat < 22.8 && it.point.lng > 113.8 })

        val customCityTrip = GuangzhouDemoData.createStarterTrip("丽江慢游", "丽江")
        assertEquals("丽江", customCityTrip.city)
        assertTrue(customCityTrip.stops.isEmpty())
        assertTrue(customCityTrip.travelers.isEmpty())
    }

    @Test
    fun sameOriginAndDestinationShortCircuitsWithoutAmapApiError() = runBlocking {
        val tmpDir = Files.createTempDirectory("amap_zero_dist_test").toFile()
        try {
            val repo = LocalTripRepository(tmpDir, buildWebServiceKey = "fake_live_key")
            val client = AmapWebServiceClient(repo)
            val friendHotel = GuangzhouDemoData.guangzhouPoiPresets.first { it.id == "gz_zhujiang_hotel" }

            // Even with a live key set (which would fail over HTTP offline/invalid), same-point leg must
            // short-circuit immediately with 0s/0m and zero error message!
            val result = client.computeLeg(
                legId = "approach:friend->meet",
                legType = LegType.APPROACH,
                travelerId = "trav_friend",
                fromName = friendHotel.name,
                fromPoint = friendHotel.point,
                toName = friendHotel.name,
                toPoint = friendHotel.point,
                mode = TransportMode.TRANSIT,
                city = "广州",
                webServiceKey = "fake_live_key",
                forceRefresh = false
            )
            assertNull(result.liveErrorMessage)
            assertEquals(0, result.leg.durationSec)
            assertEquals(0, result.leg.distanceMeters)
            assertEquals(0.0, result.leg.costYuan, 0.001)
            assertFalse("Local 0m short-circuit must not masquerade as live AMap response", result.leg.isLiveAmapData)
            repo.close()
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
