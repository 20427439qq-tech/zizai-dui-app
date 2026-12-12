// swift-tools-version: 6.0
import PackageDescription
let package = Package(
    name: "ZizaiDui",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "ZzdCore", targets: ["ZzdCore"]), .library(name: "ZzdUI", targets: ["ZzdUI"])],
    targets: [
        .target(name: "ZzdCore"),
        .target(name: "ZzdUI", dependencies: ["ZzdCore"]),
        .executableTarget(name: "ContractProbe", dependencies: ["ZzdCore"], path: "Tests/ContractProbe"),
        .testTarget(name: "ZzdCoreTests", dependencies: ["ZzdCore"])
    ],
    swiftLanguageModes: [.v5]
)
