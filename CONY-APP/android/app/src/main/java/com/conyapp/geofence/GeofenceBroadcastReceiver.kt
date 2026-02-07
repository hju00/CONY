package com.conyapp.geofence

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.facebook.react.HeadlessJsTaskService
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent

class GeofenceBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val geofencingEvent = GeofencingEvent.fromIntent(intent) ?: return
        
        if (geofencingEvent.hasError()) {
            val errorMessage = GeofenceStatusCodes.getStatusCodeString(geofencingEvent.errorCode)
            Log.e(TAG, "지오펜스 이벤트 오류: $errorMessage")
            return
        }

        val geofenceTransition = geofencingEvent.geofenceTransition
        val triggeringGeofences = geofencingEvent.triggeringGeofences

        if (triggeringGeofences == null) return

        when (geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> {
                Log.d(TAG, "지오펜스 진입: ${triggeringGeofences.size}개")
                triggeringGeofences.forEach { geofence ->
                    sendGeofenceEvent(context, "geofenceEnter", geofence.requestId, geofencingEvent)
                }
            }
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                Log.d(TAG, "지오펜스 진출: ${triggeringGeofences.size}개")
                triggeringGeofences.forEach { geofence ->
                    sendGeofenceEvent(context, "geofenceExit", geofence.requestId, geofencingEvent)
                }
            }
            Geofence.GEOFENCE_TRANSITION_DWELL -> {
                Log.d(TAG, "지오펜스 체류: ${triggeringGeofences.size}개")
                // 체류 이벤트는 현재 사용하지 않음
            }
        }
    }

    private fun sendGeofenceEvent(
        context: Context,
        eventType: String,
        geofenceId: String,
        geofencingEvent: GeofencingEvent
    ) {
        // React Native 모듈에 이벤트 전달
        try {
            val reactApplication = context.applicationContext as? com.facebook.react.ReactApplication
            val reactContext = reactApplication?.reactNativeHost?.reactInstanceManager?.currentReactContext
            
            val module = reactContext?.getNativeModule(GeofenceModule::class.java)

            val location = geofencingEvent.triggeringLocation
            val lat = location?.latitude ?: 0.0
            val lon = location?.longitude ?: 0.0

            if (module != null) {
                val params = com.facebook.react.bridge.Arguments.createMap()
                params.putString("geofenceId", geofenceId)
                params.putDouble("lat", lat)
                params.putDouble("lon", lon)
                params.putString("eventType", eventType)
                module.sendEvent(eventType, params)
            } else {
                // React Native 컨텍스트가 없으면 Headless JS 태스크로 실행
                val intent = Intent(context, GeofenceEventService::class.java).apply {
                    putExtra("geofenceId", geofenceId)
                    putExtra("lat", lat)
                    putExtra("lon", lon)
                    putExtra("eventType", eventType)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "이벤트 전송 실패", e)
            val location = geofencingEvent.triggeringLocation
            val lat = location?.latitude ?: 0.0
            val lon = location?.longitude ?: 0.0
            // 실패 시 Headless JS로 폴백
            val intent = Intent(context, GeofenceEventService::class.java).apply {
                putExtra("geofenceId", geofenceId)
                putExtra("lat", lat)
                putExtra("lon", lon)
                putExtra("eventType", eventType)
            }
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (serviceError: Exception) {
                Log.e(TAG, "서비스 시작 실패", serviceError)
            }
        }
    }

    companion object {
        private const val TAG = "GeofenceReceiver"
    }
}
