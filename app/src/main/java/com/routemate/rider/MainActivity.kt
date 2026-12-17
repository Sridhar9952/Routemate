package com.routemate.rider

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.*
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var uploadCallback: ValueCallback<Array<Uri>>? = null
    private var receiverRegistered = false
    private var gpsStartRequested = false

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != GpsTrackingService.ACTION_LOCATION || !::web.isInitialized) return
            val lat = intent.getDoubleExtra("lat", Double.NaN)
            val lon = intent.getDoubleExtra("lon", Double.NaN)
            val accuracy = intent.getFloatExtra("accuracy", 999f)
            val speed = intent.getFloatExtra("speed", 0f)
            val time = intent.getLongExtra("time", System.currentTimeMillis())
            if (lat.isFinite() && lon.isFinite()) {
                val js = "window.onNativeLocation&&window.onNativeLocation($lat,$lon,$accuracy,$speed,$time);"
                web.evaluateJavascript(js, null)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.allowContentAccess = true
        web.addJavascriptInterface(Bridge(), "RouteMate")
        web.webViewClient = WebViewClient()
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                uploadCallback?.onReceiveValue(null)
                uploadCallback = callback
                return try {
                    val camera = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                    if (camera.resolveActivity(packageManager) == null) {
                        uploadCallback?.onReceiveValue(null); uploadCallback = null; return false
                    }
                    startActivityForResult(camera, REQUEST_CAMERA)
                    true
                } catch (_: Exception) {
                    uploadCallback?.onReceiveValue(null); uploadCallback = null; false
                }
            }
        }
        setContentView(web)
        val filter = IntentFilter(GpsTrackingService.ACTION_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(locationReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else {
            @Suppress("DEPRECATION")
            registerReceiver(locationReceiver, filter)
        }
        receiverRegistered = true
        web.loadUrl("file:///android_asset/index.html")
    }

    inner class Bridge {
        @JavascriptInterface fun startGps() {
            runOnUiThread {
                gpsStartRequested = true
                ensureLocationPermissionAndStart()
            }
        }
        @JavascriptInterface fun stopGps() {
            runOnUiThread {
                gpsStartRequested = false
                stopService(Intent(this@MainActivity, GpsTrackingService::class.java))
            }
        }
    }

    private fun ensureLocationPermissionAndStart() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            if (Build.VERSION.SDK_INT >= 23) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST_LOCATION)
            return
        }
        if (Build.VERSION.SDK_INT >= 23 && !fine) {
            web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Precise location permission is required. Select Allow precise location.');", null)
            return
        }
        try {
            ContextCompat.startForegroundService(this, Intent(this, GpsTrackingService::class.java))
        } catch (e: Exception) {
            web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Unable to start GPS service: permission or system restriction.');", null)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_LOCATION) {
            val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (fine && gpsStartRequested) ensureLocationPermissionAndStart()
            else web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Precise phone location permission was not granted.');", null)
        }
    }

    @Deprecated("Deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CAMERA) return
        if (resultCode != RESULT_OK) {
            uploadCallback?.onReceiveValue(null); uploadCallback = null; return
        }
        try {
            val bitmap = data?.extras?.get("data") as? Bitmap
            if (bitmap == null) {
                uploadCallback?.onReceiveValue(null); uploadCallback = null; return
            }
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "odometer_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            val uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", file)
            uploadCallback?.onReceiveValue(arrayOf(uri))
        } catch (_: Exception) {
            uploadCallback?.onReceiveValue(null)
        } finally {
            uploadCallback = null
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) try { unregisterReceiver(locationReceiver) } catch (_: Exception) {}
        if (::web.isInitialized) { web.removeJavascriptInterface("RouteMate"); web.stopLoading(); web.destroy() }
        super.onDestroy()
    }

    @Deprecated("Deprecated")
    override fun onBackPressed() { if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed() }

    companion object {
        private const val REQUEST_CAMERA = 43
        private const val REQUEST_LOCATION = 41
    }
}