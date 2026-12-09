import supportedCharacters from '../data/stroke-characters.json' with { type: 'json' };

const supported = new Set(supportedCharacters);
const cache = new Map();

export function hasStrokeData(char) {
  return supported.has(char);
}

export function validateStrokeData(data) {
  if (!data || !Array.isArray(data.strokes) || !data.strokes.length
    || data.strokes.length > 64 || !data.strokes.every(path => typeof path === 'string' && path.startsWith('M '))
    || !Array.isArray(data.medians) || data.medians.length !== data.strokes.length
    || !data.medians.every(points => Array.isArray(points) && points.length >= 2
      && points.every(point => Array.isArray(point) && point.length === 2 && point.every(Number.isFinite)))) {
    throw new Error('这个字的笔顺数据不完整，请家长检查后再试。');
  }
  return data;
}

export async function loadStrokeData(char, { signal, fetchImpl = fetch } = {}) {
  if (!hasStrokeData(char)) throw new Error('暂未收录这个字的笔顺，请家长选择已有笔顺的常用字。');
  signal?.throwIfAborted();
  if (cache.has(char)) return cache.get(char);
  const base = import.meta.env?.BASE_URL || './';
  const response = await fetchImpl(`${base}strokes/${encodeURIComponent(char)}.json`, { signal });
  if (!response.ok) throw new Error('笔顺暂时没有加载好，请点击重试。');
  const data = validateStrokeData(await response.json());
  signal?.throwIfAborted();
  cache.set(char, data);
  return data;
}
