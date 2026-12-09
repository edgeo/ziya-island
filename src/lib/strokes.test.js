import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { BUILTIN_CHARACTERS, validateEntry } from './dictionary.js';
import { hasStrokeData, loadStrokeData, validateStrokeData } from './strokes.js';

test('所有内置字均有本地完整笔画与逐笔轨迹，新增常用字也可跟写', async () => {
  for (const { char } of [...BUILTIN_CHARACTERS, { char: '春' }, { char: '秋' }]) {
    assert.equal(hasStrokeData(char), true, char);
    const data = JSON.parse(await readFile(new URL(`../../public/strokes/${char}.json`, import.meta.url), 'utf8'));
    assert.equal(validateStrokeData(data), data, char);
  }
});

test('不支持的汉字候选不能入库，已有数据的候选仍可人工审核', () => {
  assert.equal(hasStrokeData('𰻞'), false);
  assert.ok(validateEntry({ char: '𰻞', pinyin: 'biáng', words: ['𰻞面'], meaning: '一种面食。' }).issues.some(issue => issue.includes('笔顺')));
  assert.deepEqual(validateEntry({ char: '春', pinyin: 'chūn', words: ['春天'], meaning: '一年里花草开始生长的季节。' }).issues, []);
});

test('加载使用同源本地资源和内存缓存，不访问远程字库', async () => {
  const data = { strokes: ['M 0 0 L 10 10'], medians: [[[0, 0], [10, 10]]] };
  let calls = 0;
  const loaded = await loadStrokeData('春', {
    fetchImpl: async (url, options) => {
      calls += 1;
      assert.equal(url, './strokes/%E6%98%A5.json');
      assert.equal(options.signal, undefined);
      return new Response(JSON.stringify(data));
    },
  });
  assert.deepEqual(loaded, data);
  assert.equal(await loadStrokeData('春', { fetchImpl: () => { throw new Error('不应重复加载'); } }), loaded);
  assert.equal(calls, 1);
});

test('加载失败和非法数据报错，不会把失败结果当作成功缓存', async () => {
  await assert.rejects(loadStrokeData('𰻞'), /暂未收录/);
  await assert.rejects(loadStrokeData('秋', { fetchImpl: async () => new Response('', { status: 404 }) }), /加载/);
  await assert.rejects(loadStrokeData('秋', { fetchImpl: async () => new Response('{broken') }));
  await assert.rejects(loadStrokeData('秋', { fetchImpl: async () => new Response('{}') }), /不完整/);
  const data = { strokes: ['M 0 0 L 10 10'], medians: [[[0, 0], [10, 10]]] };
  assert.deepEqual(await loadStrokeData('秋', { fetchImpl: async () => new Response(JSON.stringify(data)) }), data);
});

test('字形和轨迹必须一一对应，取消加载不能继续或串字', async () => {
  for (const data of [null, {}, { strokes: [], medians: [] }, { strokes: ['M 1 1'], medians: [] },
    { strokes: ['M 1 1'], medians: [[[1, 1], [2, NaN]]] }]) {
    assert.throws(() => validateStrokeData(data), /不完整/);
  }
  const controller = new AbortController();
  controller.abort();
  await assert.rejects(loadStrokeData('日', { signal: controller.signal, fetchImpl: () => { throw new Error('不可请求'); } }), { name: 'AbortError' });
});
