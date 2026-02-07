package com.conyapp.geofence

import android.content.Intent
import android.os.Bundle
import com.facebook.react.HeadlessJsTaskService
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableMap
import com.facebook.react.jstasks.HeadlessJsTaskConfig

class GeofenceEventService : HeadlessJsTaskService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null) {
            val geofenceId = intent.getStringExtra("geofenceId") ?: ""
            val lat = intent.getDoubleExtra("lat", 0.0)
            val lon = intent.getDoubleExtra("lon", 0.0)
            val eventType = intent.getStringExtra("eventType") ?: ""

            val params: WritableMap = Arguments.createMap().apply {
                putString("geofenceId", geofenceId)
                putDouble("lat", lat)
                putDouble("lon", lon)
                putString("eventType", eventType)
            }

            val taskConfig = HeadlessJsTaskConfig(
                "GeofenceEventTask",
                params,
                5000, // timeout for the task
                true // allowed in foreground
            )

            startTask(taskConfig)
        }
        return START_NOT_STICKY
    }

    override fun getTaskConfig(intent: Intent?): HeadlessJsTaskConfig? {
        return null // onStartCommand에서 처리
    }
}
