#!/usr/bin/env node
// Node standard library only. Never log configuration, HTTP bodies, or credentials.
import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash, createHmac } from 'node:crypto';
import { deflateRawSync, inflateRawSync, inflateSync } from 'node:zlib';
import https from 'node:https';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../..');
const ASSETS = path.join(ROOT, 'app/src/main/assets');
// Keep these identical to the Android app's archive/entry limits.
const MAX_ARCHIVE = 128 * 1024 * 1024;
const MAX_JSON = 16 * 1024 * 1024;
const MAX_PNG = 4 * 1024 * 1024;
const MAX_ENTRIES = 10002;
const MAX_DIMENSION = 2048;
const PNG_SIGNATURE = Buffer.from('89504e470d0a1a0a', 'hex');
const id = /^[a-z][a-z0-9-]{0,62}$/;
function check(ok, message) { if (!ok) throw new Error(message); }
const sha = b => createHash('sha256').update(b).digest('hex');
const canonical = v => JSON.stringify(v === null || typeof v !== 'object' ? v : Array.isArray(v) ? v.map(normalize) : normalize(v)) + '\n';
function normalize(v) { return v && typeof v === 'object' ? Array.isArray(v) ? v.map(normalize) : Object.fromEntries(Object.keys(v).sort().map(k => [k, normalize(v[k])])) : v; }
const json = b => JSON.parse(b.toString('utf8').replace(/^\uFEFF/, ''));
async function load(p) { return json(await fs.readFile(p)); }
function crc32(b) { let c = -1; for (const n of b) { c ^= n; for (let j = 0; j < 8; j++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1)); } return (c ^ -1) >>> 0; }
function validName(n) { return n === 'characters.json' || n === 'character-stories.json' || /^story-icons\/[a-z][a-z0-9-]{0,62}\.png$/.test(n); }
function validatePath(data) {
  check(typeof data === 'string' && data.length > 0 && data.length <= 2048, 'Invalid sketch path length');
  const tokenPattern = /[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][-+]?[0-9]+)?/g;
  const matches = [...data.matchAll(tokenPattern)]; check(matches.length > 0 && matches.length <= 512, 'Invalid sketch path tokens'); let end = 0;
  for (const m of matches) { check([...data.slice(end, m.index)].every(c => /[\s,]/.test(c)), 'Invalid sketch path syntax'); end = m.index + m[0].length; }
  check([...data.slice(end)].every(c => /\s/.test(c)), 'Invalid sketch path tail');
  const tokens = matches.map(m => m[0]); check(tokens[0] === 'M' || tokens[0] === 'm', 'Sketch path must start with M');
  let i = 0, commands = 0;
  while (i < tokens.length) {
    const command = tokens[i++]; check(/^[MmLlHhVvCcSsQqTtAaZz]$/.test(command) && ++commands <= 128, 'Invalid sketch command');
    const upper = command.toUpperCase(), arity = upper === 'Z' ? 0 : ['H', 'V'].includes(upper) ? 1 : ['M', 'L', 'T'].includes(upper) ? 2 : ['S', 'Q'].includes(upper) ? 4 : upper === 'C' ? 6 : 7;
    const start = i; while (i < tokens.length && !/^[A-Za-z]$/.test(tokens[i])) { const number = Number(tokens[i]); check(Number.isFinite(number) && Math.abs(number) <= 2048, 'Invalid sketch number'); if (upper === 'A') { const position = (i - start) % 7; if (position === 0 || position === 1) check(number >= 0, 'Invalid arc radius'); if (position === 3 || position === 4) check(tokens[i] === '0' || tokens[i] === '1', 'Invalid arc flag'); } i++; }
    check(arity === 0 ? i === start : i > start && (i - start) % arity === 0, 'Invalid sketch arguments');
  }
}
export function zip(files) {
  const locals = [], central = []; let offset = 0;
  for (const [name, data] of [...files].sort(([a], [b]) => a < b ? -1 : a > b ? 1 : 0)) {
    const n = Buffer.from(name), packed = deflateRawSync(data, { level: 9 }), crc = crc32(data);
    const h = Buffer.alloc(30); h.writeUInt32LE(0x04034b50); h.writeUInt16LE(20, 4); h.writeUInt16LE(0x800, 6); h.writeUInt16LE(8, 8); h.writeUInt16LE(33, 12); h.writeUInt32LE(crc, 14); h.writeUInt32LE(packed.length, 18); h.writeUInt32LE(data.length, 22); h.writeUInt16LE(n.length, 26);
    locals.push(h, n, packed);
    const c = Buffer.alloc(46); c.writeUInt32LE(0x02014b50); c.writeUInt16LE(20, 4); c.writeUInt16LE(20, 6); c.writeUInt16LE(0x800, 8); c.writeUInt16LE(8, 10); c.writeUInt16LE(33, 14); c.writeUInt32LE(crc, 16); c.writeUInt32LE(packed.length, 20); c.writeUInt32LE(data.length, 24); c.writeUInt16LE(n.length, 28); c.writeUInt32LE(offset, 42);
    central.push(c, n); offset += h.length + n.length + packed.length;
  }
  const cd = Buffer.concat(central), end = Buffer.alloc(22); end.writeUInt32LE(0x06054b50); end.writeUInt16LE(files.size, 8); end.writeUInt16LE(files.size, 10); end.writeUInt32LE(cd.length, 12); end.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, cd, end]);
}
export function unzip(b) {
  check(b.length >= 22 && b.length <= MAX_ARCHIVE, 'ZIP size invalid');
  const e = b.length - 22; check(b.readUInt32LE(e) === 0x06054b50 && b.readUInt16LE(e + 20) === 0 && b.readUInt32LE(e + 4) === 0, 'ZIP must be single-disk without comment');
  const count = b.readUInt16LE(e + 10); check(count === b.readUInt16LE(e + 8) && count <= MAX_ENTRIES, 'ZIP entry count invalid');
  let p = b.readUInt32LE(e + 16), total = 0; const start = p, files = new Map();
  check(p + b.readUInt32LE(e + 12) === e, 'ZIP directory invalid');
  for (let i = 0; i < count; i++) {
    check(p + 46 <= e && b.readUInt32LE(p) === 0x02014b50, 'ZIP directory entry invalid');
    const method = b.readUInt16LE(p + 10), flags = b.readUInt16LE(p + 8), crc = b.readUInt32LE(p + 16), size = b.readUInt32LE(p + 24), packed = b.readUInt32LE(p + 20), nl = b.readUInt16LE(p + 28), extra = b.readUInt16LE(p + 30), comment = b.readUInt16LE(p + 32), at = b.readUInt32LE(p + 42);
    check(p + 46 + nl + extra + comment <= e, 'ZIP name bounds invalid');
    const name = b.subarray(p + 46, p + 46 + nl).toString('utf8');
    check(validName(name) && !files.has(name) && (flags & ~0x808) === 0 && [0, 8].includes(method), 'ZIP name/method invalid');
    check(at + 30 <= start && b.readUInt32LE(at) === 0x04034b50 && b.readUInt16LE(at + 8) === method, 'ZIP local header invalid');
    const localName = b.readUInt16LE(at + 26), begin = at + 30 + localName + b.readUInt16LE(at + 28);
    check(b.subarray(at + 30, at + 30 + localName).toString('utf8') === name && begin + packed <= start, 'ZIP local bounds invalid');
    const limit = name.endsWith('.png') ? MAX_PNG : MAX_JSON;
    check(size <= limit, 'ZIP entry too large');
    total += size; check(total <= MAX_ARCHIVE, 'ZIP expanded size exceeded');
    const data = method === 8 ? inflateRawSync(b.subarray(begin, begin + packed), { maxOutputLength: limit }) : b.subarray(begin, begin + packed);
    check(data.length === size && crc32(data) === crc, 'ZIP CRC/size mismatch'); files.set(name, data); p += 46 + nl + extra + comment;
  }
  check(p === e && files.has('characters.json'), 'ZIP missing characters or invalid directory'); return files;
}
function entries(v) {
  check(Array.isArray(v) && v.length <= 10000, 'characters must be an array, max 10000'); const seen = new Set();
  for (const x of v) {
    check(x && typeof x.char === 'string' && /^\p{Script=Han}$/u.test(x.char) && !seen.has(x.char), 'Invalid/duplicate character'); seen.add(x.char);
    check(['pinyin', 'meaning', 'category'].every(k => typeof x[k] === 'string' && x[k].trim()) && Array.isArray(x.words) && x.words.length > 0 && x.words.every(w => typeof w === 'string' && w.trim()), 'Invalid Entry fields');
  } return v;
}
function appendOnly(old, next) { check(old.length <= next.length && old.every((v, i) => v.char === next[i].char), 'Append-only violation: removed/reordered remote characters'); }
function png(data) {
  check(data.length >= 8 && data.length <= MAX_PNG, 'Invalid PNG size');
  check(data.subarray(0, 8).equals(PNG_SIGNATURE), 'Invalid PNG signature');
  let p = 8, ihdr = false, idat = false, iend = false, width = 0, height = 0, bits = 0, color = 0;
  const compressed = [];
  while (p < data.length) {
    check(p + 12 <= data.length, 'PNG chunk truncated');
    const len = data.readUInt32BE(p);
    check(len <= data.length - p - 12, 'PNG chunk truncated');
    const type = data.toString('ascii', p + 4, p + 8);
    check(/^[A-Za-z]{4}$/.test(type), 'Invalid PNG chunk type');
    const body = data.subarray(p + 8, p + 8 + len);
    check(crc32(data.subarray(p + 4, p + 8 + len)) === data.readUInt32BE(p + 8 + len), 'PNG chunk CRC mismatch');
    if (!ihdr) check(type === 'IHDR' && len === 13, 'PNG must start with IHDR');
    else check(type !== 'IHDR', 'Duplicate PNG IHDR');
    if (type === 'IHDR') {
      width = body.readUInt32BE(0); height = body.readUInt32BE(4); bits = body[8]; color = body[9];
      check(width >= 1 && width <= MAX_DIMENSION && height >= 1 && height <= MAX_DIMENSION, 'Invalid PNG dimensions');
      check([1, 2, 4, 8, 16].includes(bits) && [0, 2, 3, 4, 6].includes(color), 'Invalid PNG format');
      check(body[10] === 0 && body[11] === 0 && body[12] <= 1, 'Invalid PNG compression/filter/interlace');
      ihdr = true;
    } else if (type === 'IDAT') {
      check(!iend, 'PNG data after IEND'); compressed.push(body); idat = true;
    } else if (type === 'IEND') {
      check(len === 0 && idat && !iend, 'Invalid PNG IEND'); iend = true;
    } else check(!iend, 'PNG data after IEND');
    p += 12 + len;
    if (iend) break;
  }
  check(ihdr && idat && iend && p === data.length, 'PNG truncated or incomplete');
  const channels = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[color];
  // Linear in pixels: 8 bytes/pixel plus Adam7 scanline/filter overhead.
  const bound = width * height * 8 + height * 8 + 32;
  const raw = inflateSync(Buffer.concat(compressed), { maxOutputLength: bound });
  check(raw.length >= Math.floor(width * height * channels * bits / 8), 'PNG pixel data truncated');
}
async function validate(files) {
  check(files.size <= MAX_ENTRIES, 'Too many package files');
  let total = 0;
  for (const [n, data] of files) {
    check(validName(n), 'Unexpected package file');
    check(data.length <= (n.endsWith('.png') ? MAX_PNG : MAX_JSON), 'Package entry too large');
    total += data.length; check(total <= MAX_ARCHIVE, 'Package expanded size exceeded');
  }
  const chars = entries(json(files.get('characters.json')));
  const scenes = new Set(await load(path.join(ASSETS, 'story-scenes.json'))); scenes.add('book');
  for (const [n, data] of files) if (n.endsWith('.png')) { png(data); scenes.add(n.slice(12, -4)); }
  if (files.has('character-stories.json')) {
    const stories = json(files.get('character-stories.json')), charsById = new Set(chars.map(x => x.char)); check(stories && typeof stories === 'object' && !Array.isArray(stories), 'stories must be object');
    for (const [char, s] of Object.entries(stories)) {
      check(/^\p{Script=Han}$/u.test(char) && charsById.has(char) && s && typeof s === 'object' && !Array.isArray(s), 'Invalid story character');
      check(JSON.stringify(s).length <= 16 * 1024 && typeof s.kind === 'string' && typeof s.scene === 'string' && ['meaning', 'pictograph', 'components', 'count'].includes(s.kind) && id.test(s.scene) && scenes.has(s.scene), 'Invalid story kind/scene');
      check(Array.isArray(s.frames) && s.frames.length === 3 && s.frames.every(f => typeof f === 'string' && f.length <= 120 && f.trim()), 'Story requires three nonblank frames');
      if (s.sketch !== undefined) { check(Array.isArray(s.sketch) && s.sketch.length <= 8 && s.sketch.every(v => typeof v === 'string' && v.length <= 2048 && v.trim()) && s.sketch.reduce((n, v) => n + v.length, 0) <= 8192, 'Invalid sketch list'); s.sketch.forEach(validatePath); }
      if (s.parts !== undefined) check(Array.isArray(s.parts) && s.parts.length <= 4 && s.parts.every(v => typeof v === 'string' && v.length <= 16 && v.trim()), 'Invalid components');
      const layout = s.layout === undefined ? 'horizontal' : s.layout; check(layout === 'horizontal' || layout === 'vertical', 'Invalid layout');
      if (s.kind === 'pictograph') check(Array.isArray(s.sketch) && s.sketch.length > 0, 'Pictograph requires paths');
      if (s.kind === 'components') check(Array.isArray(s.parts) && s.parts.length >= 2, 'Components require parts');
      if (s.kind === 'count') check(Number.isInteger(s.count) && s.count >= 1 && s.count <= 10, 'Count story requires count');
      else check(s.count === undefined || s.count === 0, 'Non-count story count must be zero');
      const duration = s.durationMs === undefined ? 6000 : s.durationMs; check(Number.isInteger(duration) && duration >= 3000 && duration <= 12000, 'Invalid durationMs');
    }
  } return chars;
}
function manifest(m, archive) {
  check(m && m.schemaVersion === 1 && Number.isSafeInteger(m.version) && m.version > 0 && m.archive === `content-${m.version}.zip` && Number.isSafeInteger(m.size) && m.size > 0 && m.size <= MAX_ARCHIVE && /^[0-9a-f]{64}$/.test(m.sha256), 'Invalid manifest');
  if (archive) check(archive.length === m.size && sha(archive) === m.sha256, 'Archive SHA-256/size mismatch'); return m;
}
// Read .env internally, without interpolation or any diagnostics containing its values.
async function config() {
  const env = { ...process.env }; let text = '';
  try { text = await fs.readFile(path.join(ROOT, '.env'), 'utf8'); } catch (e) { if (e.code !== 'ENOENT') throw new Error('Cannot read configuration'); }
  for (const line of text.split(/\r?\n/)) { const m = line.match(/^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$/); if (m && env[m[1]] === undefined) { let v = m[2]; if (/^["']/.test(v)) v = v.slice(1, v.lastIndexOf(v[0])); else v = v.replace(/\s+#.*$/, ''); env[m[1]] = v; } }
  const get = (...keys) => keys.map(k => env[k]).find(Boolean);
  const endpoint = get('R2_ENDPOINT', 'S3_ENDPOINT') || (get('R2_ACCOUNT_ID', 'CLOUDFLARE_ACCOUNT_ID') ? `https://${get('R2_ACCOUNT_ID', 'CLOUDFLARE_ACCOUNT_ID')}.r2.cloudflarestorage.com` : '');
  let url; try { url = new URL(endpoint); } catch { throw new Error('Missing/invalid R2_ENDPOINT'); }
  check(url.protocol === 'https:' && !url.username && !url['pass' + 'word'] && !url.search && !url.hash && url.pathname === '/', 'Endpoint must be HTTPS origin');
  const c = { endpoint: url, bucket: get('R2_BUCKET', 'R2_BUCKET_NAME', 'S3_BUCKET'), access: get('R2_ACCESS_KEY_ID', 'AWS_ACCESS_KEY_ID'), secret: get('R2_SECRET_ACCESS_KEY', 'AWS_SECRET_ACCESS_KEY'), prefix: get('STORAGE_PREFIX') };
  check(c.bucket && /^[a-z0-9][a-z0-9.-]+$/.test(c.bucket) && c.access && c.secret && c.prefix && c.prefix.split('/').every(s => /^[A-Za-z0-9_-]+$/.test(s)) && !c.prefix.toLowerCase().split('/').includes('android'), 'Missing/invalid R2 configuration (see README)');
  return c;
}
const hmac = (k, v) => createHmac('sha256', k).update(v).digest();
async function request(c, method, name, body = Buffer.alloc(0), extra = {}) {
  check(name === 'manifest.json' || /^content-[1-9][0-9]*\.zip$/.test(name), 'Object outside app namespace');
  const uri = '/' + [c.bucket, ...c.prefix.split('/'), 'android', name].map(encodeURIComponent).join('/');
  const date = new Date().toISOString().replace(/[:-]|\.\d{3}/g, ''), day = date.slice(0, 8), scope = `${day}/auto/s3/aws4_request`;
  const headers = { host: c.endpoint.host, 'x-amz-date': date, 'x-amz-content-sha256': sha(body), ...extra };
  const keys = Object.keys(headers).sort(), signed = keys.join(';');
  const canonicalRequest = [method, uri, '', keys.map(k => `${k}:${headers[k].trim()}\n`).join(''), signed, sha(body)].join('\n');
  const key = hmac(hmac(hmac(hmac('AWS4' + c.secret, day), 'auto'), 's3'), 'aws4_request');
  headers.authorization = `AWS4-HMAC-SHA256 Credential=${c.access}/${scope}, SignedHeaders=${signed}, Signature=${hmac(key, `AWS4-HMAC-SHA256\n${date}\n${scope}\n${sha(canonicalRequest)}`).toString('hex')}`;
  if (method === 'PUT') headers['content-length'] = String(body.length);
  return new Promise((resolve, reject) => {
    const req = https.request({ hostname: c.endpoint.hostname, port: c.endpoint.port || 443, path: uri, method, headers }, res => {
      const chunks = []; let size = 0;
      res.on('data', b => { size += b.length; if (size > MAX_ARCHIVE) res.destroy(new Error('limit')); else chunks.push(b); });
      res.on('error', () => reject(new Error('R2 response failed')));
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, body: Buffer.concat(chunks) }));
    });
    req.setTimeout(60000, () => req.destroy()); req.on('error', () => reject(new Error('R2 request failed (details suppressed)'))); req.end(body);
  });
}
function status(r, codes) { check(codes.includes(r.status), `R2 HTTP ${r.status}; stopped, no unconditional fallback`); }
async function remote(c) {
  const r = await request(c, 'GET', 'manifest.json'); if (r.status === 404) return null; status(r, [200]);
  check(r.body.length <= MAX_JSON, 'Manifest too large');
  check(typeof r.headers.etag === 'string' && /^"[^"\r\n]+"$/.test(r.headers.etag), 'Missing/invalid manifest ETag');
  const m = manifest(json(r.body)), a = await request(c, 'GET', m.archive); status(a, [200]); manifest(m, a.body);
  const files = unzip(a.body), chars = await validate(files); return { m, archive: a.body, files, chars, etag: r.headers.etag };
}
async function local(dir) { const m = manifest(await load(path.join(dir, 'manifest.json'))), archive = await fs.readFile(path.join(dir, m.archive)); manifest(m, archive); const files = unzip(archive); return { m, archive, files, chars: await validate(files) }; }
async function save(dir, m, archive) { await fs.mkdir(dir, { recursive: true }); await fs.writeFile(path.join(dir, m.archive), archive); await fs.writeFile(path.join(dir, 'manifest.json'), canonical(m)); }
export async function main(argv) {
  const [cmd, ...args] = argv, opts = {};
  for (let i = 0; i < args.length; i += 2) { check(/^--[a-z-]+$/.test(args[i]) && args[i + 1] && !args[i + 1].startsWith('--') && opts[args[i].slice(2)] === undefined, 'Expected unique --option value pairs'); opts[args[i].slice(2)] = args[i + 1]; }
  const allowed = { build: ['characters', 'stories', 'icons', 'version', 'out', 'base'], verify: ['dir', 'base'], fetch: ['out'], publish: ['dir'] };
  check(allowed[cmd] && Object.keys(opts).every(k => allowed[cmd].includes(k)), 'Commands: build, verify, fetch, publish (see README)');
  const need = k => { check(opts[k], `Required --${k}`); return opts[k]; };
  if (cmd === 'build') {
    const version = Number(need('version')); check(Number.isSafeInteger(version) && version > 0, 'Invalid version');
    const files = new Map([['characters.json', Buffer.from(canonical(await load(need('characters'))))]]);
    if (opts.stories) files.set('character-stories.json', Buffer.from(canonical(await load(opts.stories))));
    if (opts.icons) {
      const names = (await fs.readdir(opts.icons)).sort();
      check(names.length <= MAX_ENTRIES - 2, 'Too many icons');
      for (const n of names) { check(/^[a-z][a-z0-9-]{0,62}\.png$/.test(n), 'Icons directory must contain only id.png files'); files.set('story-icons/' + n, await fs.readFile(path.join(opts.icons, n))); }
    }
    const chars = await validate(files);
    if (opts.base) { const base = await local(opts.base); check(version > base.m.version, 'Version must increase'); appendOnly(base.chars, chars); }
    const archive = zip(files); check(archive.length <= MAX_ARCHIVE, 'Archive too large'); const m = { schemaVersion: 1, version, archive: `content-${version}.zip`, size: archive.length, sha256: sha(archive) };
    await save(need('out'), m, archive); console.log(`Built version ${version}: ${chars.length} characters, ${archive.length} bytes, SHA-256 ${m.sha256}`);
  } else if (cmd === 'verify') {
    const x = await local(need('dir')); if (opts.base) { const b = await local(opts.base); check(x.m.version > b.m.version, 'Version must increase'); appendOnly(b.chars, x.chars); } console.log(`Verified version ${x.m.version}: ${x.chars.length} characters`);
  } else if (cmd === 'fetch') {
    const out = need('out'), x = await remote(await config()); check(x, 'No published snapshot'); await save(out, x.m, x.archive); console.log(`Downloaded and verified version ${x.m.version}: ${x.chars.length} characters`);
  } else {
    const x = await local(need('dir')), c = await config(), old = await remote(c);
    if (old) {
      check(x.m.version >= old.m.version, 'Refusing version rollback'); appendOnly(old.chars, x.chars);
      if (x.m.version === old.m.version) { check(canonical(x.m) === canonical(old.m), 'Version already published with different content'); console.log('Already published identical snapshot; no writes'); return; }
    }
    // Always use a conditional create. 412 is accepted only after comparing existing bytes.
    const a = await request(c, 'PUT', x.m.archive, x.archive, { 'if-none-match': '*', 'content-type': 'application/zip', 'cache-control': 'public, max-age=31536000, immutable' });
    if (a.status === 412) { const exists = await request(c, 'GET', x.m.archive); status(exists, [200]); check(sha(exists.body) === x.m.sha256 && exists.body.length === x.m.size, 'Immutable archive already exists with different SHA-256'); } else status(a, [200, 201]);
    const readback = await request(c, 'GET', x.m.archive); status(readback, [200]); manifest(x.m, readback.body);
    const condition = old ? { 'if-match': old.etag } : { 'if-none-match': '*' };
    const r = await request(c, 'PUT', 'manifest.json', Buffer.from(canonical(x.m)), { ...condition, 'content-type': 'application/json', 'cache-control': 'no-cache' }); status(r, [200, 201]);
    console.log(`Published version ${x.m.version}; archive first, manifest last`);
  }
}
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) main(process.argv.slice(2)).catch(() => { console.error('Content command failed. Configuration/HTTP details suppressed for credential safety. Check inputs, README, permissions and conditional-write support.'); process.exitCode = 1; });
