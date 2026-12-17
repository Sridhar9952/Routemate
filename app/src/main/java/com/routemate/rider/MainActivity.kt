package com.routemate.rider

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var uploadCallback: ValueCallback<Array<Uri>>? = null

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
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                uploadCallback?.onReceiveValue(null)
                uploadCallback = callback
                return try {
                    val camera = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                    if (camera.resolveActivity(packageManager) == null) {
                        uploadCallback?.onReceiveValue(null)
                        uploadCallback = null
                        return false
                    }
                    startActivityForResult(camera, REQUEST_CAMERA)
                    true
                } catch (e: Exception) {
                    uploadCallback?.onReceiveValue(null)
                    uploadCallback = null
                    false
                }
            }
        }
        setContentView(web)
        web.loadUrl("file:///android_asset/index.html")
    }

    inner class Bridge {
        @JavascriptInterface fun startGps() {
            runOnUiThread {
                val intent = Intent(this@MainActivity, GpsTrackingService::class.java)
                try {
                    androidx.core.content.ContextCompat.startForegroundService(this@MainActivity, intent)
                } catch (_: Exception) { }
            }
        }
        @JavascriptInterface fun stopGps() {
            runOnUiThread { stopService(Intent(this@MainActivity, GpsTrackingService::class.java)) }
        }
    }

    @Deprecated("Deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CAMERA) return
        if (resultCode != RESULT_OK) {
            uploadCallback?.onReceiveValue(null)
            uploadCallback = null
            return
        }
        try {
            val bitmap = data?.extras?.get("data") as? Bitmap
            if (bitmap == null) {
                uploadCallback?.onReceiveValue(null)
                uploadCallback = null
                return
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

    companion object { private const val REQUEST_CAMERA = 43 }
}