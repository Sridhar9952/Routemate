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
 private var deliveryInsideCount = 0
 private var homeInsideCount = 0
 private var acceptedGpsSegments = 0
 private var rejectedGpsSegments = 0
 private var notificationText = "GPS tracking is active until the trip is ended"

 override fun onCreate() {
  super.onCreate()
  locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
  createNotificationChannel()
  notificationText = prefs.getString("notification_text", notificationText) ?: notificationText
  dcInsideCount = prefs.getInt("dc_inside_count", 0)
  deliveryInsideCount = prefs.getInt("delivery_inside_count", 0)
  homeInsideCount = prefs.getInt("home_inside_count", 0)
  acceptedGpsSegments = prefs.getInt("gps_accepted_segments", 0)
  rejectedGpsSegments = prefs.getInt("gps_rejected_segments", 0)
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
   val edit = prefs.edit().putString("notification_text", notificationText).putBoolean("dc_arrived", manualArrival || prefs.getBoolean("dc_arrived", false))
   if (manualArrival) edit.putString("trip_stage", "atDC")
   edit.apply()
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
   dcInsideCount = prefs.getInt("dc_inside_count", 0)
   deliveryInsideCount = prefs.getInt("delivery_inside_count", 0)
   homeInsideCount = prefs.getInt("home_inside_count", 0)
   acceptedGpsSegments = prefs.getInt("gps_accepted_segments", 0)
   rejectedGpsSegments = prefs.getInt("gps_rejected_segments", 0)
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

  // Distance is calculated from consecutive accurate GPS fixes. The former
  // 8-metre minimum discarded ordinary 1-second scooter movement.
  if (accuracy <= 20f) {
   if (lastLat.isNaN() || lastLon.isNaN() || lastTime <= 0L) {
    setAnchor(location)
   } else {
    val result = FloatArray(1)
    Location.distanceBetween(lastLat, lastLon, location.latitude, location.longitude, result)
    val d = result[0].toDouble()
    val seconds = (location.time - lastTime) / 1000.0
    val impliedSpeed = if (seconds > 0.0) d / seconds else 0.0
    val reportedSpeed = if (location.hasSpeed()) location.speed.toDouble() else 0.0
    val validInterval = seconds in 0.5..20.0
    val plausibleMovement = impliedSpeed <= 35.0
    val speedConfirmsMovement = location.hasSpeed() && reportedSpeed >= 0.8 && d >= 0.8
    val displacementConfirmsMovement = accuracy <= 10f && impliedSpeed >= 2.0 &&
      d >= maxOf(1.5, accuracy.toDouble() * 0.35)
    if (validInterval && plausibleMovement && (speedConfirmsMovement || displacementConfirmsMovement)) {
     meters += d
     acceptedGpsSegments += 1
    } else {
     rejectedGpsSegments += 1
    }
    // Advance the anchor on each fresh accurate fix. Never retain an old
    // anchor across a long GPS outage and accidentally count a straight jump.
    setAnchor(location)
   }
  } else if (lastTime > 0L && location.time - lastTime > 20000L) {
   lastLat = Double.NaN; lastLon = Double.NaN; lastTime = 0L
   prefs.edit().putBoolean("has_last", false).apply()
  }
  prefs.edit().putInt("gps_accepted_segments", acceptedGpsSegments)
   .putInt("gps_rejected_segments", rejectedGpsSegments).apply()

  var dcArrivedNow = false
  var deliveryStartedNow = false
  var homeArrivedNow = false
  var dcDistanceMeters = 0
  var deliveryDistanceMeters = 0
  var homeDistanceMeters = 0
  var dcEventTime = location.time
  var deliveryEventTime = location.time
  var homeEventTime = location.time
  var stage = prefs.getString("trip_stage", "toDC") ?: "toDC"

  if (accuracy <= 25f && stage == "toDC" && !prefs.getBoolean("dc_arrived", false)) {
   val distance = FloatArray(1)
   Location.distanceBetween(location.latitude, location.longitude, 12.916942, 80.170093, distance)
   dcDistanceMeters = distance[0].toInt()
   if (distance[0] <= 250f) {
    dcInsideCount += 1
    if (dcInsideCount >= 3) {
     dcArrivedNow = true
     stage = "atDC"
     notificationText = "Arrived at Medavakkam DC · Runsheet entry is ready"
     prefs.edit().putBoolean("dc_arrived", true).putString("trip_stage", stage)
      .putLong("dc_arrival_time", dcEventTime).putInt("dc_inside_count", 0)
      .putString("notification_text", notificationText).apply()
     dcInsideCount = 0
    }
   } else dcInsideCount = 0
  } else if (stage != "toDC") dcInsideCount = 0

  if (accuracy <= 25f && stage == "departed" && !prefs.getBoolean("delivery_started", false)) {
   val distance = FloatArray(1)
   Location.distanceBetween(location.latitude, location.longitude, 12.950008, 80.235132, distance)
   deliveryDistanceMeters = distance[0].toInt()
   if (distance[0] <= 250f) {
    deliveryInsideCount += 1
    if (deliveryInsideCount >= 3) {
     deliveryStartedNow = true
     stage = "deliv"
     notificationText = "Perungudi reached · Delivery started automatically"
     prefs.edit().putBoolean("delivery_started", true).putString("trip_stage", stage)
      .putLong("delivery_start_time", deliveryEventTime).putInt("delivery_inside_count", 0)
      .putString("notification_text", notificationText).apply()
     deliveryInsideCount = 0
    }
   } else deliveryInsideCount = 0
  } else if (stage != "departed") deliveryInsideCount = 0

  if (accuracy <= 20f && stage == "deliv" && !prefs.getBoolean("home_arrived", false)) {
   val distance = FloatArray(1)
   Location.distanceBetween(location.latitude, location.longitude, 12.933983, 80.246945, distance)
   homeDistanceMeters = distance[0].toInt()
   if (distance[0] <= 100f) {
    homeInsideCount += 1
    if (homeInsideCount >= 3) {
     homeArrivedNow = true
     notificationText = "Reached home · End Trip is now enabled"
     prefs.edit().putBoolean("home_arrived", true).putLong("home_arrival_time", homeEventTime)
      .putInt("home_inside_count", 0).putString("notification_text", notificationText).apply()
     homeInsideCount = 0
    }
   } else homeInsideCount = 0
  } else if (stage != "deliv") homeInsideCount = 0

  prefs.edit().putInt("dc_inside_count", dcInsideCount)
   .putInt("delivery_inside_count", deliveryInsideCount)
   .putInt("home_inside_count", homeInsideCount).apply()

  if (dcArrivedNow || deliveryStartedNow || homeArrivedNow) {
   getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
  }

  val update = Intent(ACTION_LOCATION).setPackage(packageName).apply {
   putExtra("lat", location.latitude); putExtra("lon", location.longitude)
   putExtra("accuracy", accuracy); putExtra("speed", if (location.hasSpeed()) location.speed else 0f)
   putExtra("time", location.time); putExtra("meters", meters)
   putExtra("dc_arrived", dcArrivedNow); putExtra("dc_distance_m", dcDistanceMeters); putExtra("dc_arrival_time", dcEventTime)
   putExtra("delivery_started", deliveryStartedNow); putExtra("delivery_distance_m", deliveryDistanceMeters); putExtra("delivery_start_time", deliveryEventTime)
   putExtra("home_arrived", homeArrivedNow); putExtra("home_distance_m", homeDistanceMeters); putExtra("home_arrival_time", homeEventTime)
   putExtra("gps_accepted_segments", acceptedGpsSegments); putExtra("gps_rejected_segments", rejectedGpsSegments)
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
  try { wakeLock?.let { if (it.isHeld) it.release() } } catch (_: Exception) {}
  super.onDestroy()
 }
}
