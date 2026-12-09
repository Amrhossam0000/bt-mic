# BT Mic — مايك بلوتوث

Turns an Android phone into a wireless microphone: the phone's built-in mic is
captured live and played out of a connected Bluetooth speaker, with three voice
settings (normal, deep, child).

Built for one job: speaking at an event where the sound comes out of a Bluetooth
speaker, with the option to sound deeper or like a child.

## What it does

- Captures the microphone at 16 kHz mono and streams it straight to the speaker.
- Prefers the Bluetooth output device when one is connected, otherwise the phone
  speaker (handy for testing without a speaker).
- Three voice buttons:
  - عادي — untouched voice (pitch 1.00)
  - تخين — deeper (pitch 0.72)
  - طفل — higher, child-like (pitch 1.45)
- Shows which Bluetooth device it is playing to.

## Limits, on purpose

- The app runs only while it is open on screen. Version 1 has no background
  service, so locking the screen or switching apps stops the mic.
- Bluetooth adds real latency: roughly a quarter to a third of a second between
  speaking and hearing it. No app can remove that.
- The phone mic will pick up the speaker and howl if the two are close together.
  Keep the phone near the mouth and the speaker away from it.
- Pitch shifting uses Android's own `AudioTrack.setPlaybackParams`. On phones
  that refuse runtime pitch changes the app falls back to a small built-in
  shifter (slightly more metallic).

## Install the APK

1. Copy `bt-mic.apk` to the phone.
2. Open it from the notifications shade or the Downloads folder.
3. Allow "install unknown apps" for the app you are opening it from, then
   Install.
4. Open the app and allow the microphone permission (and Bluetooth, if asked).
5. Connect the Bluetooth speaker first, then press ابدأ.

## Build it yourself

No Gradle, no Android Studio needed — just a JDK (11 or newer) and an Android
SDK with build-tools 34 and platform android-34:

```bash
ANDROID_HOME=~/Android/Sdk ./build.sh
```

That compiles the resources with `aapt2`, compiles the Java, converts it to dex
with `d8`, zips, aligns and signs the APK, and leaves it at `build/bt-mic.apk`.

The first run creates a self-signed signing key in `keystore/bt-mic.jks`
(you pick the password; export KS_PASS before building). Keep that file if you want later versions to install
over the old one; a different key means uninstalling first.

## Files

```
AndroidManifest.xml            permissions and the single activity
src/com/amr/btmic/MainActivity.java   the whole app, including the pitch shifter
res/drawable/ic_launcher.xml   launcher icon
build.sh                       builds and signs the APK without Gradle
```
