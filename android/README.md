# Pocket Radio · Android 桌面小组件

木壳、液晶屏、四个旋钮和两段内置铃音与 iPhone 模板共用。建议先按 4 × 2 格放到桌面，可以拖动调整大小。不同桌面留出的空间不同，收音机会等比居中。

## 装到手机

1. 下载或克隆**完整仓库**。在 Android Studio 中打开仓库里的 `android/` 目录。使用 JDK 17 和 Android SDK Platform 35，按 Android Studio 提示完成 Gradle 同步。
2. 选择 Android 8.0 或更新的手机或模拟器，点击 **Run ▶**。装自己的手机可启用开发者选项和 USB 调试，连接时确认手机上的授权。个人安装和自用不需要 Google Play 开发者账号。
3. 打开 **Pocket Radio**，音源留空，点任一频道的「试听」。内置的两首是 **Chime** 和 **Moon**。点「添加到桌面」，也可以长按桌面空白处 → 小组件 → **Pocket Radio**，拖出收音机。
4. 回到桌面点旋钮选台。中间键暂停或继续，左右箭头切到前一项或后一项。播放时液晶屏亮起，所选旋钮有暖光。点左侧喇叭网或面板空白处打开设置。多个组件控制的是同一台播放器。

如果只想先试听，可在仓库的 [Android widget 构建记录](https://github.com/moonlin1213/cove-radio-widget-template/actions/workflows/android.yml) 选择一次成功运行，登录 GitHub 后下载 **Pocket-Radio-Android-Debug**，解压得到测试 APK。请只从自己信任的构建下载；不同运行的测试签名可能不同。希望以后直接覆盖更新的使用者，应使用自己的稳定签名构建。

## 自己配频道

每个旋钮可以独立修改名称、字母或符号、HTTPS 节目单地址。填完点「保存频道」。切到该频道会重新读取节目单，从第一项开始。留空使用内置铃音。两个平台使用相同的格式，例如：

```json
[
  {"title":"我的第一期","url":"https://radio.example.org/audio/01.mp3"},
  {"title":"我的第二期","url":"https://radio.example.org/audio/02.mp3"}
]
```

手机需要能直接访问节目单和音频；上面的地址只是示例。接入自己的歌单、新闻或故事，可以看[仓库首页的后端教程](../README.md)。设置保存在手机本地。模板不带 Cove 的账号、私有服务或节目，也不需要连接 iPhone。

## 构建与验证

在本目录执行 `./gradlew assembleDebug`（Windows 使用 `gradlew.bat assembleDebug`），APK 位于 `app/build/outputs/apk/debug/`。连接测试机或启动模拟器后运行 `./gradlew connectedDebugAndroidTest`。系统媒体播放通知提供桌面外的播放入口。媒体和像素字体直接引用仓库根目录的 `Resources/`。

如要集成现有 Android 播放器，请在 `RadioWidget.java` 中把旋钮和播放动作指向自己的播放服务，并在播放器状态变化后更新组件。独立示例的播放服务位于 `Playback.java`；频道内容、播放和暂停状态共同决定屏幕和旋钮的亮光。
