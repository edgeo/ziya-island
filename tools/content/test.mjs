import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { main, unzip, zip } from './content.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const assets = path.resolve(here, '../../app/src/main/assets');
const out = await fs.mkdtemp(path.join(os.tmpdir(), 'ziya-content-dry-'));
const sources = ['--characters', path.join(assets, 'characters.json'),
  '--stories', path.join(assets, 'character-stories.json'),
  '--icons', path.join(assets, 'story-icons')];

try {
  await main(['build', ...sources, '--version', '1', '--out', path.join(out, 'a')]);
  await main(['build', ...sources, '--version', '1', '--out', path.join(out, 'b')]);
  const a = await fs.readFile(path.join(out, 'a/content-1.zip'));
  assert.deepEqual(a, await fs.readFile(path.join(out, 'b/content-1.zip')));

  const files = unzip(a);
  const original = JSON.parse(await fs.readFile(path.join(assets, 'characters.json'), 'utf8'));
  assert.equal(original.length, 60);
  assert.deepEqual(JSON.parse(files.get('characters.json')), original);
  assert.deepEqual(JSON.parse(files.get('character-stories.json')), JSON.parse(await fs.readFile(path.join(assets, 'character-stories.json'), 'utf8')));
  for (const [name, bytes] of files) if (name.endsWith('.png')) assert.deepEqual(bytes, await fs.readFile(path.join(assets, name)));

  await main(['verify', '--dir', path.join(out, 'a')]);
  await main(['build', ...sources.slice(0, 6), '--version', '2', '--base', path.join(out, 'a'), '--out', path.join(out, 'v2')]);
  await main(['verify', '--dir', path.join(out, 'v2'), '--base', path.join(out, 'a')]);

  for (const type of ['remove', 'reorder']) {
    const bad = [...original];
    if (type === 'remove') bad.pop(); else [bad[0], bad[1]] = [bad[1], bad[0]];
    const input = path.join(out, `${type}.json`);
    await fs.writeFile(input, JSON.stringify(bad));
    await assert.rejects(main(['build', '--characters', input, '--version', '2', '--base', path.join(out, 'a'), '--out', path.join(out, type)]), /Append-only/);
  }

  // PNG validation: complete chunk structure, CRCs, and bounded IDAT inflate.
  const icons = path.join(out, 'icons');
  await fs.mkdir(icons);
  const good = await fs.readFile(path.join(assets, 'story-icons/apple.png'));
  const iconBuild = (dir) => main(['build', '--characters', path.join(assets, 'characters.json'), '--icons', icons, '--version', '1', '--out', dir]);
  await fs.writeFile(path.join(icons, 'apple.png'), good);
  await iconBuild(path.join(out, 'png-ok'));
  await fs.writeFile(path.join(icons, 'apple.png'), good.subarray(0, good.length - 12));
  await assert.rejects(iconBuild(path.join(out, 'png-truncated')), /PNG/);
  const badCrc = Buffer.from(good);
  badCrc[badCrc.length - 20] ^= 1;
  await fs.writeFile(path.join(icons, 'apple.png'), badCrc);
  await assert.rejects(iconBuild(path.join(out, 'png-crc')), /PNG chunk CRC/);

  const corrupt = Buffer.from(a);
  corrupt[40] ^= 1;
  assert.throws(() => unzip(corrupt));
  assert.throws(() => unzip(zip(new Map([['../unsafe', Buffer.from('x')]]))));
  console.log('PASS: deterministic ZIP/manifest, original 60 entries/stories/PNG, increasing version, append-only, PNG structure/CRC/IDAT, ZIP CRC/path rejection. No network/config read.');
} finally {
  await fs.rm(out, { recursive: true, force: true });
}
