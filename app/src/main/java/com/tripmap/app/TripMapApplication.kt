package com.tripmap.app

import android.app.Application
import com.amap.api.maps.MapsInitializer

class TripMapApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // AMap SDK requires privacy compliance initialization prior to instantiating TextureMapView.
        // Note: This build targets personal/friends self-use distribution. If distributed publicly
        // on app stores, gate these calls behind an explicit first-launch user consent dialog.
        runCatching {
            MapsInitializer.updatePrivacyShow(applicationContext, true, true)
            MapsInitializer.updatePrivacyAgree(applicationContext, true)
        }
    }
}
