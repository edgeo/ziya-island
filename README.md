# 字芽岛

字芽岛是一款使用 Kotlin 与 Jetpack Compose 开发的 Android 汉字学习应用，通过故事、朗读、跟写和游戏复习帮助孩子认识汉字。

- 仓库：[edgeo/ziya-island](https://github.com/edgeo/ziya-island)
- 维护者：edgeo <right_and_left@qq.com>

当前版本为 **v1.4**（`versionName = "1.4"`，`versionCode = 5`）。下方“最新版”链接始终指向最近已发布的版本。

## 界面预览

以下截图取自 **v1.4**，使用 Android 17（API 37）平板模拟器，横屏逻辑尺寸为 **1280 × 800 dp**。展示数据为演示进度。

| | |
| --- | --- |
| **首页**<br>[<img src="docs/screenshots/home.png" width="480" alt="字芽岛 v1.4 首页平板横屏截图">](docs/screenshots/home.png)<br>查看当日汉字与学习入口。 | **故事识字**<br>[<img src="docs/screenshots/story.png" width="480" alt="字芽岛 v1.4 故事识字平板横屏截图">](docs/screenshots/story.png)<br>通过插画和故事认识汉字。 |
| **看图选字**<br>[<img src="docs/screenshots/picture.png" width="480" alt="字芽岛 v1.4 看图选字平板横屏截图">](docs/screenshots/picture.png)<br>根据图片选择对应汉字。 | **笔顺跟写**<br>[<img src="docs/screenshots/writing.png" width="480" alt="字芽岛 v1.4 笔顺跟写平板横屏截图">](docs/screenshots/writing.png)<br>在田字格中按笔顺跟写。 |
| **字卡复习**<br>[<img src="docs/screenshots/review.png" width="480" alt="字芽岛 v1.4 字卡复习平板横屏截图">](docs/screenshots/review.png)<br>浏览已学汉字的复习字卡。 | **家长设置**<br>[<img src="docs/screenshots/settings.png" width="480" alt="字芽岛 v1.4 家长设置平板横屏截图">](docs/screenshots/settings.png)<br>查看家长设置与学习选项。 |

## 安装与应用更新

- [GitHub Releases 最新版与发布说明](https://github.com/edgeo/ziya-island/releases/latest)
- [直接下载最新版 APK：ziya-island.apk](https://github.com/edgeo/ziya-island/releases/latest/download/ziya-island.apk)

每次发布固定提供 `ziya-island.apk` 和 `SHA256SUMS.txt`，后者记录 APK 的 SHA-256 校验值，可从同一 Release 的附件中下载。

家长设置中的“下载应用更新”入口也指向上述 APK 下载地址。下载完成后，点击 APK 并按 Android 提示确认覆盖安装。发行包保持相同包名并沿用旧签名，覆盖安装会保留本地学习进度。当前正式 release 构建仍使用历史证书（原 debug certificate）签名，以兼容已有安装。

GitHub 在部分网络环境下可能需要代理才能访问或下载。

## 现有功能

- 内置 60 个汉字的学习课程，包含带调拼音、组词、释义和三帧插画故事。
- 在线内容版本 2 将课程扩充到 110 字；新增 50 个常用汉字，各配两个词语、释义、三帧故事和插图。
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

当前在线字库为 **110 字（内容版本 2）**。在“家长设置”点击“检查内容更新”，下载完成后离开当前课程即可启用；应用启动时也会自动检查。新增字接在原 60 字之后，不改变已学习路线。新增文本缺少 APK 内置录音时，使用设备已安装的离线普通话语音；内容包不包含录音文件。内容源文件及插图复现方法见 [content/README.md](content/README.md)。

**从 v1.4 起，默认构建直接检查 GitHub 上的内容更新，无须 `.env`、R2 配置或访问令牌。** 默认内容清单地址为：

<https://raw.githubusercontent.com/edgeo/ziya-island/content-dist/android/manifest.json>

APK 内置 60 字，网络不可用时仍可使用内置课程和已下载的内容。旧安装需要先通过上方固定 APK 链接升级到 v1.4，才能切换到新的默认内容源；仅更新内容包不会改变旧 APK 的默认地址。

构建时可用 Gradle 属性 `-PziyaContentManifestUrl=<完整 HTTPS 清单地址>` 覆盖默认地址；GitHub Actions 使用公开变量 `ZIYA_CONTENT_MANIFEST_URL` 传入该属性。属性或 Actions 变量留空时均回退到上述默认地址。

课程源码位于 `content/`，内容包独立存放在 `content-dist` 分支的 `android/manifest.json` 和 `android/content-N.zip`。`main` 上 `content/**` 或 `tools/content/**` 改动会触发内容工作流，构建、校验后原子提交到该分支并保留旧 ZIP；PR 只验证、不发布。内容发布不创建 GitHub Release，应用的“最新版”入口继续用于 APK。维护命令与版本规则见 [tools/content/README.md](tools/content/README.md)。

[.env.example](.env.example) 仅保留旧 R2 维护工具的配置说明，应用及其构建不读取这些字段。无需为了运行应用安装 Node.js。不要提交实际 `.env` 或访问凭证。

## 音频与素材复现

构建 APK 直接使用已随仓库提供的素材，无须重新生成。

- 普通话音频的模型来源、固定依赖、生成与校验步骤见 [tools/audio/README.md](tools/audio/README.md)。该流程在本地生成音频；跨 CPU 或依赖平台不保证逐字节一致，发音和听感仍需要人工审核。
- 插画、笔顺和拼音资源的来源、署名与复现步骤见 [素材说明](app/src/main/assets/attribution.txt)，生成及校验入口为 [generate.cjs](tools/assets/generate.cjs) 和 [validate.cjs](tools/assets/validate.cjs)。依赖版本由 `tools/assets/package.json` 与 `package-lock.json` 固定。
- 当前检出可使用 `--pinyin-only` 重建拼音资源。完整的历史 PNG、笔顺和源数据复现还需要从最初的 Vite 提交取得历史源码，并将解出源码的目录显式传给生成脚本；该目录应包含 `src/data/`、`src/components/StoryScene.jsx` 和 `public/assets/reading-bunny.png`。当前检出不包含这套历史源码，无法独立完成全部历史资源的复现。输出应先放在仓库外的临时目录，审核后再替换指定素材。

## 贡献与许可

欢迎通过 [Issues](https://github.com/edgeo/ziya-island/issues) 反馈问题，或提交 Pull Request。提交前请阅读 [贡献指南](CONTRIBUTING.md)。

本项目原创代码、文档、自有课程与插画，以及生成音频采用 [MIT 许可证](LICENSE)，Copyright (c) 2026 edgeo。第三方代码、依赖和素材保留各自许可证与署名要求，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 及素材随附的许可文件。
