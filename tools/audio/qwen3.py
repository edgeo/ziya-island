"""Python 3.13, offline Qwen3/Serena audio. All work stays in --stage until install.

Example: python tools/audio/qwen3.py --mode generate --model ../models/qwen3 \
    --assets app/src/main/assets --stage ../ziya-audio-work/qwen3-stage
Use separate stages for probe and generate. Rerun generate to resume; rejected
batches receive a reproducible new attempt seed. validate/install never import
torch. rollback needs the snapshot/backups, not a working model or source JSON.
"""

import argparse
import hashlib
import importlib.metadata
import io
import itertools
import json
import math
import os
from pathlib import Path
import platform
import random
import re
import shutil
import subprocess
import sys
from datetime import datetime, timezone


REPO = Path(__file__).resolve().parents[2]
REPORT_DIR = REPO / 'tools/audio'
MODEL_ID = 'Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice'
REVISION = '0c0e3051f131929182e2c023b9537f8b1c68adfe'
WEIGHTS = {
    'model.safetensors': '38b1d5971bdbd982b561cccec982669a53b0537c3cf5e9bd4778ed07bb2f5137',
    'speech_tokenizer/model.safetensors': '836b7b357f5ea43e889936a3709af68dfe3751881acefe4ecf0dbd30ba571258',
}
# Git blob IDs for the small inference files at the same fixed upstream revision.
MODEL_BLOBS = {
    'config.json': '95d74b20b7485f5dfa09d05988d6c606ec226811',
    'generation_config.json': '1872b16d4535564abf2db5d6debe6cddd82b7f2e',
    'merges.txt': '20024bfe7c83998e9aeaf98a0cd6a2ce6306c2f0',
    'preprocessor_config.json': '0525dd953bb9241912f7147666f0d535165d5d4f',
    'speech_tokenizer/config.json': '06cc8dc4c5ec8a1929086b71b98c313020d9268b',
    'speech_tokenizer/configuration.json': 'ab58e2eaf53cd14a1a2a7527d9261ceea93a24cd',
    'speech_tokenizer/preprocessor_config.json': 'ba40914f4f49ab98a8ca545d4892ef7291a39592',
    'tokenizer_config.json': '6ff9fd60cc623bb54bbd603cbd418c97a11528d7',
    'vocab.json': '4783fe10ac3adce15ac8f358ef5462739852c569',
}
SOURCES = ('characters.json', 'character-stories.json')
REPORTS = ('report.json', 'prompts-report.json')
FIXED = ('从圆点出发，顺着箭头写。', '看图，选汉字。', '没关系，再试一次。')
PROBE = ('日', '看', '一', '看书', '圆圆的太阳，照亮大地。', '没关系，再试一次。')
# This isolated syllable uses a tested solo call; filenames still use source text.
SYNTHESIS_OVERRIDES = {'日': {'inputText': '日。', 'instruct': '', 'seed': 20261212}}
STYLE = '你是一位温柔耐心的幼儿园女老师，普通话标准，像真人在给五岁小朋友录音。'
GENERATION = {
    'speaker': 'Serena', 'language': 'Chinese', 'non_streaming_mode': True,
    'max_new_tokens': 480, 'do_sample': True, 'top_k': 50, 'top_p': 1.0,
    'temperature': 0.9, 'repetition_penalty': 1.05,
    'subtalker_dosample': True, 'subtalker_top_k': 50,
    'subtalker_top_p': 1.0, 'subtalker_temperature': 0.9,
}
PROCESSING = {
    'windowMs': 5, 'floorDbFS': -55, 'relativeThresholdDb': -40,
    'keepLeadingMs': 60, 'keepTrailingMs': 120, 'activeRmsTargetDbFS': -21,
    'gainLimitDb': 6, 'peakCeilingDbFS': -2, 'sampleRate': 24000,
    'channels': 1, 'mp3Bitrate': 96000, 'maxSeconds': 15,
    'maxCharacterSeconds': 2, 'maxWordSeconds': 4,
    'internalPausesRemoved': False, 'pitchOrSpeedChanged': False,
}
KINDS = ('character', 'word', 'meaning', 'story', 'prompt')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def now():
    return datetime.now(timezone.utc).isoformat()


def sha(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for chunk in iter(lambda: stream.read(4 * 1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def file_hash(path):
    return sha(path) if path.exists() else None


def filename(text):
    return hashlib.sha256(text.encode('utf-8')).hexdigest() + '.mp3'


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_name(path.name + '.tmp')
    temp.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    temp.replace(path)


def atomic_copy(source, target, run_id):
    target.parent.mkdir(parents=True, exist_ok=True)
    temp = target.with_name(f'.{target.name}.qwen3-{run_id}.tmp')
    try:
        shutil.copyfile(source, temp)
        temp.replace(target)
    finally:
        temp.unlink(missing_ok=True)


def curriculum(assets):
    data = {name: (assets / name).read_bytes() for name in SOURCES}
    source_hashes = {name: hashlib.sha256(value).hexdigest() for name, value in data.items()}
    chars = json.loads(data['characters.json'])
    stories = json.loads(data['character-stories.json'])
    require(len(chars) == 60 and len({x['char'] for x in chars}) == 60, 'Expected 60 unique characters')
    require(set(stories) == {x['char'] for x in chars}, 'Story characters differ from curriculum')
    require(all(len(x['char']) == 1 and x['pinyin'] and len(x['words']) == 2 for x in chars),
            'Invalid character/pinyin/word contract')
    require(all(len(x['frames']) == 3 for x in stories.values()), 'Expected three frames per character')
    groups = {
        'character': {x['char'] for x in chars},
        'word': {w for x in chars for w in x['words']},
        'meaning': {x['meaning'] for x in chars},
        'story': {f for x in stories.values() for f in x['frames']},
        'prompt': set(FIXED),
    }
    require([len(groups[k]) for k in KINDS] == [60, 116, 60, 180, 3], 'Text category counts changed')
    require(len(set.union(*groups.values())) == 419, 'Expected exactly 419 distinct source texts')
    pinyin = {x['char']: x['pinyin'] for x in chars}
    targets = []
    for kind in KINDS:
        for text in sorted(groups[kind]):
            require(isinstance(text, str) and text.strip() == text and text, 'Invalid source text')
            instruction = STYLE
            if kind == 'character':
                instruction += f'只读这个汉字，读音{pinyin[text]}，正常略慢，清晰自然。'
            elif kind == 'word':
                instruction += '词语自然连读，清楚亲切。'
            elif kind == 'prompt':
                instruction += '带着微笑，亲切鼓励。'
            else:
                instruction += '像给孩子讲故事，亲切，有画面感。'
            group = 'prompts' if kind == 'meaning' or text in FIXED[1:] else 'curriculum'
            override = SYNTHESIS_OVERRIDES.get(text, {})
            targets.append({'text': text, 'filename': filename(text), 'kind': kind, 'group': group,
                            'inputText': override.get('inputText', text),
                            'instruct': override.get('instruct', instruction),
                            'targetPinyin': pinyin[text] if kind == 'character' else None})
    require(sum(x['group'] == 'curriculum' for x in targets) == 357, 'Expected 357 curriculum texts')
    require(set(PROBE) <= {x['text'] for x in targets}, 'Probe text is absent from curriculum')
    return targets, source_hashes


def check_model(model):
    hashes = {}
    for name, expected in WEIGHTS.items():
        hashes[name] = sha(model / name)
        require(hashes[name] == expected, f'Pinned model weight mismatch: {name}')
    for name, expected in MODEL_BLOBS.items():
        data = (model / name).read_bytes()
        blob = hashlib.sha1(f'blob {len(data)}\0'.encode('ascii') + data).hexdigest()
        require(blob == expected, f'Model file differs from revision {REVISION}: {name}')
        hashes[name] = hashlib.sha256(data).hexdigest()
    return {'id': MODEL_ID, 'revision': REVISION, 'license': 'Apache-2.0',
            'weightHashes': WEIGHTS, 'fileHashes': hashes, 'localPath': str(model)}


def configuration(args):
    return {'batchSize': args.batch_size, 'threads': args.threads, 'dtype': args.dtype,
            'baseSeed': args.seed, 'deviceMap': 'cpu', 'attention': 'sdpa',
            'generation': GENERATION}


def seed_for(value):
    return int.from_bytes(hashlib.sha256(value.encode('utf-8')).digest()[:4], 'big')


def batches_for(targets, scope, config):
    chosen = [x for x in targets if scope == 'generate' or x['text'] in PROBE]
    key = lambda x: (KINDS.index(x['kind']), len(x['text']) // 4)
    chosen.sort(key=lambda x: (*key(x), len(x['text']), x['filename']))
    batches = []
    for _, group in itertools.groupby(chosen, key):
        items = list(group)
        for start in range(0, len(items), config['batchSize']):
            names = [x['filename'] for x in items[start:start + config['batchSize']]]
            batch_id = f'batch-{len(batches):04d}'
            seed = seed_for(f"{config['baseSeed']}|{'|'.join(names)}")
            batches.append({'id': batch_id, 'filenames': names, 'seed': seed})
    return batches


def original_paths(assets, stage, snapshot):
    for name, digest in snapshot['originalHashes'].items():
        yield assets / 'voice' / name, stage / 'current/voice' / name, digest
    for name, digest in snapshot['originalReportHashes'].items():
        yield REPORT_DIR / name, stage / 'current/reports' / name, digest


def verify_backup(assets, stage, snapshot):
    for _, backup, digest in original_paths(assets, stage, snapshot):
        require(file_hash(backup) == digest, f'Original backup is missing or changed: {backup}')


def check_current_originals(assets, stage, snapshot):
    expected = {n for n, h in snapshot['originalHashes'].items() if h is not None}
    require({p.name for p in (assets / 'voice').glob('*.mp3')} == expected, 'Current asset filename set changed')
    for source, _, digest in original_paths(assets, stage, snapshot):
        require(file_hash(source) == digest, f'Current original changed since snapshot: {source}')


def prepare_stage(args, targets, sources, model):
    stage, assets = args.stage, args.assets
    config = configuration(args)
    if (stage / 'snapshot.json').exists():
        snapshot = load_snapshot(args)
        require(snapshot['scope'] == args.mode, 'Use separate stages for probe and generate')
        require(snapshot['configuration'] == config, 'Resume must use the original batch size, threads, dtype and seed')
        require(snapshot['targets'] == targets and snapshot['sourceHashes'] == sources, 'Source texts changed')
        require(snapshot['model'] == model, 'Local model path or hashes changed')
        require(snapshot['batches'] == batches_for(targets, args.mode, config), 'Batch plan changed')
    else:
        require(not stage.exists() or not any(stage.iterdir()), 'Nonempty stage has no snapshot; choose a fresh stage')
        stage.mkdir(parents=True, exist_ok=True)
        names = {x['filename'] for x in targets}
        require({p.name for p in (assets / 'voice').glob('*.mp3')} <= names, 'Unexpected original asset filenames')
        snapshot = {
            'schemaVersion': 1, 'runId': os.urandom(12).hex(), 'createdAt': now(),
            'assetsPath': str(assets), 'repoPath': str(REPO), 'scope': args.mode,
            'sourceHashes': sources, 'targets': targets, 'model': model,
            'configuration': config, 'synthesisOverrides': SYNTHESIS_OVERRIDES,
            'processing': PROCESSING,
            'batches': batches_for(targets, args.mode, config), 'backupStatus': 'pending',
            'originalHashes': {n: file_hash(assets / 'voice' / n) for n in sorted(names)},
            'originalReportHashes': {n: file_hash(REPORT_DIR / n) for n in REPORTS},
        }
        write_json(stage / 'snapshot.json', snapshot)
    if snapshot['backupStatus'] == 'pending':
        for source, backup, digest in original_paths(assets, stage, snapshot):
            if digest is None or file_hash(backup) == digest:
                continue
            require(file_hash(source) == digest, f'Original changed during backup: {source}')
            atomic_copy(source, backup, snapshot['runId'])
        verify_backup(assets, stage, snapshot)
        check_current_originals(assets, stage, snapshot)
        snapshot['backupStatus'] = 'ready'
        write_json(stage / 'snapshot.json', snapshot)
    verify_backup(assets, stage, snapshot)
    for folder in ('raw', 'wav', 'voice', 'records'):
        (stage / folder).mkdir(exist_ok=True)
    return snapshot


def load_snapshot(args):
    snapshot = read_json(args.stage / 'snapshot.json')
    require(snapshot['schemaVersion'] == 1, 'Unsupported snapshot version')
    require(snapshot['assetsPath'] == str(args.assets) and snapshot['repoPath'] == str(REPO), 'Snapshot belongs to other assets/repository')
    names = {x['filename'] for x in snapshot['targets']}
    require(len(snapshot['targets']) == len(names) == 419, 'Snapshot must contain all 419 targets')
    require(all(filename(x['text']) == x['filename'] for x in snapshot['targets']), 'Snapshot text/filename mismatch')
    require(set(snapshot['originalHashes']) == names, 'Snapshot original set mismatch')
    require(set(snapshot['originalReportHashes']) == set(REPORTS), 'Snapshot report backup set mismatch')
    require(snapshot['processing'] == PROCESSING, 'Snapshot processing contract changed')
    require(snapshot['synthesisOverrides'] == SYNTHESIS_OVERRIDES, 'Synthesis overrides changed')
    return snapshot


def audio_modules():
    import imageio_ffmpeg
    import numpy as np
    import soundfile as sf
    return np, sf, imageio_ffmpeg.get_ffmpeg_exe()


def activity(samples, rate):
    """5 ms energy windows; RMS uses active windows, without deleting any pauses."""
    import numpy as np
    step = rate // 200
    count = (len(samples) + step - 1) // step
    padded = np.pad(samples.astype('float64'), (0, count * step - len(samples)))
    sums = np.sum(padded.reshape(count, step) ** 2, axis=1)
    counts = np.full(count, step)
    counts[-1] = len(samples) - (count - 1) * step
    powers = sums / counts
    threshold = max(10 ** (-55 / 10), float(powers.max()) * 10 ** (-40 / 10))
    active = np.flatnonzero(powers > threshold)
    require(len(active) > 0, 'Silent recording')
    rms = math.sqrt(float(sums[active].sum() / counts[active].sum()))
    return int(active[0] * step), min(len(samples), int((active[-1] + 1) * step)), rms


def measure(samples, rate):
    import numpy as np
    require(samples.ndim == 1 and rate == 24000 and len(samples) > 0, 'Expected nonempty mono 24 kHz waveform')
    require(bool(np.isfinite(samples).all()), 'Nonfinite waveform')
    start, end, active_rms = activity(samples, rate)
    peak = float(np.max(np.abs(samples)))
    return {'duration': round(len(samples) / rate, 6), 'sampleRate': rate, 'channels': 1,
            'peakDbFS': round(20 * math.log10(peak), 6),
            'rmsDbFS': round(10 * math.log10(float(np.mean(samples.astype('float64') ** 2))), 6),
            'activeRmsDbFS': round(20 * math.log10(active_rms), 6),
            'leadingQuietSeconds': round(start / rate, 6),
            'trailingQuietSeconds': round((len(samples) - end) / rate, 6)}


def inspect(path):
    """Fully decode the actual stream. Do not force channel count or sample rate."""
    _, sf, ffmpeg = audio_modules()
    result = subprocess.run([ffmpeg, '-hide_banner', '-nostdin', '-v', 'info', '-xerror',
                             '-i', str(path), '-map', '0:a:0', '-vn', '-c:a', 'pcm_f32le',
                             '-f', 'wav', 'pipe:1'], capture_output=True)
    require(result.returncode == 0, f'FFmpeg decode failed: {path}: {result.stderr.decode(errors="replace")[-1500:]}')
    streams = [line for line in result.stderr.decode(errors='replace').splitlines()
               if re.search(r'Audio: mp3(?: \([^)]*\))?,', line)]
    require(len(streams) == 1 and '96 kb/s' in streams[0], f'Expected 96 kb/s MP3 stream: {path}')
    samples, rate = sf.read(io.BytesIO(result.stdout), dtype='float32')
    return {**measure(samples, rate), 'codec': 'mp3', 'bitrate': 96000, 'sha256': sha(path)}


def check_audio(info, item):
    limit = 2 if item['kind'] == 'character' else 4 if item['kind'] == 'word' else 15
    require(0.20 <= info['duration'] <= limit, f"Abnormal {item['kind']} duration {info['duration']}s (limit {limit}s)")
    require(-50 < info['peakDbFS'] <= -2, f"Abnormal peak: {info['peakDbFS']} dBFS")
    require(info['leadingQuietSeconds'] <= 0.10 and info['trailingQuietSeconds'] <= 0.17,
            f"Excessive edge silence: {info['leadingQuietSeconds']}/{info['trailingQuietSeconds']}s")


def record_path(stage, name):
    return stage / 'records' / name[:-4] / 'record.json'


def solo_batch(text):
    name = filename(text)
    return {'id': f'solo-{name[:-4]}', 'filenames': [name],
            'seed': SYNTHESIS_OVERRIDES[text]['seed']}


def execution_jobs(snapshot):
    overrides = {filename(text): text for text in SYNTHESIS_OVERRIDES}
    for batch in snapshot['batches']:
        normal = [name for name in batch['filenames'] if name not in overrides]
        if normal:
            yield batch, normal
        for name in batch['filenames']:
            if name in overrides:
                yield solo_batch(overrides[name]), [name]


def parameters(snapshot, batch, attempt, index):
    name = batch['filenames'][index]
    override_text = next((text for text in SYNTHESIS_OVERRIDES if filename(text) == name), None)
    if override_text is not None:
        batch, index = solo_batch(override_text), 0
    result = {**snapshot['configuration'], 'batchId': batch['id'], 'batchFilenames': batch['filenames'],
            'batchIndex': index, 'attempt': attempt,
            'seed': seed_for(f"{batch['seed']}|attempt:{attempt}")}
    if override_text is not None:
        result.update(batchSize=1, seedSource='explicit solo seed; later attempts are derived')
        if attempt == 0:
            result['seed'] = batch['seed']
    return result


def verify_record(stage, snapshot, batch, item):
    np, sf, _ = audio_modules()
    record = read_json(record_path(stage, item['filename']))
    require(record['status'] == 'complete', f"Incomplete record: {item['text']}")
    require(all(record[k] == v for k, v in item.items()), f"Record input/instruction changed: {item['text']}")
    index = batch['filenames'].index(item['filename'])
    attempt = record['parameters']['attempt']
    require(isinstance(attempt, int) and attempt >= 0, 'Invalid attempt number')
    require(record['parameters'] == parameters(snapshot, batch, attempt, index), 'Record generation parameters changed')
    require(record['originalSha256'] == snapshot['originalHashes'][item['filename']], 'Original hash mismatch in record')
    stem = item['filename'][:-4]
    raw, wav = stage / 'raw' / (stem + '.wav'), stage / 'wav' / (stem + '.wav')
    require(sha(raw) == record['rawSha256'] and sha(wav) == record['wavSha256'], f'WAV hash changed: {stem}')
    samples, rate = sf.read(raw, dtype='float32')
    require(measure(samples, rate) == record['rawMeasurements'], 'Raw waveform measurements changed')
    start, end, _ = activity(samples, rate)
    first = max(0, start - round(0.06 * rate))
    last = min(len(samples), end + round(0.12 * rate))
    require(record['trimStartSamples'] == first and record['trimEndSamples'] == len(samples) - last,
            'Recorded trim differs from 5 ms energy boundaries')
    require(-6 <= record['gainDb'] <= 6, 'Gain exceeds ±6 dB')
    cleaned, cleaned_rate = sf.read(wav, dtype='float32')
    require(cleaned_rate == rate and len(cleaned) == last - first, 'Processed WAV shape changed')
    expected = samples[first:last] * 10 ** (record['gainDb'] / 20)
    require(bool(np.allclose(cleaned, expected, rtol=1e-6, atol=1e-7)), 'Processed WAV changed beyond recorded trim/gain')
    require(measure(cleaned, rate) == record['wavMeasurements'], 'Processed waveform measurements changed')
    check_audio(record['wavMeasurements'], item)
    measured = inspect(stage / 'voice' / item['filename'])
    check_audio(measured, item)
    require(all(record[k] == v for k, v in measured.items()), f"MP3 measurements changed: {item['text']}")
    return record


def process_wave(stage, item, samples, rate, record):
    np, sf, ffmpeg = audio_modules()
    samples = np.asarray(samples, dtype='float32')
    stem = item['filename'][:-4]
    raw, wav = stage / 'raw' / (stem + '.wav'), stage / 'wav' / (stem + '.wav')
    # Preserve the returned waveform, including silence, before any processing.
    sf.write(raw, samples, rate, subtype='FLOAT')
    record.update(rawSha256=sha(raw))
    record.update(rawMeasurements=measure(samples, rate))
    start, end, active_rms = activity(samples, rate)
    first, last = max(0, start - round(0.06 * rate)), min(len(samples), end + round(0.12 * rate))
    cropped = samples[first:last]
    target_gain = -21 - 20 * math.log10(active_rms)
    peak_gain = -2 - 20 * math.log10(float(np.max(np.abs(cropped))))
    gain_db = min(6, max(-6, target_gain), peak_gain)
    require(gain_db >= -6, 'Peak ceiling needs more than 6 dB attenuation; regenerate')
    record.update(trimStartSamples=first, trimEndSamples=len(samples) - last,
                  trimStartSeconds=round(first / rate, 6),
                  trimEndSeconds=round((len(samples) - last) / rate, 6))
    output = stage / 'voice' / item['filename']
    # MP3 can overshoot PCM peaks. Adjust gain only, keeping the same raw audio.
    for _ in range(3):
        cleaned = cropped * 10 ** (gain_db / 20)
        sf.write(wav, cleaned, rate, subtype='FLOAT')
        record.update(gainDb=gain_db, wavSha256=sha(wav), wavMeasurements=measure(cleaned, rate))
        result = subprocess.run([ffmpeg, '-hide_banner', '-nostdin', '-v', 'error', '-y',
                                 '-i', str(wav), '-map_metadata', '-1', '-ac', '1', '-ar', '24000',
                                 '-c:a', 'libmp3lame', '-b:a', '96k', str(output)], capture_output=True)
        require(result.returncode == 0, f'FFmpeg encode failed: {result.stderr.decode(errors="replace")}')
        info = inspect(output)
        record.update(info)
        if info['peakDbFS'] <= -2:
            break
        gain_db -= max(0.10, info['peakDbFS'] + 2 + 0.05)
        require(gain_db >= -6, 'MP3 peak ceiling needs more than 6 dB attenuation; regenerate')
    check_audio(info, item)


def environment():
    packages = {}
    for name in ('qwen-tts', 'torch', 'transformers', 'accelerate', 'numpy', 'soundfile', 'imageio-ffmpeg'):
        try:
            packages[name] = importlib.metadata.version(name)
        except importlib.metadata.PackageNotFoundError:
            packages[name] = None
    return {'python': sys.version, 'platform': platform.platform(), 'machine': platform.machine(),
            'processor': platform.processor(), 'packages': packages,
            'scriptSha256': sha(Path(__file__)),
            'reproducibility': 'Seeds reproduce a recorded batch/attempt in the same CPU/library environment; no cross-platform bit-identity claim.'}


def collect_records(stage, snapshot):
    by_name = {x['filename']: x for x in snapshot['targets']}
    expected = {n for batch in snapshot['batches'] for n in batch['filenames']}
    require({p.name for p in (stage / 'voice').iterdir()} == expected, 'Staged MP3 set differs from batch plan')
    stems = {name[:-4] for name in expected}
    require({p.name for p in (stage / 'records').iterdir()} == stems, 'Staged record set differs from batch plan')
    for folder in ('raw', 'wav'):
        require({p.name for p in (stage / folder).iterdir()} == {s + '.wav' for s in stems}, f'Unexpected {folder} set')
    records = []
    for batch in snapshot['batches']:
        for name in batch['filenames']:
            require({p.name for p in record_path(stage, name).parent.iterdir()} == {'record.json'}, 'Unexpected record sidecar files')
            records.append(verify_record(stage, snapshot, batch, by_name[name]))
    return records


def make_report(stage, snapshot, records):
    versions = records[0]['environment']['packages']
    return {
        'schemaVersion': 1, 'scope': snapshot['scope'], 'status': 'validated',
        'createdAt': snapshot['createdAt'], 'completedAt': max(r['completedAt'] for r in records),
        'snapshotSha256': sha(stage / 'snapshot.json'), 'runId': snapshot['runId'],
        'engine': f"qwen-tts {versions['qwen-tts']} / torch {versions['torch']} CPU",
        'model': MODEL_ID, 'modelRevision': REVISION, 'modelSha256': WEIGHTS['model.safetensors'],
        'tokenizerSha256': WEIGHTS['speech_tokenizer/model.safetensors'],
        'modelFiles': snapshot['model']['fileHashes'], 'license': 'Apache-2.0',
        'voice': 'Serena', 'language': 'Chinese', 'style': STYLE,
        'sourceHashes': snapshot['sourceHashes'], 'originalHashes': snapshot['originalHashes'],
        'originalReportHashes': snapshot['originalReportHashes'],
        'configuration': snapshot['configuration'], 'synthesisOverrides': SYNTHESIS_OVERRIDES,
        'processing': PROCESSING,
        'environment': records[0]['environment'],
        'standalonePronunciations': [{'char': x['text'], 'pinyin': x['targetPinyin'],
                                      'status': 'target only; not acoustically verified'}
                                     for x in snapshot['targets'] if x['kind'] == 'character'],
        'sourceTextCounts': {'character': 60, 'word': 116, 'meaning': 60, 'story': 180, 'prompt': 3},
        'requested': len(records), 'generated': len(records), 'failed': 0,
        'retainedOriginals': [], 'humanListeningPerformed': False,
        'acousticToneVerificationPerformed': False, 'records': records,
    }


def generate(args, targets, sources, model):
    snapshot = prepare_stage(args, targets, sources, model)
    require(not (args.stage / 'install-state.json').exists(), 'Stage has an installation history; use validate/install/rollback or a new stage')
    by_name = {x['filename']: x for x in targets}
    pending = []
    for batch, tracked_names in execution_jobs(snapshot):
        todo, old = [], []
        for name in tracked_names:
            path = record_path(args.stage, name)
            record = read_json(path) if path.exists() else None
            if record is None:
                index = batch['filenames'].index(name)
                record = {**by_name[name], 'status': 'pending', 'createdAt': now(),
                          'originalSha256': snapshot['originalHashes'][name],
                          'parameters': parameters(snapshot, batch, 0, index)}
                write_json(path, record)
            if record['status'] == 'complete':
                try:
                    verify_record(args.stage, snapshot, batch, by_name[name])
                    continue
                except (ValueError, OSError, KeyError, RuntimeError) as exc:
                    record['status'], record['error'] = 'rejected', str(exc)
                    write_json(path, record)
            todo.append(name)
            old.append(record)
        if todo:
            # An interrupted attempt is replayed with its seed. A rejected one
            # advances deterministically; full batch membership stays unchanged.
            attempt = max((r['parameters']['attempt'] + (r['status'] in ('failed', 'rejected')) for r in old), default=0)
            pending.append((batch, todo, attempt))
    if pending:
        for key in ('HF_HUB_OFFLINE', 'TRANSFORMERS_OFFLINE', 'HF_DATASETS_OFFLINE', 'HF_HUB_DISABLE_TELEMETRY'):
            os.environ[key] = '1'
        os.environ['OMP_NUM_THREADS'] = os.environ['MKL_NUM_THREADS'] = str(args.threads)
        import torch
        from qwen_tts import Qwen3TTSModel
        np, _, _ = audio_modules()
        torch.set_num_threads(args.threads)
        torch.set_num_interop_threads(1)
        torch.use_deterministic_algorithms(True)
        runtime = environment()
        print(f'Loading local {MODEL_ID}, CPU/{args.dtype}, {args.threads} threads', flush=True)
        tts = Qwen3TTSModel.from_pretrained(str(args.model), device_map='cpu',
                                          dtype=getattr(torch, args.dtype), attn_implementation='sdpa',
                                          local_files_only=True)
        tts.model.eval()
        for batch, todo, attempt in pending:
            items = [by_name[n] for n in batch['filenames']]
            records = {}
            for index, item in enumerate(items):
                if item['filename'] in todo:
                    record = {**item, 'status': 'running', 'startedAt': now(), 'environment': runtime,
                              'originalSha256': snapshot['originalHashes'][item['filename']],
                              'parameters': parameters(snapshot, batch, attempt, index)}
                    records[item['filename']] = record
                    write_json(record_path(args.stage, item['filename']), record)
            seed = records[todo[0]]['parameters']['seed']
            random.seed(seed)
            np.random.seed(seed)
            torch.manual_seed(seed)
            print(f"{batch['id']} attempt={attempt} seed={seed}: {[x['text'] for x in items]}", flush=True)
            try:
                with torch.inference_mode():
                    wavs, rate = tts.generate_custom_voice(text=[x['inputText'] for x in items],
                                                          instruct=[x['instruct'] for x in items], **GENERATION)
                require(len(wavs) == len(items), 'Qwen returned an unexpected batch size')
            except Exception as exc:
                for name, record in records.items():
                    record.update(status='failed', error=str(exc), failedAt=now())
                    write_json(record_path(args.stage, name), record)
                raise
            for item, samples in zip(items, wavs):
                name = item['filename']
                if name not in records:
                    continue
                record = records[name]
                try:
                    process_wave(args.stage, item, samples, rate, record)
                    record.update(status='complete', completedAt=now())
                    print(f"  PASS {item['text']}: {record['duration']}s", flush=True)
                except Exception as exc:
                    record.update(status='rejected', error=str(exc), failedAt=now())
                    print(f"  REJECT {item['text']}: {exc}", flush=True)
                write_json(record_path(args.stage, name), record)
    records = collect_records(args.stage, snapshot)
    report = make_report(args.stage, snapshot, records)
    report_name = 'report.json' if args.mode == 'generate' else 'probe-report.json'
    write_json(args.stage / report_name, report)
    print(f"STAGED {len(records)}/{len(records)}; assets unchanged; report: {args.stage / report_name}", flush=True)


def validate(args):
    snapshot = load_snapshot(args)
    require(snapshot['backupStatus'] == 'ready' and snapshot['scope'] == 'generate', 'Install/validate requires a complete generation stage, not a probe')
    targets, sources = curriculum(args.assets)
    require(snapshot['targets'] == targets and snapshot['sourceHashes'] == sources, 'Source JSON/text hashes changed')
    require(snapshot['model'] == check_model(args.model), 'Model differs from the generation snapshot')
    require(snapshot['batches'] == batches_for(targets, 'generate', snapshot['configuration']), 'Batch plan changed')
    require(sum(len(b['filenames']) for b in snapshot['batches']) == 419, 'Batch plan must cover 419 texts')
    verify_backup(args.assets, args.stage, snapshot)
    records = collect_records(args.stage, snapshot)
    require(len(records) == 419 and {r['filename'] for r in records} == {x['filename'] for x in targets}, 'Expected exactly 419 records')
    report = make_report(args.stage, snapshot, records)
    require(read_json(args.stage / 'report.json') == report, 'Success report differs from validated records/snapshot')
    print('PASS: 419 exact texts/records, pinned model/source hashes, original backups and full MP3 decodes', flush=True)
    return snapshot, report


def rollback(args):
    snapshot = load_snapshot(args)
    require(snapshot['backupStatus'] == 'ready', 'Original backup is incomplete')
    verify_backup(args.assets, args.stage, snapshot)
    state = read_json(args.stage / 'install-state.json')
    require(state['runId'] == snapshot['runId'] and state['snapshotSha256'] == sha(args.stage / 'snapshot.json'), 'Installation state belongs to another snapshot')
    require(set(state['outputHashes']) == set(snapshot['originalHashes']) and set(state['reportHashes']) == set(REPORTS), 'Installation rollback set changed')
    allowed = set(snapshot['originalHashes'])
    require({p.name for p in (args.assets / 'voice').glob('*.mp3')} <= allowed, 'Unexpected current asset files; refusing rollback')
    # Preflight everything before restoring; do not overwrite another later edit.
    for target, _, original in original_paths(args.assets, args.stage, snapshot):
        outputs = state['outputHashes'] if target.suffix == '.mp3' else state['reportHashes']
        require(file_hash(target) in (None, original, outputs[target.name]), f'Current file changed after this run: {target}')
    for target, backup, original in original_paths(args.assets, args.stage, snapshot):
        if original is None:
            target.unlink(missing_ok=True)
            target.with_name(f'.{target.name}.qwen3-{snapshot["runId"]}.tmp').unlink(missing_ok=True)
        else:
            atomic_copy(backup, target, snapshot['runId'])
    check_current_originals(args.assets, args.stage, snapshot)
    state.update(status='rolled-back', rolledBackAt=now())
    write_json(args.stage / 'install-state.json', state)
    print('ROLLED BACK: all 419 original states and both original reports restored', flush=True)


def install(args):
    snapshot, report = validate(args)
    check_current_originals(args.assets, args.stage, snapshot)
    payloads = {}
    for group, name, count in (('curriculum', 'report.json', 357), ('prompts', 'prompts-report.json', 62)):
        records = [r for r in report['records'] if r['group'] == group]
        require(len(records) == count, f'Unexpected report split: {name}')
        payload = {**report, 'scope': group, 'status': 'installed', 'installedAt': now(),
                   'requested': count, 'generated': count, 'installed': count, 'records': records,
                   'originalHashes': {r['filename']: r['originalSha256'] for r in records}}
        payloads[name] = args.stage / 'reports' / name
        write_json(payloads[name], payload)
    state = {'runId': snapshot['runId'], 'snapshotSha256': sha(args.stage / 'snapshot.json'),
             'status': 'installing', 'startedAt': now(),
             'outputHashes': {r['filename']: r['sha256'] for r in report['records']},
             'reportHashes': {name: sha(path) for name, path in payloads.items()}}
    write_json(args.stage / 'install-state.json', state)
    try:
        for record in report['records']:
            name = record['filename']
            atomic_copy(args.stage / 'voice' / name, args.assets / 'voice' / name, snapshot['runId'])
        for name, path in payloads.items():
            atomic_copy(path, REPORT_DIR / name, snapshot['runId'])
        for name, digest in state['outputHashes'].items():
            require(sha(args.assets / 'voice' / name) == digest, f'Installed asset hash mismatch: {name}')
        for name, digest in state['reportHashes'].items():
            require(sha(REPORT_DIR / name) == digest, f'Installed report hash mismatch: {name}')
    except BaseException:
        state.update(status='failed', failedAt=now())
        write_json(args.stage / 'install-state.json', state)
        rollback(args)
        raise
    state.update(status='installed', installedAt=now())
    write_json(args.stage / 'install-state.json', state)
    print('INSTALLED 419/419; reports updated as 357 + 62; backups retained at ' + str(args.stage / 'current'), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--mode', choices=('probe', 'generate', 'validate', 'install', 'rollback'), required=True)
    parser.add_argument('--model', type=Path, required=True)
    parser.add_argument('--assets', type=Path, required=True)
    parser.add_argument('--stage', type=Path, required=True)
    parser.add_argument('--batch-size', type=int, default=4)
    parser.add_argument('--threads', type=int, default=8)
    parser.add_argument('--dtype', choices=('bfloat16', 'float32'), default='bfloat16')
    parser.add_argument('--seed', type=int, default=20261212)
    args = parser.parse_args()
    require(sys.version_info[:2] == (3, 13), 'Use Python 3.13')
    require(args.batch_size > 0 and args.threads > 0, 'Batch size and threads must be positive')
    args.model, args.assets, args.stage = (p.resolve() for p in (args.model, args.assets, args.stage))
    require(not args.stage.is_relative_to(REPO) and not REPO.is_relative_to(args.stage), '--stage must be outside the repository')
    for path in (args.model, args.assets):
        require(not args.stage.is_relative_to(path) and not path.is_relative_to(args.stage), '--stage must be separate from model and assets')
    if args.mode == 'rollback':
        rollback(args)
    elif args.mode == 'validate':
        validate(args)
    elif args.mode == 'install':
        install(args)
    else:
        targets, sources = curriculum(args.assets)
        generate(args, targets, sources, check_model(args.model))


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, KeyError, RuntimeError) as exc:
        print(f'ERROR: {exc}', file=sys.stderr, flush=True)
        raise SystemExit(1)
