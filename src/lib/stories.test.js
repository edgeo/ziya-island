import test from 'node:test';
import assert from 'node:assert/strict';
import { BUILTIN_CHARACTERS } from './dictionary.js';
import { CHARACTER_STORIES, getCharacterStory, validateCharacterStory } from './stories.js';

test('全部内置汉字都有独立、可用的三幅故事配置', () => {
  assert.deepEqual(new Set(Object.keys(CHARACTER_STORIES)), new Set(BUILTIN_CHARACTERS.map(entry => entry.char)));
  for (const entry of BUILTIN_CHARACTERS) {
    const story = getCharacterStory(entry);
    assert.equal(story, CHARACTER_STORIES[entry.char]);
    assert.deepEqual(validateCharacterStory(story), [], entry.char);
    assert.ok(story.frames.at(-1).includes(entry.char), `${entry.char} 最后一幅应点明汉字`);
  }
});

test('象形示意附参考出处，数量与部件联想不伪装为古文字演变', () => {
  const pictographs = Object.entries(CHARACTER_STORIES).filter(([, story]) => story.kind === 'pictograph');
  assert.deepEqual(pictographs.map(([char]) => char), ['日', '月', '山', '水', '火', '木']);
  for (const [char, story] of pictographs) {
    assert.equal(new URL(story.source.url).searchParams.get('word'), char);
    assert.match(story.source.title, /汉语多功能字库|漢語多功能字庫/);
  }
  for (const [char, story] of Object.entries(CHARACTER_STORIES)) {
    if (story.kind !== 'pictograph') assert.ok(!story.frames.some(text => /甲骨文|古人造|字源|演变/.test(text)), char);
  }
  for (const [index, char] of Array.from('一二三四五六七八九十').entries()) {
    assert.equal(CHARACTER_STORIES[char].kind, 'count');
    assert.equal(CHARACTER_STORIES[char].count, index + 1);
  }
});

test('新批准词条没有故事配置时用已审核词义演示，不修改字库或进度', () => {
  const entry = { char: '春', words: ['春天', '春风'], meaning: '花草开始生长的季节。' };
  const before = structuredClone(entry);
  const first = getCharacterStory(entry);
  assert.deepEqual(first, { kind: 'meaning', scene: 'book', frames: ['春天', entry.meaning, '一起读：“春”。'] });
  assert.deepEqual(validateCharacterStory(first), []);
  first.frames[0] = '测试修改';
  assert.equal(getCharacterStory(entry).frames[0], '春天');
  assert.deepEqual(entry, before);
});

test('无效故事、无来源的象形说明、错误部件和数量均可被检查发现', () => {
  for (const story of [
    null, {}, { kind: 'unknown' },
    { kind: 'meaning', scene: 'missing', frames: ['一', '二', '三'] },
    { kind: 'meaning', scene: 'book', frames: ['一', '二'] },
    { kind: 'meaning', scene: 'book', frames: ['一', '', '三'] },
    { kind: 'meaning', scene: 'book', frames: ['一', '二', '三'], durationMs: 0 },
    { kind: 'pictograph', scene: 'book', frames: ['一', '二', '三'] },
    { kind: 'components', scene: 'book', frames: ['一', '二', '三'], parts: ['木', '<script>'], layout: 'horizontal' },
    { kind: 'count', scene: 'seeds', frames: ['一', '二', '三'], count: 11 },
    { kind: 'meaning', scene: 'book', frames: ['一', '二', '三'], sketch: ['<svg onload=alert(1)>'] },
  ]) assert.ok(validateCharacterStory(story).length > 0, JSON.stringify(story));
});
