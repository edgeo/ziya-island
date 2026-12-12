"""Offline Kokoro audio for the 60 character meanings plus 4 fixed prompts. See README.md."""
import argparse
import concurrent.futures
import json
import pathlib
import shutil
import sys
import time

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))

import mandarin

REPO = pathlib.Path(__file__).resolve().parents[2]
FIXED = ['看图，选汉字。', '没关系，再试一次。']


def texts(assets):
    chars = json.loads((assets / 'characters.json').read_text(encoding='utf-8'))
    assert len(chars) == 60
    return [x['meaning'] for x in chars] + FIXED


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--assets', type=pathlib.Path, default=REPO / 'app/src/main/assets')
    parser.add_argument('--model', type=pathlib.Path, required=True)
    parser.add_argument('--stage', type=pathlib.Path, required=True)
    args = parser.parse_args()
    assets, model, stage = (p.resolve() for p in (args.assets, args.model, args.stage))
    assert not stage.is_relative_to(REPO), 'Stage must be outside repository'
    chosen = texts(assets)
    names = [mandarin.filename(t) for t in chosen]
    assert len(set(names)) == len(names), 'Duplicate text in prompt list'
    voice = assets / 'voice'
    clash = sorted(set(names) & {p.name for p in voice.glob('*.mp3')})
    if clash:
        print('STOP: %d filename(s) already exist in assets/voice: %s' % (len(clash), ', '.join(clash)), flush=True)
        return 1

    started = time.perf_counter()
    for folder in ['voice', 'wav']:
        (stage / folder).mkdir(parents=True, exist_ok=True)
    records, failures = [], []
    with concurrent.futures.ProcessPoolExecutor(max_workers=2, initializer=mandarin.init_worker, initargs=(str(model),)) as pool:
        try:
            for record in pool.map(mandarin.generate_one, [(text, str(stage)) for text in chosen]):
                records.append(record)
                print(f"{len(records)}/{len(chosen)} {record['filename']} {record['duration']}s", flush=True)
        except Exception as exc:
            print('BATCH FAILED, retrying remaining items one by one: %r' % (exc,), flush=True)
        done = {r['text'] for r in records}
        for text in chosen:
            if text in done:
                continue
            try:
                records.append(pool.submit(mandarin.generate_one, (text, str(stage))).result())
            except Exception as exc:
                failures.append({'text': text, 'filename': mandarin.filename(text), 'reason': repr(exc)})

    # Re-measure every staged file before touching assets.
    verified = []
    for record in records:
        try:
            measured = mandarin.inspect(stage / 'voice' / record['filename'])
            assert measured == {k: record[k] for k in measured}
            verified.append(record)
        except Exception as exc:
            failures.append({'text': record['text'], 'filename': record['filename'], 'reason': repr(exc)})

    for record in verified:
        target = voice / record['filename']
        assert not target.exists(), target
        shutil.copy2(stage / 'voice' / record['filename'], target)

    report = {'engine': 'sherpa-onnx 1.12.40 CPU', 'voice': 'zf_001',
              'requested': len(chosen), 'installed': len(verified), 'failed': len(failures),
              'seconds': round(time.perf_counter() - started, 2),
              'records': [{'text': r['text'], 'filename': r['filename'],
                           'duration': r['duration'], 'sha256': r['sha256']} for r in verified],
              'failures': failures}
    out = REPO / 'tools/audio/prompts-report.json'
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(f"installed {len(verified)}/{len(chosen)}, failed {len(failures)}, {report['seconds']}s, report {out}", flush=True)
    return 1 if failures else 0


if __name__ == '__main__':
    raise SystemExit(main())
