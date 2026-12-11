# Android 内容包发布

本目录是 Android 版内容包的发布工具，只用 Node.js 标准库，不需要 npm。它把维护者提供的字符、故事和插图打包成可复现的 ZIP 与 manifest，并可校验或发布到 R2。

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
{"schemaVersion":1,"version":1,"archive":"content-1.zip","size":1234,"sha256":"64位小写十六进制"}
```

## 输入

字符文件是 Entry 数组，每项至少包含单个汉字的 `char`、非空 `pinyin`、非空字符串数组 `words`、`meaning`、`category`。数组顺序就是游戏内容顺序。

故事文件是对象，键为汉字。每个故事包含 `kind`、`scene`、`frames`，`frames` 必须正好三帧且都非空；`kind` 取 `meaning`、`pictograph`、`components`、`count`。`scene` 使用小写 id，可用 APK 已有的 `story-scenes.json` 场景或 `book`，也可以使用包内新场景（见下文）。

插图目录中只能有 `[a-z][a-z0-9-]{0,62}.png`，打包为 `story-icons/<id>.png`。

## 常规发布流程

第一次种子应只复制 APK 当前现有的 60 个字，不增加额外字；本地 dry run 不会上传，最终种子由统筹执行。之后每次都发布完整快照：先取回当前已发布的完整包作为 base，再在尾部追加新字、修改已有故事/插图、递增版本，最后 build → verify → publish。不要删除、重排或改写已有字的位置；`--base` 会拒绝 append-only 违规。

```powershell
# 1. 取回当前完整 base（manifest + content-N.zip），工具会校验 SHA-256/ZIP/内容
node tools/content/content.mjs fetch --out .release/current

# 2. 解压当前 archive，得到 characters.json、character-stories.json、story-icons/
#    版本号见 .release/current/manifest.json 的 version 字段
Expand-Archive .release/current/content-<当前版本>.zip -DestinationPath .release/current/files -Force

# 3. 编辑 .release/current/files：
#    - characters.json：保留原有字序，新字只追加到末尾
#    - character-stories.json：可直接修改已有字的故事
#    - story-icons/：可替换同名图片，或新增 story-icons/<新场景>.png

# 4. 以取回的当前版本为 base 构建下一个完整版本
node tools/content/content.mjs build `
  --characters .release/current/files/characters.json `
  --stories .release/current/files/character-stories.json `
  --icons .release/current/files/story-icons `
  --version <当前版本+1> --base .release/current --out .release/v<新版本>

# 5. 本地校验，确认版本递增和 append-only
node tools/content/content.mjs verify --dir .release/v<新版本> --base .release/current

# 6. 发布；先写 archive，后写 manifest
node tools/content/content.mjs publish --dir .release/v<新版本>
```

没有故事时省略 `--stories`；没有插图时省略 `--icons`。`--characters`、`--version`、`--out` 始终必需。`--out` 目录中会写入 `manifest.json` 和 `content-N.zip`。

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

## R2 配置

`fetch` 和 `publish` 会自行读取仓库根目录 `.env` 或进程环境；其他命令不读配置、不联网。只需设置：

- `R2_ACCOUNT_ID`：自动得到 endpoint `https://<R2_ACCOUNT_ID>.r2.cloudflarestorage.com`；如已有完整地址，也可改用 `R2_ENDPOINT`。
- `R2_BUCKET`：桶名。
- `R2_ACCESS_KEY_ID`、`R2_SECRET_ACCESS_KEY`：R2 S3 凭证。
- `STORAGE_PREFIX`：非空安全路径段（只能字母、数字、`_`、`-`），不能包含 `android`；工具只会写 `<STORAGE_PREFIX>/android/`。
- `R2_PUBLIC_URL`：不是发布工具读取的字段，而是 App 构建时读取的公开访问地址。

发布对象固定为 `<bucket>/<STORAGE_PREFIX>/android/manifest.json` 和 `content-N.zip`。App 读取的地址是：

`<R2_PUBLIC_URL>/<STORAGE_PREFIX>/android/manifest.json`

发布工具要求配置非空 `STORAGE_PREFIX`，以避免误写未命名的应用空间。工具不会输出配置值、凭证或完整 HTTP 响应。

## 发布规则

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

测试只使用 `app/src/main/assets/` 的现有 60 字、故事和 PNG；输出写到操作系统临时目录并在结束时删除，不写源码目录，不读 `.env`，不访问网络。它会验证确定性 ZIP、manifest、CRC、路径安全、三帧故事、append-only、版本递增，以及 PNG 结构/CRC/IDAT 截断拒绝。

## 安全边界

只维护 `tools/content/`。脚本不执行 Gradle、不操作 Git、不修改 `vite-project`，发布前可用 `git diff -- tools/content` 检查。不要把 `.env`、凭证、`.release` 或生产 URL 的秘密部分提交。
