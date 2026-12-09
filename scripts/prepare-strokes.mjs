import { copyFile, mkdir, readdir, writeFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const source = join(root, 'node_modules', 'hanzi-writer-data');
const destination = join(root, 'public', 'strokes');
const characters = (await readdir(source))
  .filter(name => /^\p{Unified_Ideograph}\.json$/u.test(name))
  .map(name => name.slice(0, -5))
  .sort();

await mkdir(destination, { recursive: true });
await mkdir(join(root, 'src', 'data'), { recursive: true });
await Promise.all(characters.map(char => copyFile(join(source, `${char}.json`), join(destination, `${char}.json`))));
await copyFile(join(source, 'ARPHICPL.TXT'), join(destination, 'ARPHICPL.TXT'));
await writeFile(join(root, 'src', 'data', 'stroke-characters.json'), `${JSON.stringify(characters)}\n`);
console.log(`已准备 ${characters.length} 个汉字的本地笔顺数据。`);
