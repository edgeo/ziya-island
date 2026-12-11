"""Offline Kokoro curriculum audio; Python 3.13. See README.md. Never downloads or sends text."""
import argparse
import concurrent.futures
import hashlib
import io
import json
import math
import pathlib
import shutil
import subprocess

import imageio_ffmpeg
import numpy as np
import sherpa_onnx
import soundfile as sf

REVISION = '1355334be009ccce397060ee639a874137a128fa'
MODEL_HASH = '05d793700b0b507f760c183c0e39bdd6a97b43d32fdc7bf7b54a5179f1b11222'
VOICES_HASH = 'e64a5a581d8c2a350d848f51c3121657cd83aa07ed6109172177345874a7244c'
# Reviewed against characters.json pinyin and Kokoro's Mandarin phone notation.
PHONES = dict(line.split(':', 1) for line in '''rì:ㄖ 十 4
yuè:月 4
shān:ㄕ ㄢ 1
shuǐ:ㄕ 为 3
huǒ:ㄏ 我 3
mù:ㄇ ㄨ 4
tǔ:ㄊ ㄨ 3
tiān:ㄊ 言 1
yún:云 2
yǔ:ㄩ 3
mén:ㄇ ㄣ 2
chē:ㄔ ㄜ 1
yī:ㄧ 1
shí:ㄕ 十 2
mǐ:ㄇ ㄧ 3
guǒ:ㄍ 我 3
shū:ㄕ ㄨ 1
bǐ:ㄅ ㄧ 3
bēi:ㄅ ㄟ 1
dēng:ㄉ ㄥ 1
rén:ㄖ ㄣ 2
kǒu:ㄎ ㄡ 3
shǒu:ㄕ ㄡ 3
zú:ㄗ ㄨ 2
ěr:ㄦ 3
tóu:ㄊ ㄡ 2
xīn:ㄒ 阴 1
fù:ㄈ ㄨ 4
mǔ:ㄇ ㄨ 3
èr:ㄦ 4
sān:ㄙ ㄢ 1
sì:ㄙ ㄭ 4
wǔ:ㄨ 3
liù:ㄌ 又 4
qī:ㄑ ㄧ 1
bā:ㄅ ㄚ 1
jiǔ:ㄐ 又 3
māo:ㄇ ㄠ 1
gǒu:ㄍ ㄡ 3
niǎo:ㄋ 要 3
yú:ㄩ 2
mǎ:ㄇ ㄚ 3
niú:ㄋ 又 2
yáng:阳 2
chóng:ㄔ 中 2
tù:ㄊ ㄨ 4
jī:ㄐ ㄧ 1
kàn:ㄎ ㄢ 4
tīng:ㄊ 应 1
shuō:ㄕ 我 1
dú:ㄉ ㄨ 2
xiě:ㄒ ㄝ 3
zǒu:ㄗ ㄡ 3
pǎo:ㄆ ㄠ 3
zuò:ㄗ 我 4
zhàn:ㄓ ㄢ 4
xiào:ㄒ 要 4'''.splitlines())


def sha(path):
    return hashlib.sha256(pathlib.Path(path).read_bytes()).hexdigest()


def filename(text):
    return hashlib.sha256(text.encode('utf-8')).hexdigest() + '.mp3'


def curriculum(assets):
    chars = json.loads((assets / 'characters.json').read_text(encoding='utf-8'))
    stories = json.loads((assets / 'character-stories.json').read_text(encoding='utf-8'))
    texts = {x['char'] for x in chars}
    texts.update(w for x in chars for w in x['words'])
    texts.update(f for x in stories.values() for f in x['frames'])
    texts.add('从圆点出发，顺着箭头写。')
    assert len(chars) == 60 and len(texts) == 357
    return chars, sorted(texts)


def check_model(model, chars):
    assert sha(model / 'model.int8.onnx') == MODEL_HASH
    assert sha(model / 'voices.bin') == VOICES_HASH
    lex = {parts[0]: parts[1:] for line in (model / 'lexicon-zh.txt').read_text(encoding='utf-8').splitlines() if (parts := line.split())}
    checks = []
    for x in chars:
        expected = PHONES[x['pinyin']].split()
        assert lex[x['char']] == expected, (x, lex[x['char']], expected)
        checks.append({'char': x['char'], 'pinyin': x['pinyin'], 'phones': expected})
    return checks


TTS = None
FFMPEG = None


def init_worker(model):
    global TTS, FFMPEG
    p = pathlib.Path(model)
    config = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
            model=str(p / 'model.int8.onnx'), voices=str(p / 'voices.bin'),
            tokens=str(p / 'tokens.txt'), lexicon=str(p / 'lexicon-zh.txt'),
            data_dir=str(p / 'espeak-ng-data'), lang='zh'),
        num_threads=4, provider='cpu'), max_num_sentences=1)
    assert config.validate()
    TTS = sherpa_onnx.OfflineTts(config)
    FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()


def activity(samples, rate):
    """Conservative 5ms energy detection. No internal pauses removed."""
    step = rate // 200
    power = np.array([np.mean(samples[i:i + step] ** 2) for i in range(0, len(samples), step)])
    threshold = max(10 ** (-55 / 10), float(power.max()) * 10 ** (-40 / 10))
    active = np.flatnonzero(power > threshold)
    assert len(active), 'Silent recording'
    return int(active[0] * step), min(len(samples), int((active[-1] + 1) * step))


def inspect(path):
    ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
    # No -ac/-ar here: verify the actual stored stream, not a forced conversion.
    result = subprocess.run([ffmpeg, '-v', 'error', '-xerror', '-i', str(path),
                             '-f', 'wav', '-acodec', 'pcm_f32le', '-'], capture_output=True, check=True)
    samples, rate = sf.read(io.BytesIO(result.stdout), dtype='float32')
    assert samples.ndim == 1 and rate == 24000, (path, samples.shape, rate)
    assert np.isfinite(samples).all()
    duration = len(samples) / rate
    peak = float(np.max(np.abs(samples)))
    assert 0.25 <= duration <= 15 and 0.01 < peak < 0.99, (path, duration, peak)
    start, end = activity(samples, rate)
    leading, trailing = start / rate, (len(samples) - end) / rate
    assert leading < 0.30 and trailing < 0.40, (path, leading, trailing)
    return {'duration': round(duration, 4), 'sampleRate': rate, 'channels': 1,
            'peakDbFS': round(20 * math.log10(peak), 3),
            'rmsDbFS': round(20 * math.log10(float(np.sqrt(np.mean(samples ** 2)))), 3),
            'leadingQuietSeconds': round(leading, 4), 'trailingQuietSeconds': round(trailing, 4),
            'sha256': sha(path)}


def generate_one(job):
    text, stage = job
    stage = pathlib.Path(stage)
    speed = 0.78 if len(text) == 1 else 0.95 if len(text) <= 4 else 1.0
    audio = TTS.generate(text, sid=3, speed=speed)
    rate = audio.sample_rate
    samples = np.asarray(audio.samples, dtype=np.float32)
    assert rate == 24000 and np.isfinite(samples).all()
    start, end = activity(samples, rate)
    first = max(0, start - int(0.06 * rate))
    last = min(len(samples), end + int(0.12 * rate))
    trimmed = samples[first:last].copy()
    rms = float(np.sqrt(np.mean(samples[start:end] ** 2)))
    gain = min(10 ** (6 / 20), max(10 ** (-6 / 20), 10 ** (-21 / 20) / rms))
    gain = min(gain, 10 ** (-2 / 20) / float(np.max(np.abs(trimmed))))
    trimmed *= gain
    name = filename(text)
    wav = stage / 'wav' / (name[:-4] + '.wav')
    sf.write(wav, trimmed, rate, subtype='PCM_16')
    output = stage / 'voice' / name
    subprocess.run([FFMPEG, '-v', 'error', '-y', '-i', str(wav), '-map_metadata', '-1',
                    '-ac', '1', '-ar', '24000', '-codec:a', 'libmp3lame', '-b:a', '96k',
                    str(output)], check=True, capture_output=True)
    info = inspect(output)
    return {'text': text, 'filename': name, 'voice': 'zf_001', 'speakerId': 3,
            'speed': speed, 'gainDb': round(20 * math.log10(gain), 3),
            'trimStartSeconds': round(first / rate, 4),
            'trimEndSeconds': round((len(samples) - last) / rate, 4), **info}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=['probe', 'generate', 'validate', 'install'])
    parser.add_argument('--assets', type=pathlib.Path, required=True)
    parser.add_argument('--model', type=pathlib.Path, required=True)
    parser.add_argument('--stage', type=pathlib.Path, required=True)
    args = parser.parse_args()
    assets, model, stage = (p.resolve() for p in (args.assets, args.model, args.stage))
    repo = pathlib.Path(__file__).resolve().parents[3]
    assert not stage.is_relative_to(repo), 'Stage must be outside repository'
    chars, texts = curriculum(assets)
    checks = check_model(model, chars)
    expected = {filename(t) for t in texts}
    source_hashes = {name: sha(assets / name) for name in ['characters.json', 'character-stories.json']}
    if args.mode in ['probe', 'generate']:
        assert not (stage / 'report.json').exists(), 'Use a fresh stage to avoid overwriting a completed run'
        for folder in ['voice', 'wav', 'original']:
            (stage / folder).mkdir(parents=True, exist_ok=True)
        originals = {p.name: sha(p) for p in (assets / 'voice').glob('*.mp3')}
        assert set(originals) == expected, 'Unexpected original file mapping'
        for name in originals:
            shutil.copy2(assets / 'voice' / name, stage / 'original' / name)
        chosen = texts if args.mode == 'generate' else ['日', '看', '一', '圆圆的太阳，照亮大地。', '从圆点出发，顺着箭头写。']
        with concurrent.futures.ProcessPoolExecutor(max_workers=2, initializer=init_worker, initargs=(str(model),)) as pool:
            records = []
            for record in pool.map(generate_one, [(t, str(stage)) for t in chosen]):
                records.append(record)
                print(f"{len(records)}/{len(chosen)} {record['filename']} {record['duration']}s", flush=True)
        report = {'engine': 'sherpa-onnx 1.12.40 CPU', 'model': 'hexgrad/Kokoro-82M-v1.1-zh (int8 k2-fsa conversion)',
                  'conversionRevision': REVISION, 'modelSha256': MODEL_HASH, 'voicesSha256': VOICES_HASH,
                  'license': 'Apache-2.0', 'voice': 'zf_001', 'sourceHashes': source_hashes,
                  'originalHashes': originals, 'standalonePronunciations': checks,
                  'retainedOriginals': [], 'humanListeningPerformed': False, 'records': records}
        (stage / 'report.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        print('STAGED ONLY; originals unchanged', flush=True)
        return
    report = json.loads((stage / 'report.json').read_text(encoding='utf-8'))
    assert report['sourceHashes'] == source_hashes
    assert len(report['records']) == 357
    assert {r['filename'] for r in report['records']} == expected
    assert {p.name for p in (stage / 'voice').iterdir()} == expected
    for record in report['records']:
        assert filename(record['text']) == record['filename']
        measured = inspect(stage / 'voice' / record['filename'])
        assert measured == {k: record[k] for k in measured}
    print('PASS: 357 mapped mono MP3s fully decoded, valid durations, peaks and edge silence', flush=True)
    if args.mode == 'install':
        # All validation occurs BEFORE modifying any bundled files. Backup allows rollback.
        assert {p.name: sha(p) for p in (assets / 'voice').glob('*.mp3')} == report['originalHashes']
        for name in sorted(expected):
            shutil.copy2(stage / 'voice' / name, assets / 'voice' / name)
        assert all(sha(assets / 'voice' / r['filename']) == r['sha256'] for r in report['records'])
        print('INSTALLED 357/357; old recordings backed up at ' + str(stage / 'original'), flush=True)


if __name__ == '__main__':
    main()
