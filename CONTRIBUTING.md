# 贡献指南

欢迎为字芽岛报告问题、改进代码和文档，或补充课程与素材。仓库为 [edgeo/ziya-island](https://github.com/edgeo/ziya-island)，维护者为 edgeo <right_and_left@qq.com>。

## 问题与 Pull Request

- 提交 Issue 时说明应用版本、设备或模拟器的 Android 版本、复现步骤、预期与实际结果；日志请先移除个人信息和凭证。
- 较大的功能或课程调整可以先通过 Issue 讨论。PR 保持改动集中，说明解决的问题、实现效果和验证结果；界面变化可附截图。
- 修改汉字内容时，核对拼音、多音字、组词、笔顺、故事事实与适龄性；音频和插画请人工试听、检查。内容更新流程见 [tools/content/README.md](tools/content/README.md)。

## 编译与校验

使用 JDK 25 运行 Gradle Daemon，并安装 Android SDK Platform 37。设备测试需要 Android 10（API 29）及以上的设备或模拟器。环境详情见 [README.md](README.md)。

修改应用代码后，在仓库根目录执行：

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

涉及界面或设备行为时，再连接设备或启动模拟器执行：

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

Linux / macOS 将命令中的 `.\gradlew.bat` 替换为 `bash ./gradlew`。在 PR 中写明实际执行的检查及未执行的原因。纯文档修改检查内容和链接即可，无须新增测试或运行构建。

界面与流程修改还需按 [AGENTS.md 中的平板基准与必跑流程](AGENTS.md) 在模拟器上回归：Xiaomi 25099RP13C，API 37、1600 × 2560 px、320 dpi，同时覆盖竖屏 800 × 1280 dp 和横屏 1280 × 800 dp。检查完整内容及按钮边界，不能仅凭节点存在或部分可见认定适配通过。

## APK 发布

当前版本为 **v1.4**：`versionName = "1.4"`，`versionCode = 5`。每次发版必须同时提升 `versionName` 和 `versionCode`，Git 标签必须为 `v` 加上本次 `versionName`，例如 `1.4` 对应 `v1.4`。后续版本使用新的版本号和标签，已发布的标签不重复使用。

[.github/workflows/android.yml](.github/workflows/android.yml) 在 `main` 分支推送和 PR 时生成测试用 artifact；推送 `v*` 标签时自动构建签名 release APK 并发布 GitHub Release。发布附件固定为 `ziya-island.apk` 和记录 APK SHA-256 校验值的 `SHA256SUMS.txt`。

- 最新发布入口：<https://github.com/edgeo/ziya-island/releases/latest>
- 固定 APK 下载地址：<https://github.com/edgeo/ziya-island/releases/latest/download/ziya-island.apk>

家长设置的“下载应用更新”入口使用固定 APK 下载地址，用户下载后点击 APK，按 Android 提示确认覆盖安装。相同包名与同一签名证书保证后续版本可覆盖安装并保留学习进度。内容包更新负责汉字、故事和插图内容，应用功能与版本升级通过 APK 交付。GitHub 在部分网络环境下可能需要代理。

### 签名配置

维护者在仓库的 **Settings → Secrets and variables → Actions** 中配置以下 Secrets：

| Secret | 用途 |
| --- | --- |
| `ZIYA_SIGNING_KEYSTORE_BASE64` | 历史 keystore 文件的 Base64 内容 |
| `ZIYA_SIGNING_STORE_PASSWORD` | keystore 密码 |
| `ZIYA_SIGNING_KEY_ALIAS` | 签名密钥别名 |
| `ZIYA_SIGNING_KEY_PASSWORD` | 签名密钥密码 |

工作流将 Base64 内容还原为 keystore 文件，并通过环境变量 `ZIYA_SIGNING_STORE_FILE` 将文件路径传给 Gradle。Gradle 签名还读取 `ZIYA_SIGNING_STORE_PASSWORD`、`ZIYA_SIGNING_KEY_ALIAS` 和 `ZIYA_SIGNING_KEY_PASSWORD`；`ZIYA_SIGNING_KEYSTORE_BASE64` 用于 CI 传递文件内容。本地签名构建同样设置上述文件路径、密码和别名环境变量后，执行 `.\gradlew.bat :app:assembleRelease`。

为兼容已有安装，当前正式 release 构建沿用历史证书（原 debug certificate）签名，后续版本继续保持同一证书和包名。签名密钥文件、Base64 内容和密码保存在本地或仓库 Secrets 中，不提交到 Git。

v1.4 默认内容清单为 `https://raw.githubusercontent.com/edgeo/ziya-island/content-dist/android/manifest.json`，本地与 CI 构建均无须 `.env` 或 R2 凭证。仅在需要自定义内容源时，在仓库 Actions Variables 中设置公开变量 `ZIYA_CONTENT_MANIFEST_URL` 为完整 HTTPS 清单地址；工作流通过 `-PziyaContentManifestUrl` 传给 Gradle。本地可直接使用该 Gradle 属性。属性或 Actions 变量留空均回退到默认地址。旧安装需要先升级到 v1.4，内容包更新本身不会切换旧 APK 的默认源。

### 发布命令

先将版本修改合入 `main` 并确认该分支构建通过，再创建标签。以下 PowerShell 示例仅用于首次发布 **v1.4 / versionCode 5**；若标签已存在，命令会停止，应按下一版本流程发布：

```powershell
git switch main
git pull --ff-only origin main
git fetch --tags origin
if (git tag --list v1.4) { throw 'v1.4 已存在，请提升版本并使用新标签。' }
git tag v1.4
git push origin v1.4
```

以后发版先同时提升两个版本值，例如下一版改为 `versionName = "1.5"`、`versionCode = 6`，合入 `main` 后执行以下命令。每次将 `$releaseTag` 改为与本次 `versionName` 一致的新标签：

```powershell
$releaseTag = 'v1.5'
git switch main
git pull --ff-only origin main
git fetch --tags origin
if (git tag --list $releaseTag) { throw "$releaseTag 已存在，请提升版本并使用新标签。" }
git tag $releaseTag
git push origin $releaseTag
```

标签推送后，在 Actions 中确认发布流程成功，并在 Release 中检查 `ziya-island.apk` 和 `SHA256SUMS.txt`。最新版链接随新 Release 更新，无须修改下载地址。

## 内容维护与发布

当前在线内容为版本 2、110 字，APK 内置内容为 60 字。内容版本由 `content/version.json` 中的 `{"version":2}` 管理，独立于 APK 的 `versionName` / `versionCode`。修改汉字、故事或插图时，必须同时提升内容版本，例如下一次内容更新改为 `{"version":3}`；保留已有字序，新字只追加到末尾。

`main` 上 `content/**` 或 `tools/content/**` 改动自动触发内容工作流：构建并校验完整快照后，将 `android/manifest.json` 和 `android/content-N.zip` 原子提交到独立的 `content-dist` 分支，保留历史 ZIP。PR 只构建、校验，不发布。发布会拒绝版本回滚、已有字重排、同版本异内容以及并发提交冲突，不能通过强制覆盖绕过校验。

本地使用 `node tools/content/github.mjs fetch --out <目录>` 拉取已发布包，使用 `node tools/content/github.mjs build --out <目录>` 读取 `content/version.json` 构建。仅维护者或 CI 使用 `node tools/content/github.mjs publish --dir <目录>` 发布，并通过进程环境变量 `GH_TOKEN` 或 `GITHUB_TOKEN` 提供仓库写权限。普通用户检查或下载内容无须令牌。完整命令、校验和迁移说明见 [内容工具文档](tools/content/README.md)。

迁移现有内容源时，将原 manifest 与 ZIP 按原包、原版本移入 `content-dist/android/`，不为迁移重新打包或提高版本。内容发布不创建 GitHub Release，避免占用 APK 的 `releases/latest` 入口。旧 `content.mjs` 的 `build` / `verify` 继续可用，`fetch` / `publish` 仅保留旧 R2 维护兼容路径；应用不读取 [.env.example](.env.example) 中的 R2 配置。

## 许可与素材来源

提交贡献表示你有权提供这些材料，并同意将贡献的原创代码、文档、自有课程与插画，以及生成音频按本项目的 [MIT 许可证](LICENSE) 发布。

引入第三方代码、数据、字体、插画、音频或其他素材时，确认其允许相应用途与再分发，保留原有版权、许可证及署名，并在 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 和相关素材说明中记录来源。第三方材料继续适用各自许可证。

音频和素材的复现步骤见 [音频说明](tools/audio/README.md) 与 [素材说明](app/src/main/assets/attribution.txt)；完整历史素材生成还依赖旧提交中的 Vite 源码。

## 提交范围

不要提交实际 `.env`、访问令牌、签名密钥或密码、`local.properties` 等含机器路径的配置、本机 SDK/JDK 路径、缓存、依赖目录、构建产物或素材生成临时目录。公开配置示例使用 [.env.example](.env.example)，生成依赖与临时素材放在仓库外。
