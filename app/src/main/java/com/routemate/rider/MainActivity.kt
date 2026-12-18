package com.routemate.rider
import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.content.ClipData
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.webkit.*
import android.print.PrintManager
import android.print.PrintAttributes
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
class MainActivity : Activity() {
 private lateinit var web:WebView
 private var uploadCallback:ValueCallback<Array<Uri>>?=null
 private var receiverRegistered=false
 private var gpsRequested=false
 private var cameraOutputUri:Uri?=null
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
   val meters=intent?.getDoubleExtra("meters",-1.0)?:-1.0
   if(lat.isFinite()&&lon.isFinite())web.evaluateJavascript("window.onNativeLocation&&window.onNativeLocation($lat,$lon,$acc,$speed,$time,$meters);",null)
   if(intent?.getBooleanExtra("dc_arrived",false)==true){val distance=intent.getIntExtra("dc_distance_m",0);val at=intent.getLongExtra("dc_arrival_time",time);web.evaluateJavascript("window.onNativeDcArrival&&window.onNativeDcArrival($at,$distance);",null)}
   if(intent?.getBooleanExtra("delivery_started",false)==true){val distance=intent.getIntExtra("delivery_distance_m",0);val at=intent.getLongExtra("delivery_start_time",time);web.evaluateJavascript("window.onNativeDeliveryStart&&window.onNativeDeliveryStart($at,$distance);",null)}
   if(intent?.getBooleanExtra("home_arrived",false)==true){val distance=intent.getIntExtra("home_distance_m",0);val at=intent.getLongExtra("home_arrival_time",time);web.evaluateJavascript("window.onNativeHomeArrival&&window.onNativeHomeArrival($at,$distance);",null)}
  }
 }
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  web=WebView(this);web.setBackgroundColor(Color.rgb(11,31,75));web.settings.javaScriptEnabled=true;web.settings.domStorageEnabled=true;web.settings.allowFileAccess=true;web.settings.allowContentAccess=true
  web.addJavascriptInterface(Bridge(),"RouteMate");web.webViewClient=object:WebViewClient(){
   override fun onPageFinished(view:WebView?,url:String?){super.onPageFinished(view,url);replayNativeEvents(view)}
   override fun shouldOverrideUrlLoading(view:WebView?,request:WebResourceRequest?):Boolean{
    val uri=request?.url?:return true
    if(uri.scheme=="file"&&uri.path?.startsWith("/android_asset/")==true)return false
    if(uri.scheme=="https"||uri.scheme=="http"){
     try{startActivity(Intent(Intent.ACTION_VIEW,uri))}catch(_:Exception){}
     return true
    }
    return true
   }
  }
  web.webChromeClient=object:WebChromeClient(){override fun onShowFileChooser(v:WebView?,cb:ValueCallback<Array<Uri>>?,p:FileChooserParams?):Boolean{
   uploadCallback?.onReceiveValue(null);uploadCallback=cb
   return try{startActivityForResult(Intent(this@MainActivity,OdometerCameraActivity::class.java),43);true}
   catch(e:Exception){uploadCallback?.onReceiveValue(null);uploadCallback=null;false}
  }}
  setContentView(web)
  val filter=IntentFilter(GpsTrackingService.ACTION_LOCATION)
  if(Build.VERSION.SDK_INT>=33)registerReceiver(gpsReceiver,filter,Context.RECEIVER_NOT_EXPORTED) else { @Suppress("DEPRECATION") registerReceiver(gpsReceiver,filter) }
  receiverRegistered=true
  web.loadUrl("file:///android_asset/index.html")
 }
 inner class Bridge{
  @JavascriptInterface fun startGps(){runOnUiThread{gpsRequested=true;val fine=ContextCompat.checkSelfPermission(this@MainActivity,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;if(!fine){val requested=mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requested.add(Manifest.permission.POST_NOTIFICATIONS);requestPermissions(requested.toTypedArray(),41)}else{if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),42);startGpsService()}}}
  @JavascriptInterface fun newGpsSession(){getSharedPreferences(GpsTrackingService.PREFS,Context.MODE_PRIVATE).edit().clear().apply()}
  @JavascriptInterface fun updateTripStage(stage:String){
   val p=getSharedPreferences(GpsTrackingService.PREFS,Context.MODE_PRIVATE);val edit=p.edit().putString("trip_stage",stage)
   if(stage=="atDC")edit.putBoolean("dc_arrived",true)
   if(stage=="ready")edit.putBoolean("delivery_started",false).putBoolean("home_arrived",false).putInt("delivery_inside_count",0).putInt("home_inside_count",0)
   if(stage=="deliv")edit.putBoolean("delivery_started",true)
   edit.apply()
  }
  @JavascriptInterface fun playUiSound(){
   runOnUiThread{
    try{
     val tone=ToneGenerator(AudioManager.STREAM_ALARM,100)
     tone.startTone(ToneGenerator.TONE_PROP_ACK,260)
     Handler(Looper.getMainLooper()).postDelayed({try{tone.startTone(ToneGenerator.TONE_PROP_BEEP2,280)}catch(_:Exception){}},150)
     Handler(Looper.getMainLooper()).postDelayed({try{tone.release()}catch(_:Exception){}},520)
    }catch(e:Exception){android.util.Log.w("RouteMate","Slide confirmation sound unavailable",e)}
   }
  }
  @JavascriptInterface fun stopGps(){runOnUiThread{gpsRequested=false;getSharedPreferences(GpsTrackingService.PREFS,Context.MODE_PRIVATE).edit().clear().apply();stopService(Intent(this@MainActivity,GpsTrackingService::class.java))}}
  @JavascriptInterface fun updateTripNotification(message:String){runOnUiThread{try{val i=Intent(this@MainActivity,GpsTrackingService::class.java).apply{action=GpsTrackingService.ACTION_UPDATE_NOTIFICATION;putExtra(GpsTrackingService.EXTRA_NOTIFICATION_TEXT,message.take(140))};ContextCompat.startForegroundService(this@MainActivity,i)}catch(e:Exception){android.util.Log.w("RouteMate","Could not update trip notification",e)}}}
  @JavascriptInterface fun shareTrip(message:String){runOnUiThread{try{val i=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,message)};startActivity(Intent.createChooser(i,"Share trip"))}catch(e:Exception){}}}
  @JavascriptInterface fun printPayslip(html:String){
   runOnUiThread{
    try{
     val printView=WebView(this@MainActivity)
     printView.settings.javaScriptEnabled=false
     printView.webViewClient=object:WebViewClient(){
      override fun onPageFinished(view:WebView?,url:String?){
       try{
        val manager=getSystemService(Context.PRINT_SERVICE) as PrintManager
        val adapter=printView.createPrintDocumentAdapter("RouteMate-Payslip")
        val attrs=PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4)
         .setResolution(PrintAttributes.Resolution("routemate","RouteMate",300,300))
         .setMinMargins(PrintAttributes.Margins(250,250,250,250)).build()
        manager.print("RouteMate Payslip",adapter,attrs)
       }catch(e:Exception){android.widget.Toast.makeText(this@MainActivity,"Could not open PDF print dialog",android.widget.Toast.LENGTH_LONG).show()}
      }
     }
     printView.loadDataWithBaseURL(null,html,"text/html","UTF-8",null)
    }catch(e:Exception){android.widget.Toast.makeText(this@MainActivity,"Payslip PDF unavailable",android.widget.Toast.LENGTH_LONG).show()}
   }
  }
 }
 private fun replayNativeEvents(view:WebView?){
  if(view==null)return
  val p=getSharedPreferences(GpsTrackingService.PREFS,Context.MODE_PRIVATE)
  if(p.getBoolean("dc_arrived",false))view.evaluateJavascript("window.onNativeDcArrival&&window.onNativeDcArrival(${p.getLong("dc_arrival_time",System.currentTimeMillis())},0);",null)
  if(p.getBoolean("delivery_started",false))view.evaluateJavascript("window.onNativeDeliveryStart&&window.onNativeDeliveryStart(${p.getLong("delivery_start_time",System.currentTimeMillis())},0);",null)
  if(p.getBoolean("home_arrived",false))view.evaluateJavascript("window.onNativeHomeArrival&&window.onNativeHomeArrival(${p.getLong("home_arrival_time",System.currentTimeMillis())},0);",null)
 }
 private fun startGpsService(){try{ContextCompat.startForegroundService(this,Intent(this,GpsTrackingService::class.java))}catch(e:Exception){web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Android could not start GPS service.');",null)}}
 override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==41){val fine=ContextCompat.checkSelfPermission(this,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;if(fine&&gpsRequested)startGpsService()else web.evaluateJavascript("window.onNativeGpsError&&window.onNativeGpsError('Precise location permission is required.');",null)}}
 @Deprecated("Deprecated") override fun onActivityResult(r:Int,c:Int,d:Intent?){
  super.onActivityResult(r,c,d)
  if(r!=43&&r!=44)return
  val uri=if(c==RESULT_OK){if(r==44)d?.data else d?.data}else null
  uploadCallback?.onReceiveValue(if(uri!=null)arrayOf(uri)else null);uploadCallback=null
  if(::web.isInitialized){
   web.post {
    web.evaluateJavascript("window.onNativeCameraReturned&&window.onNativeCameraReturned();",null)
    if(uri==null)web.evaluateJavascript("window.onNativeOdometerError&&window.onNativeOdometerError('Camera was cancelled. You can retry or enter the reading manually.');",null)
   }
  }
  if(uri!=null)runOdometerOcr(uri)
 }
 private fun runOdometerOcr(uri:Uri){
  try{
   val image=InputImage.fromFilePath(this,uri)
   val recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
   recognizer.process(image)
    .addOnSuccessListener { result ->
     val text=org.json.JSONObject.quote(result.text)
     runOnUiThread { if(::web.isInitialized)web.evaluateJavascript("window.onNativeOdometerRead&&window.onNativeOdometerRead($text);",null) }
    }
    .addOnFailureListener { err ->
     runOnUiThread { if(::web.isInitialized)web.evaluateJavascript("window.onNativeOdometerError&&window.onNativeOdometerError('Could not read the odometer. Enter the value manually.');",null) }
    }
    .addOnCompleteListener { recognizer.close() }
  }catch(e:Exception){
   if(::web.isInitialized)web.evaluateJavascript("window.onNativeOdometerError&&window.onNativeOdometerError('Could not process odometer photo. Enter the value manually.');",null)
  }
 }
 override fun onResume(){super.onResume();if(::web.isInitialized)web.post{web.evaluateJavascript("window.onNativeCameraReturned&&window.onNativeCameraReturned();",null);replayNativeEvents(web)}}
 override fun onDestroy(){if(receiverRegistered)try{unregisterReceiver(gpsReceiver)}catch(e:Exception){};if(::web.isInitialized){web.removeJavascriptInterface("RouteMate");web.stopLoading();web.destroy()};super.onDestroy()}
 @Deprecated("Deprecated") override fun onBackPressed(){if(::web.isInitialized&&web.canGoBack())web.goBack()else super.onBackPressed()}
}