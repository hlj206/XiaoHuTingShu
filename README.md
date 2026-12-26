# 小虎听书 XiaoHuTingShu

基于 **Kotlin + Jetpack Compose** 开发的轻量级 Android 本地电子书阅读与拟真听书应用，支持 Android 8.0（API 26）及以上设备。

## ✨ 核心功能

### 📚 多格式书架与导入
- 支持本地 **EPUB / PDF / TXT** 导入与解析
- 支持通过**网页链接**自动嗅探并下载电子书
- 书架支持网格 / 列表视图切换，自动记录阅读进度

### 📄 PDF 双模式阅读
- **文本重排**：适合手机竖屏阅读与听书
- **原版页面**：保留 PDF 原始排版，一键切换

### 🎧 在线拟真语音 + 离线 TTS 双引擎
- 内置微软 Edge Neural 在线拟真语音引擎，预设 8 种音色：

  | 音色 | 风格 |
  | :-- | :-- |
  | 晓晓 | 温柔女声 |
  | 云希 | 阳光男声 |
  | 云健 | 磁性播音 |
  | 晓伊 | 甜美少女 |
  | 云扬 | 新闻播报 |
  | 晓北 | 东北女声 |
  | 晓臻 | 台湾女声 |
  | Aria | 美式女声（适合英文原版书） |

- 已适配最新 `Sec-MS-GEC` v2 鉴权协议，支持 HTTP 403 时钟偏移自动校准重试、下一句预加载与本地 MP3 缓存
- 可随时切换为**系统离线 TTS**；在线语音异常时自动回退，不打断听书
- 语速 `0.5x – 2.5x`、音调 `0.5x – 1.5x` 可调
- 定时关闭：15 / 30 / 60 分钟、读完本章
- 前台媒体通知栏控制，支持后台与锁屏持续播放

### 🎨 阅读体验
- 4 套主题：日间、羊皮纸、护眼绿、夜间
- 字号（13–32 sp）、行距、页边距可调
- 自动滚屏（15–260 px/s）
- 目录跳转与书签管理

## 📲 安装

前往 [Releases](https://github.com/hlj206/XiaoHuTingShu/releases) 下载最新的 `小虎听书-v1.0.1.apk` 直接安装（Android 8.0+）。若已安装旧版本，可直接覆盖安装，书架与阅读进度会保留。

## 🛠️ 从源码构建

环境要求：JDK 17、Android SDK（compileSdk 34 / targetSdk 34 / minSdk 26）、Gradle 8.x。

1. 在项目根目录创建 `local.properties`，指定 SDK 路径：
   ```properties
   sdk.dir=/path/to/Android/sdk
   ```
2. 运行单元测试（包含 `Sec-MS-GEC` v2 黄金向量校验与实网语音合成冒烟测试，需联网）：
   ```bash
   gradle testDebugUnitTest
   ```
3. 构建 Release APK（使用 debug 签名，可直接安装）：
   ```bash
   gradle assembleRelease
   ```
   产物位于 `app/build/outputs/apk/release/app-release.apk`。

## 🗂️ 项目结构

```text
app/src/main/java/com/xiaohu/tingshu/
├── data/        # Room 数据库、书籍/章节/书签实体、阅读偏好、仓库层
├── parser/      # EPUB / PDF / TXT 解析与网页电子书导入
├── tts/         # 语音引擎：Edge 在线语音、系统离线 TTS、句子切分、播放服务
└── ui/          # Compose 界面：书架、阅读器、PDF 原版查看、网页导入、主题
```

关键类：`TtsManager`（播放调度与回退）、`EdgeNeuralTtsEngine`（在线合成）、`EdgeTtsDrm`（v2 鉴权令牌）、`EpubParser` / `PdfParser` / `TxtParser`、`ReaderScreen`。

## 🧰 技术栈

Kotlin 1.9 · Jetpack Compose (Material 3) · Room + KSP · Kotlin Coroutines · OkHttp 4（WebSocket）· Jsoup · PdfBox-Android

## 📝 版本记录

- **v1.0.1**
  - 升级 Edge 在线拟真语音至 `Sec-MS-GEC` v2 协议，修复全部音色"在线语音缓冲失败"（HTTP 403）的问题
  - 新增时钟偏移自动校准重试与并发 WebSocket 连接管理
  - 失败提示带上具体原因并写入日志
  - 新增 `EdgeTtsDrm` 单元测试
- **v1.0.0**：首个可用版本，包含书架、阅读器、在线拟真语音与离线 TTS

## ⚠️ 说明

在线拟真语音依赖微软 Edge 朗读服务，该接口并非官方公开 API，可能随时调整。如遇失效，可在听书面板切换为"系统离线 TTS"继续使用。

## 📄 开源协议

[MIT License](LICENSE)
