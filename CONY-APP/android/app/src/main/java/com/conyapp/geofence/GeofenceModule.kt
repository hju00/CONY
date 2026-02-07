package com.conyapp.geofence

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.facebook.react.bridge.*
import com.facebook.react.modules.core.DeviceEventManagerModule
import com.google.android.gms.location.*
import com.google.android.gms.tasks.Task
import org.json.JSONArray
import org.json.JSONObject

class GeofenceModule(reactContext: ReactApplicationContext) : ReactContextBaseJavaModule(reactContext) {
    private val geofencingClient: GeofencingClient
    private val geofencePendingIntent: PendingIntent
    private val geofenceList = mutableListOf<Geofence>()

    init {
        geofencingClient = LocationServices.getGeofencingClient(reactContext)
        
        val intent = Intent(reactContext, GeofenceBroadcastReceiver::class.java)
        geofencePendingIntent = PendingIntent.getBroadcast(
            reactContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun getName(): String {
        return "GeofenceModule"
    }

    /**
     * 지오펜스 등록
     * @param geofencesJson 지오펜스 배열 JSON 문자열
     */
    @ReactMethod
    fun registerGeofences(geofencesJson: String, promise: Promise) {
        try {
            val geofences = parseGeofences(geofencesJson)
            geofenceList.clear()
            geofenceList.addAll(geofences)

            val geofencingRequest = GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofences(geofences)
                .build()

            geofencingClient.addGeofences(geofencingRequest, geofencePendingIntent)
                .addOnSuccessListener {
                    Log.d(TAG, "지오펜스 등록 성공: ${geofences.size}개")
                    promise.resolve(true)
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "지오펜스 등록 실패", e)
                    promise.reject("GEOFENCE_ERROR", "지오펜스 등록 실패: ${e.message}", e)
                }
        } catch (e: Exception) {
            Log.e(TAG, "지오펜스 파싱 오류", e)
            promise.reject("PARSE_ERROR", "지오펜스 데이터 파싱 실패: ${e.message}", e)
        }
    }

    /**
     * 지오펜스 제거
     * @param geofenceIds 제거할 지오펜스 ID 배열
     */
    @ReactMethod
    fun removeGeofences(geofenceIds: ReadableArray, promise: Promise) {
        val ids = mutableListOf<String>()
        for (i in 0 until geofenceIds.size()) {
            val id = geofenceIds.getString(i)
            if (id != null) {
                ids.add(id)
            }
        }

        geofencingClient.removeGeofences(ids)
            .addOnSuccessListener {
                Log.d(TAG, "지오펜스 제거 성공: ${ids.size}개")
                // 제거된 지오펜스를 리스트에서도 제거
                geofenceList.removeAll { ids.contains(it.requestId) }
                promise.resolve(true)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "지오펜스 제거 실패", e)
                promise.reject("GEOFENCE_ERROR", "지오펜스 제거 실패: ${e.message}", e)
            }
    }

    /**
     * 모든 지오펜스 제거
     */
    @ReactMethod
    fun removeAllGeofences(promise: Promise) {
        geofencingClient.removeGeofences(geofencePendingIntent)
            .addOnSuccessListener {
                Log.d(TAG, "모든 지오펜스 제거 성공")
                geofenceList.clear()
                promise.resolve(true)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "지오펜스 제거 실패", e)
                promise.reject("GEOFENCE_ERROR", "지오펜스 제거 실패: ${e.message}", e)
            }
    }

    /**
     * 현재 등록된 지오펜스 ID 목록 조회
     */
    @ReactMethod
    fun getRegisteredGeofenceIds(promise: Promise) {
        val ids = geofenceList.map { it.requestId }
        val array = Arguments.createArray()
        ids.forEach { array.pushString(it) }
        promise.resolve(array)
    }

    /**
     * JSON 문자열을 Geofence 리스트로 파싱
     */
    private fun parseGeofences(jsonString: String): List<Geofence> {
        val geofences = mutableListOf<Geofence>()
        val jsonArray = JSONArray(jsonString)

        for (i in 0 until jsonArray.length()) {
            val json = jsonArray.getJSONObject(i)
            val geofence = Geofence.Builder()
                .setRequestId(json.getString("id"))
                .setCircularRegion(
                    json.getDouble("lat"),
                    json.getDouble("lon"),
                    json.getDouble("radius").toFloat()
                )
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setTransitionTypes(
                    Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT
                )
                .setLoiteringDelay(5000) // 5초 대기 후 진입 확인
                .build()
            geofences.add(geofence)
        }

        return geofences
    }

    /**
     * JavaScript로 이벤트 전송
     */
    fun sendEvent(eventName: String, params: WritableMap) {
        reactApplicationContext
            .getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
            .emit(eventName, params)
    }

    companion object {
        private const val TAG = "GeofenceModule"
    }
}
