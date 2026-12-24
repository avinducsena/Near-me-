package com.example

import android.app.Application
import com.example.data.repository.LocationCityRepository
import com.example.service.TrackingNotificationHelper

class NearbyCityApp : Application() {

    val repository: LocationCityRepository by lazy {
        LocationCityRepository(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        TrackingNotificationHelper.ensureChannels(this)
    }
}
