package com.routemate.rider

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class OdometerCameraActivity : ComponentActivity() {
 private lateinit var previewView: PreviewView
 private var imageCapture: ImageCapture? = null
 private lateinit var status: TextView
 private var captureButton: Button? = null
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  window.statusBarColor=Color.BLACK
  window.navigationBarColor=Color.BLACK
  buildCameraUi()
  if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera()
  else requestPermissions(arrayOf(Manifest.permission.CAMERA),71)
 }
 private fun buildCameraUi(){
  val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
  previewView=PreviewView(this).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE;scaleType=PreviewView.ScaleType.FILL_CENTER}
  root.addView(previewView,FrameLayout.LayoutParams(-1,-1))
  val panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(22,18,22,24);setBackgroundColor(0xCC071735.toInt())}
  status=TextView(this).apply{text="Align the odometer inside the frame";setTextColor(Color.WHITE);textSize=16f;gravity=Gravity.CENTER;setPadding(8,8,8,16)}
  panel.addView(status,LinearLayout.LayoutParams(-1,-2))
  captureButton=Button(this).apply{text="Capture odometer";isEnabled=false;setOnClickListener{takePhoto()}}
  panel.addView(captureButton,LinearLayout.LayoutParams(-1,-2))
  val cancel=Button(this).apply{text="Cancel";setOnClickListener{setResult(RESULT_CANCELED);finish()}}
  panel.addView(cancel,LinearLayout.LayoutParams(-1,-2))
  root.addView(panel,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
  setContentView(root)
 }
 private fun startCamera(){
  val future=ProcessCameraProvider.getInstance(this)
  future.addListener({
   try{
    val provider=future.get()
    val preview=Preview.Builder().build().also{it.setSurfaceProvider(previewView.surfaceProvider)}
    val capture=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    imageCapture=capture
    provider.unbindAll()
    provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,preview,capture)
    status.text="Camera ready · Keep the odometer steady"
    captureButton?.isEnabled=true
   }catch(e:Exception){status.text="Could not start camera: "+(e.message?: "Unknown error")}
  },ContextCompat.getMainExecutor(this))
 }
 private fun takePhoto(){
  val capture=imageCapture?:return
  captureButton?.isEnabled=false
  status.text="Capturing photo…"
  val dir=File(cacheDir,"camera").apply{mkdirs()}
  val file=File(dir,"odometer_${System.currentTimeMillis()}.jpg")
  val options=ImageCapture.OutputFileOptions.Builder(file).build()
  capture.takePicture(options,ContextCompat.getMainExecutor(this),object:ImageCapture.OnImageSavedCallback{
   override fun onImageSaved(result:ImageCapture.OutputFileResults){
    try{
     val uri=FileProvider.getUriForFile(this@OdometerCameraActivity,packageName+".fileprovider",file)
     setResult(RESULT_OK,Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
     finish()
    }catch(e:Exception){status.text="Photo saved but could not return it: "+(e.message?: "Error");captureButton?.isEnabled=true}
   }
   override fun onError(error:ImageCaptureException){status.text="Capture failed: "+error.message;captureButton?.isEnabled=true}
  })
 }
 override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<out String>,grantResults:IntArray){
  super.onRequestPermissionsResult(requestCode,permissions,grantResults)
  if(requestCode==71&&grantResults.isNotEmpty()&&grantResults[0]==PackageManager.PERMISSION_GRANTED)startCamera()
  else if(requestCode==71){status.text="Camera permission is required to capture the odometer."}
 }
}
