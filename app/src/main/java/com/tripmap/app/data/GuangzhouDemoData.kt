package com.tripmap.app.data

import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.TravelerColorPalette
import com.tripmap.app.model.Trip
import com.tripmap.app.model.TripStop
import java.util.UUID

object GuangzhouDemoData {

    val guangzhouPoiPresets: List<PoiPlace> = listOf(
        PoiPlace("gz_chenjiaci", "陈家祠", "广州市荔湾区中山七路恩龙里34号", LatLngPoint(23.1257, 113.2454)),
        PoiPlace("gz_yongqingfang", "永庆坊", "广州市荔湾区恩宁路99号", LatLngPoint(23.1145, 113.2407)),
        PoiPlace("gz_shamian", "沙面岛", "广州市荔湾区沙面南街", LatLngPoint(23.1088, 113.2419)),
        PoiPlace("gz_canton_tower", "广州塔", "广州市海珠区阅江西路222号", LatLngPoint(23.1064, 113.3245)),
        PoiPlace("gz_beijing_road", "北京路步行街", "广州市越秀区北京路", LatLngPoint(23.1243, 113.2689)),
        PoiPlace("gz_sacred_heart", "石室圣心大教堂", "广州市越秀区一德路旧部前56号", LatLngPoint(23.1166, 113.2591)),
        PoiPlace("gz_taotaoju", "陶陶居酒家(第十甫路总店)", "广州市荔湾区第十甫路20号", LatLngPoint(23.1160, 113.2468)),
        PoiPlace("gz_gd_museum", "广东省博物馆", "广州市天河区珠江东路2号", LatLngPoint(23.1153, 113.3266)),
        PoiPlace("gz_parc_central", "天环广场 Parc Central", "广州市天河区天河路218号", LatLngPoint(23.1322, 113.3247)),
        PoiPlace("gz_taigucang", "太古仓码头", "广州市海珠区革新路124号", LatLngPoint(23.0906, 113.2537)),
        PoiPlace("gz_yuexiu_park", "越秀公园", "广州市越秀区解放北路988号", LatLngPoint(23.1404, 113.2647)),
        PoiPlace("gz_south_station", "广州南站", "广州市番禺区石壁街道南站北路", LatLngPoint(22.9889, 113.2690)),
        PoiPlace("gz_baiyun_airport", "广州白云国际机场 T2", "广州市白云区机场大道", LatLngPoint(23.3924, 113.2988)),
        PoiPlace("gz_east_station", "广州东站", "广州市天河区林和西路", LatLngPoint(23.1506, 113.3249)),
        PoiPlace("gz_zhujiang_hotel", "珠江新城·轻居酒店", "广州市天河区华夏路28号", LatLngPoint(23.1211, 113.3218))
    )

    private val otherCityPoiPresets: Map<String, List<PoiPlace>> = mapOf(
        "深圳" to listOf(
            PoiPlace("sz_north_station", "深圳北站", "深圳市龙华区致远中路", LatLngPoint(22.6097, 114.0295)),
            PoiPlace("sz_futian_station", "福田站", "深圳市福田区深南大道与益田路交汇处", LatLngPoint(22.5387, 114.0561)),
            PoiPlace("sz_nantou", "南头古城", "深圳市南山区深南大道3109号", LatLngPoint(22.5403, 113.9225)),
            PoiPlace("sz_bay_park", "深圳湾公园", "深圳市南山区滨海大道", LatLngPoint(22.5215, 113.9963)),
            PoiPlace("sz_sea_world", "海上世界", "深圳市南山区望海路1128号", LatLngPoint(22.4847, 113.9163))
        ),
        "北京" to listOf(
            PoiPlace("bj_south_station", "北京南站", "北京市丰台区永外大街12号", LatLngPoint(39.8651, 116.3785)),
            PoiPlace("bj_west_station", "北京西站", "北京市丰台区莲花池东路118号", LatLngPoint(39.8949, 116.3220)),
            PoiPlace("bj_gugong", "故宫博物院", "北京市东城区景山前街4号", LatLngPoint(39.9163, 116.3972)),
            PoiPlace("bj_jingshan", "景山公园", "北京市西城区景山西街44号", LatLngPoint(39.9242, 116.3967)),
            PoiPlace("bj_shichahai", "什刹海", "北京市西城区羊房胡同", LatLngPoint(39.9403, 116.3853))
        ),
        "上海" to listOf(
            PoiPlace("sh_hongqiao", "上海虹桥站", "上海市闵行区申贵路1500号", LatLngPoint(31.1941, 121.3204)),
            PoiPlace("sh_station", "上海站", "上海市静安区秣陵路303号", LatLngPoint(31.2496, 121.4557)),
            PoiPlace("sh_wukang", "武康大楼", "上海市徐汇区淮海中路1850号", LatLngPoint(31.2044, 121.4375)),
            PoiPlace("sh_bund", "外滩", "上海市黄浦区中山东一路", LatLngPoint(31.2400, 121.4906)),
            PoiPlace("sh_yuyuan", "豫园", "上海市黄浦区福佑路168号", LatLngPoint(31.2272, 121.4921))
        ),
        "杭州" to listOf(
            PoiPlace("hz_east_station", "杭州东站", "杭州市上城区天城路1号", LatLngPoint(30.2909, 120.2126)),
            PoiPlace("hz_station", "杭州站", "杭州市上城区环城东路1号", LatLngPoint(30.2435, 120.1819)),
            PoiPlace("hz_west_lake", "西湖断桥残雪", "杭州市西湖区北山街", LatLngPoint(30.2588, 120.1510)),
            PoiPlace("hz_lingyin", "灵隐寺", "杭州市西湖区法云弄1号", LatLngPoint(30.2408, 120.1014)),
            PoiPlace("hz_hefang", "河坊街", "杭州市上城区河坊街", LatLngPoint(30.2407, 120.1684))
        ),
        "成都" to listOf(
            PoiPlace("cd_east_station", "成都东站", "成都市成华区邛崃山路333号", LatLngPoint(30.6299, 104.1415)),
            PoiPlace("cd_south_station", "成都南站", "成都市武侯区天仁北二街", LatLngPoint(30.6062, 104.0679)),
            PoiPlace("cd_taikoo_li", "成都太古里", "成都市锦江区中纱帽街8号", LatLngPoint(30.6512, 104.0835)),
            PoiPlace("cd_kuanzhai", "宽窄巷子", "成都市青羊区长顺上街", LatLngPoint(30.6637, 104.0531)),
            PoiPlace("cd_wuhou", "武侯祠", "成都市武侯区武侯祠大街231号", LatLngPoint(30.6462, 104.0484))
        )
    )

    fun presetsForCity(city: String): List<PoiPlace> {
        val clean = city.trim().removeSuffix("市")
        if (clean.isEmpty() || clean.contains("广州")) return guangzhouPoiPresets
        return otherCityPoiPresets.entries.firstOrNull { (key, _) ->
            clean.contains(key)
        }?.value ?: emptyList()
    }

    fun createBlankTrip(title: String = "新行程", city: String = "广州"): Trip {
        val cleanCity = city.trim().ifBlank { "广州" }
        val cleanTitle = title.trim().ifBlank { "${cleanCity}同行计划" }
        return Trip(
            id = "trip_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            city = cleanCity,
            timeMode = TimeScheduleMode.BACKWARD,
            targetMeetMinuteOfDay = 10 * 60 + 30,
            bufferMinutes = 5,
            travelers = emptyList(),
            stops = emptyList()
        )
    }

    fun createStarterTrip(title: String, city: String): Trip {
        val cleanCity = city.trim().ifBlank { "广州" }
        val cleanTitle = title.trim().ifBlank { "${cleanCity}同行计划" }
        val tripId = "trip_${UUID.randomUUID().toString().take(8)}"

        if (cleanCity.contains("广州")) {
            return createDefaultGuangzhouTrip().copy(
                id = tripId,
                title = cleanTitle,
                city = cleanCity
            )
        }

        val cityPresets = presetsForCity(cleanCity)
        if (cityPresets.size >= 4) {
            val stop1 = TripStop(
                id = "stop_${UUID.randomUUID().toString().take(8)}",
                name = cityPresets[2].name,
                address = cityPresets[2].address,
                point = cityPresets[2].point,
                stayMinutes = 90,
                note = "首站会合"
            )
            val stop2 = TripStop(
                id = "stop_${UUID.randomUUID().toString().take(8)}",
                name = cityPresets[3].name,
                address = cityPresets[3].address,
                point = cityPresets[3].point,
                stayMinutes = 120
            )
            return Trip(
                id = tripId,
                title = cleanTitle,
                city = cleanCity,
                timeMode = TimeScheduleMode.BACKWARD,
                targetMeetMinuteOfDay = 10 * 60 + 30,
                bufferMinutes = 5,
                travelers = listOf(
                    Traveler(
                        id = "trav_${UUID.randomUUID().toString().take(8)}",
                        name = "成员1",
                        colorHex = TravelerColorPalette[0],
                        origin = cityPresets[0],
                        mode = TransportMode.TRANSIT,
                        departMinuteOfDay = 9 * 60 + 30
                    ),
                    Traveler(
                        id = "trav_${UUID.randomUUID().toString().take(8)}",
                        name = "成员2",
                        colorHex = TravelerColorPalette[1],
                        origin = cityPresets[1],
                        mode = TransportMode.DRIVING,
                        departMinuteOfDay = 9 * 60 + 45
                    )
                ),
                stops = listOf(stop1, stop2),
                sharedLegModes = mapOf("${stop1.id}->${stop2.id}" to TransportMode.TRANSIT)
            )
        }

        // For any other city, start clean without polluting Guangzhou coordinates
        return Trip(
            id = tripId,
            title = cleanTitle,
            city = cleanCity,
            timeMode = TimeScheduleMode.BACKWARD,
            targetMeetMinuteOfDay = 10 * 60 + 30,
            bufferMinutes = 5,
            travelers = emptyList(),
            stops = emptyList()
        )
    }

    fun createDefaultGuangzhouTrip(): Trip {
        val stop1 = TripStop(
            id = "stop_chenjiaci",
            name = "陈家祠",
            address = "荔湾区中山七路恩龙里34号",
            point = LatLngPoint(23.1257, 113.2454),
            stayMinutes = 90,
            note = "首站会合，看岭南建筑与砖雕"
        )
        val stop2 = TripStop(
            id = "stop_yongqingfang",
            name = "永庆坊",
            address = "荔湾区恩宁路99号",
            point = LatLngPoint(23.1145, 113.2407),
            stayMinutes = 120,
            note = "西关骑楼 + 顺路吃午饭/茶点"
        )
        val stop3 = TripStop(
            id = "stop_shamian",
            name = "沙面岛",
            address = "荔湾区沙面南街",
            point = LatLngPoint(23.1088, 113.2419),
            stayMinutes = 90,
            note = "欧式老建筑江边散步拍照"
        )
        val stop4 = TripStop(
            id = "stop_canton_tower",
            name = "广州塔",
            address = "海珠区阅江西路222号",
            point = LatLngPoint(23.1064, 113.3245),
            stayMinutes = 120,
            note = "傍晚珠江日落与夜景打卡"
        )

        return Trip(
            id = "trip_gz_demo_1",
            title = "周末广州 3 人行",
            city = "广州",
            timeMode = TimeScheduleMode.BACKWARD,
            targetMeetMinuteOfDay = 10 * 60 + 30,
            bufferMinutes = 5,
            travelers = listOf(
                Traveler(
                    id = "trav_zhangsan",
                    name = "张三",
                    colorHex = 0xFFFF5A5F,
                    origin = guangzhouPoiPresets.first { it.id == "gz_south_station" },
                    mode = TransportMode.TRANSIT,
                    departMinuteOfDay = 9 * 60 + 35
                ),
                Traveler(
                    id = "trav_lisi",
                    name = "李四",
                    colorHex = 0xFF2563EB,
                    origin = guangzhouPoiPresets.first { it.id == "gz_east_station" },
                    mode = TransportMode.DRIVING,
                    departMinuteOfDay = 9 * 60 + 55
                ),
                Traveler(
                    id = "trav_wangwu",
                    name = "王五",
                    colorHex = 0xFF10B981,
                    origin = guangzhouPoiPresets.first { it.id == "gz_zhujiang_hotel" },
                    mode = TransportMode.RIDING,
                    departMinuteOfDay = 9 * 60 + 50
                )
            ),
            stops = listOf(stop1, stop2, stop3, stop4),
            sharedLegModes = mapOf(
                "${stop1.id}->${stop2.id}" to TransportMode.DRIVING,
                "${stop2.id}->${stop3.id}" to TransportMode.WALKING,
                "${stop3.id}->${stop4.id}" to TransportMode.TRANSIT
            )
        )
    }
}
