# TV Home – Knowledge Transfer

Custom Android TV home screen and remote-button remapper for an Amazon Fire TV (AFTNE4E43F, Fire OS 8 / Android 11 / SDK 30).
Package: `com.tvhome.launcher` · Label: **TV Home** · Kotlin, no AndroidX, AGP 8.3.2, Kotlin 1.9.23, compileSdk 34, targetSdk 30, minSdk 22.

## 1. What it does
- Fire-launcher-style home: full-screen photo slideshow wallpaper, All-apps and Settings (gear) buttons top-left, 24h clock (hour "1" digit in red) and date top-right, small glass tiles in rows at the bottom.
- Focus the transparent "hero" zone (press Down from the top bar) and the UI fades out so only the photo shows.
- Rows/tiles are editable (gear > Edit rows and apps), All-apps grid, custom icons for the All-apps and Settings buttons, themes, accent colour that follows the wallpaper.
- Accessibility service (`KeyService`): remaps remote keys to apps and redirects Home to this launcher.
- Boot receiver can open a chosen app/launcher at boot.

## 2. Why Home needs a workaround
Fire OS ignores `set-home-activity`, and `com.amazon.tv.launcher` / `com.amazon.firehomestarter` cannot be disabled. The HOME key is never delivered to accessibility services either.
So `KeyService` listens for `TYPE_WINDOW_STATE_CHANGED` from `com.amazon.tv.launcher` and immediately starts `MainActivity` (1 s cooldown). Side effects:
- A brief flash of Amazon's home before ours appears.
- If Amazon's home is *already* on screen (e.g. service was unbound), no event fires and Home appears "stuck". Fix: open TV Home once from the app list.
- Reinstalling or force-stopping unbinds the service – re-enable it (see commands).
- The LIVE button is hard-wired to Zee5 by the system (scancode `0xc02a1`, `KEY_MACRO18`); accessibility remap cannot catch it. Left as is by decision.

## 3. Code map (`app/src/main/java/com/tvhome/launcher/`)
| File | Role |
|---|---|
| `MainActivity.kt` | Home UI: `build()`, `header()`, `clockView()`, `iconButton()`, hero zone + single global focus listener, `wireFocus()`, `tile()`, `gearMenu()`, accent (`pickAccent()`/`retint()`) |
| `AllAppsActivity.kt` | All-apps grid (tiles = `tileH*3` dp, accent focus ring, long-press menu) |
| `SettingsActivity.kt` | Look, wallpaper, home target, boot app, tile size, colours, backup |
| `Model.kt` | `Cfg` config model + defaults; `ConfigStore` (saves to app files **and** `/sdcard/TVLauncher/config.json`) |
| `Slideshow.kt` | Wallpaper slideshow, blurred backdrop for portrait photos, folder listing |
| `KeyService.kt` | Accessibility service: key remap + Home redirect |
| `Store.kt` | SharedPreferences (`tvremap`): mappings, home/boot app, `Launcher` helpers |
| `RemapActivity.kt`, `BootReceiver.kt`, `Weather.kt`, `ImagePicker.kt`, `Ui.kt` | remap UI, boot, weather, image chooser, helpers |

## 4. Persistence (survives restart)
- Config: app `files/config.json` + shared copy `/sdcard/TVLauncher/config.json` (falls back to it if the app copy is lost). Needs All-files access: `appops set com.tvhome.launcher MANAGE_EXTERNAL_STORAGE allow`.
- Key mappings / home / boot app: SharedPreferences `tvremap`.
- Accessibility enablement: Android secure setting (persists across reboot).
- Wallpapers: `/sdcard/Pictures/TVWall/`.

## 5. Wallpapers
- Ideal: **3840x2160 (4K) or 1920x1080, 16:9, JPEG, 1–3 MB (under ~5 MB)**, sRGB.
- Composition: subject in the upper-middle ~55 %; the bottom ~40 % sits behind the app rows (keep it calm/dark), top-right sits behind the clock.
- Landscape ratio >= 1.5 fills the screen. Portrait/4:3 photos are shown whole over a blurred, dimmed copy of themselves.
- Empty/missing folder: falls back to the app's own images folder, then to the plain dark-blue gradient (`bg1 #0B1020` -> `bg2 #1E3A5F`); nothing crashes.
- Folder is configurable in Settings (`slideDir`; null = all photos on the TV). Interval `slideSec` (default 10), shuffle on.

## 6. Commands (PowerShell, from `E:\platform-tools`)
```powershell
# Build (from E:\TVSetup\HarshaLauncher)
$env:JAVA_HOME=(Get-ChildItem E:\devtools -Directory jdk-17*).FullName
$env:ANDROID_HOME="E:\devtools\sdk"
& E:\devtools\gradle-8.7\bin\gradle.bat assembleDebug --no-daemon -q
# APK: app\build\outputs\apk\debug\app-debug.apk

$tv="192.168.29.45:5555"
.\adb.exe connect $tv
.\adb.exe -s $tv install -r TV Home\app\build\outputs\apk\debug\app-debug.apk

# After EVERY install: re-bind the key service and start the launcher
.\adb.exe -s $tv shell settings put secure enabled_accessibility_services com.tvhome.launcher/com.tvhome.launcher.KeyService
.\adb.exe -s $tv shell settings put secure accessibility_enabled 1
.\adb.exe -s $tv shell am start -n com.tvhome.launcher/.MainActivity

# One-time: allow writing /sdcard/TVLauncher
.\adb.exe -s $tv shell appops set com.tvhome.launcher MANAGE_EXTERNAL_STORAGE allow

# Push wallpapers (create folder first)
.\adb.exe -s $tv shell mkdir -p /sdcard/Pictures/TVWall
.\adb.exe -s $tv push "C:\path\to\photo.jpg" /sdcard/Pictures/TVWall/
.\adb.exe -s $tv push "C:\path\to\folder\." /sdcard/Pictures/TVWall/    # whole folder
.\adb.exe -s $tv shell ls /sdcard/Pictures/TVWall

# Screenshot
.\adb.exe -s $tv shell screencap -p /sdcard/x.png ; .\adb.exe -s $tv pull /sdcard/x.png x.png

# Who is in front / focused
.\adb.exe -s $tv shell dumpsys activity activities | Select-String mResumedActivity
.\adb.exe -s $tv shell dumpsys window | Select-String mCurrentFocus

# Capture raw remote keys (press a button, Ctrl+C)
.\adb.exe -s $tv shell getevent -l
```
Tips: use ASCII filenames for photos; `KEYCODE_WAKEUP` wakes a dimmed screen; avoid blind `DPAD_CENTER` tests (they launch apps).

## 7. Known limits / TODO
- Boot launch and reboot persistence verified by reboot test (see handover notes) – re-verify after major changes.
- Home flash of Amazon's home is unavoidable.
- Position on Amazon's own home row cannot be forced; launching TV Home moves it to the front of the recents.
- Untested: weather, custom icon pickers, edit mode edge cases, key remap UI end-to-end.

## 8. Recovery: Home stops opening TV Home (e.g. after a Fire OS update)
Typical causes: the update/reboot turned off network ADB, unbound the accessibility service, or changed Amazon's launcher package name.

1. **Re-enable the key service on the TV (no PC needed):** Settings > Accessibility > TV Home key capture > On. (If it is missing: open TV Home > gear > "Enable key service".)
2. **Or from the PC:** Settings > My Fire TV > Developer Options > ADB debugging On (toggle off/on if needed), then:
```powershell
cd E:\platform-tools; $tv="192.168.29.45:5555"
.\adb.exe connect $tv
.\adb.exe -s $tv shell settings put secure enabled_accessibility_services com.tvhome.launcher/com.tvhome.launcher.KeyService
.\adb.exe -s $tv shell settings put secure accessibility_enabled 1
.\adb.exe -s $tv shell appops set com.tvhome.launcher MANAGE_EXTERNAL_STORAGE allow
.\adb.exe -s $tv shell am start -n com.tvhome.launcher/.MainActivity
```
3. **Check the service is bound:** `.\adb.exe -s $tv shell dumpsys accessibility | Select-String "Bound services"` should list "TV Home key capture".
4. **If Home still shows Amazon's launcher:** open TV Home once from the app list (the redirect only fires when Amazon's home *comes to the front*), then press Home from another app.
5. **If Amazon renamed its launcher package:** press Home, then run
   `.\adb.exe -s $tv shell dumpsys activity activities | Select-String mResumedActivity`
   and read the package shown. Update the string `"com.amazon.tv.launcher"` in `KeyService.onAccessibilityEvent`, rebuild and reinstall (section 6).
6. **If the app was wiped:** reinstall the APK (section 6); config restores from `/sdcard/TVLauncher/config.json`, wallpapers from `/sdcard/Pictures/TVWall`.
7. **Last resort / escape hatch:** Home toggle in TV Home Settings ("Home button target") or disable the service in Settings > Accessibility to get Amazon's home back.
## 9. Locations
- Code: `E:\TVSetup\HarshaLauncher` · Backups (config + prefs): `E:\TVSetup\Backup` · Tools: `E:\devtools` · adb: `E:\platform-tools\adb.exe`.

## 10. Screensaver
`TvScreensaver` (DreamService) plays the wallpaper slideshow with a big 24h clock (red hour 1). Set with: `adb shell settings put secure screensaver_components com.tvhome.launcher/.TvScreensaver`. Previous value (Amazon) saved in `E:\TVSetup\Backup\screensaver-old.txt`. Preview: `adb shell service call dreams 1`.
