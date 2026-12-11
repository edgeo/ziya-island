# Offline Mandarin recordings

Scope: `app/src/main/assets/voice/*.mp3`, the voice section of `assets/attribution.txt`, and these build-time tools only. No runtime/UI/Gradle changes. All 357 original text-SHA256 filenames preserved.

## Result and limitations

- **357/357 replaced**, **0 originals retained**: 60 standalone characters, 116 distinct words (120 curriculum occurrences), 180 distinct story frames, 1 fixed handwriting prompt.
- Kokoro v1.1-zh **zf_001**, Chinese female speaker ID 3; local CPU via sherpa-onnx 1.12.40. Slower standalone character speed 0.78; words 0.95; sentences 1.0.
- All standalone phone sequences compared to a reviewed mapping of curriculum pinyin, including tone and polyphonic characters 看 kàn, 车 chē, 食 shí, 衣 yī, 说 shuō, 读 dú, 数字一 yī. No overrides required. This verifies synthesis inputs, **not acoustic recognition or human listening**. Sentence context/polyphony and perceived warmth still warrant Mandarin-teacher review.
- Full independent MP3 decode pass: all mono 24 kHz, durations **0.5012–3.0415 s**, 596.2445 s total; 7,528,476 bytes. Peak range -13.700 to -4.919 dBFS; leading energy-based quiet <=60 ms, trailing <=125 ms. No NaN, clipping, missing/extra files.
- Conservative 5 ms energy windows (-55 dBFS floor / 40 dB below strongest window) detect boundaries; preserve 60 ms before / 120 ms after activity. No internal silence removal. Active-region RMS target -21 dBFS, gain bounded ±6 dB, source peak ceiling -2 dBFS; no aggressive per-clip peak normalization/compression. These are signal heuristics, not phonetic alignment.
- `report.json` records every text, filename, duration, signal measurements, gain/trim, new binary SHA256, original binary SHA256, source JSON hashes, and all 60 pronunciation checks. `model-files.json` pins all 372 model-package files. Model/voice LFS hashes independently matched upstream metadata. Remaining small-file hashes record the exact pinned download used, not an independent authenticity audit.

## Provenance and feasibility probes

Upstream model card: <https://huggingface.co/hexgrad/Kokoro-82M-v1.1-zh/blob/01e7505bd6a7a2ac4975463114c3a7650a9f7218/README.md>. Apache-2.0; model author hexgrad / @rzvzn. It says Chinese professional training data was permissively provided by LongMaoData. This is upstream provenance, not an independent training-data audit. Its Chinese voices differ from crowdsourced synthetic English voices described separately in the card.

Conversion: <https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_1/tree/1355334be009ccce397060ee639a874137a128fa>. Apache-2.0 LICENSE; ONNX metadata points back to hexgrad v1.1-zh and identifies all 103 speakers. ONNX SHA256 `05d793700b0b507f760c183c0e39bdd6a97b43d32fdc7bf7b54a5179f1b11222`; voices SHA256 `e64a5a581d8c2a350d848f51c3121657cd83aa07ed6109172177345874a7244c`. Only generated audio is bundled, **not model weights, tools, training recordings, or eSpeak data**. Model license does not change ownership of curriculum text. Apache license: <https://www.apache.org/licenses/LICENSE-2.0>.

Edge edge_tts 7.2.7 Xiaoxiao probe returned HTTP 403 (including its internal retry); no usable recording and no verified embedded-output permission, so rejected. Only one public curriculum sentence was sent: 圆圆的太阳，照亮大地。 No user content, secrets, or environment files read/sent. Direct Hugging Face and GitHub release-archive downloads failed in this environment; pinned public files downloaded from hf-mirror.com, with model and voices validated against upstream LFS SHA256. Neural feasibility verified with five local samples before bulk generation. Full batch staged and fully validated before any bundled audio changed.

## Reproduce (PowerShell, Windows x64)

From repository root, use Python **3.13** (not default 3.14; available native wheels were verified on 3.13). Keep dependencies, caches, model and stage outside repository. No credentials needed. About 230 MB for public model package; allow additional dependency space.

```powershell
$work = 'D:\ziya-audio-work'
& 'D:\Portables\Python\3.13.18\python.exe' -m venv "$work\venv"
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

## Local samples / rollback from this run

- New story: `D:\ziya-audio-work\full-stage\voice\5b12c7804cb6b428ac68314ae9e929929208a6790c9e1a6a020b7493e338bc1c.mp3`
- Old same story: `D:\ziya-audio-work\full-stage\original\5b12c7804cb6b428ac68314ae9e929929208a6790c9e1a6a020b7493e338bc1c.mp3`
- Raw local probe WAVs: `D:\ziya-audio-work\story-kokoro.wav`, `kan-kokoro.wav`, `prompt-kokoro.wav`.
- Complete backup: `D:\ziya-audio-work\full-stage\original\` (357 old MP3s).

No subjective listening was performed. No device/Gradle/UI tests run in this audio-only task. Other workers' audio-effects attribution was not touched.
