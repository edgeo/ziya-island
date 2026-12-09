import characters from '../data/characters.json' with { type: 'json' };
import { pinyin } from 'pinyin-pro';
import { hasStrokeData } from './strokes.js';

export const BUILTIN_CHARACTERS = characters;

export const CATEGORIES = [
  { id: 'nature', label: '自然天地' },
  { id: 'life', label: '日常生活' },
  { id: 'people', label: '人物身体' },
  { id: 'numbers', label: '数字启蒙' },
  { id: 'animals', label: '可爱动物' },
  { id: 'actions', label: '动作表达' },
  { id: 'custom', label: '新增汉字' },
];

const singleCharacter = /^\p{Unified_Ideograph}$/u;
const wordCharacters = /^\p{Unified_Ideograph}{2,6}$/u;
const unsuitableContent = /色情|情色|淫|裸体|性交|性爱|性器官|做爱|约炮|强奸|嫖娼|赌博|博彩|毒品|吸毒|杀|虐待|枪|炸弹|爆炸|砍人|砍头|斩首|血腥|暴力|殴打|打架|打人|打死/u;
const readingOptions = { type: 'array', toneType: 'symbol', toneSandhi: false };

function cleanString(value) {
  return typeof value === 'string' ? value.trim().normalize('NFC') : '';
}

export function getReadings(char) {
  if (typeof char !== 'string' || !singleCharacter.test(char)) return [];
  return [...new Set(pinyin(char, { ...readingOptions, multiple: true }))]
    .filter((reading) => reading !== char);
}

export function validateEntry(raw, { requireStrokes = true } = {}) {
  const entry = {
    char: cleanString(raw?.char),
    pinyin: cleanString(raw?.pinyin).toLowerCase(),
    words: Array.isArray(raw?.words)
      ? raw.words.filter((word) => typeof word === 'string').map(cleanString)
      : [],
    meaning: cleanString(raw?.meaning),
    category: cleanString(raw?.category) || 'custom',
  };
  const issues = [];
  const readings = getReadings(entry.char);

  if (!singleCharacter.test(entry.char)) {
    issues.push('汉字必须是单个汉字。');
  } else if (readings.length === 0) {
    issues.push('本地词典中没有这个汉字的读音，请更换常用汉字。');
  }
  if (requireStrokes && singleCharacter.test(entry.char) && !hasStrokeData(entry.char)) {
    issues.push('尚未收录这个字的笔顺，请选择有笔顺的常用字。');
  }
  if (!entry.pinyin || !readings.includes(entry.pinyin)) {
    issues.push('拼音必须与本地词典中的带调拼音一致。');
  }
  if (!Array.isArray(raw?.words) || raw.words.length < 1 || raw.words.length > 3
    || raw.words.some((word) => typeof word !== 'string')) {
    issues.push('组词必须是包含 1 至 3 个词语的字符串数组。');
  }
  for (const word of entry.words) {
    if (!wordCharacters.test(word) || !word.includes(entry.char) || !entry.char) {
      issues.push(`组词“${word}”必须由 2 至 6 个汉字组成，并包含该汉字。`);
      continue;
    }
    const wordReadings = pinyin(word, readingOptions);
    if (Array.from(word).some((char, index) => char === entry.char
      && wordReadings[index] !== entry.pinyin)) {
      issues.push(`组词“${word}”中该字的读音与所填拼音不一致，请注意多音字和轻声。`);
    }
  }
  const meaningLength = Array.from(entry.meaning).length;
  if (meaningLength < 3 || meaningLength > 60) {
    issues.push('释义长度必须是 3 至 60 个字符。');
  }
  if (!CATEGORIES.some(({ id }) => id === entry.category)) {
    issues.push('请选择有效的汉字分类。');
  }
  if (unsuitableContent.test([entry.char, ...entry.words, entry.meaning].join(' '))) {
    issues.push('内容含有明显不适合儿童的词语，请进行人工适龄审核。');
  }
  return { entry, issues };
}

export function prepareCandidates(rawEntries, existingEntries, pending = []) {
  if (!Array.isArray(rawEntries) || rawEntries.length > 20) {
    throw new Error('每次请提供一个最多包含 20 条汉字的数组。');
  }
  const seen = new Set([
    ...existingEntries.map((entry) => entry.char),
    ...pending.filter((candidate) => candidate.status === 'pending')
      .map((candidate) => candidate.entry.char),
  ]);
  return rawEntries.map((raw) => {
    const { entry, issues } = validateEntry(raw);
    const invalid = issues.length > 0;
    const duplicate = seen.has(entry.char);
    if (duplicate) issues.push('该汉字已存在于字库或待审核列表中。');
    if (singleCharacter.test(entry.char)) seen.add(entry.char);
    return {
      id: crypto.randomUUID(),
      entry,
      issues,
      status: invalid ? 'invalid' : duplicate ? 'duplicate' : 'pending',
    };
  });
}

export function approveCandidates(candidates, selectedIds, existingEntries) {
  const selected = new Set(selectedIds ?? []);
  const seen = new Set(existingEntries.map((entry) => entry.char));
  const added = [];
  const remaining = [];
  for (const candidate of candidates) {
    if (candidate.status !== 'pending' || !selected.has(candidate.id)) {
      remaining.push(candidate);
      continue;
    }
    const { entry, issues } = validateEntry(candidate.entry);
    if (issues.length > 0) {
      remaining.push({ ...candidate, entry, issues, status: 'invalid' });
    } else if (seen.has(entry.char)) {
      remaining.push({
        ...candidate,
        entry,
        issues: ['该汉字已在正式字库中，不能重复添加。'],
        status: 'duplicate',
      });
    } else {
      seen.add(entry.char);
      added.push(entry);
    }
  }
  return { added, candidates: remaining };
}
