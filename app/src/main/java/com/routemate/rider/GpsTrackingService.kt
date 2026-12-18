package com.routemate.rider
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class GpsTrackingService : Service(), LocationListener {
 companion object {
  const val ACTION_LOCATION = "com.routemate.rider.LOCATION"
  const val ACTION_UPDATE_NOTIFICATION = "com.routemate.rider.UPDATE_NOTIFICATION"
  const val EXTRA_NOTIFICATION_TEXT = "notification_text"
  const val PREFS = "routemate_gps"
  private const val CHANNEL_ID = "routemate_trip_location"
  private const val NOTIFICATION_ID = 71
 }
 private lateinit var locationManager: LocationManager
 private var wakeLock: PowerManager.WakeLock? = null
 private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
 private var meters = 0.0
 private var lastLat = Double.NaN
 private var lastLon = Double.NaN
 private var lastTime = 0L
 private var dcInsideCount = 0
 private var notificationText = "GPS tracking is active until the trip is ended"

 override fun onCreate() {
  super.onCreate()
  locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
  createNotificationChannel()
  notificationText = prefs.getString("notification_text", notificationText) ?: notificationText
  dcInsideCount = prefs.getInt("dc_inside_count", 0)
  val notification = buildNotification()
  if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
  else startForeground(NOTIFICATION_ID, notification)
  try {
   val pm = getSystemService(POWER_SERVICE) as PowerManager
   wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "routemate:trip").apply {
    setReferenceCounted(false); acquire(12L * 60L * 60L * 1000L)
   }
  } catch (_: Exception) {}
 }
 override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
  if (intent?.action == ACTION_UPDATE_NOTIFICATION) {
   notificationText = intent.getStringExtra(EXTRA_NOTIFICATION_TEXT)?.take(140) ?: notificationText
   val manualArrival = notificationText.startsWith("Arrived at Medavakkam DC")
   prefs.edit().putString("notification_text", notificationText).putBoolean("dc_arrived", manualArrival || prefs.getBoolean("dc_arrived", false)).apply()
   val updated = buildNotification()
   if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, updated, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
   else startForeground(NOTIFICATION_ID, updated)
  }
  return try {
   if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
    sendGpsStatus("Precise location permission is required."); stopSelf(); return START_NOT_STICKY
   }
   if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
    sendGpsStatus("Phone GPS is switched off."); stopSelf(); return START_NOT_STICKY
   }
   meters = prefs.getString("meters", "0")?.toDoubleOrNull() ?: 0.0
   if (prefs.getBoolean("has_last", false)) {
    lastLat = prefs.getString("lat", "")?.toDoubleOrNull() ?: Double.NaN
    lastLon = prefs.getString("lon", "")?.toDoubleOrNull() ?: Double.NaN
    lastTime = prefs.getLong("t", 0L)
   } else { lastLat = Double.NaN; lastLon = Double.NaN; lastTime = 0L }
   prefs.edit().putBoolean("active", true).apply()
   locationManager.removeUpdates(this)
   locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this)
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
   val channel = NotificationChannel(CHANNEL_ID, "RouteMate active trip", NotificationManager.IMPORTANCE_LOW)
   channel.description = "Persistent notification while a rider trip is active"
   getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
  }
 }
 private fun buildNotification(): Notification {
  val openApp = Intent(this, MainActivity::class.java).apply {
   action = Intent.ACTION_MAIN; addCategory(Intent.CATEGORY_LAUNCHER)
   flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
  }
  val contentIntent = PendingIntent.getActivity(this, 0, openApp, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  return NotificationCompat.Builder(this, CHANNEL_ID)
   .setSmallIcon(android.R.drawable.ic_menu_mylocation)
   .setContentIntent(contentIntent)
   .setContentTitle("RouteMate Rider · Trip active")
   .setContentText(notificationText)
   .setStyle(NotificationCompat.BigTextStyle().bigText(notificationText + ". GPS tracking continues in the background until you end the trip."))
   .setOngoing(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build()
 }
 override fun onLocationChanged(location: Location) {
  if (!prefs.getBoolean("active", false)) return
  if (System.currentTimeMillis() - location.time > 15000L) return
  val accuracy = if (location.hasAccuracy()) location.accuracy else 999f
  // Keep a rolling GPS anchor and accumulate normal 1-second scooter movement.
  // The previous 8 m threshold discarded most 1-second fixes at city speeds.
  if (accuracy <= 25f) {
   if (lastLat.isNaN() || lastLon.isNaN() || lastTime <= 0L) {
    setAnchor(location)
   } else {
    val result = FloatArray(1)
    Location.distanceBetween(lastLat, lastLon, location.latitude, location.longitude, result)
    val d = result[0].toDouble()
    val seconds = (location.time - lastTime) / 1000.0
    val impliedSpeed = if (seconds > 0.0) d / seconds else 0.0
    val reportedSpeed = if (location.hasSpeed()) location.speed.toDouble() else 0.0
    val validInterval = seconds in 0.5..15.0
    val plausibleSpeed = impliedSpeed <= 45.0
    val gpsConfirmsMotion = location.hasSpeed() && reportedSpeed >= 1.0
    val displacementConfirmsMotion = impliedSpeed >= 2.0 && d >= maxOf(5.0, accuracy.toDouble() * 0.55) && accuracy <= 12f
    val moving = (gpsConfirmsMotion && impliedSpeed >= 0.7 && d >= 1.5) || displacementConfirmsMotion
    if (validInterval && plausibleSpeed && moving) {
     meters += d
    }
    // Always advance the anchor after a fresh, accurate fix. This prevents
    // stationary GPS drift from accumulating while retaining small moving segments.
    setAnchor(location)
   }
  } else {
   // An inaccurate fix must not be used as a distance anchor.
   lastLat = Double.NaN; lastLon = Double.NaN; lastTime = 0L
   prefs.edit().putBoolean("has_last", false).apply()
  }
  var dcArrivedNow = false
  var dcDistanceMeters = 0
  if (!prefs.getBoolean("dc_arrived", false)) {
   if (accuracy <= 20f) {
    val dcResult = FloatArray(1)
    Location.distanceBetween(location.latitude, location.longitude, 12.916942, 80.170093, dcResult)
    dcDistanceMeters = dcResult[0].toInt()
    if (dcResult[0] <= 30f) {
     dcInsideCount += 1
     prefs.edit().putInt("dc_inside_count", dcInsideCount).apply()
     if (dcInsideCount >= 2) {
      dcArrivedNow = true
      notificationText = "Arrived at Medavakkam DC · Runsheet entry is ready"
      prefs.edit().putBoolean("dc_arrived", true).putInt("dc_inside_count", 0).putString("notification_text", notificationText).apply()
      getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
     }
    } else {
     dcInsideCount = 0
     prefs.edit().putInt("dc_inside_count", 0).apply()
    }
   } else {
    dcInsideCount = 0
    prefs.edit().putInt("dc_inside_count", 0).apply()
   }
  }
  val update = Intent(ACTION_LOCATION).setPackage(packageName).apply {
   putExtra("lat", location.latitude); putExtra("lon", location.longitude)
   putExtra("accuracy", accuracy); putExtra("speed", if (location.hasSpeed()) location.speed else 0f)
   putExtra("time", location.time); putExtra("meters", meters)
   putExtra("dc_arrived", dcArrivedNow); putExtra("dc_distance_m", dcDistanceMeters)
  }
  sendBroadcast(update)
 }
 private fun setAnchor(location: Location) {
  lastLat = location.latitude; lastLon = location.longitude; lastTime = location.time
  prefs.edit().putString("meters", meters.toString()).putString("lat", lastLat.toString())
   .putString("lon", lastLon.toString()).putLong("t", lastTime).putBoolean("has_last", true).apply()
 }
 override fun onBind(intent: Intent?): IBinder? = null
 override fun onDestroy() {
  try { locationManager.removeUpdates(this) } catch (_: Exception) {}
  prefs.edit().putBoolean("active", false).apply()
  try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
  super.onDestroy()
 }
}
