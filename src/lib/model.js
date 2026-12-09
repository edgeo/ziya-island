export function parseModelResponse(text) {
  if (typeof text !== 'string') {
    throw new Error('模型返回的内容必须是 JSON 文本。');
  }
  let source = text.trim();
  if (source.startsWith('```')) {
    const fenced = source.match(/^```(?:json)?\s*([\s\S]*?)\s*```$/i);
    if (!fenced) throw new Error('模型返回的 JSON 代码块格式不正确。');
    source = fenced[1];
  }
  let result;
  try {
    result = JSON.parse(source);
  } catch (error) {
    throw new Error('模型返回的内容不是有效 JSON，请重新生成或手动录入。', { cause: error });
  }
  if (!result || Array.isArray(result) || !Array.isArray(result.entries)) {
    throw new Error('模型 JSON 必须是包含 entries 数组的对象。');
  }
  if (result.entries.length < 1 || result.entries.length > 20) {
    throw new Error('模型每次必须返回 1 至 20 条汉字。');
  }
  return result.entries;
}

export async function generateEntries(
  { endpoint, apiKey, model, topic, count, existing = [] },
  { signal, fetchImpl = fetch } = {},
) {
  let url;
  try {
    url = new URL(endpoint);
  } catch (error) {
    throw new Error('请输入有效的模型 API 基础地址。', { cause: error });
  }
  if (url.username || url.password) {
    throw new Error('模型 API 地址不能包含用户名或密码。');
  }
  if (url.protocol !== 'https:' && !(url.protocol === 'http:'
    && ['localhost', '127.0.0.1'].includes(url.hostname))) {
    throw new Error('模型 API 必须使用 HTTPS，只有 localhost 或 127.0.0.1 可以使用 HTTP。');
  }
  if (url.search || url.hash) {
    throw new Error('模型 API 基础地址不能包含查询参数或片段。');
  }
  const path = url.pathname.replace(/\/+$/, '');
  url.pathname = path.endsWith('/chat/completions') ? path : `${path}/chat/completions`;
  if (typeof apiKey !== 'string' || !apiKey.trim()) throw new Error('请输入 API Key。');
  if (typeof model !== 'string' || !model.trim()) throw new Error('请输入模型名称。');
  if (typeof topic !== 'string' || !topic.trim()) throw new Error('请输入汉字主题。');
  if (!Number.isInteger(count) || count < 1 || count > 20) {
    throw new Error('生成数量必须是 1 至 20 的整数。');
  }

  const timeoutSignal = AbortSignal.timeout(30_000);
  const requestSignal = signal ? AbortSignal.any([signal, timeoutSignal]) : timeoutSignal;
  try {
    requestSignal.throwIfAborted();
    let response;
    try {
      response = await fetchImpl(url.toString(), {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${apiKey.trim()}`,
        },
        signal: requestSignal,
        body: JSON.stringify({
          model: model.trim(),
          response_format: { type: 'json_object' },
          messages: [
            {
              role: 'system',
              content: '你为 4-7 岁儿童提供简体汉字启蒙素材。只输出 JSON 对象 {"entries":[...]}，不要解释。'
                + '每条必须包含 char、pinyin、words、meaning、category。char 是一个真实常用的简体汉字；'
                + '每字只选一个适合初学的读音，pinyin 使用带声调符号的拼音，不用数字标调；'
                + 'words 是 1 至 3 个常用词，每词 2 至 6 个汉字，包含 char，且该字在词中的读音须与 pinyin 一致，避免轻声和多音字混淆；'
                + 'meaning 是 3 至 60 个字符的准确、儿童友好释义；category 只能是 nature、life、people、numbers、animals、actions、custom。'
                + '不要生成成人、色情、暴力内容。严格按请求数量生成，不重复，不包含 excludedCharacters 中的任何汉字。素材须交由家长或教师逐条审核。',
            },
            {
              role: 'user',
              content: JSON.stringify({
                topic: topic.trim(),
                count,
                excludedCharacters: existing.map((entry) => entry.char),
              }),
            },
          ],
        }),
      });
    } catch (error) {
      throw new Error('模型接口连接失败，请检查网络和浏览器跨域设置。', { cause: error });
    }
    if (!response.ok) {
      throw new Error(`模型请求失败（HTTP ${response.status}），请检查 API 地址、密钥和模型名称。`);
    }
    let payload;
    try {
      payload = await response.json();
    } catch (error) {
      throw new Error('模型接口未返回有效 JSON。', { cause: error });
    }
    requestSignal.throwIfAborted();
    const content = payload?.choices?.[0]?.message?.content;
    if (typeof content !== 'string') {
      throw new Error('模型接口响应中缺少文字内容，请检查模型是否兼容 Chat Completions。');
    }
    return parseModelResponse(content);
  } catch (error) {
    if (signal?.aborted) throw new Error('模型生成已取消。', { cause: error });
    if (timeoutSignal.aborted) {
      throw new Error('模型请求超时（30 秒），请稍后重试。', { cause: error });
    }
    throw error;
  }
}
