# Galaxy Watch

Checked in Android's docs on 2026-12-23. **The watch app is not built yet.** The user has a Galaxy Watch 7 (said on 2026-12-26), which runs Wear OS, so it can run the app.

## What it needs

- A Galaxy Watch with Wear OS (Watch4 or newer). Older ones run Tizen and cannot run it.
- A second APK for the watch, in a module `wear`, with `<uses-feature android:name="android.hardware.type.watch"/>`, `com.google.android.wearable.standalone` set to `false`, and its own version code.
- The same application ID and the same signing key as the phone app. Otherwise Google Play services does not let them talk.
- Google Play services on the phone and on the watch.

Free: yes. No account, key or payment is needed.

## How they talk

The Wearable Data Layer (`play-services-wearable`) is the only supported way. Over Bluetooth it uses Bluetooth's encryption. Without Bluetooth it can go through Google's servers, end-to-end encrypted. Only the same app with the same signature can read it.

## Installing

Ultron is not on Google Play, so the watch app cannot be installed from there. It has to be sent to the watch with ADB from a computer: developer options on the watch, wireless debugging, then `adb install`. This is harder than the phone app, and every update is the same work.

## Rules for the app

- A command goes to the phone as text, and the phone runs it through the same registry and confirmations.
- A yes on the watch counts only while the watch is on the wrist and unlocked. Without a screen lock on the watch, a yes must be given on the phone.
- Messages and memories are never stored on the watch. An answer is shown and then forgotten.
- A tile and a complication open the core. Nothing listens all the time on the watch, because of its battery. So "Hey Ultron" stays on the phone, and on the watch it is a tap.
- Battery use is not measured. It needs a real watch.

## Official pages

- https://developer.android.com/training/wearables/data/overview
- https://developer.android.com/training/wearables/packaging
- https://developer.android.com/training/wearables/apps/standalone-apps
