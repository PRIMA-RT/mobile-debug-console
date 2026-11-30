# Mobile Debug Console

[![JitPack](https://jitpack.io/v/PRIMA-RT/mobile-debug-console.svg)](https://jitpack.io/#PRIMA-RT/mobile-debug-console)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

An in-app developer console for **debug builds** on Android and iOS, written once in Kotlin Multiplatform and
Compose Multiplatform. You don't need a laptop or a debugger attached to read your app's logs and network calls.

- A draggable **floating bubble** sits on top of every screen. Tap it to open a black console panel over the bottom of the
  screen; drag its handle to resize it between 30% and 70% of the screen height.
- **Logs** captures what the app already logs, with no call-site changes. Filter by level, search, pause, clear and copy.
- **Network** lists every recorded request with method, status, duration and size. Tap a row for headers and
  pretty-printed bodies, copy as cURL, or tap the row's **chevron** to preview just the request body. That's handy when
  many GraphQL calls share one URL.
- **Redaction is on by default.** It covers `Authorization`, cookies, API keys, and JSON, form or query fields named like token, password or secret.
- **Nothing ships in release.** Android release builds link a no-op artifact with the same API; on iOS you link the framework in Debug only.

| | Android | iOS |
|---|---|---|
| Logs captured | The app's own logcat: `Log.*`, `println`, framework logs | stdout and stderr: `print`, `debugPrint`, `NSLog`, `fputs` |
| Network capture | `DebugConsoleInterceptor` (OkHttp), WebSocket wrapper | `recordRequestStart` / `recordRequestEnd` (Alamofire, `URLSession`, anything) |
| Distribution | [JitPack](https://jitpack.io/#PRIMA-RT/mobile-debug-console) | [GitHub Releases](https://github.com/PRIMA-RT/mobile-debug-console/releases) (XCFramework) / Swift Package Manager |
| Minimum | minSdk 26, compileSdk 36, AGP 8.9.1 | iOS 16, Apple-silicon simulator or device |

---

## Android integration

### 1. Add the JitPack repository

`settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

### 2. Add the dependencies

Use the real console for debug builds and the no-op artifact for release builds. Both have the same public API, so the
code you add below compiles in every variant and needs no `BuildConfig.DEBUG` checks.

```kotlin
dependencies {
    debugImplementation("com.github.PRIMA-RT.mobile-debug-console:debugconsole-android:v0.1.0")
    releaseImplementation("com.github.PRIMA-RT.mobile-debug-console:debugconsole-noop:v0.1.0")
}
```

Add the dependency to every module that references the console, for example the app module and the module that builds
your `OkHttpClient`. Any other build type that must not ship the console needs the no-op too, for example
`"benchmarkImplementation"("com.github.PRIMA-RT.mobile-debug-console:debugconsole-noop:v0.1.0")`.

### 3. Install it in your `Application`

```kotlin
import com.alpharays.mobiledebugconsole.DebugConsole
import com.alpharays.mobiledebugconsole.DebugConsoleConfig

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugConsole.install(this) // does nothing in release (no-op artifact)
    }
}
```

Install it as early as possible in `onCreate()` so startup logs are captured. No `SYSTEM_ALERT_WINDOW` permission is
needed: the overlay is a `ComposeView` added to each Activity's content view, and it follows you across Activities.

### 4. Record network calls (OkHttp)

Add the interceptor **last**, after the interceptors that add auth headers or rewrite hosts, so the console shows the
request exactly as it goes out:

```kotlin
import com.alpharays.mobiledebugconsole.DebugConsoleInterceptor

val client = OkHttpClient.Builder()
    .addInterceptor(AuthInterceptor())
    .addInterceptor(DebugConsoleInterceptor()) // pass-through in release
    .build()
```

If a client is derived with `newBuilder()` and adds more interceptors, move the console's interceptor to the end again:

```kotlin
val authed = baseClient.newBuilder()
    .addInterceptor(tokenInterceptor)
    .apply {
        interceptors().removeAll { it is DebugConsoleInterceptor }
        addInterceptor(DebugConsoleInterceptor())
    }
    .build()
```

The library doesn't bring its own OkHttp. It's a `compileOnly` dependency, so your app's OkHttp version is used.

### 5. Optional: WebSockets

```kotlin
import com.alpharays.mobiledebugconsole.DebugConsoleWebSocket
import com.alpharays.mobiledebugconsole.DebugConsoleWebSocketListener

val socket = DebugConsoleWebSocket.wrap(
    client.newWebSocket(request, DebugConsoleWebSocketListener(listener))
)
```

The listener wrapper records open, received frames, closing, closed and failure events. `wrap()` records the frames you send.
The socket shows up as a `WS` row with a Messages section.

### 6. Optional: Ktor or other clients

For any other HTTP stack, call the record API yourself. Use the same `id` for start and end:

```kotlin
import com.alpharays.mobiledebugconsole.HttpHeader

DebugConsole.recordRequestStart(id, "POST", url, listOf(HttpHeader("Content-Type", "application/json")), body)
DebugConsole.recordRequestEnd(id, statusCode = 200, headers = responseHeaders, body = responseText, error = null)
```

For Ktor, [`sample-shared/.../DebugConsoleKtorPlugin.kt`](sample-shared/src/commonMain/kotlin/com/alpharays/mobiledebugconsole/sample/DebugConsoleKtorPlugin.kt)
is a small client plugin that does this and that you can copy.

---

## iOS integration

Each [GitHub Release](https://github.com/PRIMA-RT/mobile-debug-console/releases) has a static
`DebugConsole.xcframework.zip`, which contains device and Apple-silicon simulator slices for iOS 16+. Pick one of the
two ways below.

### Option A: Swift Package Manager (simplest)

1. In Xcode: **File › Add Package Dependencies…**, enter `https://github.com/PRIMA-RT/mobile-debug-console`, and choose version `0.1.0`.
2. Add the `DebugConsole` product to your **main app target only**, not to app extensions.

SPM can't link a package for one build configuration only, so the framework is also linked into Release builds. Wrap every
use in `#if DEBUG` (see below) so it's never installed. If your app links with `-ObjC`, the linker force-loads all of the
framework's Objective-C classes and the Release binary grows by several MB. In that case use Option B.

### Option B: Manual, Debug only (recommended for apps linked with `-ObjC`)

1. Download `DebugConsole.xcframework.zip` from the release and unzip it, for example into `Frameworks/` in your repo.
   This script downloads a pinned version and checks it:

   ```sh
   VERSION=v0.1.0
   CHECKSUM=c1775ecbc1d5aeab850ece58fe79d3a916aafc13d2569954338ec499518ba17b   # from the release notes
   curl -fsSL "https://github.com/PRIMA-RT/mobile-debug-console/releases/download/$VERSION/DebugConsole.xcframework.zip" -o /tmp/dc.zip
   echo "$CHECKSUM  /tmp/dc.zip" | shasum -a 256 -c -
   rm -rf Frameworks/DebugConsole.xcframework && unzip -q /tmp/dc.zip -d Frameworks -x "__MACOSX/*"
   ```

   You can gitignore `Frameworks/DebugConsole.xcframework/` and commit the script instead.
2. In the main app target's **Build Settings**, set these for the **Debug** configuration only:

   ```
   FRAMEWORK_SEARCH_PATHS[config=Debug][sdk=iphonesimulator*] = $(inherited) $(PROJECT_DIR)/Frameworks/DebugConsole.xcframework/ios-arm64-simulator
   FRAMEWORK_SEARCH_PATHS[config=Debug][sdk=iphoneos*]        = $(inherited) $(PROJECT_DIR)/Frameworks/DebugConsole.xcframework/ios-arm64
   OTHER_LDFLAGS[config=Debug]                                = $(inherited) -framework DebugConsole
   ```

   Release never references the framework, so none of its code ends up in your App Store binary.

### Install it

With `UIApplicationDelegate`:

```swift
#if DEBUG
import DebugConsole
#endif

func application(_ application: UIApplication,
                 didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
    #if DEBUG
    DebugConsole.shared.install(config: DebugConsoleConfig())
    #endif
    return true
}
```

With a SwiftUI `App`:

```swift
@main
struct MyApp: App {
    init() {
        #if DEBUG
        DebugConsole.shared.install(config: DebugConsoleConfig())
        #endif
    }
    var body: some Scene { WindowGroup { ContentView() } }
}
```

Both work. The console waits for the first active scene before it shows the bubble.

### Record network calls

Call `recordRequestStart` when a request begins and `recordRequestEnd` with the **same id** when it finishes. Until then
the row shows as in-flight. Pass raw values; the library redacts and truncates them.

**Alamofire.** Every `Session` created without custom `eventMonitors` posts Alamofire's request notifications, so a
single observer covers them all:

```swift
#if DEBUG
import Alamofire
import DebugConsole

enum DebugConsoleNetwork {
    private static var observers: [NSObjectProtocol] = []

    static func start() {
        guard observers.isEmpty else { return }
        let center = NotificationCenter.default

        observers.append(center.addObserver(forName: Request.didResumeTaskNotification, object: nil, queue: nil) { note in
            guard let request = note.request, let urlRequest = request.request, let url = urlRequest.url else { return }
            DebugConsole.shared.recordRequestStart(id: request.id.uuidString,
                                                   method: urlRequest.httpMethod ?? "GET",
                                                   url: url.absoluteString,
                                                   headers: headers(urlRequest.allHTTPHeaderFields),
                                                   body: urlRequest.httpBody.flatMap { String(data: $0, encoding: .utf8) })
        })

        observers.append(center.addObserver(forName: Request.didFinishNotification, object: nil, queue: nil) { note in
            guard let request = note.request else { return }
            let data = (request as? DataRequest)?.data
            DebugConsole.shared.recordRequestEnd(id: request.id.uuidString,
                                                 statusCode: Int32(request.response?.statusCode ?? 0),
                                                 headers: headers(request.response?.allHeaderFields as? [String: String]),
                                                 body: data.flatMap { String(data: $0, encoding: .utf8) },
                                                 responseSizeBytes: data.map { Int64($0.count) } ?? -1,
                                                 error: request.error?.localizedDescription)
        })
    }

    private static func headers(_ fields: [String: String]?) -> [HttpHeader] {
        (fields ?? [:]).map { HttpHeader(name: $0.key, value: $0.value) }
    }
}
#endif
```

Call `DebugConsoleNetwork.start()` right after `install`. Alamofire fires a resume for every retry, and the console merges
retries into one row with an attempt count.

**URLSession:**

```swift
func loggedData(for request: URLRequest, session: URLSession = .shared) async throws -> (Data, URLResponse) {
    let id = UUID().uuidString
    DebugConsole.shared.recordRequestStart(id: id, method: request.httpMethod ?? "GET",
                                           url: request.url?.absoluteString ?? "",
                                           headers: (request.allHTTPHeaderFields ?? [:]).map { HttpHeader(name: $0.key, value: $0.value) },
                                           body: request.httpBody.flatMap { String(data: $0, encoding: .utf8) })
    do {
        let (data, response) = try await session.data(for: request)
        let http = response as? HTTPURLResponse
        DebugConsole.shared.recordRequestEnd(id: id, statusCode: Int32(http?.statusCode ?? 0),
                                             headers: ((http?.allHeaderFields as? [String: String]) ?? [:]).map { HttpHeader(name: $0.key, value: $0.value) },
                                             body: String(data: data, encoding: .utf8), responseSizeBytes: Int64(data.count), error: nil)
        return (data, response)
    } catch {
        DebugConsole.shared.recordRequestEnd(id: id, statusCode: 0, headers: [], body: nil, error: error.localizedDescription)
        throw error
    }
}
```

### How the iOS overlay behaves

- The overlay is its own `UIWindow` above alerts, sized exactly to the bubble or the panel. Touches outside it go to your app.
- It becomes the key window **only** while the console's search field is focused, and then hands key status back. Code
  that presents alerts on the key window's root view controller keeps working.
- `os_log` / `Logger` output is **not** captured, only stdout and stderr. To see unified-logging output, also print it.
- Don't link the framework into app extensions (widgets, notification service, watch).
- The app doesn't need `CADisableMinimumFrameDurationOnPhone` in its Info.plist.

---

## Configuration

`DebugConsoleConfig` works on both platforms. Set properties before `install`.

| Property | Default | Meaning |
|---|---|---|
| `maxLogEntries` | 5000 | Log ring-buffer size; the oldest entries are dropped |
| `maxNetworkEntries` | 500 | Network ring-buffer size |
| `maxBodyChars` | 65536 | Request and response bodies are truncated to this length |
| `captureSystemOutput` | `true` | Capture logcat (Android) or stdout/stderr (iOS). Set `false` to show only `DebugConsole.log(...)` |
| `redactedHeaders` | `Authorization`, `Cookie`, `Set-Cookie`, `X-Api-Key`, `Api-Key` | Header names whose values are replaced with `[REDACTED]` (case-insensitive) |
| `redactedBodyKeys` | `token`, `password`, `passwd`, `secret`, `api_key`, `apikey`, `api-key`, `access_key`, `private_key`, `authorization`, `signature`, `credential` | Substrings matched against JSON keys, form fields and URL query names |

Add your own auth headers to the defaults:

```kotlin
// Android
DebugConsole.install(this, DebugConsoleConfig().apply {
    redactedHeaders = DebugConsoleConfig.DEFAULT_REDACTED_HEADERS + listOf("X-Access-Token")
})
```

```swift
// iOS
let config = DebugConsoleConfig()
config.redactedHeaders = DebugConsoleConfig.companion.DEFAULT_REDACTED_HEADERS + ["X-Access-Token"]
DebugConsole.shared.install(config: config)
```

Redaction applies to recorded network data. Text your app writes to its own logs is shown as is, so don't log secrets.

## API reference

| Kotlin (Android) | Swift (iOS) | |
|---|---|---|
| `DebugConsole.install(application)` / `install(application, config)` | `DebugConsole.shared.install()` / `install(config:)` | Start capturing and show the bubble |
| `DebugConsole.uninstall()` | `DebugConsole.shared.uninstall()` | Stop capturing and remove the overlay |
| `DebugConsole.show()` / `hide()` | `DebugConsole.shared.show()` / `hide()` | Open or close the panel from code |
| `DebugConsole.log(LogLevel.WARN, tag, message)` | `DebugConsole.shared.log(level: .warn, tag:, message:)` | Write a log entry directly |
| `DebugConsole.recordRequestStart(...)` / `recordRequestEnd(...)` | same, on `DebugConsole.shared` | Record a request in two steps (shows in-flight) |
| `DebugConsole.recordNetwork(entry)` | `DebugConsole.shared.recordNetwork(entry:)` | Record a finished request in one call |
| `DebugConsole.isInstalled` | `DebugConsole.shared.isInstalled` | |

Log levels: `VERBOSE`, `DEBUG`, `INFO`, `WARN`, `ERROR`, `ASSERT` (`.verbose` … `.assert` in Swift).

## Troubleshooting

- **Android: `checkDebugAarMetadata` fails.** The app needs compileSdk 36+ and AGP 8.9.1+ (Compose Multiplatform 1.11 → androidx.compose 1.11.x).
- **iOS: `ld: ... found architecture 'arm64', required architecture 'x86_64'`.** There's no Intel simulator slice,
  because Compose Multiplatform doesn't ship one. Run on an Apple-silicon simulator or a device. If you build for a generic
  simulator destination from the command line, add `EXCLUDED_ARCHS[sdk=iphonesimulator*] = x86_64` for Debug.
- **iOS: the bubble doesn't appear.** Check that `install` runs in a Debug build, meaning it's inside `#if DEBUG` and the
  scheme's Run action uses Debug, and that the app has at least one foreground scene.
- **The Network tab is empty.** On Android, check that the interceptor is on the `OkHttpClient` your API layer actually
  uses. On iOS, check that `recordRequestStart` / `recordRequestEnd` are called, and with the same id.

---

## Repository layout

| Module | What it is |
|---|---|
| `:debugconsole` | KMP library: Android plus the iOS `DebugConsole` static XCFramework |
| `:debugconsole-noop` | Android-only library with the same API and empty method bodies, for release builds |
| `:sample-shared` | Compose Multiplatform sample UI (`SampleApp()`), Ktor requests, and the iOS `SampleShared` framework that exports `:debugconsole` |
| `:sample-android` | Thin Android host: installs the console and shows `SampleApp()` (release links `debugconsole-noop`) |
| `iosApp/` | Thin iOS host (xcodegen `project.yml`) that installs the console and shows `SampleApp()`, plus the overlay UI tests |

## Running the samples

Both apps show the same Compose Multiplatform UI from `:sample-shared`. It has buttons for logs, real HTTP calls through
Ktor (including two GraphQL POSTs to one URL, for the chevron preview), navigation, a dialog and a bottom sheet.

- **Android:** run the `sample-android` configuration, or `./gradlew :sample-android:installDebug`.
  The OkHttp engine records through `DebugConsoleInterceptor`. Requests use `http://httpbin.org` so they also work behind TLS-intercepting proxies.
- **iOS:** `cd iosApp && xcodegen`, open `DebugConsoleSample.xcodeproj`, pick an Apple-silicon simulator, and Run.
  A "Compile Kotlin Framework" build phase runs `./gradlew :sample-shared:embedAndSignAppleFrameworkForXcode`, so the first build compiles Kotlin and takes a few minutes.

## Building from source

Use JDK 21 (the Gradle daemon is pinned to it). For iOS tasks, set `DEVELOPER_DIR` if `xcode-select` doesn't point at a full Xcode.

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
2. Update the versions in this README, commit `Package.swift`, and push.
3. Create the GitHub release for tag `vX.Y.Z` and attach the zip, putting the checksum in the notes: `gh release create vX.Y.Z build/release/DebugConsole.xcframework.zip`.
4. Android: JitPack builds the tag on first request. Open `https://jitpack.io/#PRIMA-RT/mobile-debug-console` to trigger the build or view its log. `jitpack.yml` publishes only the two Android artifacts.

## License

MIT. See [LICENSE](LICENSE).
