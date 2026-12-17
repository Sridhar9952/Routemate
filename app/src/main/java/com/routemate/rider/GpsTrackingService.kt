package com.routemate.rider

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.PendingIntent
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
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                sendGpsStatus("Precise location permission is required.")
                stopSelf(); return START_NOT_STICKY
            }
            if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                sendGpsStatus("Phone GPS is switched off.")
                stopSelf(); return START_NOT_STICKY
            }
            locationManager.removeUpdates(this)
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this)
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onLocationChanged(it) }
            START_STICKY
        } catch (_: SecurityException) {
            sendGpsStatus("Location permission denied."); stopSelf(); START_NOT_STICKY
        } catch (_: IllegalArgumentException) {
            sendGpsStatus("GPS provider is unavailable."); stopSelf(); START_NOT_STICKY
        }
    }

    private fun sendGpsStatus(message: String) {
        sendBroadcast(Intent(ACTION_LOCATION).setPackage(packageName).putExtra("error", message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "RouteMate active run sheet", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Persistent notification while a rider trip is active"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(contentIntent)
            .setContentTitle("Run sheet open")
            .setContentText("RouteMate is tracking trip location until the run sheet is closed")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Run sheet open · GPS tracking is active. Location tracking continues until the trip is ended in RouteMate Rider."))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onLocationChanged(location: Location) {
        val update = Intent(ACTION_LOCATION).setPackage(packageName).apply {
            putExtra("lat", location.latitude); putExtra("lon", location.longitude)
            putExtra("accuracy", location.accuracy)
            putExtra("speed", if (location.hasSpeed()) location.speed else 0f)
            putExtra("time", location.time)
        }
        sendBroadcast(update)
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { try { locationManager.removeUpdates(this) } catch (_: Exception) {}; super.onDestroy() }
}