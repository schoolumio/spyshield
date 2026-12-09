// swift-tools-version: 5.9
import PackageDescription

// Pure-Swift detection core: no UIKit, no Apple-only frameworks. It builds and tests on macOS and Linux CI.
let package = Package(
    name: "SpyShieldCore",
    platforms: [.iOS(.v17), .macOS(.v13)],
    products: [.library(name: "SpyShieldCore", targets: ["SpyShieldCore"])],
    targets: [
        .target(name: "SpyShieldCore"),
        .testTarget(name: "SpyShieldCoreTests", dependencies: ["SpyShieldCore"]),
    ]
)
