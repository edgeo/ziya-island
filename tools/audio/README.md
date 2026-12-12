# 离线普通话录音

范围：`app/src/main/assets/voice/*.mp3`、`assets/attribution.txt` 中的语音来源、音频构建工具及运行时播放行为。当前采用用户选定的 **02A「温柔老师」**，由 `qwen3.py` 使用 Qwen3 / Serena 本地生成；下方 Kokoro 和 Edge 记录均为历史资料。

## 运行时播放

课程语音优先播放 APK 内置录音，保持录音原速和原音高。仅在录音缺失、准备或播放失败时使用设备离线普通话 TTS 补缺；TTS 失败则结束本次请求。模型和生成工具不随 APK 发布。播放路径及信号校验不能证明发音、声调和听感均已通过人工验收。

## 本次 Qwen3 成品与生成契约

本次 **419 个不同文本对应的新 Serena MP3 已全部生成、校验并替换到应用资源**：60 个单字、116 个去重词语（课程中出现 120 次）、180 段故事、60 条释义、3 条固定提示。成品总时长 **841.315 秒（14 分 1.315 秒）**，共 **10,534,468 字节**。固定提示为「从圆点出发，顺着箭头写。」「看图，选汉字。」「没关系，再试一次。」源文件为 `characters.json` 和 `character-stories.json`。

文件名继续使用 `SHA256(原文本的 UTF-8 字节).hexdigest() + '.mp3'`，保留标点和文本内容，不根据声线或生成参数改名。安装已按 **357 + 62** 分组写入 `tools/audio/report.json`（357 条主体）和 `tools/audio/prompts-report.json`（60 条释义及后两条提示，共 62 条），两份报告状态均为 `installed`。419 条完整解码、源/模型哈希、波形处理及备份校验通过，安装后音频和报告哈希复核通过。

- 模型：`Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice`，固定 revision `0c0e3051f131929182e2c023b9537f8b1c68adfe`，中文预置声线 `Serena`。`fetch-qwen.py` 固定下载清单并校验权重；`qwen3.py` 再检查两份权重 SHA256 及同 revision 的推理配置文件，精确值见代码和模型目录的 `model-files.json`。
- 本机环境：Windows x64、Python 3.13、`qwen-tts==0.1.1`、`torch==2.10.0+cpu`、`torchaudio==2.10.0+cpu`、`transformers==4.57.3`、`accelerate==1.12.0`。CPU 使用 `bfloat16`、SDPA、8 个 intra-op 线程及 1 个 inter-op 线程；普通条目按类别和文本长度分批，本次批量上限 4，基础种子 `20261212`，实际调用种子由基础种子、批次文件名及尝试号派生。完整依赖见 `requirements-qwen3.txt`，推理参数以 `qwen3.py` 为准。
- 「日」的合成例外：`SYNTHESIS_OVERRIDES` 固定 `inputText='日。'`、`instruct=''`、`seed=20261212`；本次实际使用 solo 调用，`batchSize=1`、种子 `20261212`。首次尝试直接使用该种子，后续尝试使用派生种子。`solo_batch` / `execution_jobs` 已接入全新 stage 的 `generate`，`parameters` / `verify_record` 使用同一套 solo 参数契约。文件名仍按原文「日」的 SHA256 计算，不按合成输入「日。」改名。
- 风格：普通单字指令提示目标带调拼音，正常略慢、清晰自然；词语自然连读；故事和释义亲切、有画面感；固定提示带微笑、鼓励。「日」使用上述空指令例外。后处理不变速、不变调，不删除内部停顿。
- 信号处理：5 ms 能量窗口，以 −55 dBFS / 比最强窗口低 40 dB 检测两端活动，尽量保留前 60 ms、后 120 ms；活动区 RMS 目标 −21 dBFS，增益限定 ±6 dB，峰值上限 −2 dBFS。编码为 **96 kb/s、24 kHz、单声道 MP3**，重新完整解码检查；不能满足峰值或其他信号约束的输出会被拒收。

60 个单字的 `targetPinyin` / `standalonePronunciations` 记录课程读音目标，**不表示声学声调验证通过**。本次 QA 有信号检查通过记录，并已进行自动转写筛查；文本 ASR 可辅助筛查漏读、重复和转写差异，不能替代声调检查或普通话教师试听。**本次未进行人类逐条试听或声调验收**；「拿稳」等近音、声调相关的 ASR 疑点仍需人工核听，不能宣称已验收。

模型来源及许可证：[固定版本模型卡](https://huggingface.co/Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice/blob/0c0e3051f131929182e2c023b9537f8b1c68adfe/README.md)、[Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0)。APK 只包含生成音频，模型许可证与项目对其有权授权内容适用的 MIT 许可证分别适用；课程文本和历史来源的权利说明仍见 `THIRD_PARTY_NOTICES.md`、`assets/attribution.txt`。

## 当前复现步骤（PowerShell）

在仓库根目录执行，使用独立于 Kokoro 的 Python 3.13 环境。模型约数 GB，另需依赖、下载分片、原始 WAV、处理后 WAV 和备份空间。模型、环境、缓存与 stage 均放在仓库外；以下示例使用仓库同级目录，可改为大容量盘上的工作目录。下载使用显式代理，示例端口 `7897` 请按实际配置调整；推理仅加载本地文件。

```powershell
$qwenWork = Join-Path (Split-Path $PWD.Path -Parent) 'ziya-audio-work\qwen3-batch'
New-Item -ItemType Directory -Force -Path $qwenWork, "$qwenWork\temp" | Out-Null
$env:PYTHONIOENCODING = 'utf-8'
$env:HTTPS_PROXY = 'http://127.0.0.1:7897'
$env:HTTP_PROXY = $env:HTTPS_PROXY
$env:PIP_CACHE_DIR = "$qwenWork\cache\pip"
$env:HF_HOME = "$qwenWork\cache\huggingface"
$env:TORCH_HOME = "$qwenWork\cache\torch"
$env:NUMBA_CACHE_DIR = "$qwenWork\cache\numba"
$env:TEMP = "$qwenWork\temp"
$env:TMP = $env:TEMP
py -3.13 -m venv "$qwenWork\venv"
$qwenPy = "$qwenWork\venv\Scripts\python.exe"
# 先从 CPU 索引安装，再安装固定的 Qwen 依赖。
& $qwenPy -m pip install --index-url https://download.pytorch.org/whl/cpu torch==2.10.0 torchaudio==2.10.0
& $qwenPy -m pip install -r tools/audio/requirements-qwen3.txt
& $qwenPy tools/audio/fetch-qwen.py --output "$qwenWork\model" --workers 8
# 默认来源 huggingface.co；确有需要时可加 --host https://hf-mirror.com，固定校验仍生效。

$qwenStage = "$qwenWork\full-stage"
$qwenCommon = @('--model', "$qwenWork\model", '--assets', 'app/src/main/assets')
$qwenRun = @('--batch-size', '4', '--threads', '8', '--dtype', 'bfloat16', '--seed', '20261212')
& $qwenPy tools/audio/qwen3.py --mode probe @qwenCommon @qwenRun --stage "$qwenWork\probe-new"
# 检查 probe 的六段样本和 probe-report.json，再开始全量。
& $qwenPy tools/audio/qwen3.py --mode generate @qwenCommon @qwenRun --stage $qwenStage
& $qwenPy tools/audio/qwen3.py --mode validate @qwenCommon --stage $qwenStage
# validate 通过后核对 419 条成品、357 + 62 报告分组及 QA 筛查记录，再安装。
# 信号检查和自动转写筛查不等于逐条试听或声调验收。
& $qwenPy tools/audio/qwen3.py --mode install @qwenCommon --stage $qwenStage
```

需要恢复安装前状态时，使用同一个 stage 单独执行，恢复音频及两份报告：

```powershell
& $qwenPy tools/audio/qwen3.py --mode rollback @qwenCommon --stage $qwenStage
```

`probe` 与 `generate` 必须使用不同 stage；新任务使用空目录。Probe 覆盖「日」「看」「一」「看书」「圆圆的太阳，照亮大地。」「没关系，再试一次。」六段，不能将 probe stage 用于全量 `validate/install`。

全量 stage 的主要文件：

- `snapshot.json`：源文本/模型/配置/批次及原文件哈希；`records/<文本哈希>/record.json`：逐条状态、种子、尝试号、参数和测量。
- `raw/`、`wav/`、`voice/`：原始输出、仅裁边及调整增益后的 WAV、待安装 MP3；`report.json` 仅在全量记录校验完成后写出。
- **`full-stage/current/`**：安装前备份，音频在 `current/voice/`，原两份报告在 `current/reports/`；原本缺失的文件状态也记录在快照中。
- `full-stage/qa-revisions/round-4/`：本次候选生成证据，与 `current/` 的安装前原件备份用途不同。
- `reports/`：安装时生成的 357 / 62 分组报告；`install-state.json`：安装与回滚状态、目标哈希。

本次恢复应使用该 stage 的 `snapshot.json`、`current/` 和安装状态：下方历史 Kokoro 工作目录中的 `full-stage/original/` 仅有 357 条旧 MP3，属于另一批次，不能覆盖本次 419 条原文件状态及两份报告，也不能替代本次快照哈希校验，因此不应盲用该历史备份。

中断后可重跑同一条 `generate` 命令续传：完整校验通过的记录会跳过，未完成尝试重放原种子，失败或拒收记录在后续尝试使用派生新种子；普通批次重做时保留完整原批次输入，「日」按独立 solo 契约执行。必须保持代码、仓库/资产路径、源 JSON、模型路径及内容、批量大小、线程、dtype 和基础种子一致；改变配置应使用新 stage。已有安装历史的 stage 不能再次 `generate`。固定种子不保证不同 CPU 或库版本之间逐字节一致。

下载也可重跑 `fetch-qwen.py`：完成文件先校验，64 MiB 分片复用后仍校验合并文件；分片合并校验失败时按报错清理对应分片缓存后重下，不能把已有分片直接视作可信完整模型。网络调用正在阻塞时，中断仍可能等待其超时。

`validate` 重新检查精确文本集合、源/模型哈希、备份、原始及处理后 WAV、MP3 完整解码与信号指标；脚本哈希仅在生成报告中记录。`install` 再验证并确认安装前原件未被改动后替换。每个文件通过临时文件替换，整个安装不是一次文件系统事务；异常时工具尝试回滚，强制终止后可显式运行 `rollback`。回滚只依赖快照、备份和安装状态，不要求可用模型（CLI 仍须传 `--model`）；若文件有后续修改，会拒绝覆盖。请保留完整 stage，尤其是 `current/`，直到不再需要回滚。

## 历史：Kokoro 生成与验收记录

以下仅描述先前 Kokoro 的 357 条主体录音及当时的检查，不代表本次 Qwen3 的完成统计或声调、人工试听结论。历史参数与命令用于复现旧基线，当前全量替换使用上面的 `qwen3.py`。

- **357/357 replaced**, **0 originals retained**: 60 standalone characters, 116 distinct words (120 curriculum occurrences), 180 distinct story frames, 1 fixed handwriting prompt.
- Kokoro v1.1-zh **zf_001**, Chinese female speaker ID 3; local CPU via sherpa-onnx 1.12.40. Slower standalone character speed 0.78; words 0.95; sentences 1.0.
- All standalone phone sequences compared to a reviewed mapping of curriculum pinyin, including tone and polyphonic characters 看 kàn, 车 chē, 食 shí, 衣 yī, 说 shuō, 读 dú, 数字一 yī. No overrides required. This verifies synthesis inputs, **not acoustic recognition or human listening**. Sentence context/polyphony and perceived warmth still warrant Mandarin-teacher review.
- Full independent MP3 decode pass: all mono 24 kHz, durations **0.5012–3.0415 s**, 596.2445 s total; 7,528,476 bytes. Peak range -13.700 to -4.919 dBFS; leading energy-based quiet <=60 ms, trailing <=125 ms. No NaN, clipping, missing/extra files.
- Conservative 5 ms energy windows (-55 dBFS floor / 40 dB below strongest window) detect boundaries; preserve 60 ms before / 120 ms after activity. No internal silence removal. Active-region RMS target -21 dBFS, gain bounded ±6 dB, source peak ceiling -2 dBFS; no aggressive per-clip peak normalization/compression. These are signal heuristics, not phonetic alignment.
- `report.json` records every text, filename, duration, signal measurements, gain/trim, new binary SHA256, original binary SHA256, source JSON hashes, and all 60 pronunciation checks. `model-files.json` pins all 372 model-package files. Model/voice LFS hashes independently matched upstream metadata. Remaining small-file hashes record the exact pinned download used, not an independent authenticity audit.

### 历史来源与可行性探测

Upstream model card: <https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh/blob/01e7505bd6a7a2ac4975463114c3a7650a9f7218/README.md>. Apache-2.0; model author hexgrad / @rzvzn. It says Chinese professional training data was permissively provided by LongMaoData. This is upstream provenance, not an independent training-data audit. Its Chinese voices differ from crowdsourced synthetic English voices described separately in the card.

Conversion: <https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_1/tree/1355334be009ccce397060ee639a874137a128fa>. Apache-2.0 LICENSE; ONNX metadata points back to hexgrad v1.1-zh and identifies all 103 speakers. ONNX SHA256 `05d793700b0b507f760c183c0e39bdd6a97b43d32fdc7bf7b54a5179f1b11222`; voices SHA256 `e64a5a581d8c2a350d848f51c3121657cd83aa07ed6109172177345874a7244c`. Only generated audio is bundled, **not model weights, tools, training recordings, or eSpeak data**. Model license does not change ownership of curriculum text. Apache license: <https://www.apache.org/licenses/LICENSE-2.0>.

Edge edge_tts 7.2.7 Xiaoxiao probe returned HTTP 403 (including its internal retry); no usable recording and no verified embedded-output permission, so rejected. Only one public curriculum sentence was sent: 圆圆的太阳，照亮大地。 No user content, secrets, or environment files read/sent. Direct Hugging Face and GitHub release-archive downloads failed in this environment; pinned public files downloaded from hf-mirror.com, with model and voices validated against upstream LFS SHA256. Neural feasibility verified with five local samples before bulk generation. Full batch staged and fully validated before any bundled audio changed.

### 历史 Kokoro 复现（PowerShell、Windows x64）

From repository root, use Python **3.13** (not default 3.14; available native wheels were verified on 3.13). Keep dependencies, caches, model and stage outside repository. No credentials needed. About 230 MB for public model package; allow additional dependency space.

```powershell
$work = Join-Path (Split-Path $PWD.Path -Parent) 'ziya-audio-work'
py -3.13 -m venv "$work\venv"
$py = "$work\venv\Scripts\python.exe"
& $py -m pip install -r tools/audio/requirements.txt
& $py tools/audio/fetch-model.py "$work\model" --host https://hf-mirror.com
# Default host is huggingface.co; the mirror is optional.
$assets = 'app/src/main/assets'
& $py tools/audio/mandarin.py probe --assets $assets --model "$work\model" --stage "$work\probe-new"
# Review these five staged samples before continuing.
& $py tools/audio/mandarin.py generate --assets $assets --model "$work\model" --stage "$work\batch-new"
& $py tools/audio/mandarin.py validate --assets $assets --model "$work\model" --stage "$work\batch-new"
# Only after validation and review:
& $py tools/audio/mandarin.py install --assets $assets --model "$work\model" --stage "$work\batch-new"
```

Each new run must use a fresh stage; completed reports cannot be overwritten accidentally. `generate` backs up current bundled files into stage/original, stages WAV + MP3, and writes report.json only on complete success. `validate` rechecks all files with full FFmpeg decode, mapping, source/model hashes and measurements. `install` repeats validation and refuses if any originals changed since staging, then copies validated MP3s and verifies installed hashes. The install is validation-first, not filesystem-atomic; original backups allow rollback if an I/O failure interrupts copying. For future regeneration, preserve the new report in this tools directory and update attribution statistics if changed. Inference is local and does not make network requests. FFmpeg binary comes from imageio-ffmpeg's pinned Windows wheel; no tool is packaged into Android. Numerical output can vary across CPU/library platforms; content mapping and validation are enforced rather than claiming universal bit-identical regeneration.

The upstream lexicon includes an unused ❓ entry unknown to its token table and Sherpa logs that at initialization. It is not in curriculum input or synthesized output; no curriculum token errors occurred. eSpeak resources are required at initialization even though this pipeline uses Mandarin lexicon phones, so the downloader preserves that external model dependency too.

### 历史 Kokoro 样本与备份

以下路径相对于历史 Kokoro 工作目录：

- New story: `full-stage/voice/5b12c7804cb6b428ac68314ae9e929929208a6790c9e1a6a020b7493e338bc1c.mp3`
- Old same story: `full-stage/original/5b12c7804cb6b428ac68314ae9e929929208a6790c9e1a6a020b7493e338bc1c.mp3`
- Raw local probe WAVs: `story-kokoro.wav`, `kan-kokoro.wav`, `prompt-kokoro.wav`.
- Complete backup: `full-stage/original/` (357 old MP3s).

该历史批次未进行主观试听，音频任务当时未运行设备、Gradle 或 UI 测试。
