# RouteMate Rider Android

This repository contains the Android project and the RouteMate Rider HTML interface bundled locally in the APK.

## Build

A push to `main` or manual workflow dispatch runs the Android build.

The workflow validates the bundled inline JavaScript syntax, builds the Android debug APK with Gradle/JDK 17, verifies that the APK is non-empty, and uploads an artifact named **RouteMate-Rider-2.6.0-debug**.

Open the [Actions tab](https://github.com/Sridhar9952/Routemate/actions), select **RouteMate Android APK**, open the latest successful run, then download the **RouteMate-Rider-2.6.0-debug** artifact. Extract the ZIP to get the APK.

## Current verification status

A successful CI build confirms JavaScript syntax validation and Android APK assembly. It does not prove device-level camera, GPS, authentication, Supabase sync, live trip sharing, route/ETA, or trip-history behaviour. Test these on a physical Android phone before operational use.

## Security

Salary bank details must be entered by the signed-in rider in the app. Do not commit bank account numbers, IFSC codes, access tokens, service-role keys, signing keys, or other secrets to this repository.
