# 字芽岛 · 快乐学汉字

面向识字启蒙儿童的轻量互动游戏，支持鼠标、键盘与触摸操作。首页是一条一次学一个字的路线，每学 3 个字回顾一次并打开宝箱；内置内容和学习、练习功能不依赖模型服务。

## 本地运行

需要 Node.js 22 和 npm。

```sh
npm install
npm run dev
```

OhMyGame 预览直接运行项目根目录的 `dev` 脚本，使用平台提供的 HOST、PORT。`npm run build` 生成 `dist/`，资源使用相对路径，可在静态服务器上部署。`npm test` 验证内容、候选审核、出题、存档与模型适配。

开发、测试和构建前会自动运行 `scripts/prepare-strokes.mjs`，从固定版本的 hanzi-writer-data 生成本地笔顺数据和支持字表。笔顺 JSON 随静态产物发布，运行时仅加载当前字，未配置模型或外网不可用仍能跟写。原始数据约 31 MB，不会一次全部加载进浏览器。重新准备可运行 `npm run prepare:strokes`。

## 玩法

- **冒险地图**：沿着小岛路线一次解锁一个字，每学会三个字后开启本站回顾。顶部显示星星与连续练习天数；每天与三个不同的汉字做朋友，是轻松的参考目标。
- **四步识字**：每字依次看故事、听音找字、给词语补字、亲手跟笔顺书写。听音题默认隐藏拼音，答对词语题后揭晓词语与读音。新旧字都须当轮亲手写完才能结课；手机把结课按钮固定在底部，短屏优先保留故事图和书写区。完成描写后获得字卡与星星。
- **站点宝箱**：回顾只考当前三字组。每题三选一，避免同音歧义；答错可求助并重试，不计时、不扣分。完成后点击宝箱收下一朵花，再解锁下一站。
- **练一练**：自由选择听音或词语练习，每轮最多复习五个已学汉字。错题可单独重练；自由复习不影响地图进度与小花。
- **字卡册和花园**：搜索字、拼音、常用词，点开汉字查看故事、释义并重玩；在花园重温已完成的站点、查看小花与已达成的纪念章。
- **本地存档**：原有学习记录、星星、家长新增字与站点进度均继续保留，并新增当天活动及连续练习记录。

朗读使用设备自带的中文语音；无中文语音时显示文字提示。鼓励音效在浏览器本地合成，可使用右上角喇叭按钮关闭。

## 新增汉字

内置数据位于 `src/data/characters.json`。学习与关卡根据数据动态生成，添加下列记录即可扩充内置内容，无需修改关卡代码：

```json
{
  "char": "春",
  "pinyin": "chūn",
  "words": ["春天", "春风"],
  "meaning": "一年里花草开始生长的季节。",
  "category": "nature"
}
```

分类可选 `nature`、`life`、`people`、`numbers`、`animals`、`actions`、`custom`。每个字保留一种启蒙常用读音。词语为 1–3 个、每词 2–6 个汉字，必须包含目标字且使用相同读音；释义为 3–60 个字符。每个新增字还必须存在于随包生成的本地笔顺字表；模型提供词条内容，笔顺使用已有笔画数据。上线前应人工核对内容，修改内置内容后执行 `npm test`。

在游戏中使用“家长入口 → 手工添加”可以直接填写候选内容。条目先进入待审区，自动检查后仍须家长逐条勾选并点击“确认内容适龄，加入字库”。无效项会显示原因，支持修改后重新校验。未审核候选不参与学习和出题。

## 配置每字动画

故事独立保存在 `src/data/character-stories.json`，按汉字索引；不写在关卡代码或玩家存档中。内置 60 字均配置三幅故事，SVG 随应用打包，可离线加载并适应不同屏幕。

例如“杯”使用现代部件拼字：

```json
{
  "杯": {
    "kind": "components",
    "scene": "cup",
    "parts": ["木", "不"],
    "layout": "horizontal",
    "frames": ["小杯子，装好水。", "左边木，右边不。", "合在一起，读作杯。"]
  }
}
```

| 类型 `kind` | 用途 | 额外配置 |
| --- | --- | --- |
| `pictograph` | 有来源支持的象形示意，目前为日、月、山、水、火、木 | `sketch` 为 SVG 路径数组，`source` 记录资料标题与 HTTPS 链接 |
| `components` | 现代字形部件分开后合拢 | `parts` 为 2–3 个单字部件，`layout` 为 `horizontal` 或 `vertical` |
| `count` | 数出物品，再认识数字汉字 | `count` 为 1–10 |
| `meaning` | 从具体图形、常用词认识字义 | 使用该字已经审核的常用词 |

各类均须 `scene` 和三句简短的 `frames`；可选 `durationMs` 为 3000–12000 毫秒，默认 6000 毫秒。图形名称见 `src/data/story-scenes.json`，对应原生 SVG 在 `src/components/StoryScene.jsx`；新增图形时同步这两处。`sketch` 使用 `0 0 240 200` 坐标，填写路径数据而非 SVG/HTML 文本。运行 `npm test` 可检查内置配置是否完整、类型和图形是否有效、象形说明是否有来源。

六个象形故事是根据参考资料原创的图形示意，**不作为真实古文字字帖或完整字形演变史**；部件、数量与词语联想也不表示字源。给新增字配置历史说明前应先查证并人工核对。游戏内暂通过数据文件配置故事；家长新增的已批准汉字若尚未配故事，会用书本图、已审核的词语和释义呈现三幅联想，不影响跟写和闯关。模型接口仍只生成待审词条，不会自动接纳未经核实的字源或可执行动画内容。

## 可选模型接口

“家长入口 → 智能扩字”支持兼容 OpenAI Chat Completions 的服务。填写 HTTPS 基础地址、模型名、API 密钥和识字主题，每次请求 6 个候选字。本地调试服务仅对 `localhost`、`127.0.0.1` 允许 HTTP。默认基础地址为 `https://api.openai.com/v1`，实际请求自动追加 `/chat/completions`。

模型接口须返回 `choices[0].message.content`，其中为 JSON：

```json
{
  "entries": [
    {
      "char": "春",
      "pinyin": "chūn",
      "words": ["春天", "春风"],
      "meaning": "一年里花草开始生长的季节。",
      "category": "custom"
    }
  ]
}
```

接口实现与替换入口在 `src/lib/model.js`；字典校验在 `src/lib/dictionary.js`，采用随游戏打包的 pinyin-pro 核对真实汉字及单字、组词读音。重复检测覆盖内置词条、已批准自定义词条、本批内容与待审核内容。自动校验无法保证词义和适龄性，人工确认是必经步骤。

模型不可用、超时、返回格式错误或取消时，显示错误并保留已有内容，可继续正常游玩或手工添加。服务须支持浏览器跨域请求。API 密钥只在当前家长弹窗内存中保留，关闭即清除；不会随设置或存档保存。对外运营时应将模型请求迁移至自己的服务端，以保护运营方密钥。

## 数据与文件

- `src/App.jsx`：地图、四步识字、练习小屋、回顾奖励及每日目标。
- `src/components/AdventureMap.jsx`、`src/components/ChoiceChallenge.jsx`：闯关路线与汉字练习。
- `src/components/Collections.jsx`：可搜索字卡、字卡详情及成长花园。
- `src/lib/practice.js`：本地日期下的每日练习统计与连续天数。
- `src/data/characters.json`：独立的基础字库。
- `src/data/character-stories.json`：按字配置的 SVG 三幅故事，与关卡逻辑分离。
- `src/components/CharacterStory.jsx`：故事播放、暂停、重播与减少动态效果控制。
- `src/components/StoryScene.jsx`：故事使用的本地 SVG 图形。
- `src/lib/stories.js`：故事配置读取、校验及新增字的词义回退。
- `src/lib/game.js`：从字库组成回顾题及唯一正确选项；保留旧五题关卡接口以兼容现有内容检查。
- `src/lib/journey.js`：按三个汉字分组推进路线，在回顾完成前锁住下一组。
- `src/components/StrokePractice.jsx`：笔顺演示、真实逐笔跟写、方向提示与完成回调。
- `src/lib/strokes.js`：本地笔顺资源加载、支持字检查和数据校验。
- `scripts/prepare-strokes.mjs`：从依赖生成 `public/strokes/` 和支持字表，开发、测试及构建自动运行。
- `src/lib/dictionary.js`：校验、去重、候选与人工批准。
- `src/lib/model.js`：可替换的模型适配器。
- `src/lib/storage.js`：版本化本地存档，键名 `ziya-island:v1`；兼容旧版并为 `reviewedThrough` 补零。
- `public/assets/reading-bunny.png`：已集成的原创学习伙伴素材。

损坏或不支持的存档会保留原文并拒绝覆盖，提示仍可继续游戏。候选与正式字库分开保存，不保存 API 密钥；存储不可用时游戏可继续运行，但会提示进度不能保存。`progress.traced` 保存已亲手跟写过的字，`progress.reviewedThrough` 保存已完成回顾的字数，`progress.activity` 保存本地日期下每日不重复的学习汉字与连续天数；兼容原有版本 1 存档，保留原先已认识的汉字、星星与通关记录。旧版已确认的罕见字即使暂缺笔顺，也保留内容与记录。

## 检查

`npm test`：68 项自动检查通过。`npm run build`：生产构建通过。针对已开启的 OhMyGame 本地预览，可运行 `node scripts/story-playtest.mjs` 检查故事播放、暂停、重播、降动效、配置类型及手机布局；运行 `node scripts/stroke-playtest.mjs --only=journey,parent,manual,mobile,runtime,loopback --report=stroke-interaction-redesign.json` 验证四步识字、听音隐藏拼音、新旧字必写门槛、回顾宝箱、练习小屋、字卡详情、花园重温、家长打断、人工扩字、真实鼠标与触摸，以及 390×844、360×740 布局。两者均使用隔离的测试连接和存档。当前脚本预览地址为 `http://127.0.0.1:54744`，详细检查与未验证项见 `QA.md`。
