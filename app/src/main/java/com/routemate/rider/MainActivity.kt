package com.routemate.rider

import android.Manifest
import android.app.Activity
import android.content.Intent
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
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  web = WebView(this)
  web.settings.javaScriptEnabled = true
  web.settings.domStorageEnabled = true
  web.settings.allowFileAccess = true
  web.settings.allowContentAccess = true
  web.addJavascriptInterface(Bridge(), "RouteMate")
  web.webViewClient = WebViewClient()
  web.webChromeClient = object: WebChromeClient() {
   override fun onShowFileChooser(v: WebView?, cb: ValueCallback<Array<Uri>>?, p: FileChooserParams?): Boolean {
    chooserCallback?.onReceiveValue(null)
    chooserCallback = cb
    return try {
     val dir = File(cacheDir, "camera").apply { mkdirs() }
     val file = File(dir, "odometer_" + System.currentTimeMillis() + ".jpg")
     cameraUri = FileProvider.getUriForFile(this@MainActivity, packageName + ".fileprovider", file)
     val camera = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
      putExtra(MediaStore.EXTRA_OUTPUT, cameraUri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
     }
     startActivityForResult(camera, 43)
     true
    } catch (e: Exception) {
     chooserCallback?.onReceiveValue(null); chooserCallback = null; cameraUri = null; false
    }
   }
  }
  setContentView(web)
  web.loadUrl("file:///android_asset/index.html")
 }
 inner class Bridge {
  @JavascriptInterface fun startGps() { runOnUiThread {
   if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
    requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 41)
   } else { startService(Intent(this@MainActivity, GpsTrackingService::class.java)) }
  } }
  @JavascriptInterface fun stopGps() { runOnUiThread { stopService(Intent(this@MainActivity, GpsTrackingService::class.java)) } }
 }
 override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
  super.onRequestPermissionsResult(r, p, g)
  if (r == 41 && g.isNotEmpty() && g[0] == PackageManager.PERMISSION_GRANTED) startService(Intent(this, GpsTrackingService::class.java))
 }
 @Deprecated("Deprecated") override fun onActivityResult(r: Int, c: Int, d: Intent?) {
  super.onActivityResult(r, c, d)
  if (r == 43) {
   val result = if (c == RESULT_OK) cameraUri else null
   chooserCallback?.onReceiveValue(if (result != null) arrayOf(result) else null)
   chooserCallback = null; cameraUri = null
  }
 }
 override fun onDestroy() {
  if (::web.isInitialized) { web.removeJavascriptInterface("RouteMate"); web.destroy() }
  super.onDestroy()
 }
 @Deprecated("Deprecated") override fun onBackPressed() { if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed() }
}