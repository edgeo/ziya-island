# 第三方来源与发布授权说明

本项目对其有权授权的原创代码、原创文档、原 Vite 项目中的自有课程内容与插画，以及 `app/src/main/assets/voice/` 下的项目生成音频，以 MIT 许可证发布：`Copyright (c) 2026 edgeo`。完整条款见根目录 [LICENSE](LICENSE)。第三方素材继续遵守各自的原始许可；本项目的 MIT 授权不替代或扩大第三方授予的权利。

| 内容 | 来源与使用说明 | 许可及适用范围 | 完整许可文本位置 |
| --- | --- | --- | --- |
| 本项目原创代码与原创文档 | edgeo 的本项目自有部分 | MIT，Copyright (c) 2026 edgeo | 根目录 [LICENSE](LICENSE) |
| 原 Vite 项目迁移的自有课程与插画 | Git 正式初始提交 `619f3b6` 中根目录 `src/data/` 下的 `characters.json`、`character-stories.json`、`story-scenes.json`，以及 `public/assets/reading-bunny.png` 和 `src/components/StoryScene.jsx` 中的自有画面内容 | 本项目对其中自有部分授予 MIT；所含第三方图标、引用及其他第三方表达仍按原权利处理 | 自有部分见根目录 [LICENSE](LICENSE)；迁移记录见 [attribution.txt](app/src/main/assets/attribution.txt) 的 `Sources and generation`，其中 `vite-project/` 是历史生成工作目录的叙述，不是该 Git 提交内的目录 |
| 汉字笔画 `strokes.zip` 及相关 `stroke-characters.json` | `hanzi-writer-data 2.0.1`，源自 Make Me A Hanzi 从 Arphic 字体提取的数据；原 ZIP 与字符索引的来源关系保持不变 | Arphic Public License；不重新授权为 MIT | [strokes.zip](app/src/main/assets/strokes.zip) 根目录的 `ARPHICPL.TXT`；全文同时保留于 [attribution.txt](app/src/main/assets/attribution.txt) 的 `hanzi-writer-data 2.0.1` 段 |
| 拼音数据 `pinyin-readings.json`、`pinyin-phrases.json` | 官方 `pinyin-pro 3.29.5` 包及其词典/API，生成方式沿用现有资源说明 | 上游 MIT，原始版权声明为 `Copyright (c) 2022-present zh-lx`；保留原始声明 | [attribution.txt](app/src/main/assets/attribution.txt) 的 `pinyin-pro 3.29.5 — MIT` 段已包含完整原文；核对来源为[官方 npm tar 包](https://registry.npmjs.org/pinyin-pro/-/pinyin-pro-3.29.5.tgz)中的 `package/LICENSE` |
| 课程插画中的 Lucide 图标及其 Feather 来源部分 | 初始提交 `619f3b6` 的 `src/components/StoryScene.jsx` 使用的 `lucide-react 0.468.0`，渲染为 `story-icons/*.png`；栅格化不改变图标的原始许可 | Lucide 的 ISC 及 Feather 来源部分的 MIT；保留 Lucide 原始版权行，不将第三方图标改为 edgeo 原创 | Lucide 官方 ISC 全文及 Feather 版权声明保留于 [attribution.txt](app/src/main/assets/attribution.txt) 的 `lucide-react 0.468.0 — ISC/MIT notices` 段，并与[官方包](https://registry.npmjs.org/lucide-react/-/lucide-react-0.468.0.tgz)的 `package/LICENSE` 核对；Feather 独立 MIT 全文及来源随附于同一 APK 归属文件的 `Feather — MIT` 段，本文末尾亦保留一份 |
| 项目生成的朗读音频 | `app/src/main/assets/voice/`；本次 02A 已全部生成、校验并替换 419 条 Qwen3-TTS / Serena 音频（60 个单字、116 个去重词语、180 条故事帧、60 条释义、3 条提示）；历史 Kokoro 批次的来源记录继续保留 | 本项目对其有权授权的生成音频授予 MIT，Copyright (c) 2026 edgeo；该授权与模型、推理工具本身的许可分别适用 | 音频输出授权见根目录 [LICENSE](LICENSE) 及 [attribution.txt](app/src/main/assets/attribution.txt) 的发布授权补充；生成来源见其 `汉字与故事朗读音频` 段中的当前成品与历史来源 |
| 三段内置音效 `correct.wav`、`character_complete.wav`、`treasure.wav` | 本项目用 Python 标准库本地数学合成的原创音效；未使用外部旋律、录音、采样、乐器素材或第三方音频 | 既有 CC0 1.0 公共领域贡献声明保持不变，不改为项目 MIT | 来源、合成方法及 CC0 声明见 [audio-effects/ATTRIBUTION.txt](app/src/main/assets/audio-effects/ATTRIBUTION.txt) 的 `Effects (this directory)` 段；[CC0 1.0 完整法律文本](https://creativecommons.org/publicdomain/zero/1.0/legalcode) |
| 资源生成工具 React / ReactDOM、esbuild、resvg-js、fflate | 现有离线资源生成流程使用的 React / ReactDOM 19.3.1、esbuild 0.25.12、resvg-js 2.6.2、fflate 0.8.2；其程序不作为原生应用运行时代码分发 | React / ReactDOM、esbuild、fflate 为 MIT；resvg-js 为 MPL-2.0；工具许可不替代生成内容中各部分的原许可 | [attribution.txt](app/src/main/assets/attribution.txt) 中各同名工具段的完整原文 |
| 当前选用的 Qwen3-TTS 模型与生成环境 | [Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice](https://huggingface.co/Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice/tree/0c0e3051f131929182e2c023b9537f8b1c68adfe)，固定 revision `0c0e3051f131929182e2c023b9537f8b1c68adfe`，模型自带 Serena（配置 speaker token `3066`）；Windows x64 / Python 3.13 CPU，qwen-tts 0.1.1、torch 2.10.0+cpu、transformers 4.57.3、accelerate 1.12.0 | 模型声明 Apache-2.0；生成环境及模型权重、语音 tokenizer、训练录音和推理/转换程序不随 APK 分发，仅分发项目生成音频。模型 Apache-2.0 与项目对有权授权音频输出的 MIT 分别适用 | 固定权重 SHA-256 及来源见 [attribution.txt](app/src/main/assets/attribution.txt) 的当前生成方案；参数与检查规则见 [qwen3.py](tools/audio/qwen3.py)，环境固定版本见 [requirements-qwen3.txt](tools/audio/requirements-qwen3.txt)；[Apache License 2.0 官方全文](https://www.apache.org/licenses/LICENSE-2.0) |
| 历史 Kokoro 模型、ONNX 转换与 sherpa-onnx 推理工具 | [Kokoro-82M-v1.1-zh](https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh)、[k2-fsa int8 ONNX 转换](https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_1)及 sherpa-onnx 1.12.40；旧 revision、校验和及上游第三方归属继续保留 | 上述模型与推理工具声明 Apache-2.0；模型权重、声音包和推理程序不随本项目打包发布，仅发布生成音频。Apache-2.0 不自动成为音频输出或课程文本的授权 | 原来源与固定 revision 见 [attribution.txt](app/src/main/assets/attribution.txt) 的 `历史来源：Kokoro v1.1-zh / zf_001` 段；[Apache License 2.0 官方全文](https://www.apache.org/licenses/LICENSE-2.0) |

本次 419 条 Qwen3-TTS / Serena 音频已全部生成、校验并替换到应用资源，成品合计 841.315 秒、10534468 字节。两份当前报告均为 Serena 批次且状态为 `installed`：[report.json](tools/audio/report.json) 对应 357 条单字、词语、故事及书写提示，[prompts-report.json](tools/audio/prompts-report.json) 对应 62 条（60 条释义及另 2 条提示）。安装后音频和报告哈希复核通过。旧 Kokoro 的完成量、时长与检查记录仅适用于历史批次。

普通条目按类型设置教师朗读指令，批量上限 4，实际种子由批次及尝试号派生；单字「日」使用 `inputText="日。"`、空指令 `instruct=""`、实际 RNG seed `20261212`、batch=1 单独合成，文件名仍按原始文本「日」的 UTF-8 SHA-256 生成。所有原始文本文件名保持不变。其他生成参数与检查方法见 [qwen3.py](tools/audio/qwen3.py) 及对应报告。自动信号检查及 ASR 筛查不等于人工听审或声调验收，本批没有人工逐条听审。最终验证与安装状态见两份报告及 stage 的安装记录。

课程故事中保留的 CUHK（香港中文大学）字源、释义等链接，是事实与学习参考来源，具体链接继续保留在 `character-stories.json` 中。列出来源不表示 CUHK 网站向本仓库授予了许可，也不表示本项目有权将该站文字、图片或其他第三方表达重新授权为 MIT。本项目只对其中自有内容授予 MIT。

历史 Vite 原文件是本项目自有内容的迁移来源，不因迁移而形成新的第三方授权。现有来源记录、Arphic 许可证、Lucide 的 ISC 与 Feather 版权声明、pinyin-pro 的 MIT 正文及生成音频来源说明均应继续保留。音频转换使用的 imageio-ffmpeg / FFmpeg 属生成环境工具，其既有使用说明保留于 `attribution.txt`，工具本体不随应用分发。

Feather 独立 MIT 全文核对自[官方 v4.29.2 的 LICENSE](https://raw.githubusercontent.com/feathericons/feather/v4.29.2/LICENSE)，按该文件原文保留如下，并完整收录于 APK 会打包的 [attribution.txt](app/src/main/assets/attribution.txt)。此出处用于提供完整许可文本，不据此推定 Lucide 所含图标对应的 Feather 版本；Lucide 原文件中的 `Cole Bemis 2013-2022` 版权行保持不变。

```text
The MIT License (MIT)

Copyright (c) 2013-2023 Cole Bemis

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
