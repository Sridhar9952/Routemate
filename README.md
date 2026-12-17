# RouteMate Rider Android
The original supplied HTML interface is packaged locally in the Android app at app/src/main/assets/index.html. The app UI does not require a public website domain.

GitHub Actions builds a debug APK on every push to main and on manual dispatch. Download from Actions → latest successful run → Artifacts → RouteMate-Rider-debug-apk.

IMPORTANT: the supplied HTML is a prototype and still includes simulated GPS movement, demo records and a placeholder share URL. Those elements are not real tracking. The Android wrapper is an initial packaging layer; operational live GPS, camera OCR, secure rider authentication, cloud sync and share-server functions still require implementation and testing before real-world use.
