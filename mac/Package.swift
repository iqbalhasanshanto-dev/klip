// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "Klip",
    platforms: [
        .macOS(.v14)
    ],
    products: [
        .executable(name: "Klip", targets: ["Klip"])
    ],
    targets: [
        .executableTarget(
            name: "Klip",
            path: "Sources/Klip",
            exclude: ["Info.plist"],
            resources: [
                .copy("KlipMark.png")
            ]
        ),
        .testTarget(
            name: "KlipTests",
            dependencies: ["Klip"],
            path: "Tests/KlipTests"
        )
    ]
)
