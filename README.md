# LiangshanYiHandwrite-Android v1.0.2

凉山彝文手写数据采集软件（Android 1.0.2，包名 `com.bburmabbur`）。

## v1.0.2 更新内容

1. **绘画保留**：切换字后笔迹保留，返回时仍可看到；同一彝文字支持多张图（「＋新图」）。
2. **进度保存**：自动/手动保存进度（`progress_v102.json`），下次打开从上次位置继续。至少完成 **5 个不同彝文字** 才允许导出 ZIP。
3. **手势导航**：田字格上下滑动换字，左右滑动换本字已绘画的不同图片。
4. **导出**：可导出全部 PNG+SVG 到用户选择的文件夹；可打包 ZIP 并分享到百度网盘。
5. **打开位置**：打开最近保存的文件夹或应用内部样本目录。
6. **手写识别测试**：对比当前画布与本字已有样本的简单相似度，过低/过高时给出提示。
7. **字体导出说明**：完整 TTF/OTF 字体生成请在 Windows 1.0.2 版本完成（写满 1165 字后），Android 端专注数据采集与分享。

## GitHub 云端构建 APK

推送到 GitHub 后，`.github/workflows/build-apk.yml` 会自动构建 debug APK 并上传 Artifact。

**CI 修复说明（相对失败日志）**：
- 已将 `android-actions/setup-android` 从 **v3 → v4**（v3 默认安装已被 Google 下架的 `tools` 包，导致 `Failed to find package 'tools'`）。
- 已加入完整 **Gradle Wrapper**（`gradlew` + `gradle/wrapper/*`），可直接 `./gradlew assembleDebug`。

## 本地构建

```bash
chmod +x gradlew
./gradlew assembleDebug
# APK 输出: app/build/outputs/apk/debug/app-debug.apk
```

或用 Android Studio 打开本工程后 Build > Build APK(s)。
