package com.routemate.rider

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class GpsTrackingService : Service(), LocationListener {
    companion object {
        const val ACTION_LOCATION = "com.routemate.rider.LOCATION"
        private const val CHANNEL_ID = "routemate_trip_location"
        private const val NOTIFICATION_ID = 71
    }
    private lateinit var locationManager: LocationManager

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >=  Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this)
            START_STICKY
        } catch (_: SecurityException) {
            stopSelf()
            START_NOT_STICKY
        } catch (_: IllegalArgumentException) {
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Trip GPS tracking", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("RouteMate Rider")
            .setContentText("Trip location tracking is active")
            .setOngoing(true)
            .build()

    override fun onLocationChanged(location: Location) {
        val update = Intent(ACTION_LOCATION).setPackage(packageName).apply {
            putExtra("lat", location.latitude)
            putExtra("lon", location.longitude)
            putExtra("accuracy", location.accuracy)
            putExtra("speed", if (location.hasSpeed()) location.speed else 0f)
            putExtra("time", location.time)
        }
        sendBroadcast(update)
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        super.onDestroy()
    }
    private val Q = 29
}