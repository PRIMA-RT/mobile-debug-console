// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "DebugConsole",
    platforms: [.iOS(.v16)],
    products: [
        .library(name: "DebugConsole", targets: ["DebugConsole"]),
    ],
    targets: [
        .binaryTarget(
            name: "DebugConsole",
            url: "https://github.com/PRIMA-RT/mobile-debug-console/releases/download/v0.1.0/DebugConsole.xcframework.zip",
            checksum: "c1775ecbc1d5aeab850ece58fe79d3a916aafc13d2569954338ec499518ba17b"
        ),
    ]
)
