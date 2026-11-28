import SwiftUI
import SampleShared

@main
struct SampleApp: App {
    init() {
        #if DEBUG
        DebugConsole.shared.install(config: DebugConsoleConfig())
        #endif
    }

    var body: some Scene {
        WindowGroup { ContentView() }
    }
}

struct ContentView: View {
    var body: some View {
        ZStack(alignment: .top) {
            ComposeView().ignoresSafeArea()
            StatusLine().allowsHitTesting(false)
        }
    }
}

/// Hosts the shared Compose Multiplatform UI from `:sample-shared`.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { MainViewControllerKt.MainViewController() }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/// Which window is key and where the overlay window is, read by the UI tests.
struct StatusLine: View {
    @State private var status = ""
    private let timer = Timer.publish(every: 0.25, on: .main, in: .common).autoconnect()

    var body: some View {
        Text(status)
            .font(.system(size: 9))
            .foregroundStyle(.secondary)
            .accessibilityIdentifier("status")
            .onReceive(timer) { _ in status = Self.describe() }
    }

    static func describe() -> String {
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        let overlay = scene?.windows.first { $0.windowLevel > .alert }
        let key = scene?.keyWindow
        let keyName = key == nil ? "none" : (key === overlay ? "overlay" : "host")
        let f = overlay?.frame ?? .zero
        let b = scene?.coordinateSpace.bounds ?? .zero
        return "key=\(keyName) frame=\(Int(f.minX)),\(Int(f.minY)),\(Int(f.width)),\(Int(f.height)) screen=\(Int(b.width)),\(Int(b.height))"
    }
}
