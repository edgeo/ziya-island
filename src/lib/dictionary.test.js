import test from 'node:test';
import assert from 'node:assert/strict';
import {
  BUILTIN_CHARACTERS,
  CATEGORIES,
  getReadings,
  validateEntry,
  prepareCandidates,
  approveCandidates,
} from './dictionary.js';

const spring = { char: '春', pinyin: 'chūn', words: ['春天', '春风'], meaning: '一年里花草开始生长的季节。' };

test('内置字库有六类各十字，全部通过本地读音和组词校验', () => {
  assert.equal(BUILTIN_CHARACTERS.length, 60);
  assert.equal(new Set(BUILTIN_CHARACTERS.map((entry) => entry.char)).size, 60);
  assert.deepEqual(BUILTIN_CHARACTERS[0], {
    char: '日', pinyin: 'rì', words: ['日出', '日光'], meaning: '天上发光发热的太阳。', category: 'nature',
  });
  assert.deepEqual(CATEGORIES.map(({ id }) => id), [
    'nature', 'life', 'people', 'numbers', 'animals', 'actions', 'custom',
  ]);
  assert.equal(CATEGORIES.at(-1).label, '新增汉字');
  for (const { id } of CATEGORIES.slice(0, 6)) {
    assert.equal(BUILTIN_CHARACTERS.filter((entry) => entry.category === id).length, 10);
  }
  for (const entry of BUILTIN_CHARACTERS) {
    assert.deepEqual(validateEntry(entry).issues, [], entry.char);
  }
});

test('新汉字默认进入新增分类，拼音使用本地真实带调读音', () => {
  assert.deepEqual(validateEntry(spring), { entry: { ...spring, category: 'custom' }, issues: [] });
  assert.ok(getReadings('行').includes('xíng'));
  assert.ok(getReadings('行').includes('háng'));
  assert.ok(validateEntry({ ...spring, pinyin: 'chǔn' }).issues.some((issue) => issue.includes('拼音')));
  assert.ok(validateEntry({ ...spring, pinyin: 'chun' }).issues.some((issue) => issue.includes('拼音')));
  assert.deepEqual(getReadings('𰻞'), []);
  for (const char of ['A', '日月', '𰻞']) {
    assert.ok(validateEntry({ ...spring, char }).issues.length > 0, char);
  }
});

test('组词逐字核对多音字、轻声和长度，禁止不适龄内容', () => {
  const walking = { char: '行', pinyin: 'xíng', words: ['行走'], meaning: '向前走路的动作。' };
  assert.deepEqual(validateEntry(walking).issues, []);
  assert.ok(validateEntry({ ...walking, words: ['银行'] }).issues.some((issue) => issue.includes('读音')));
  assert.ok(validateEntry({ char: '子', pinyin: 'zǐ', words: ['孩子'], meaning: '爸爸妈妈的孩子。' })
    .issues.some((issue) => issue.includes('轻声')));
  for (const words of [[], ['春'], ['春天来了花开了'], ['秋天'], ['春天', 1], ['春天', '春风', '春雨', '春光']]) {
    assert.ok(validateEntry({ ...spring, words }).issues.length > 0);
  }
  assert.ok(validateEntry({ ...spring, meaning: '含有色情内容的解释。' }).issues.some((issue) => issue.includes('适龄')));
  assert.ok(validateEntry({ ...spring, meaning: '描述杀人的事情。' }).issues.some((issue) => issue.includes('适龄')));
  assert.deepEqual(validateEntry({ ...spring, meaning: '好'.repeat(60) }).issues, []);
  assert.ok(validateEntry({ ...spring, meaning: '好'.repeat(61) }).issues.some((issue) => issue.includes('释义')));
  assert.ok(validateEntry({ ...spring, meaning: '好啊' }).issues.some((issue) => issue.includes('释义')));
});

test('损坏输入保留可展示的字符串，组词不静默接受非字符串', () => {
  const { entry, issues } = validateEntry({ char: {}, pinyin: [], words: ['春天', 42], meaning: null });
  assert.deepEqual(entry, { char: '', pinyin: '', words: ['春天'], meaning: '', category: 'custom' });
  assert.ok(issues.length > 0);
  assert.ok(validateEntry(null).issues.length > 0);
  assert.ok(validateEntry({ ...spring, category: 'unknown' }).issues.some((issue) => issue.includes('分类')));
});

test('候选按汉字检查现有字库、本批和待审核列表的重复', () => {
  const currentDuplicate = prepareCandidates([BUILTIN_CHARACTERS[0]], BUILTIN_CHARACTERS);
  assert.equal(currentDuplicate[0].status, 'duplicate');
  const batch = prepareCandidates([spring, spring], BUILTIN_CHARACTERS);
  assert.deepEqual(batch.map((candidate) => candidate.status), ['pending', 'duplicate']);
  assert.notEqual(batch[0].id, batch[1].id);
  assert.match(batch[0].id, /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i);
  assert.equal(prepareCandidates([spring], BUILTIN_CHARACTERS, batch)[0].status, 'duplicate');
  const walking = { char: '行', pinyin: 'xíng', words: ['行走'], meaning: '向前走路的动作。' };
  const bank = { char: '行', pinyin: 'háng', words: ['银行'], meaning: '办理存钱取钱等业务的地方。' };
  assert.equal(prepareCandidates([bank], [walking])[0].status, 'duplicate');
  assert.throws(() => prepareCandidates(Array(21).fill(spring), []), /最多.*20/);
  assert.throws(() => prepareCandidates({}, []), /数组/);
});

test('没有人工选中不入库，批准后移出候选且再次批准不重复', () => {
  const candidates = prepareCandidates([spring], BUILTIN_CHARACTERS);
  assert.deepEqual(approveCandidates(candidates, [], BUILTIN_CHARACTERS), { added: [], candidates });
  assert.equal(approveCandidates(candidates, undefined, BUILTIN_CHARACTERS).added.length, 0);
  const approved = approveCandidates(candidates, [candidates[0].id], BUILTIN_CHARACTERS);
  assert.deepEqual(approved.added, [{ ...spring, category: 'custom' }]);
  assert.deepEqual(approved.candidates, []);
  const repeated = approveCandidates(candidates, [candidates[0].id], [...BUILTIN_CHARACTERS, ...approved.added]);
  assert.deepEqual(repeated.added, []);
  assert.equal(repeated.candidates[0].status, 'duplicate');
  assert.equal(candidates[0].status, 'pending');
});

test('批准只接受 pending，并重新校验内容及同次批准的重复字', () => {
  const [candidate] = prepareCandidates([spring], []);
  for (const status of ['invalid', 'duplicate']) {
    assert.equal(approveCandidates([{ ...candidate, status }], [candidate.id], []).added.length, 0);
  }
  const changed = { ...candidate, entry: { ...candidate.entry, pinyin: 'cuò' } };
  const invalid = approveCandidates([changed], [changed.id], []);
  assert.equal(invalid.added.length, 0);
  assert.equal(invalid.candidates[0].status, 'invalid');
  const other = { ...candidate, id: crypto.randomUUID() };
  const result = approveCandidates([candidate, other], [candidate.id, other.id], []);
  assert.equal(result.added.length, 1);
  assert.equal(result.candidates[0].status, 'duplicate');
});
