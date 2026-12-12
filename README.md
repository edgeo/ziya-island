# 字芽岛

字芽岛是一款使用 Kotlin 与 Jetpack Compose 开发的 Android 汉字学习应用，通过故事、朗读、跟写和游戏复习帮助孩子认识汉字。

- 仓库：[edgeo/ziya-island](https://github.com/edgeo/ziya-island)
- 维护者：edgeo <right_and_left@qq.com>

当前版本为 **v1.3**（`versionName = "1.3"`，`versionCode = 4`）。下方“最新版”链接始终指向最近已发布的版本。

## 安装与应用更新

- [GitHub Releases 最新版与发布说明](https://github.com/edgeo/ziya-island/releases/latest)
- [直接下载最新版 APK：ziya-island.apk](https://github.com/edgeo/ziya-island/releases/latest/download/ziya-island.apk)

每次发布固定提供 `ziya-island.apk` 和 `SHA256SUMS.txt`，后者记录 APK 的 SHA-256 校验值，可从同一 Release 的附件中下载。

家长设置中的“下载应用更新”入口也指向上述 APK 下载地址。下载完成后，点击 APK 并按 Android 提示确认覆盖安装。发行包保持相同包名并沿用旧签名，覆盖安装会保留本地学习进度。当前正式 release 构建仍使用历史证书（原 debug certificate）签名，以兼容已有安装。

GitHub 在部分网络环境下可能需要代理才能访问或下载。

## 现有功能

- 内置 60 个汉字的学习课程，包含带调拼音、组词、释义和三帧插画故事。
- 随应用提供汉字、词语和故事朗读音频，可重复播放并控制声音开关。
- 笔顺演示与田字格逐笔跟写，每个字完成两遍后继续下一字。
- 听音选字、词语和看图识字等复习玩法，以及探索路线、字卡、星星、宝箱与花园奖励。
- 在设备本地保存学习进度、跟写记录和每日学习情况；字卡支持按汉字、拼音、词语搜索和按分类查看。
- 可选内容更新，可下载汉字、故事和插图内容包，保留已有学习进度。

**应用可直接使用内置内容离线运行，无须账号、API 密钥或 `.env` 配置。** 启用在线内容更新后，已有内容仍可离线使用。

## 开发环境

| 项目 | 要求 |
| --- | --- |
| 设备或模拟器 | Android 10（API 29）及以上；项目的 `minSdk` 为 29 |
| Android SDK | Platform 37；`compileSdk` 和 `targetSdk` 均为 37 |
| Gradle Daemon | JDK 25，由 [gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties) 的 `toolchainVersion=25` 固定 |
| Java 编译目标 | Java 11，`sourceCompatibility` 与 `targetCompatibility` 均为 11 |
| Gradle | 使用仓库自带 Wrapper（9.6.0），无须另行安装 Gradle |

安装 Android SDK Platform 37，并在 Android Studio 中配置 SDK 路径，或在本机 `local.properties` 中设置 `sdk.dir`。在 Android Studio 中将 Gradle JDK 配置为 JDK 25。Java 11 是编译兼容目标，Gradle Daemon 使用 JDK 25。

## 构建与校验

克隆仓库后进入根目录：

```sh
git clone https://github.com/edgeo/ziya-island.git
cd ziya-island
```

Windows PowerShell：

```powershell
# 构建调试 APK
.\gradlew.bat :app:assembleDebug

# 本地单元测试
.\gradlew.bat :app:testDebugUnitTest

# 设备测试：先连接已开启 USB 调试的设备，或启动 API 29+ 模拟器
.\gradlew.bat :app:connectedDebugAndroidTest
```

Linux / macOS：

```sh
bash ./gradlew :app:assembleDebug
bash ./gradlew :app:testDebugUnitTest
bash ./gradlew :app:connectedDebugAndroidTest
```

`gradlew` 当前未设置可执行位，因此上面的命令通过 Bash 调用。首次构建需要联网下载 Gradle 与依赖。

构建产物：`app/build/outputs/apk/debug/app-debug.apk`。单元测试报告位于 `app/build/reports/tests/testDebugUnitTest/`，设备测试报告位于 `app/build/reports/androidTests/connected/debug/`。

自动构建由 [.github/workflows/android.yml](.github/workflows/android.yml) 执行：`main` 分支推送和 PR 生成测试用 artifact，推送 `v*` 标签自动发布 GitHub Release。版本号、标签和签名配置见[贡献指南的 APK 发布说明](CONTRIBUTING.md#apk-发布)。

## 可选内容更新

内容更新通过 manifest 检查并下载汉字、故事和插图内容包，保留已有学习进度。应用功能、界面、缺陷修复和应用版本升级通过上方的 APK 下载与覆盖安装交付；内容包更新不会替换 APK 或改变应用版本号。

默认构建即可使用内置课程。仅在配置在线内容更新或使用内容维护工具时，按 [.env.example](.env.example) 在本机创建根目录 `.env`：

- 应用构建仅读取 `R2_PUBLIC_URL` 和 `STORAGE_PREFIX` 两个公开配置项，用于生成内容 manifest 地址。
- R2 账户、桶和访问凭证只用于本地维护工具的拉取或发布流程，不写入应用。
- 内容包格式、构建、校验和发布步骤见 [tools/content/README.md](tools/content/README.md)。

无需为了运行应用安装 Node.js 或配置 R2。不要提交实际 `.env` 或访问凭证。

## 音频与素材复现

构建 APK 直接使用已随仓库提供的素材，无须重新生成。

- 普通话音频的模型来源、固定依赖、生成与校验步骤见 [tools/audio/README.md](tools/audio/README.md)。该流程在本地生成音频；跨 CPU 或依赖平台不保证逐字节一致，发音和听感仍需要人工审核。
- 插画、笔顺和拼音资源的来源、署名与复现步骤见 [素材说明](app/src/main/assets/attribution.txt)，生成及校验入口为 [generate.cjs](tools/assets/generate.cjs) 和 [validate.cjs](tools/assets/validate.cjs)。依赖版本由 `tools/assets/package.json` 与 `package-lock.json` 固定。
- 当前检出可使用 `--pinyin-only` 重建拼音资源。完整的历史 PNG、笔顺和源数据复现还需要从最初的 Vite 提交取得历史源码，并将解出源码的目录显式传给生成脚本；该目录应包含 `src/data/`、`src/components/StoryScene.jsx` 和 `public/assets/reading-bunny.png`。当前检出不包含这套历史源码，无法独立完成全部历史资源的复现。输出应先放在仓库外的临时目录，审核后再替换指定素材。

## 贡献与许可

欢迎通过 [Issues](https://github.com/edgeo/ziya-island/issues) 反馈问题，或提交 Pull Request。提交前请阅读 [贡献指南](CONTRIBUTING.md)。

本项目原创代码、文档、自有课程与插画，以及生成音频采用 [MIT 许可证](LICENSE)，Copyright (c) 2026 edgeo。第三方代码、依赖和素材保留各自许可证与署名要求，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 及素材随附的许可文件。
