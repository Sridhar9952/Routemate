package com.routemate.rider

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class GpsTrackingService:Service(),LocationListener {
 companion object {
  const val ACTION_LOCATION="com.routemate.rider.LOCATION"
  private const val CHANNEL="routemate_location"
 }
 private lateinit var manager:LocationManager
 override fun onCreate(){super.onCreate();manager=getSystemService(LOCATION_SERVICE) as LocationManager;createChannel();startForeground(71,notification())}
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
  try { manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,1f,this) } catch(_:SecurityException) { stopSelf() }
  return START_STICKY
 }
 private fun createChannel(){
  if(Build.VERSION.SDK_INT>=26){val ch=NotificationChannel(CHANNEL,"Trip location tracking",NotificationManager.IMPORTANCE_LOW);getSystemService(NotificationManager::class.java).createNotificationChannel(ch)}
 }
 private fun notification():Notification=NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("RouteMate Rider").setContentText("Trip GPS tracking is active").setOngoing(true).build()
 override fun onLocationChanged(location:Location){
  val i=Intent(ACTION_LOCATION).apply{setPackage(packageName);putExtra("lat",location.latitude);putExtra("lon",location.longitude);putExtra("accuracy",location.accuracy);putExtra("speed",if(location.hasSpeed())location.speed else 0f);putExtra("time",location.time)}
  sendBroadcast(i)
  val prefs=getSharedPreferences("routemate_gps",MODE_PRIVATE)
  prefs.edit().putString("last_location","${location.latitude},${location.longitude}").putLong("last_time",location.time).apply()
 }
 override fun onBind(intent:Intent?):IBinder?=null
 override fun onDestroy(){try{manager.removeUpdates(this)}catch(_:Exception){};super.onDestroy()}
}