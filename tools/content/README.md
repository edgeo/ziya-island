# Android 内容包发布

本目录是 Android 版内容包的构建、校验与发布工具，只用 Node.js 标准库，不需要 npm。默认使用 `github.mjs` 读取仓库课程并发布到独立的 GitHub `content-dist` 分支；`content.mjs` 的底层构建、校验和旧 R2 维护命令继续保留。

APK v1.4（`versionCode = 5`）默认检查以下公开清单，无须 `.env`、R2 配置或访问令牌：

<https://raw.githubusercontent.com/edgeo/ziya-island/content-dist/android/manifest.json>

当前在线内容为版本 2、110 字，APK 内置内容为 60 字。旧安装需先下载安装 v1.4 才能切换默认源；APK 继续通过 <https://github.com/edgeo/ziya-island/releases/latest/download/ziya-island.apk> 覆盖安装，沿用历史签名。内容发布不创建 GitHub Release，以保持 `releases/latest` 指向 APK。

## 包格式与上限

发布包只允许以下条目：

- `characters.json`：必需，Entry 数组；完整快照，不能只发增量。
- `character-stories.json`：可选，键为汉字的故事对象。
- `story-icons/<id>.png`：可选，只允许这一层目录。

上限与 Android 端一致：

| 项目 | 上限 |
| --- | --- |
| ZIP 条目数 | 10002（`characters.json` + 可选故事 + 最多 10000 张 PNG） |
| 单个 JSON | 16 MiB |
| 单张 PNG | 4 MiB，宽高均为 1..2048 |
| ZIP 文件大小 | 128 MiB |
| 解压后总大小 | 128 MiB |

因此可以发布 3000 张常见尺寸插图。超过 10002 个条目、单文件超限或总展开超限都会在构建/校验阶段拒绝。

PNG 必须结构完整：签名、按顺序的 chunk、正确的 chunk CRC、IHDR/IDAT/IEND 齐全，且 IDAT 能在按像素尺度计算的线性上限内解压。截断 chunk、截断 IDAT、错误 CRC、超宽高都会被拒绝，避免把坏图发布出去。

JSON 使用紧凑 canonical 形式（键排序）并以换行结尾，ZIP 条目排序、deflate level 9，因此相同输入得到相同 archive、大小和小写 SHA-256。`manifest.json` 形如：

```json
{"schemaVersion":1,"version":2,"archive":"content-2.zip","size":1234,"sha256":"64位小写十六进制"}
```

上例中的大小和摘要仅示意格式，实际值由构建生成。

## 输入

字符文件是 Entry 数组，每项至少包含单个汉字的 `char`、非空 `pinyin`、非空字符串数组 `words`、`meaning`、`category`。数组顺序就是游戏内容顺序。

故事文件是对象，键为汉字。每个故事包含 `kind`、`scene`、`frames`，`frames` 必须正好三帧且都非空；`kind` 取 `meaning`、`pictograph`、`components`、`count`。`scene` 使用小写 id，可用 APK 已有的 `story-scenes.json` 场景或 `book`，也可以使用包内新场景（见下文）。

插图目录中只能有 `[a-z][a-z0-9-]{0,62}.png`，打包为 `story-icons/<id>.png`。

## 常规发布流程

课程源码位于仓库 `content/`：`characters.json`、`character-stories.json` 和 `story-icons/`。内容版本读取 `content/version.json`，当前为 `{"version":2}`。内容有变动时必须提高版本，例如下一次改为 `{"version":3}`；APK 版本独立管理，不需要为符合现有协议的课程更新重新发 APK。

`github.mjs` 提供三个命令：

| 命令 | 用途 |
| --- | --- |
| `fetch --out <dir>` | 下载并校验当前 GitHub 内容清单和 ZIP，保存到指定目录 |
| `build --out <dir>` | 使用仓库课程和 `content/version.json` 构建完整快照 |
| `publish --dir <dir>` | 校验产物与已发布版本，原子提交到 `content-dist`；仅维护者 / CI 使用 |

每次维护先拉取当前完整包作对照，保留已有字序与插图，新字只追加到末尾，再修改源码、递增版本并构建：

```powershell
node tools/content/github.mjs fetch --out .release/current

# 编辑 content/ 下的课程和插图，并提高 content/version.json 的 version。
node tools/content/github.mjs build --out .release/next

# 仅维护者 / CI：令牌通过进程环境 GH_TOKEN 或 GITHUB_TOKEN 提供。
node tools/content/github.mjs publish --dir .release/next
```

`fetch` 读取公开内容不需要发布令牌。`publish` 需要 `GH_TOKEN` 或 `GITHUB_TOKEN`，令牌须具有目标仓库内容写权限；CI 使用工作流令牌并授予 `contents: write`。不要把令牌写入命令、课程源码或 `.env.example`。应用不需要这些凭证。

通常通过 PR 提交课程与版本修改：`main` 上 `content/**` 或 `tools/content/**` 改动自动触发内容工作流，构建、校验后发布；PR 只验证、不发布。使用自动发布时无须再从本地执行 `publish`。

### GitHub 发布规则与迁移

- 分支布局固定为 `content-dist` 下的 `android/manifest.json` 与 `android/content-N.zip`，历史 ZIP 保留。
- 清单和新 ZIP 一起原子提交到分支，避免清单指向尚未提交的包。
- 发布前校验包结构、大小、SHA-256、完整课程与已发布字序；拒绝版本回滚、删除或重排已有字、同版本异内容，以及同名 ZIP 内容冲突。
- 同版本只有内容完全一致才可视为幂等操作；修改课程、故事或插图时提高版本，不能用同版本覆盖。
- 更新基于读取到的分支提交进行冲突检查；若有其他发布并发推进分支，则停止，不强制覆盖。
- 不创建内容专用 GitHub Release，也不改变 APK 的最新版下载地址。

从旧 R2 源迁移时，使用当前已发布的原 manifest 和原 `content-2.zip`，保持版本 2、ZIP 字节、大小和 SHA-256 不变，放入 `content-dist/android/`。迁移不是内容修改，不重新打包或递增版本，也不退回仅 60 字的初始包。后续内容变动再从版本 3 起递增。

### 底层 build / verify

旧 `content.mjs build` 和 `verify` 仍可显式指定输入。它们只构建或校验，不读取 `.env`，不发布；例如准备下一版完整快照后执行：

```powershell
node tools/content/content.mjs build `
  --characters .release/stage/characters.json `
  --stories .release/stage/character-stories.json `
  --icons .release/stage/story-icons `
  --version 3 --base .release/current --out .release/v3

node tools/content/content.mjs verify --dir .release/v3 --base .release/current
```

`.release/stage` 必须是准备好的完整课程快照，不能遗漏既有课程或需要的插图。`--base` 用于检查版本递增和 append-only；没有故事时可省略 `--stories`，没有插图时可省略 `--icons`。`--characters`、`--version`、`--out` 始终必需。输出为 `manifest.json` 和 `content-N.zip`。不要用这一入口重新构建并覆盖迁移中的版本 2 原包。

### 修改已有故事或插图

使用完整快照，把 `character-stories.json` 中该字的故事改成新内容，或把 `story-icons/<id>.png` 替换成新图即可；只要整体 `version` 递增，应用会按新快照更新。已有字的顺序不能改变。

### 新场景

故事可以引用新的 `scene` id；只要在包内同时提供同名 `story-icons/<scene>.png`，该场景就会随包发布。若目标 APK 的场景白名单或渲染器尚未允许该 id/语义，则仍需先更新 APK；工具不会把不受 APK 支持的场景伪装成已支持场景。

## 与 APK 的衔接

本工具只做包结构、Entry 基本形状、三帧故事、场景/图片和 append-only 校验；严格词条审核可以由应用负责。APK 现有的笔顺校验、`stroke-characters.json`、拼音读音/词组表继续随 APK 使用（当前笔顺/拼音资源共 9,565 字）。包不包含笔顺模型、这些 APK 表、模型或可执行代码。游戏内容按汉字及数组顺序关联：远端不能删除、重排或替换已存在位置的字，但可以更新同字 Entry 内容或故事；这样能保护已学习路线和已审核字。

**无需 APK 更新：**

- 已有契约中的三帧故事修改、已有可渲染场景的故事修改；
- 已有字的 Entry 字段内容更新（仍须通过 APK 严格词条、拼音和适龄审核）；
- 新增尾部字，前提是目标 APK 已有该字的笔顺、拼音/词组表和渲染能力；
- 新增或替换符合现有 id/PNG/ZIP 规则且 APK 允许的插图。

**必须先更新 APK：**

- 新字不在 APK 的笔顺或拼音/词组资源中，或需要新的词条审核/游戏规则；
- 改变 manifest、ZIP、`ContentSnapshot`、远端下载/缓存/校验、append-only 或回退协议；
- 新的故事 kind、字段、帧语义、scene 渲染能力，或 APK 当前未知的场景白名单；
- 修改 `CharacterStory`、`StoryAssets`、`ContentRepository`、`GameStore` 接口或需要新的图片解码行为。

APK 侧应保持以下共同接口及行为：

```kotlin
data class ContentSnapshot(
    val version: Long = 0,
    val entries: List<Entry> = emptyList(),
    val stories: Map<String, StoryContent> = emptyMap(),
    val scenes: Set<String> = emptySet(),
    val archive: File? = null,
)

class ContentRepository(context: Context) {
    fun load(): ContentSnapshot
    suspend fun refresh(
        manifestUrl: String,
        currentVersion: Long,
        validate: (ContentSnapshot) -> Unit,
    ): ContentSnapshot?
}

GameStore(context: Context, initialContent: ContentSnapshot = ContentSnapshot())
val content: ContentSnapshot
val builtinChars: Set<String>
fun validateContent(value: ContentSnapshot)
fun applyContent(value: ContentSnapshot)
```

`CharacterStory(..., modifier, content: ContentSnapshot = ContentSnapshot())` 中 `content` 放在旧参数末尾。远端故事应共用 `internal fun parseStoryContent(value: JSONObject): StoryContent` 严格解析，未知图应从包内或远端 scenes 校验；`StoryAssets.story(context, entry, content)` 和 `StoryAssets.image(context, name, content)` 应远端优先、APK/书本降级。

## 旧 R2 维护兼容

仅 `node tools/content/content.mjs fetch --out <dir>` 和 `node tools/content/content.mjs publish --dir <dir>` 使用旧 R2 路径，它们自行读取仓库根目录 `.env` 或进程环境。这两个命令继续保留用于旧源维护与迁移；默认 GitHub 内容流程使用 `github.mjs`，应用及其构建不读取 R2 字段。

旧 R2 工具配置参照 [../../.env.example](../../.env.example)：

- `R2_ACCOUNT_ID`：自动得到 endpoint `https://<R2_ACCOUNT_ID>.r2.cloudflarestorage.com`；如已有完整地址，也可改用 `R2_ENDPOINT`。
- `R2_BUCKET`：桶名。
- `R2_ACCESS_KEY_ID`、`R2_SECRET_ACCESS_KEY`：R2 S3 凭证。
- `STORAGE_PREFIX`：非空安全路径段（只能字母、数字、`_`、`-`），不能包含 `android`；工具只会写 `<STORAGE_PREFIX>/android/`。
- `R2_PUBLIC_URL`：仅作为历史公开地址记录保留，旧 R2 工具和当前 App 构建均不读取。

旧工具发布对象固定为 `<bucket>/<STORAGE_PREFIX>/android/manifest.json` 和 `content-N.zip`，要求配置非空 `STORAGE_PREFIX`，以避免误写未命名的应用空间。工具不会输出配置值、凭证或完整 HTTP 响应。

### 旧 R2 条件写规则

- `fetch` 先读 manifest，再读 archive，并校验 ETag、大小、SHA-256、ZIP、JSON、PNG 和场景；保存到 `--out`。
- `publish` 先读远端当前版本，拒绝回滚和 append-only 违规。
- archive 先以 `If-None-Match: *` 创建，并设置长期 immutable 缓存；若已存在，只接受字节和 SHA-256 完全相同的对象，绝不覆盖。
- manifest 最后写，使用 `no-cache`；首次条件创建，已有快照用当前 ETag 做 `If-Match`。同版本只有内容完全一致才视为幂等成功。
- 条件写失败即停止，不会降级为无条件覆盖。archive 写后会读回校验。
- 工具不提供删除、覆盖、回滚或任意对象路径。

## 本地 dry run

```powershell
node tools/content/test.mjs
```

此命令用于底层 `content.mjs` 的本地校验，使用 `app/src/main/assets/` 的现有 60 字、故事和 PNG；输出写到操作系统临时目录并在结束时删除，不写源码目录，不读 `.env`，不访问网络。覆盖确定性 ZIP、manifest、CRC、路径安全、三帧故事、append-only、版本递增，以及 PNG 结构/CRC/IDAT 截断拒绝。实际是否通过以执行结果为准；该命令不验证线上 GitHub 发布或设备行为。

## 安全边界

内容维护范围是 `content/`、`tools/content/` 与相应内容工作流；发布产物写入独立的 `content-dist` 分支。发布前检查源码、版本与实际校验结果，不把 `.env`、访问令牌、`.release` 临时产物或签名凭证提交到源码分支。内容工具不替代 APK 构建、签名与平板回归流程。
