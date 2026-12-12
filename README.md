# 自在队 App

自在队 OA 的 Android 和 iOS 原生客户端。客户端使用现有自在队 OA 服务，正式账户和数据由服务端管理。

| 客户端 | 源码版本 | 工程 |
| --- | --- | --- |
| Android | 0.10.62（117） | `android/` |
| iOS | 0.3.46（65） | `ios/ZizaiDui.xcodeproj` |

`releases/` 中的 JSON 是两端构建使用的版本说明。

## Android 开发构建

需要 JDK 17 和 Android SDK 35。将 `ANDROID_HOME` 指向本机 Android SDK，或在本机创建 `android/local.properties` 并设置 `sdk.dir`。

```sh
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## iOS 开发构建

使用 Xcode 打开 `ios/ZizaiDui.xcodeproj`，选择 `ZizaiDui` scheme 和 iOS 模拟器。最低支持 iOS 17。

```sh
swift test --package-path ios
xcodebuild -project ios/ZizaiDui.xcodeproj -scheme ZizaiDui \
  -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

正式签名由各平台在本地配置。
