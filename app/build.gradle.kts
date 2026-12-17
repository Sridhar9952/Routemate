plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android { namespace = "com.routemate.rider"; compileSdk = 35
 defaultConfig { applicationId = "com.routemate.rider"; minSdk = 23; targetSdk = 35; versionCode = 11; versionName = "2.6.0" }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.core:core-ktx:1.15.0"); implementation("com.google.mlkit:text-recognition:16.0.1") }
