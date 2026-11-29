# HarshaLauncher

A glossy, Fire-TV-style home screen and remote-button remapper for the Amazon Fire TV (tested on AFTNE4E43F, Fire OS 8 / Android 11).

Fire OS ignores third-party home apps, so HarshaLauncher takes over the **Home** button with an accessibility service and gives you a fully customizable launcher: photo-slideshow wallpaper, small glass app tiles, a red-"1" 24-hour clock and per-button remapping.

## Features
- **Photo wallpaper slideshow** from `/sdcard/Pictures/TVWall/` (blurred backdrop for portrait photos, accent colour follows the photo).
- **Image-only mode**: press Down from the top bar to hide the UI and see just the photo.
- **Top bar**: All-apps and Settings buttons (custom icons supported), 24 h clock with red "1" hour digit, date.
- **Rows of small tiles** (Favorites, More, ...): add, rename, reorder, custom icons, edit mode.
- **All apps** grid with focus ring.
- **Remote remapping**: assign any remote button to launch an app.
- **Home takeover**: Home returns to HarshaLauncher instead of Amazon's launcher.
- **Persistent settings**: stored on the TV and mirrored to `/sdcard/TVLauncher/config.json`.

## Requirements
- Fire TV with ADB debugging enabled (Settings > My Fire TV > Developer Options).
- Windows PowerShell, JDK 17, Gradle 8.7, Android SDK (portable copies live in `E:\devtools`).
- Kotlin 1.9.23, AGP 8.3.2, compileSdk 34, minSdk 22, no AndroidX.

## Build and install
```powershell
cd E:\TVSetup\HarshaLauncher
$env:JAVA_HOME=(Get-ChildItem E:\devtools -Directory jdk-17*).FullName
$env:ANDROID_HOME="E:\devtools\sdk"
& E:\devtools\gradle-8.7\bin\gradle.bat assembleDebug --no-daemon -q

$tv="192.168.29.45:5555"
E:\platform-tools\adb.exe connect $tv
E:\platform-tools\adb.exe -s $tv install -r app\build\outputs\apk\debug\app-debug.apk
```

## One-time setup after every install
```powershell
$adb="E:\platform-tools\adb.exe"; $tv="192.168.29.45:5555"
& $adb -s $tv shell settings put secure enabled_accessibility_services com.harsha.tvremap/com.harsha.tvremap.KeyService
& $adb -s $tv shell settings put secure accessibility_enabled 1
& $adb -s $tv shell appops set com.harsha.tvremap MANAGE_EXTERNAL_STORAGE allow
& $adb -s $tv shell am start -n com.harsha.tvremap/.MainActivity
```
Reinstalling or force-stopping unbinds the accessibility service, so re-run the first two lines.

## Wallpapers
```powershell
& $adb -s $tv shell mkdir -p /sdcard/Pictures/TVWall
& $adb -s $tv push "C:\path\photo.jpg" /sdcard/Pictures/TVWall/
```
Best results: **3840x2160 or 1920x1080, 16:9, JPEG, 1-3 MB**. Keep the subject in the upper-middle 55 %; the bottom 40 % sits behind the app rows and the top-right behind the clock. Portrait or 4:3 photos are shown whole over a blurred copy. With an empty folder the launcher falls back to a dark gradient.

## Known limits
- Amazon's own home flashes briefly before the redirect (Fire OS can't be told to use another home).
- The LIVE button is hard-wired to Zee5 and can't be remapped.
- Amazon's home caches the app name/icon until a restart.
- If a Fire OS update breaks Home takeover, see the recovery steps in [KT.md](KT.md) section 8.

## Project layout
```
app/src/main/java/com/harsha/tvremap/
  MainActivity.kt      home screen
  AllAppsActivity.kt   all-apps grid
  SettingsActivity.kt  settings
  KeyService.kt        accessibility service (remap + Home redirect)
  Slideshow.kt         wallpaper slideshow
  Model.kt / Store.kt  config and preferences
```
Full details, commands and troubleshooting: [KT.md](KT.md).
