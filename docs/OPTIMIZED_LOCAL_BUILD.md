# Optimized local build

The `debug` build type is `debuggable` and not minified. On a real device this makes
startup and UI transitions much slower than a release build: a cold start measured
~2.3 s with the debug APK versus ~0.35 s with the release APK.

To install an optimized, non-debuggable build over an existing debug install
(`echo.music.iad1tya.debug`) without touching the official `echo.music.iad1tya` app:

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
.\gradlew.bat :app:assembleUniversalGmsRelease `
  "-PvivoIslandPackage=echo.music.iad1tya.debug" `
  -x :app:lintVitalUniversalGmsRelease --console=plain
adb install -r app\build\outputs\apk\universalGms\release\app-universal-gms-release.apk
```

`vivoIslandPackage` is reused here only to keep the existing `.debug` application id
(and its debug signing key), so the install above is an in-place update that keeps
app data. The release build must therefore use the same signing key as the
installed debug app; with the current configuration that requires that no release
keystore exists. Omit the property to build the standard `echo.music.iad1tya` release package.

`-x :app:lintVitalUniversalGmsRelease` only skips the slow release lint-vital task for
local iteration; a full release build should still run lint.
