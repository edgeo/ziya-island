#!/usr/bin/env node
// Node 24, standard library only. Set NODE_USE_ENV_PROXY=1 for environment proxies.
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { main as contentMain, unzip } from './content.mjs';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const ASSETS = path.join(ROOT, 'app/src/main/assets');
const REPO = 'edgeo/ziya-island';
const BRANCH = 'content-dist';
const API = `https://api.github.com/repos/${REPO}`;
const RAW = `https://raw.githubusercontent.com/${REPO}`;
const MAX_ARCHIVE = 128 * 1024 * 1024;
const MAX_JSON = 16 * 1024 * 1024;
const sha = bytes => createHash('sha256').update(bytes).digest('hex');
const blobSha = bytes => createHash('sha1').update(`blob ${bytes.length}\0`).update(bytes).digest('hex');
const jsonBytes = value => Buffer.from(JSON.stringify(value) + '\n');
function check(ok, message) { if (!ok) throw new Error(message); }
function parse(bytes) {
  try { return JSON.parse(bytes.toString('utf8').replace(/^\uFEFF/, '')); }
  catch { throw new Error('Invalid content or GitHub JSON'); }
}
function manifest(m) {
  check(m && m.schemaVersion === 1 && Number.isSafeInteger(m.version) && m.version > 0 &&
    m.archive === `content-${m.version}.zip` && Number.isSafeInteger(m.size) && m.size > 0 &&
    m.size <= MAX_ARCHIVE && /^[0-9a-f]{64}$/.test(m.sha256), 'Invalid content manifest');
  return m;
}
function appendOnly(old, next) {
  check(old.length <= next.length && old.every((entry, i) => entry.char === next[i].char),
    'Append-only violation: removed/reordered characters');
}
async function save(dir, m, archive) {
  manifest(m);
  check(archive.length === m.size && sha(archive) === m.sha256, 'Archive SHA-256/size mismatch');
  await fs.mkdir(dir, { recursive: true });
  await fs.writeFile(path.join(dir, m.archive), archive);
  await fs.writeFile(path.join(dir, 'manifest.json'), jsonBytes(m));
}
async function local(dir) {
  const m = manifest(parse(await fs.readFile(path.join(dir, 'manifest.json'))));
  const archive = await fs.readFile(path.join(dir, m.archive));
  check(archive.length === m.size && sha(archive) === m.sha256, 'Archive SHA-256/size mismatch');
  await contentMain(['verify', '--dir', dir]);
  const files = unzip(archive);
  return { dir, m, archive, files, chars: parse(files.get('characters.json')) };
}

export async function main(argv, { fetch: requestFetch = globalThis.fetch } = {}) {
  const [command, ...args] = argv, opts = {};
  const option = { fetch: 'out', build: 'out', publish: 'dir' }[command];
  check(option && args.length === 2 && args[0] === `--${option}` && args[1] && !args[1].startsWith('--'),
    'Usage: github.mjs fetch --out <dir> | build --out <dir> | publish --dir <dir>');
  opts[option] = path.resolve(args[1]);

  async function request(url, { method = 'GET', body, token, missing = false, limit = MAX_JSON } = {}) {
    const headers = { 'User-Agent': 'ziya-island-content' };
    if (url.startsWith(API)) {
      headers.Accept = 'application/vnd.github+json';
      headers['X-GitHub-Api-Version'] = '2022-11-28';
      if (token) headers.Authorization = `Bearer ${token}`;
    }
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    let response;
    try {
      response = await requestFetch(url, { method, headers, redirect: 'error',
        signal: AbortSignal.timeout(60000), ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    } catch { throw new Error('GitHub request failed; details suppressed'); }
    if (missing && response.status === 404) { await response.body?.cancel(); return null; }
    if (![200, 201].includes(response.status)) {
      await response.body?.cancel();
      throw new Error(`GitHub HTTP ${response.status}; stopped without retry or force`);
    }
    const chunks = []; let size = 0;
    for await (const chunk of response.body) {
      size += chunk.length;
      check(size <= limit, 'GitHub response size limit exceeded');
      chunks.push(chunk);
    }
    return Buffer.concat(chunks);
  }
  async function api(route, options) {
    const bytes = await request(API + route, options);
    return bytes === null ? null : parse(bytes);
  }
  async function publicRepository() {
    const repo = await api('');
    check(repo.full_name === REPO && repo.private === false && repo.visibility === 'public',
      'Content distribution requires the fixed public repository edgeo/ziya-island');
  }
  async function ref(token) {
    return (await api(`/git/ref/heads/${BRANCH}`, { token, missing: true }))?.object.sha ?? null;
  }
  async function download(dir, revision = BRANCH, allowMissing = false) {
    const bytes = await request(`${RAW}/${revision}/android/manifest.json`, { missing: allowMissing });
    if (bytes === null) {
      await publicRepository();
      check(await ref() === null, 'Published content-dist branch has no readable manifest');
      return null;
    }
    const m = manifest(parse(bytes));
    const archive = await request(`${RAW}/${revision}/android/${m.archive}`, { limit: m.size });
    await save(dir, m, archive);
    return local(dir);
  }
  const temp = await fs.mkdtemp(path.join(os.tmpdir(), 'ziya-github-content-'));
  try {
    if (command === 'fetch') {
      const snapshot = await download(path.join(temp, 'base'));
      await save(opts.out, snapshot.m, snapshot.archive);
      console.log(`Fetched GitHub content version ${snapshot.m.version}`);
    } else if (command === 'build') {
      const { version } = parse(await fs.readFile(path.join(ROOT, 'content/version.json')));
      check(Number.isSafeInteger(version) && version > 0, 'Invalid content/version.json version');
      const base = await download(path.join(temp, 'base'), BRANCH, true);
      if (base) check(version >= base.m.version, 'Refusing version rollback');
      const files = base ? new Map(base.files) : new Map();
      async function overlay(source) {
        for (const name of ['characters.json', 'character-stories.json']) {
          files.set(name, await fs.readFile(path.join(source, name)));
        }
        for (const name of (await fs.readdir(path.join(source, 'story-icons'))).sort()) {
          check(/^[a-z][a-z0-9-]{0,62}\.png$/.test(name), 'Icons directory must contain only id.png files');
          files.set(`story-icons/${name}`, await fs.readFile(path.join(source, 'story-icons', name)));
        }
      }
      if (!base) await overlay(ASSETS);
      await overlay(path.join(ROOT, 'content'));
      appendOnly(parse(await fs.readFile(path.join(ASSETS, 'characters.json'))), parse(files.get('characters.json')));
      const stage = path.join(temp, 'stage');
      await fs.mkdir(path.join(stage, 'story-icons'), { recursive: true });
      for (const [name, bytes] of files) await fs.writeFile(path.join(stage, name), bytes);
      const out = path.join(temp, 'built');
      const baseArgs = base && version > base.m.version ? ['--base', base.dir] : [];
      await contentMain(['build', '--characters', path.join(stage, 'characters.json'),
        '--stories', path.join(stage, 'character-stories.json'), '--icons', path.join(stage, 'story-icons'),
        '--version', String(version), '--out', out, ...baseArgs]);
      const snapshot = await local(out);
      if (base && version === base.m.version) {
        check(snapshot.m.sha256 === base.m.sha256 && snapshot.m.size === base.m.size,
          'Version already published with different content; increment content/version.json');
      }
      await save(opts.out, snapshot.m, snapshot.archive);
      console.log(`Built GitHub content version ${version}; retained all base story icons`);
    } else {
      const token = process.env.GH_TOKEN || process.env.GITHUB_TOKEN;
      check(token, 'Set GH_TOKEN or GITHUB_TOKEN in the process environment');
      const snapshot = await local(opts.dir);
      check(snapshot.archive.length <= 100 * 1024 * 1024, 'Archive exceeds the GitHub 100 MiB blob limit');
      appendOnly(parse(await fs.readFile(path.join(ASSETS, 'characters.json'))), snapshot.chars);
      await publicRepository();
      const head = await ref(token);
      let base = null, baseTree, entries = [];
      if (head) {
        baseTree = (await api(`/git/commits/${head}`, { token })).tree.sha;
        const root = await api(`/git/trees/${baseTree}`, { token });
        check(root.truncated === false, 'GitHub tree truncated');
        const android = root.tree.find(entry => entry.path === 'android');
        check(android?.type === 'tree', 'Existing content-dist branch has no android directory');
        const tree = await api(`/git/trees/${android.sha}`, { token });
        check(tree.truncated === false, 'GitHub tree truncated');
        entries = tree.tree;
        check(entries.some(entry => entry.path === 'manifest.json' && entry.type === 'blob'),
          'Existing content-dist branch has no manifest');
        base = await download(path.join(temp, 'base'), head);
        check(snapshot.m.version >= base.m.version, 'Refusing version rollback');
        if (snapshot.m.version === base.m.version) {
          check(snapshot.m.sha256 === base.m.sha256 && snapshot.m.size === base.m.size,
            'Version already published with different content');
          check(await ref(token) === head, 'Concurrent content-dist change; publish stopped');
          console.log('Already published identical GitHub snapshot; no writes');
          return;
        }
        await contentMain(['verify', '--dir', snapshot.dir, '--base', base.dir]);
        check([...base.files.keys()].filter(name => name.endsWith('.png')).every(name => snapshot.files.has(name)),
          'Published story icons must be retained');
      }
      const existing = entries.find(entry => entry.path === snapshot.m.archive);
      check(!existing || existing.type === 'blob' && existing.sha === blobSha(snapshot.archive),
        'Immutable archive already exists with different content');
      async function blob(bytes) {
        return (await api('/git/blobs', { method: 'POST', token,
          body: { content: bytes.toString('base64'), encoding: 'base64' } })).sha;
      }
      const archiveSha = existing ? existing.sha : await blob(snapshot.archive);
      const manifestSha = await blob(jsonBytes(snapshot.m));
      const tree = await api('/git/trees', { method: 'POST', token,
        body: { ...(baseTree ? { base_tree: baseTree } : {}), tree: [
          { path: `android/${snapshot.m.archive}`, mode: '100644', type: 'blob', sha: archiveSha },
          { path: 'android/manifest.json', mode: '100644', type: 'blob', sha: manifestSha },
        ] } });
      const commit = await api('/git/commits', { method: 'POST', token, body: {
        message: `Publish Android content v${snapshot.m.version}`, tree: tree.sha, parents: head ? [head] : [],
      } });
      check(await ref(token) === head, 'Concurrent content-dist change; publish stopped');
      if (head) {
        await api(`/git/refs/heads/${BRANCH}`, { method: 'PATCH', token, body: { sha: commit.sha, force: false } });
      } else {
        await api('/git/refs', { method: 'POST', token, body: { ref: `refs/heads/${BRANCH}`, sha: commit.sha } });
      }
      console.log(`Published GitHub content version ${snapshot.m.version}; archive and manifest committed together`);
    }
  } finally {
    await fs.rm(temp, { recursive: true, force: true });
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main(process.argv.slice(2)).catch(() => {
    console.error('GitHub content command failed. Check inputs, public repository, token permissions and concurrent changes. HTTP bodies and credentials suppressed.');
    process.exitCode = 1;
  });
}
