# Mobile Debug Console

An in-app developer console for debug builds, written in Kotlin Multiplatform and Compose Multiplatform.
It adds a draggable floating bubble to the app. Tap the bubble to open a black console panel over the
bottom of the screen. Drag its handle to resize it between 30% and 70% of the screen height.

The panel has two tabs:

- **Logs** captures everything the app logs. You don't need to change any call sites.
  - On Android it reads the app's own logcat, which covers `Log.*`, `println` and framework logs.
  - On iOS it captures stdout and stderr, which covers `print`, `debugPrint` and `NSLog`. The output is still copied to Xcode's console.
- **Network** lists requests recorded by `DebugConsoleInterceptor` (OkHttp) or by `DebugConsole.recordNetwork(...)`.
  Sensitive headers are redacted, and so are JSON, form and query fields whose names contain token, password or secret.

| Module | What it is |
|---|---|
| `:debugconsole` | KMP library: Android plus the iOS `DebugConsole` static XCFramework |
| `:debugconsole-noop` | Android-only library with the same API and empty method bodies, for release builds |
| `:sample-shared` | Compose Multiplatform sample UI (`SampleApp()`), Ktor requests, and the iOS `SampleShared` framework that exports `:debugconsole` |
| `:sample-android` | Thin Android host: installs the console and shows `SampleApp()` (release links `debugconsole-noop`) |
| `iosApp/` | Thin iOS host (xcodegen `project.yml`) that installs the console and shows `SampleApp()`, plus the overlay UI tests |

## Android

Published on [JitPack](https://jitpack.io/#PRIMA-RT/mobile-debug-console). Add the repository in `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

Then depend on the real console for debug builds and the no-op for release:

```kotlin
dependencies {
    debugImplementation("com.github.PRIMA-RT.mobile-debug-console:debugconsole-android:v0.1.0")
    releaseImplementation("com.github.PRIMA-RT.mobile-debug-console:debugconsole-noop:v0.1.0")
}
```

Other build types that must not ship the console (for example `benchmark`) need the no-op too, e.g. `"benchmarkImplementation"(...)`.

```kotlin
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugConsole.install(this, DebugConsoleConfig()) // no-op in release
    }
}

OkHttpClient.Builder()
    .addInterceptor(DebugConsoleInterceptor()) // pass-through in release
    .build()
```

- The library doesn't bring its own OkHttp. It is a `compileOnly` dependency, so the app supplies it.
- WebSockets: build the socket with `DebugConsoleWebSocket.wrap(client.newWebSocket(request, DebugConsoleWebSocketListener(listener)))`.
  The listener records the open, the received frames, closing, closed and failure events. The wrapper records sent frames.
- No `SYSTEM_ALERT_WINDOW` permission is needed. The overlay is a `ComposeView` added to each Activity's `android.R.id.content`.
- Requires compileSdk 36+ and AGP 8.9.1+ in the app (Compose Multiplatform 1.11.1 → androidx.compose 1.11.x; the highest transitive AAR minimum is androidx.activity 1.12.4).

## iOS

Each [GitHub Release](https://github.com/PRIMA-RT/mobile-debug-console/releases) has a static
`DebugConsole.xcframework.zip` (device + Apple-silicon simulator, iOS 16+). There are two ways to add it.

**Swift Package Manager.** In Xcode: File › Add Package Dependencies, enter
`https://github.com/PRIMA-RT/mobile-debug-console`, pick the version, and add the `DebugConsole` product to the app target only.
SPM can't link a package per build configuration, so the framework also ships in Release builds. If your app links with
`-ObjC`, every Objective-C class in it is force-loaded and the binary grows by several MB.

**Manual, Debug only (recommended for apps linked with `-ObjC`).** Download and unzip `DebugConsole.xcframework.zip`
from the release, then link it only in the main app target's Debug configuration:

```
FRAMEWORK_SEARCH_PATHS[config=Debug] = $(inherited) $(PROJECT_DIR)/path/to/DebugConsole.xcframework/ios-arm64_or_simulator_slice
OTHER_LDFLAGS[config=Debug]          = $(inherited) -framework DebugConsole
```

```swift
#if DEBUG
import DebugConsole
#endif

func application(_ app: UIApplication, didFinishLaunchingWithOptions opts: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
    #if DEBUG
    DebugConsole.shared.install(config: DebugConsoleConfig())
    #endif
    return true
}
```

Network requests: call `recordRequestStart` when a request begins and `recordRequestEnd` with the same id when it finishes.
In between, the request shows as in-flight. The library redacts and truncates the data; callers don't need to.
With Alamofire, call these from an `EventMonitor`: start in `requestDidResume`, end in `request(_:didParseResponse:)`.

```swift
DebugConsole.shared.recordRequestStart(id: request.id.uuidString, method: "GET", url: url, headers: [], body: nil)
DebugConsole.shared.recordRequestEnd(id: request.id.uuidString, statusCode: 200, headers: headers, body: text, error: nil)
```

If you'd rather not keep two link settings, build it as a dynamic framework and embed it only in Debug.
Don't link it into app extensions. The app doesn't need `CADisableMinimumFrameDurationOnPhone` in its Info.plist.

How the overlay behaves:
- It's its own `UIWindow` above alerts, and its frame always matches the bubble or the panel. Everything outside that frame stays with the app.
- It only becomes the key window while the console's search field is focused. When the field loses focus or the panel closes, key status goes back to the app's window. Code that presents on the key window keeps working.
- It waits for the first scene to become active, so installing from `didFinishLaunching` is fine.
- `os_log` / `Logger` output is **not** captured. Only stdout and stderr are (`print`, `debugPrint`, `NSLog`, `fputs`).

## Build

Use JDK 17 or 21. For iOS tasks, set `DEVELOPER_DIR` if `xcode-select` doesn't point at a full Xcode.

```sh
./gradlew :debugconsole:allTests                      # common tests on Android host + iOS simulator
./gradlew :sample-android:assembleDebug
./gradlew :debugconsole-noop:assembleRelease
./gradlew :debugconsole:assembleDebugConsoleXCFramework
./gradlew publishToMavenLocal
(cd iosApp && xcodegen) && xcodebuild test -project iosApp/DebugConsoleSample.xcodeproj -scheme DebugConsoleSample \
  -destination 'platform=iOS Simulator,name=iPhone 17'  # iOS overlay UI tests
```

## Releasing

1. iOS: run `scripts/release-ios.sh vX.Y.Z`. It builds `build/release/DebugConsole.xcframework.zip` and points `Package.swift` at that tag's asset with the new checksum.
2. Update the version in this README, commit `Package.swift`, and push.
3. Create the GitHub release for tag `vX.Y.Z` and attach the zip. Example: `gh release create vX.Y.Z build/release/DebugConsole.xcframework.zip`.
4. Android: JitPack builds the tag on first request; open `https://jitpack.io/#PRIMA-RT/mobile-debug-console` to trigger the build or view its log. `jitpack.yml` publishes only the two Android artifacts.

## Running the samples

Both apps show the same Compose Multiplatform UI from `:sample-shared`.
It has buttons for logs, real HTTP calls through Ktor (including two GraphQL POSTs to one URL, for the chevron preview), navigation, a dialog and a bottom sheet.

- **Android:** run the `sample-android` configuration, or `./gradlew :sample-android:installDebug`.
  The OkHttp engine records through `DebugConsoleInterceptor`. Requests use `http://httpbin.org` so they also work behind TLS-intercepting proxies.
- **iOS:** `cd iosApp && xcodegen`, open `DebugConsoleSample.xcodeproj`, pick an Apple-silicon simulator, and Run.
  A "Compile Kotlin Framework" build phase runs `./gradlew :sample-shared:embedAndSignAppleFrameworkForXcode`, so the first build compiles Kotlin and takes a few minutes.
  The app links the single `SampleShared` framework; it exports `:debugconsole`, so Swift calls `DebugConsole.shared.install(config:)` in `App.init()` under `#if DEBUG`.
  iOS requests are recorded by a small Ktor plugin that calls `recordRequestStart`/`recordRequestEnd`.

## License

MIT. See [LICENSE](LICENSE).
