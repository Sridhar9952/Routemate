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
import android.provider.MediaStore
import android.webkit.*
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var chooserCallback: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private var receiverRegistered = false

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != GpsTrackingService.ACTION_LOCATION || !::web.isInitialized) return
            val lat = intent.getDoubleExtra("lat", Double.NaN)
            val lon = intent.getDoubleExtra("lon", Double.NaN)
            val accuracy = intent.getFloatExtra("accuracy", 999f)
            val speed = intent.getFloatExtra("speed", 0f)
            val time = intent.getLongExtra("time", System.currentTimeMillis())
            if (lat.isFinite() && lon.isFinite()) {
                web.evaluateJavascript("window.onNativeLocation&&window.onNativeLocation($lat,$lon,$accuracy,$speed,$time);", null)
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
                chooserCallback?.onReceiveValue(null)
                chooserCallback = callback
                return openCamera()
            }
        }
        setContentView(web)
        val filter = IntentFilter(GpsTrackingService.ACTION_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(locationReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(locationReceiver, filter)
        receiverRegistered = true
        web.loadUrl("file:///android_asset/index.html")
    }

    private fun openCamera(): Boolean = try {
        val directory = File(cacheDir, "camera").apply { mkdirs() }
        val image = File(directory, "odometer_${System.currentTimeMillis()}.jpg")
        cameraUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", image)
        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, cameraUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        startActivityForResult(cameraIntent, REQUEST_CAMERA)
        true
    } catch (error: Exception) {
        chooserCallback?.onReceiveValue(null)
        chooserCallback = null
        cameraUri = null
        false
    }

    inner class Bridge {
        @JavascriptInterface fun startGps() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), REQUEST_LOCATION)
                } else startGpsService()
            }
        }
        @JavascriptInterface fun stopGps() {
            runOnUiThread { stopService(Intent(this@MainActivity, GpsTrackingService::class.java)) }
        }
    }

    private fun startGpsService() {
        val intent = Intent(this, GpsTrackingService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_LOCATION && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startGpsService()
    }

    @Deprecated("Deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CAMERA) {
            val uri = if (resultCode == RESULT_OK) cameraUri else null
            chooserCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
            chooserCallback = null
            cameraUri = null
        }
    }

    override fun onDestroy() {
        if (receiverRegistered) try { unregisterReceiver(locationReceiver) } catch (_: Exception) {}
        if (::web.isInitialized) {
            web.removeJavascriptInterface("RouteMate")
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    companion object {
        private const val REQUEST_CAMERA = 43
        private const val REQUEST_LOCATION = 41
    }
}