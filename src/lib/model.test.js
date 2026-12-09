import test from 'node:test';
import assert from 'node:assert/strict';
import { generateEntries, parseModelResponse } from './model.js';

const entry = { char: '春', pinyin: 'chūn', words: ['春天'], meaning: '花草开始生长的季节。', category: 'nature' };
const config = {
  endpoint: 'https://example.com/v1/',
  apiKey: 'test-secret',
  model: 'test-model',
  topic: '春天',
  count: 1,
  existing: [{ char: '日' }, { char: '月' }],
};
const successfulResponse = () => new Response(JSON.stringify({
  choices: [{ message: { content: JSON.stringify({ entries: [entry] }) } }],
}), { headers: { 'Content-Type': 'application/json' } });

test('模型结果支持纯 JSON 和外层 JSON 代码块', () => {
  const json = JSON.stringify({ entries: [entry] });
  assert.deepEqual(parseModelResponse(json), [entry]);
  assert.deepEqual(parseModelResponse(['```json', json, '```'].join('\n')), [entry]);
});

test('损坏 JSON、顶层数组、缺失 entries 和越界条数均报中文错误', () => {
  assert.throws(() => parseModelResponse('{"entries":['), /不是有效 JSON/);
  assert.throws(() => parseModelResponse('globalThis.anything = true'), /不是有效 JSON/);
  for (const value of [[entry], {}, null, { entries: 'bad' }]) {
    assert.throws(() => parseModelResponse(JSON.stringify(value)), /entries.*数组/);
  }
  for (const length of [0, 21]) {
    assert.throws(() => parseModelResponse(JSON.stringify({ entries: Array(length).fill(entry) })), /1 至 20/);
  }
  assert.throws(() => parseModelResponse({ entries: [entry] }), /JSON 文本/);
});

test('兼容接口发送 Bearer、JSON 格式和排除字表，返回原始候选', async () => {
  let called = 0;
  const entries = await generateEntries(config, {
    fetchImpl: async (url, options) => {
      called += 1;
      assert.equal(url, 'https://example.com/v1/chat/completions');
      assert.equal(options.method, 'POST');
      assert.equal(options.headers.Authorization, 'Bearer test-secret');
      assert.equal(options.headers['Content-Type'], 'application/json');
      assert.ok(options.signal instanceof AbortSignal);
      const body = JSON.parse(options.body);
      assert.equal(body.model, config.model);
      assert.deepEqual(body.response_format, { type: 'json_object' });
      assert.match(body.messages[0].content, /4-7 岁.*简体汉字/);
      assert.deepEqual(JSON.parse(body.messages[1].content), {
        topic: config.topic, count: config.count, excludedCharacters: ['日', '月'],
      });
      return successfulResponse();
    },
  });
  assert.equal(called, 1);
  assert.deepEqual(entries, [entry]);
  assert.equal(config.apiKey, 'test-secret');
});

test('已有 completions 路径不重复追加，只允许本机地址使用 HTTP', async () => {
  for (const endpoint of [
    'https://example.com/v1/chat/completions',
    'https://example.com/v1/chat/completions/',
    'http://localhost:1234/v1',
    'http://127.0.0.1:8080/v1/',
  ]) {
    await generateEntries({ ...config, endpoint }, {
      fetchImpl: async (url) => {
        assert.ok(url.endsWith('/v1/chat/completions'));
        assert.equal(url.split('/chat/completions').length, 2);
        return successfulResponse();
      },
    });
  }
});

test('远程 HTTP、凭证 URL、非 URL 和错误数量在请求前被拒绝', async () => {
  let called = false;
  const options = { fetchImpl: async () => { called = true; return successfulResponse(); } };
  for (const endpoint of ['http://example.com/v1', 'https://user:password@example.com/v1', 'not a url']) {
    await assert.rejects(generateEntries({ ...config, endpoint }, options), /HTTPS|用户名|有效.*地址/);
  }
  await assert.rejects(generateEntries({ ...config, count: 21 }, options), /1 至 20/);
  await assert.rejects(generateEntries({ ...config, apiKey: '' }, options), /API Key/);
  assert.equal(called, false);
});

test('HTTP 失败、非 JSON、损坏候选和网络失败不会返回假候选或自动重试', async () => {
  let calls = 0;
  await assert.rejects(generateEntries(config, {
    fetchImpl: async () => { calls += 1; return new Response('unauthorized', { status: 401 }); },
  }), /HTTP 401/);
  assert.equal(calls, 1);
  await assert.rejects(generateEntries(config, {
    fetchImpl: async () => new Response('<html>error</html>'),
  }), /未返回有效 JSON/);
  await assert.rejects(generateEntries(config, {
    fetchImpl: async () => new Response(JSON.stringify({ choices: [{ message: { content: '{broken' } }] })),
  }), /不是有效 JSON/);
  await assert.rejects(generateEntries(config, {
    fetchImpl: async () => new Response(JSON.stringify({ choices: [] })),
  }), /缺少文字内容/);
  await assert.rejects(generateEntries(config, {
    fetchImpl: async () => { throw new Error('offline'); },
  }), /连接失败/);
});

test('支持请求期间主动取消以及预先取消，返回中文错误', async () => {
  const controller = new AbortController();
  const pending = generateEntries(config, {
    signal: controller.signal,
    fetchImpl: async (url, { signal }) => new Promise((resolve, reject) => {
      signal.addEventListener('abort', () => reject(signal.reason), { once: true });
    }),
  });
  controller.abort();
  await assert.rejects(pending, /已取消/);
  let called = false;
  await assert.rejects(generateEntries(config, {
    signal: controller.signal,
    fetchImpl: async () => { called = true; return successfulResponse(); },
  }), /已取消/);
  assert.equal(called, false);
});
