package com.tripmap.app.data

import com.tripmap.app.model.LatLngPoint
import com.tripmap.app.model.PoiPlace
import com.tripmap.app.model.TimeScheduleMode
import com.tripmap.app.model.TransportMode
import com.tripmap.app.model.Traveler
import com.tripmap.app.model.Trip
import com.tripmap.app.model.TripStop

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
