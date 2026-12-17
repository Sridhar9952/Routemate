package com.routemate.rider
import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.*
import androidx.core.content.ContextCompat
class MainActivity : Activity() {
 private lateinit var web:WebView
 private var uploadCallback:ValueCallback<Array<Uri>>?=null
 private var receiverRegistered=false
 private var gpsRequested=false
 private val gpsReceiver=object:BroadcastReceiver(){
  override fun onReceive(context:Context?,intent:Intent?){
   if(!::web.isInitialized)return
   val error=intent?.getStringExtra("error")
   if(!error.isNullOrBlank()){web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError("+org.json.JSONObject.quote(error)+");",null);return}
   val lat=intent?.getDoubleExtra("lat",Double.NaN)?:Double.NaN
   val lon=intent?.getDoubleExtra("lon",Double.NaN)?:Double.NaN
   val acc=intent?.getFloatExtra("accuracy",999f)?:999f
   val speed=intent?.getFloatExtra("speed",0f)?:0f
   val time=intent?.getLongExtra("time",System.currentTimeMillis())?:System.currentTimeMillis()
   if(lat.isFinite()&&lon.isFinite())web.evaluateJavascript("window.onNativeLocation&&window.onNativeLocation($lat,$lon,$acc,$speed,$time);",null)
  }
 }
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  web=WebView(this);web.settings.javaScriptEnabled=true;web.settings.domStorageEnabled=true;web.settings.allowFileAccess=true;web.settings.allowContentAccess=true
  web.addJavascriptInterface(Bridge(),"RouteMate");web.webViewClient=WebViewClient()
  web.webChromeClient=object:WebChromeClient(){override fun onShowFileChooser(v:WebView?,cb:ValueCallback<Array<Uri>>?,p:FileChooserParams?):Boolean{
   uploadCallback?.onReceiveValue(null);uploadCallback=cb
   return try{val i=Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);if(i.resolveActivity(packageManager)==null){uploadCallback?.onReceiveValue(null);uploadCallback=null;false}else{startActivityForResult(i,43);true}}catch(e:Exception){uploadCallback?.onReceiveValue(null);uploadCallback=null;false}
  }}
  setContentView(web)
  val filter=IntentFilter(GpsTrackingService.ACTION_LOCATION)
  if(Build.VERSION.SDK_INT>=33)registerReceiver(gpsReceiver,filter,Context.RECEIVER_NOT_EXPORTED) else { @Suppress("DEPRECATION") registerReceiver(gpsReceiver,filter) }
  receiverRegistered=true
  web.loadUrl("file:///android_asset/index.html")
 }
 inner class Bridge{
  @JavascriptInterface fun startGps(){runOnUiThread{gpsRequested=true;val fine=ContextCompat.checkSelfPermission(this@MainActivity,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;if(!fine){val requested=mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requested.add(Manifest.permission.POST_NOTIFICATIONS);requestPermissions(requested.toTypedArray(),41)}else{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),42);startGpsService()}}}
  @JavascriptInterface fun stopGps(){runOnUiThread{gpsRequested=false;stopService(Intent(this@MainActivity,GpsTrackingService::class.java))}}
  @JavascriptInterface fun shareTrip(message:String){runOnUiThread{try{val i=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,message)};startActivity(Intent.createChooser(i,"Share trip"))}catch(e:Exception){}}}
 }
 private fun startGpsService(){try{ContextCompat.startForegroundService(this,Intent(this,GpsTrackingService::class.java))}catch(e:Exception){web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Android could not start GPS service.');",null)}}
 override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==41){val fine=ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;if(fine&&gpsRequested)startGpsService()else web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Precise location permission is required.');",null)}}
 @Deprecated("Deprecated") override fun onActivityResult(r:Int,c:Int,d:Intent?){super.onActivityResult(r,c,d);if(r!=43)return;if(c!=RESULT_OK){uploadCallback?.onReceiveValue(null);uploadCallback=null;return};try{val bitmap=d?.extras?.get("data") as? android.graphics.Bitmap?:throw IllegalStateException();val dir=java.io.File(cacheDir,"camera").apply{mkdirs()};val file=java.io.File(dir,"odo_${System.currentTimeMillis()}.jpg");java.io.FileOutputStream(file).use{bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG,92,it)};val uri=androidx.core.content.FileProvider.getUriForFile(this,packageName+".fileprovider",file);uploadCallback?.onReceiveValue(arrayOf(uri))}catch(e:Exception){uploadCallback?.onReceiveValue(null)}finally{uploadCallback=null}}
 override fun onDestroy(){if(receiverRegistered)try{unregisterReceiver(gpsReceiver)}catch(e:Exception){};if(::web.isInitialized){web.removeJavascriptInterface("RouteMate");web.stopLoading();web.destroy()};super.onDestroy()}
 @Deprecated("Deprecated") override fun onBackPressed(){if(::web.isInitialized&&web.canGoBack())web.goBack()else super.onBackPressed()}
}