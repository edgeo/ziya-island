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

## 许可与素材来源

提交贡献表示你有权提供这些材料，并同意将贡献的原创代码、文档、自有课程与插画，以及生成音频按本项目的 [MIT 许可证](LICENSE) 发布。

引入第三方代码、数据、字体、插画、音频或其他素材时，确认其允许相应用途与再分发，保留原有版权、许可证及署名，并在 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 和相关素材说明中记录来源。第三方材料继续适用各自许可证。

音频和素材的复现步骤见 [音频说明](tools/audio/README.md) 与 [素材说明](app/src/main/assets/attribution.txt)；完整历史素材生成还依赖旧提交中的 Vite 源码。

## 提交范围

不要提交实际 `.env`、访问令牌、签名密钥或密码、`local.properties` 等含机器路径的配置、本机 SDK/JDK 路径、缓存、依赖目录、构建产物或素材生成临时目录。公开配置示例使用 [.env.example](.env.example)，生成依赖与临时素材放在仓库外。
