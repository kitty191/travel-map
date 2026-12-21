package com.tripmap.app

import android.app.Application
import com.amap.api.maps.MapsInitializer

class TripMapApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // AMap SDK requires explicit privacy compliance calls before any TextureMapView is instantiated.
        runCatching {
            MapsInitializer.updatePrivacyShow(applicationContext, true, true)
            MapsInitializer.updatePrivacyAgree(applicationContext, true)
        }
    }
}
