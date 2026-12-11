"""Download only public pinned Kokoro model files; never reads or uploads curriculum."""
import argparse
import concurrent.futures
import hashlib
import json
import pathlib
import time
import urllib.parse
import urllib.request

REVISION = '1355334be009ccce397060ee639a874137a128fa'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('destination', type=pathlib.Path)
parser.add_argument('--host', default='https://huggingface.co', choices=['https://huggingface.co', 'https://hf-mirror.com'])
args = parser.parse_args()
root = args.destination.resolve()
repo = pathlib.Path(__file__).resolve().parents[3]
assert not root.is_relative_to(repo), 'Download model outside repository'
manifest = json.loads(pathlib.Path(__file__).with_name('model-files.json').read_text())


def fetch(item):
    name, expected = item
    path = root / name
    path.parent.mkdir(parents=True, exist_ok=True)

    def valid():
        return (path.exists() and path.stat().st_size == expected['bytes']
                and hashlib.sha256(path.read_bytes()).hexdigest() == expected['sha256'])

    if valid():
        return
    url = f'{args.host}/csukuangfj/kokoro-int8-multi-lang-v1_1/resolve/{REVISION}/{urllib.parse.quote(name)}'
    for attempt in range(5):
        try:
            with urllib.request.urlopen(url, timeout=120) as response, path.open('wb') as output:
                while chunk := response.read(1024 * 1024):
                    output.write(chunk)
            assert valid(), f'Integrity mismatch: {name}'
            print(name, flush=True)
            return
        except Exception:
            if attempt == 4:
                raise
            time.sleep(2)


with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
    list(pool.map(fetch, manifest.items()))
print(f'Verified {len(manifest)} pinned public model files')
