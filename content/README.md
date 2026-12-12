# 在线课程内容

本目录维护当前已发布的内容版本 2 完整课程快照：110 个汉字、220 次词语引用、110 条释义和 330 帧故事。其中前 60 个词条和故事保持版本 1 的内容与顺序，末尾追加 50 个常用字。APK 内置课程仍为 60 字，更新内容包后可学习全部 110 字。

新增字按以下顺序学习：

```text
风 花 草 叶 林 河 海 石 田 竹
大 小 上 下 左 右 前 后 多 少
我 你 他 她 子 女 老 师 家 友
来 去 出 入 开 关 吃 喝 学 爱
早 晚 白 红 黑 好 生 字 包 球
```

每个新字提供带调拼音、两个词语、儿童释义、三帧故事及独立插图；全部命中 APK 已有笔顺和读音资源。词语使用 APK 已有的词组表与主读音规则校验，不依赖新增拼音资源。新增 50 张 `story-icons/word-*.png` 为原创 SVG 简图的渲染结果，沿用根目录 MIT 许可。

内容包只包含汉字、故事和 PNG；新增文本没有内置录音时，应用使用设备已安装的离线普通话语音。现有 419 条 APK 录音保持原状，不能将本次新增文本算作已生成录音。

## 构建与发布

本目录是课程源码，发布产物独立存放在 `content-dist` 分支的 `android/manifest.json` 与 `android/content-N.zip`。APK v1.4 默认读取 `https://raw.githubusercontent.com/edgeo/ziya-island/content-dist/android/manifest.json`，无须 `.env` 或 R2 配置；旧安装需先升级到 v1.4。

当前 `content/version.json` 为 `{"version":2}`。修改课程、故事或插图时，必须提高版本，例如下一次更新改为 `{"version":3}`。保留前 110 字的位置，新字只追加到末尾；不能删除、替换原位置的汉字或重排已发布字序。

使用 [内容工具](../tools/content/README.md) 获取已发布包并构建完整快照：

```powershell
node tools/content/github.mjs fetch --out .release/catalog-base

# 编辑本目录课程或插图，并提高 content/version.json 的 version 后构建。
node tools/content/github.mjs build --out .release/catalog-next

# 仅维护者 / CI：通过进程环境 GH_TOKEN 或 GITHUB_TOKEN 提供仓库写权限。
node tools/content/github.mjs publish --dir .release/catalog-next
```

`main` 上 `content/**` 或 `tools/content/**` 改动会自动触发工作流，构建、校验后将清单和 ZIP 原子提交到 `content-dist`，保留旧 ZIP；PR 只验证、不发布。自动发布时无须本地执行 `publish`。发布会拒绝版本回滚、字序重排、同版本异内容和并发提交冲突。

现有内容版本 2 从旧源按原 manifest、原 ZIP 和原版本迁移，不重新打包，也不为迁移递增版本。内容更新不创建 GitHub Release，APK 继续从原 `releases/latest/download/ziya-island.apk` 地址下载安装覆盖，并沿用历史签名。

旧 `content.mjs build` / `verify` 仍可用于显式输入文件的构建与校验；其 `fetch` / `publish` 仅用于旧 R2 维护兼容路径，不再是应用默认源。

`IslandDataTest.publishedCatalog_addsFiftyCharactersAndKeepsCompletedRoute` 使用本目录作为测试 APK 的素材，设计覆盖真实下载、ZIP 解析和 GameStore 校验，包括 50 张插图、图片出题，以及原 60 字学完后的进度保留和离线重建。生产 APK 不打包本目录。测试是否通过以实际运行结果为准。

## 插图复现

复用 [tools/assets/package.json](../tools/assets/package.json) 锁定的 `@resvg/resvg-js`，将依赖安装到仓库外目录。生成脚本只使用 SVG 原语，不依赖浏览器、外部图片或字体。

```powershell
node tools/content/story-icons.mjs <依赖目录> <输出目录>
```

生成到临时目录、审核后再替换本目录的 PNG。构建工具会检查 PNG 结构、CRC、可解压性及尺寸。
