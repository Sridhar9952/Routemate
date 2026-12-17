package com.routemate.rider

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.*
import androidx.core.content.FileProvider
import java.io.File

class MainActivity: Activity() {
 private lateinit var web: WebView
 private var chooserCallback: ValueCallback<Array<Uri>>? = null
 private var cameraUri: Uri? = null
 private val gpsReceiver = object: BroadcastReceiver() {
  override fun onReceive(context: Context?, intent: Intent?) {
   val lat=intent?.getDoubleExtra("lat",Double.NaN) ?: Double.NaN
   val lon=intent?.getDoubleExtra("lon",Double.NaN) ?: Double.NaN
   val acc=intent?.getFloatExtra("accuracy",999f) ?: 999f
   val speed=intent?.getFloatExtra("speed",0f) ?: 0f
   val time=intent?.getLongExtra("time",System.currentTimeMillis()) ?: System.currentTimeMillis()
   if(lat.isFinite() && lon.isFinite() && ::web.isInitialized) {
    val js="window.onNativeLocation&&window.onNativeLocation($lat,$lon,$acc,$speed,$time);"
    web.evaluateJavascript(js,null)
   }
  }
 }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  web=WebView(this)
  web.settings.javaScriptEnabled=true
  web.settings.domStorageEnabled=true
  web.settings.allowFileAccess=true
  web.settings.allowContentAccess=true
  web.addJavascriptInterface(Bridge(),"RouteMate")
  web.webViewClient=WebViewClient()
  web.webChromeClient=object: WebChromeClient() {
   override fun onShowFileChooser(view:WebView?, callback:ValueCallback<Array<Uri>>?, params:FileChooserParams?):Boolean {
    chooserCallback?.onReceiveValue(null)
    chooserCallback=callback
    return launchCamera()
   }
  }
  setContentView(web)
  registerReceiver(gpsReceiver,IntentFilter(GpsTrackingService.ACTION_LOCATION),RECEIVER_NOT_EXPORTED)
  web.loadUrl("file:///android_asset/index.html")
 }
 private fun launchCamera():Boolean {
  return try {
   val dir=File(cacheDir,"camera").apply{mkdirs()}
   val file=File(dir,"odometer_${System.currentTimeMillis()}.jpg")
   cameraUri=FileProvider.getUriForFile(this,"${packageName}.fileprovider",file)
   val intent=Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
    putExtra(MediaStore.EXTRA_OUTPUT,cameraUri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
   }
   startActivityForResult(intent,43)
   true
  } catch(e:Exception) {
   chooserCallback?.onReceiveValue(null);chooserCallback=null;cameraUri=null;false
  }
 }
 inner class Bridge {
  @JavascriptInterface fun startGps() { runOnUiThread {
   if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
    requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION),41)
   } else startLocationService()
  }}
  @JavascriptInterface fun stopGps() { runOnUiThread { stopService(Intent(this@MainActivity,GpsTrackingService::class.java)) } }
 }
 private fun startLocationService() {
  val i=Intent(this,GpsTrackingService::class.java)
  androidx.core.content.ContextCompat.startForegroundService(this,i)
 }
 override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray) {
  super.onRequestPermissionsResult(requestCode,permissions,grantResults)
  if(requestCode==41 && grantResults.isNotEmpty() && grantResults[0]==PackageManager.PERMISSION_GRANTED) startLocationService()
 }
 @Deprecated("Deprecated")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
  super.onActivityResult(requestCode,resultCode,data)
  if(requestCode==43) {
   val result=if(resultCode==RESULT_OK) cameraUri else null
   chooserCallback?.onReceiveValue(if(result!=null) arrayOf(result) else null)
   chooserCallback=null;cameraUri=null
  }
 }
 override fun onDestroy() {
  try{unregisterReceiver(gpsReceiver)}catch(_:Exception){}
  if(::web.isInitialized){web.removeJavascriptInterface("RouteMate");web.destroy()}
  super.onDestroy()
 }
 @Deprecated("Deprecated")
 override fun onBackPressed(){if(::web.isInitialized&&web.canGoBack())web.goBack()else super.onBackPressed()}
}