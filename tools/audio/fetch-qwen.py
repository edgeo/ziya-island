"""Fetch the pinned Qwen3 TTS snapshot using only the Python standard library."""

import argparse
import concurrent.futures
import hashlib
import http.client
import json
import os
from pathlib import Path, PurePosixPath
import ssl
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass


REPO = "Qwen/Qwen3-TTS-12Hz-1.7B-CustomVoice"
REVISION = "0c0e3051f131929182e2c023b9537f8b1c68adfe"
CHUNK_SIZE = 64 * 1024 * 1024
BUFFER_SIZE = 1024 * 1024
MAX_ATTEMPTS = 3
PINNED_WEIGHTS = {
    "model.safetensors": (
        3833402552,
        "38b1d5971bdbd982b561cccec982669a53b0537c3cf5e9bd4778ed07bb2f5137",
    ),
    "speech_tokenizer/model.safetensors": (
        682293092,
        "836b7b357f5ea43e889936a3709af68dfe3751881acefe4ecf0dbd30ba571258",
    ),
}
REQUIRED_FILES = {
    *PINNED_WEIGHTS,
    "README.md",
    "config.json",
    "generation_config.json",
    "merges.txt",
    "preprocessor_config.json",
    "tokenizer_config.json",
    "vocab.json",
    "speech_tokenizer/config.json",
    "speech_tokenizer/configuration.json",
    "speech_tokenizer/preprocessor_config.json",
}
TRANSIENT_HTTP_CODES = {408, 425, 429, 500, 502, 503, 504}


class DownloadError(Exception):
    pass


@dataclass(frozen=True)
class ModelFile:
    name: str
    size: int
    sha256: str | None
    blob_id: str | None


def network_retry(label, action, stop=None):
    """At most three attempts; never retry integrity or local filesystem errors."""
    for attempt in range(1, MAX_ATTEMPTS + 1):
        if stop is not None and stop.is_set():
            raise DownloadError("Download cancelled")
        try:
            return action()
        except urllib.error.HTTPError as error:
            code = error.code
            error.close()
            reason = f"HTTP {code}"
            if code not in TRANSIENT_HTTP_CODES:
                raise DownloadError(f"{label}: {reason}") from None
        except urllib.error.URLError as error:
            if isinstance(error.reason, ssl.SSLCertVerificationError):
                raise DownloadError(f"{label}: TLS certificate verification failed") from None
            reason = "network error"
        except (TimeoutError, ConnectionError, http.client.IncompleteRead) as error:
            reason = type(error).__name__
        if attempt == MAX_ATTEMPTS:
            raise DownloadError(f"{label}: {reason} after {MAX_ATTEMPTS} attempts") from None
        print(f"Retry {attempt}/{MAX_ATTEMPTS - 1}: {label} ({reason})", flush=True)
        time.sleep(attempt)


def request(url, **headers):
    return urllib.request.Request(
        url,
        headers={
            "User-Agent": "ziya-island-pinned-qwen-downloader/1",
            "Accept-Encoding": "identity",
            **headers,
        },
    )


def load_files(opener, host):
    url = f"{host}/api/models/{REPO}/revision/{REVISION}?blobs=true"

    def fetch():
        with opener.open(request(url, Accept="application/json"), timeout=120) as response:
            if response.status != 200:
                raise DownloadError("Model metadata: expected HTTP 200")
            return json.load(response)

    metadata = network_retry("Model metadata", fetch)
    if metadata["sha"] != REVISION:
        raise DownloadError("Model metadata does not match the pinned revision")
    siblings = {entry["rfilename"]: entry for entry in metadata["siblings"]}
    missing = REQUIRED_FILES - siblings.keys()
    if missing:
        raise DownloadError(f"Pinned snapshot is missing: {', '.join(sorted(missing))}")

    files = []
    for name in sorted(REQUIRED_FILES):
        entry = siblings[name]
        size = entry["size"]
        lfs = entry.get("lfs") or {}
        sha256 = lfs.get("sha256")
        blob_id = entry.get("blobId")
        if name in PINNED_WEIGHTS:
            expected_size, expected_sha256 = PINNED_WEIGHTS[name]
            if (size, sha256) != (expected_size, expected_sha256):
                raise DownloadError(f"{name}: metadata differs from the pinned size/SHA256")
        if not isinstance(size, int) or size < 0 or not (sha256 or blob_id):
            raise DownloadError(f"{name}: metadata is missing its size or hash")
        files.append(ModelFile(name, size, sha256, blob_id))
    return files


def verified_hash(path, item):
    if not path.is_file() or path.stat().st_size != item.size:
        return None
    sha256 = hashlib.sha256()
    # HF's blobId hashes a Git blob, including its header; LFS uses payload SHA256.
    git_hash = None if item.sha256 else hashlib.sha1(f"blob {item.size}\0".encode())
    with path.open("rb") as source:
        while block := source.read(BUFFER_SIZE):
            sha256.update(block)
            if git_hash is not None:
                git_hash.update(block)
    digest = sha256.hexdigest()
    if item.sha256:
        return digest if digest == item.sha256 else None
    return digest if git_hash.hexdigest() == item.blob_id else None


def write_response(response, target, expected_size, stop=None):
    content_length = response.headers.get("Content-Length")
    if content_length is not None and int(content_length) != expected_size:
        raise DownloadError("Response Content-Length does not match the requested size")
    remaining = expected_size
    with target.open("wb") as destination:
        while remaining:
            if stop is not None and stop.is_set():
                raise DownloadError("Download cancelled")
            block = response.read(min(BUFFER_SIZE, remaining))
            if not block:
                raise http.client.IncompleteRead(b"", remaining)
            destination.write(block)
            remaining -= len(block)
        if response.read(1):
            raise DownloadError("Response body exceeds the requested size")


def download_small(opener, url, path, item):
    temporary = path.with_name(path.name + ".part")

    def fetch():
        with opener.open(request(url), timeout=120) as response:
            if response.status != 200:
                raise DownloadError(f"{item.name}: expected HTTP 200")
            write_response(response, temporary, item.size)

    network_retry(item.name, fetch)
    digest = verified_hash(temporary, item)
    if digest is None:
        raise DownloadError(f"{item.name}: downloaded file failed size/hash verification")
    temporary.replace(path)
    return digest


def download_chunk(opener, url, item, start, end, part, stop):
    # Distinct resolver URLs prevent HF/CDN caches from reusing another Range.
    chunk_url = url + "&" + urllib.parse.urlencode({"start": start, "end": end})
    temporary = part.with_name(part.name + ".tmp")

    def fetch():
        with opener.open(
            request(chunk_url, Range=f"bytes={start}-{end}"), timeout=30
        ) as response:
            expected_range = f"bytes {start}-{end}/{item.size}"
            if response.status != 206 or response.headers.get("Content-Range", "").strip() != expected_range:
                raise DownloadError(f"{item.name}: server did not honor Range {start}-{end}")
            write_response(response, temporary, end - start + 1, stop)

    network_retry(f"{item.name} [{start}-{end}]", fetch, stop)
    temporary.replace(part)


def download_large(opener, url, path, item, output, workers):
    parts_root = output / ".output-parts" / REVISION / item.name
    parts_root.mkdir(parents=True, exist_ok=True)
    parts = []
    pending = []
    for start in range(0, item.size, CHUNK_SIZE):
        end = min(start + CHUNK_SIZE, item.size) - 1
        part = parts_root / f"{start:012d}-{end:012d}.part"
        parts.append(part)
        if not part.is_file() or part.stat().st_size != end - start + 1:
            pending.append((start, end, part))
    complete = len(parts) - len(pending)
    print(f"  {complete}/{len(parts)} chunks reused", flush=True)
    stop = threading.Event()
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        futures = [
            executor.submit(download_chunk, opener, url, item, start, end, part, stop)
            for start, end, part in pending
        ]
        try:
            for future in concurrent.futures.as_completed(futures):
                future.result()
                complete += 1
                if complete % 8 == 0 or complete == len(parts):
                    print(f"  {complete}/{len(parts)} chunks ready", flush=True)
        except BaseException:
            stop.set()
            for future in futures:
                future.cancel()
            raise

    temporary = path.with_name(path.name + ".part")
    sha256 = hashlib.sha256()
    written = 0
    with temporary.open("wb") as destination:
        for part in parts:
            with part.open("rb") as source:
                while block := source.read(BUFFER_SIZE):
                    destination.write(block)
                    sha256.update(block)
                    written += len(block)
    digest = sha256.hexdigest()
    if written != item.size or digest != item.sha256:
        raise DownloadError(
            f"{item.name}: assembled file failed size/SHA256 verification; "
            f"remove its .output-parts/{REVISION}/{item.name} directory before retrying"
        )
    temporary.replace(path)
    for part in parts:
        part.unlink()
    return digest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=Path, help="Directory for the downloaded model")
    parser.add_argument("--host", default="https://huggingface.co", help="HF API/resolve host")
    parser.add_argument("--workers", default=8, type=int, help="Parallel 64 MiB chunk downloads (default: 8)")
    args = parser.parse_args()
    if args.workers < 1:
        parser.error("--workers must be positive")
    host = urllib.parse.urlsplit(args.host)
    if host.scheme not in {"http", "https"} or not host.hostname or host.username is not None or host.password is not None or host.query or host.fragment:
        parser.error("--host must be an HTTP(S) URL without credentials, query or fragment")

    proxy = os.environ.get("HTTPS_PROXY") or os.environ.get("https_proxy")
    opener = urllib.request.build_opener(
        urllib.request.ProxyHandler({"https": proxy, "http": proxy} if proxy else {})
    )
    files = load_files(opener, args.host.rstrip("/"))
    output = args.output.expanduser().resolve()
    output.mkdir(parents=True, exist_ok=True)
    manifest = {"repo": REPO, "revision": REVISION, "files": {}}
    for index, item in enumerate(files, 1):
        path = output.joinpath(*PurePosixPath(item.name).parts)
        path.parent.mkdir(parents=True, exist_ok=True)
        digest = verified_hash(path, item)
        print(f"[{index}/{len(files)}] {item.name}: {'verified, skipped' if digest else 'downloading'}", flush=True)
        if digest is None:
            url = f"{args.host.rstrip('/')}/{REPO}/resolve/{REVISION}/{urllib.parse.quote(item.name, safe='/')}?download=true"
            if item.size > CHUNK_SIZE:
                digest = download_large(opener, url, path, item, output, args.workers)
            else:
                digest = download_small(opener, url, path, item)
        manifest["files"][item.name] = {"sha256": digest, "bytes": item.size}

    manifest_path = output / "model-files.json"
    temporary = manifest_path.with_name(manifest_path.name + ".part")
    temporary.write_text(json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    temporary.replace(manifest_path)
    print(f"Verified {len(files)} files for {REPO}@{REVISION}", flush=True)


if __name__ == "__main__":
    try:
        main()
    except DownloadError as error:
        print(f"Error: {error}", file=sys.stderr)
        sys.exit(1)
    except (OSError, ValueError, KeyError, TypeError, http.client.HTTPException) as error:
        # Exception strings may contain proxy credentials or signed redirect URLs.
        print(f"Error: {type(error).__name__}; check configuration, metadata and local storage", file=sys.stderr)
        sys.exit(1)
    except KeyboardInterrupt:
        print("Interrupted; completed chunks are available for the next run", file=sys.stderr)
        sys.exit(130)
