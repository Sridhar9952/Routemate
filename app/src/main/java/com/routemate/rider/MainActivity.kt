package com.routemate.rider
import android.app.Activity
import android.os.Bundle
import android.webkit.*
import android.Manifest
import android.content.pm.PackageManager
class MainActivity: Activity() {
 private lateinit var web: WebView
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  web=WebView(this)
  web.settings.javaScriptEnabled=true
  web.settings.domStorageEnabled=true
  web.settings.setGeolocationEnabled(true)
  web.webChromeClient=object: WebChromeClient() {
   override fun onGeolocationPermissionsShowPrompt(origin:String?, callback:GeolocationPermissions.Callback?) {
    val allowed=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
    callback?.invoke(origin,allowed,false)
    if(!allowed && android.os.Build.VERSION.SDK_INT>=23) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),41)
   }
  }
  setContentView(web)
  web.loadUrl("file:///android_asset/index.html")
  if(android.os.Build.VERSION.SDK_INT>=23 && checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)
   requestPermissions(arrayOf(Manifest.permission.CAMERA),42)
 }
 override fun onBackPressed(){ if(::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed() }
}
