// swift-tools-version:5.9
import PackageDescription

// The binary target below is rewritten by the release workflow on every v* tag
// to point at that release's XCFramework zip and checksum.
let package = Package(
    name: "Riot4KSDK",
    platforms: [.iOS(.v15), .macOS(.v12)],
    products: [
        .library(name: "Riot4KSDK", targets: ["Riot4KSDK"]),
    ],
    targets: [
        .binaryTarget(
            name: "Riot4KSDK",
            url: "https://github.com/lowbudgetlcs/Riot4K/releases/download/v0.0.0/Riot4KSDK.xcframework.zip",
            checksum: "0000000000000000000000000000000000000000000000000000000000000000"
        ),
    ]
)
