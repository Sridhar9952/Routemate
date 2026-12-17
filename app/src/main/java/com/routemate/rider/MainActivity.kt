package com.routemate.rider
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.*
class MainActivity:Activity(),LocationListener{
 private lateinit var web:WebView;private lateinit var lm:LocationManager;private var fileCb:ValueCallback<Array<Uri>>?=null
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);lm=getSystemService(LOCATION_SERVICE) as LocationManager;web=WebView(this);web.settings.javaScriptEnabled=true;web.settings.domStorageEnabled=true;web.settings.allowFileAccess=true;web.addJavascriptInterface(Bridge(),"RouteMate");web.webViewClient=WebViewClient();web.webChromeClient=object:WebChromeClient(){override fun onShowFileChooser(v:WebView?,cb:ValueCallback<Array<Uri>>?,p:FileChooserParams?):Boolean{fileCb?.onReceiveValue(null);fileCb=cb;return try{startActivityForResult(Intent(MediaStore.ACTION_IMAGE_CAPTURE),43);true}catch(e:Exception){fileCb?.onReceiveValue(null);fileCb=null;false}}};setContentView(web);web.loadUrl("file:///android_asset/index.html")}
 inner class Bridge{@JavascriptInterface fun startGps(){runOnUiThread{startGpsNative()}};@JavascriptInterface fun stopGps(){runOnUiThread{stopGpsNative()}}}
 private fun startGpsNative(){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION),41);return};try{if(lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,1f,this);lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let{onLocationChanged(it)}}}catch(_:SecurityException){}}
 private fun stopGpsNative(){try{lm.removeUpdates(this)}catch(_:Exception){}}
 override fun onLocationChanged(l:Location){val js="window.onNativeLocation&&window.onNativeLocation(${l.latitude},${l.longitude},${l.accuracy},${if(l.hasSpeed())l.speed else 0f},${l.time});";runOnUiThread{web.evaluateJavascript(js,null)}}
 override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==41&&g.isNotEmpty()&&g[0]==PackageManager.PERMISSION_GRANTED)startGpsNative()}
 @Deprecated("Deprecated") override fun onActivityResult(r:Int,c:Int,d:Intent?){super.onActivityResult(r,c,d);if(r==43){val u=if(c==RESULT_OK)d?.data else null;fileCb?.onReceiveValue(if(u!=null)arrayOf(u)else null);fileCb=null}}
 override fun onDestroy(){stopGpsNative();web.destroy();super.onDestroy()}
 @Deprecated("Deprecated") override fun onBackPressed(){if(::web.isInitialized&&web.canGoBack())web.goBack()else super.onBackPressed()}
}