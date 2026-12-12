import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { main } from './github.mjs';
import { unzip, zip } from './content.mjs';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const assets = path.join(root, 'app/src/main/assets');
const output = await fs.mkdtemp(path.join(os.tmpdir(), 'ziya-github-test-'));
const sha = bytes => createHash('sha256').update(bytes).digest('hex');
const gitSha = bytes => createHash('sha1').update(`blob ${bytes.length}\0`).update(bytes).digest('hex');
const { version } = JSON.parse(await fs.readFile(path.join(root, 'content/version.json'), 'utf8'));
const publicRepo = { full_name: 'edgeo/ziya-island', private: false, visibility: 'public' };
const head = '1'.repeat(40), treeSha = '2'.repeat(40), androidSha = '3'.repeat(40);
const newTree = '4'.repeat(40), newCommit = '5'.repeat(40);
const token = 'offline-test-token-never-send';
const previousToken = process.env.GH_TOKEN, previousGithubToken = process.env.GITHUB_TOKEN;

async function snapshot(name, v, files) {
  const dir = path.join(output, name), archive = zip(files);
  const m = { schemaVersion: 1, version: v, archive: `content-${v}.zip`, size: archive.length, sha256: sha(archive) };
  await fs.mkdir(dir);
  await fs.writeFile(path.join(dir, m.archive), archive);
  await fs.writeFile(path.join(dir, 'manifest.json'), JSON.stringify(m) + '\n');
  return { dir, m, archive, files };
}

// A strictly offline GitHub fixture. All calls, headers and mutations are inspected.
function github({ base = null, extraFiles = new Map(), repo = publicRepo, refChanges = false,
  updateStatus = 200, corrupt = false, missingManifest = false } = {}) {
  const calls = [], writes = [], blobs = new Map(); let refReads = 0;
  const remoteFiles = new Map(extraFiles);
  if (base) {
    remoteFiles.set('manifest.json', Buffer.from(JSON.stringify(base.m)));
    remoteFiles.set(base.m.archive, base.archive);
  }
  const answer = (value, status = 200) => new Response(
    Buffer.isBuffer(value) ? value : JSON.stringify(value), { status });
  return { calls, writes, blobs, fetch: async (url, options) => {
    const target = new URL(url), method = options.method;
    const body = options.body === undefined ? undefined : JSON.parse(options.body);
    calls.push({ url, method, headers: options.headers, body });
    assert.equal(target.protocol, 'https:');
    assert.equal(options.redirect, 'error');
    if (target.hostname === 'raw.githubusercontent.com') {
      assert.equal(method, 'GET');
      assert.equal(options.headers.Authorization, undefined);
      const match = target.pathname.match(/^\/edgeo\/ziya-island\/(content-dist|[0-9a-f]{40})\/android\/([^/]+)$/);
      assert.ok(match, 'All public downloads must use the fixed repository and android directory');
      const name = match[2];
      if (missingManifest && name === 'manifest.json') return answer('missing', 404);
      if (!remoteFiles.has(name)) return answer('missing', 404);
      if (corrupt && name.endsWith('.zip')) {
        const bytes = Buffer.from(remoteFiles.get(name));
        if (corrupt === 'short') return answer(bytes.subarray(0, bytes.length - 1));
        bytes[0] ^= 1;
        return answer(bytes);
      }
      return answer(remoteFiles.get(name));
    }
    assert.equal(target.origin, 'https://api.github.com');
    assert.ok(target.pathname.startsWith('/repos/edgeo/ziya-island'));
    const route = target.pathname.slice('/repos/edgeo/ziya-island'.length);
    if (route === '' && method === 'GET') return answer(repo);
    if (route === '/git/ref/heads/content-dist' && method === 'GET') {
      refReads++;
      if (!base) return answer('missing', 404);
      return answer({ object: { sha: refChanges && refReads > 1 ? '9'.repeat(40) : head } });
    }
    if (route === `/git/commits/${head}` && method === 'GET') return answer({ tree: { sha: treeSha } });
    if (route === `/git/trees/${treeSha}` && method === 'GET') {
      return answer({ truncated: false, tree: [{ path: 'android', type: 'tree', sha: androidSha }] });
    }
    if (route === `/git/trees/${androidSha}` && method === 'GET') {
      return answer({ truncated: false, tree: [...remoteFiles].map(([name, bytes]) =>
        ({ path: name, type: 'blob', mode: '100644', sha: gitSha(bytes) })) });
    }
    assert.equal(options.headers.Authorization, `Bearer ${token}`);
    writes.push({ route, method, body });
    if (route === '/git/blobs' && method === 'POST') {
      assert.equal(body.encoding, 'base64');
      const bytes = Buffer.from(body.content, 'base64'), id = gitSha(bytes);
      blobs.set(id, bytes);
      return answer({ sha: id }, 201);
    }
    if (route === '/git/trees' && method === 'POST') return answer({ sha: newTree }, 201);
    if (route === '/git/commits' && method === 'POST') return answer({ sha: newCommit }, 201);
    if (route === '/git/refs' && method === 'POST') return answer({ ref: body.ref }, 201);
    if (route === '/git/refs/heads/content-dist' && method === 'PATCH') {
      return answer(updateStatus === 200 ? { ref: 'refs/heads/content-dist' } : { message: token }, updateStatus);
    }
    assert.fail(`Unexpected mock API call: ${method} ${route}`);
  } };
}

try {
  process.env.GH_TOKEN = token;
  delete process.env.GITHUB_TOKEN;
  assert.ok(version >= 2);
  const original = JSON.parse(await fs.readFile(path.join(assets, 'characters.json'), 'utf8'));
  const full = JSON.parse(await fs.readFile(path.join(root, 'content/characters.json'), 'utf8'));
  const legacyIcon = await fs.readFile(path.join(assets, 'story-icons/apple.png'));
  const baseFiles = new Map([
    ['characters.json', Buffer.from(JSON.stringify(original))],
    ['character-stories.json', await fs.readFile(path.join(assets, 'character-stories.json'))],
    ['story-icons/legacy-retained.png', legacyIcon],
  ]);
  const base = await snapshot('base', version - 1, baseFiles);

  const absent = github(), firstDir = path.join(output, 'first-build');
  await main(['build', '--out', firstDir], absent);
  const firstM = JSON.parse(await fs.readFile(path.join(firstDir, 'manifest.json'), 'utf8'));
  const firstFiles = unzip(await fs.readFile(path.join(firstDir, firstM.archive)));
  assert.equal(firstM.version, version);
  assert.deepEqual(JSON.parse(firstFiles.get('characters.json')), full);
  for (const name of await fs.readdir(path.join(assets, 'story-icons'))) {
    assert.deepEqual(firstFiles.get(`story-icons/${name}`), await fs.readFile(path.join(assets, 'story-icons', name)));
  }
  assert.equal(absent.writes.length, 0);

  const remote = github({ base }), builtDir = path.join(output, 'built');
  await main(['build', '--out', builtDir], remote);
  const builtM = JSON.parse(await fs.readFile(path.join(builtDir, 'manifest.json'), 'utf8'));
  const builtArchive = await fs.readFile(path.join(builtDir, builtM.archive));
  const builtFiles = unzip(builtArchive), built = { dir: builtDir, m: builtM, archive: builtArchive, files: builtFiles };
  assert.deepEqual(builtFiles.get('story-icons/legacy-retained.png'), legacyIcon);
  assert.deepEqual(JSON.parse(builtFiles.get('characters.json')), full);
  assert.deepEqual(JSON.parse(builtFiles.get('character-stories.json')),
    JSON.parse(await fs.readFile(path.join(root, 'content/character-stories.json'), 'utf8')));
  for (const name of await fs.readdir(path.join(root, 'content/story-icons'))) {
    assert.deepEqual(builtFiles.get(`story-icons/${name}`), await fs.readFile(path.join(root, 'content/story-icons', name)));
  }
  const sameBuild = path.join(output, 'same-build');
  await main(['build', '--out', sameBuild], github({ base: built }));
  assert.deepEqual(await fs.readFile(path.join(sameBuild, builtM.archive)), builtArchive);

  const fetched = path.join(output, 'fetched');
  await main(['fetch', '--out', fetched], github({ base: built }));
  assert.deepEqual(await fs.readFile(path.join(fetched, builtM.archive)), builtArchive);
  await assert.rejects(main(['fetch', '--out', path.join(output, 'corrupt')], github({ base: built, corrupt: true })), /SHA-256\/size/);
  await assert.rejects(main(['fetch', '--out', path.join(output, 'short')], github({ base: built, corrupt: 'short' })), /SHA-256\/size/);
  const invalidFiles = new Map(builtFiles);
  invalidFiles.set('story-icons/invalid.png', Buffer.from('not a PNG'));
  const invalid = await snapshot('invalid-remote', version, invalidFiles);
  await assert.rejects(main(['fetch', '--out', path.join(output, 'invalid')], github({ base: invalid })), /PNG/);
  await assert.rejects(main(['build', '--out', path.join(output, 'missing-manifest')],
    github({ base, missingManifest: true })), /no readable manifest/);

  const initialPublish = github();
  await main(['publish', '--dir', builtDir], initialPublish);
  const firstTree = initialPublish.writes.find(call => call.route === '/git/trees').body;
  assert.equal(firstTree.base_tree, undefined);
  assert.deepEqual(firstTree.tree.map(entry => entry.path), [`android/${builtM.archive}`, 'android/manifest.json']);
  assert.deepEqual(initialPublish.writes.find(call => call.route === '/git/commits').body,
    { message: `Publish Android content v${version}`, tree: newTree, parents: [] });
  assert.deepEqual(initialPublish.writes.at(-1), { route: '/git/refs', method: 'POST',
    body: { ref: 'refs/heads/content-dist', sha: newCommit } });

  const existingArchive = new Map([[builtM.archive, builtArchive]]);
  const publish = github({ base, extraFiles: existingArchive });
  await main(['publish', '--dir', builtDir], publish);
  assert.equal(publish.writes.filter(call => call.route === '/git/blobs').length, 1);
  const submittedTree = publish.writes.find(call => call.route === '/git/trees').body;
  assert.equal(submittedTree.base_tree, treeSha, 'Preserve all old ZIPs through the previous root tree');
  assert.equal(submittedTree.tree[0].sha, gitSha(builtArchive));
  assert.deepEqual(JSON.parse(publish.blobs.get(submittedTree.tree[1].sha)), builtM);
  assert.deepEqual(publish.writes.find(call => call.route === '/git/commits').body.parents, [head]);
  assert.deepEqual(publish.writes.at(-1), { route: '/git/refs/heads/content-dist', method: 'PATCH',
    body: { sha: newCommit, force: false } });

  const identical = github({ base: built });
  await main(['publish', '--dir', builtDir], identical);
  assert.equal(identical.writes.length, 0, 'Identical version is a read-only success');
  const changedFiles = new Map(builtFiles);
  const changedChars = structuredClone(full);
  changedChars[0].meaning += '更新';
  changedFiles.set('characters.json', Buffer.from(JSON.stringify(changedChars)));
  const changed = await snapshot('changed', version, changedFiles);
  const changedRemote = github({ base: built });
  await assert.rejects(main(['publish', '--dir', changed.dir], changedRemote), /different content/);
  assert.equal(changedRemote.writes.length, 0);
  await assert.rejects(main(['build', '--out', path.join(output, 'changed-build')], github({ base: changed })), /different content/);
  const future = await snapshot('future', version + 1, builtFiles);
  const rollback = github({ base: future });
  await assert.rejects(main(['publish', '--dir', builtDir], rollback), /rollback/);
  assert.equal(rollback.writes.length, 0);
  await assert.rejects(main(['build', '--out', path.join(output, 'build-rollback')], github({ base: future })), /rollback/);

  const conflicting = github({ base, extraFiles: new Map([[builtM.archive, Buffer.from('different old ZIP')]]) });
  await assert.rejects(main(['publish', '--dir', builtDir], conflicting), /Immutable archive/);
  assert.equal(conflicting.writes.length, 0);
  const reordered = new Map(builtFiles), reorderedChars = structuredClone(full);
  [reorderedChars[0], reorderedChars[1]] = [reorderedChars[1], reorderedChars[0]];
  reordered.set('characters.json', Buffer.from(JSON.stringify(reorderedChars)));
  const badOrder = await snapshot('bad-order', version, reordered);
  const orderRemote = github({ base });
  await assert.rejects(main(['publish', '--dir', badOrder.dir], orderRemote), /Append-only/);
  assert.equal(orderRemote.writes.length, 0);
  const shiftedBase = new Map(baseFiles), shiftedChars = [...original, full.at(-1)];
  shiftedBase.set('characters.json', Buffer.from(JSON.stringify(shiftedChars)));
  const shifted = await snapshot('shifted-base', version - 1, shiftedBase);
  const shiftedRemote = github({ base: shifted });
  await assert.rejects(main(['publish', '--dir', builtDir], shiftedRemote), /Append-only/);
  assert.equal(shiftedRemote.writes.length, 0);
  await assert.rejects(main(['build', '--out', path.join(output, 'shifted-build')], github({ base: shifted })), /Append-only/);
  const missingIcon = new Map(builtFiles);
  missingIcon.delete('story-icons/legacy-retained.png');
  const lostScene = await snapshot('lost-scene', version, missingIcon);
  const lostRemote = github({ base });
  await assert.rejects(main(['publish', '--dir', lostScene.dir], lostRemote), /icons must be retained/);
  assert.equal(lostRemote.writes.length, 0);

  const concurrent = github({ base, refChanges: true });
  await assert.rejects(main(['publish', '--dir', builtDir], concurrent), /Concurrent/);
  assert.equal(concurrent.writes.filter(call => call.route.startsWith('/git/refs')).length, 0);
  const race = github({ base, updateStatus: 422 });
  await assert.rejects(main(['publish', '--dir', builtDir], race), error =>
    error.message.includes('HTTP 422') && !error.message.includes(token));
  assert.deepEqual(race.writes.at(-1).body, { sha: newCommit, force: false });
  assert.equal(race.writes.filter(call => call.route.startsWith('/git/refs')).length, 1, 'No retry after rejected ref update');
  const privateRemote = github({ repo: { ...publicRepo, private: true, visibility: 'private' } });
  await assert.rejects(main(['publish', '--dir', builtDir], privateRemote), /fixed public repository/);
  assert.equal(privateRemote.writes.length, 0);
  const wrongRepo = github({ repo: { ...publicRepo, full_name: 'someone/else' } });
  await assert.rejects(main(['publish', '--dir', builtDir], wrongRepo), /fixed public repository/);
  assert.equal(wrongRepo.writes.length, 0);

  delete process.env.GH_TOKEN;
  process.env.GITHUB_TOKEN = token;
  const fallbackToken = github();
  await main(['publish', '--dir', builtDir], fallbackToken);
  assert.equal(fallbackToken.writes.at(-1).route, '/git/refs');
  delete process.env.GITHUB_TOKEN;
  const noToken = github();
  await assert.rejects(main(['publish', '--dir', builtDir], noToken), /process environment/);
  assert.equal(noToken.calls.length, 0);
  console.log('PASS: offline GitHub fetch/build, retained scenes, strict integrity, public repository, environment-only token, atomic publication, immutable ZIPs, idempotence, rollback/order guards and concurrent non-force ref updates. No network or real publication.');
} finally {
  if (previousToken === undefined) delete process.env.GH_TOKEN; else process.env.GH_TOKEN = previousToken;
  if (previousGithubToken === undefined) delete process.env.GITHUB_TOKEN; else process.env.GITHUB_TOKEN = previousGithubToken;
  await fs.rm(output, { recursive: true, force: true });
}
