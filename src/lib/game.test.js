import test from 'node:test'
import assert from 'node:assert/strict'
import { getReadings } from './dictionary.js'
import { createRound, shuffle } from './game.js'

const makeEntry = (char, pinyin, word) => ({ char, pinyin, words: [word], meaning: `${char}的意思`, category: 'custom' })
const entries = [
  makeEntry('山', 'shān', '山水'),
  makeEntry('水', 'shuǐ', '河水'),
  makeEntry('火', 'huǒ', '火山'),
  makeEntry('木', 'mù', '木头'),
  makeEntry('日', 'rì', '日光'),
  makeEntry('月', 'yuè', '月光'),
  makeEntry('人', 'rén', '人口'),
  makeEntry('口', 'kǒu', '人口'),
  makeEntry('大', 'dà', '大人'),
  makeEntry('小', 'xiǎo', '小山'),
  makeEntry('土', 'tǔ', '泥土'),
  makeEntry('天', 'tiān', '天空'),
  makeEntry('目', 'mù', '目光'),
]

function seededRandom(seed) {
  let state = seed >>> 0
  return () => {
    state = (Math.imul(state, 1664525) + 1013904223) >>> 0
    return state / 2 ** 32
  }
}

test('shuffle 返回新数组、保留元素且不修改输入', () => {
  const original = [1, 2, 3, 4, 5]
  const result = shuffle(original, () => 0)
  assert.deepEqual(original, [1, 2, 3, 4, 5])
  assert.notStrictEqual(result, original)
  assert.deepEqual([...result].sort(), original)
  assert.notDeepEqual(result, original)
  assert.deepEqual(shuffle([], () => 0), [])
})

test('每题答案恰好一次，四个选项唯一，默认题型交替', () => {
  const original = structuredClone(entries)
  const questions = createRound(entries, { random: seededRandom(7) })
  assert.equal(questions.length, 5)
  assert.deepEqual(questions.map(({ kind }) => kind), ['pinyin', 'word', 'pinyin', 'word', 'pinyin'])
  assert.equal(new Set(questions.map(({ id }) => id)).size, questions.length)
  for (const question of questions) {
    assert.equal(question.options.length, 4)
    assert.equal(new Set(question.options.map(({ char }) => char)).size, 4)
    assert.equal(question.options.filter(({ char }) => char === question.answer.char).length, 1)
    if (question.kind === 'pinyin') {
      assert.equal(question.prompt, question.answer.pinyin)
      assert.equal(question.word, null)
    } else {
      assert.equal(question.word, question.answer.words[0])
      assert.equal(question.prompt, question.word.replace(question.answer.char, '□'))
    }
  }
  assert.deepEqual(entries, original)
})

test('拼音与词语模式都排除同音字及多音字的其他读音', () => {
  const bank = [makeEntry('航', 'háng', '航行'), makeEntry('行', 'xíng', '行走'), ...entries]
  assert.ok(getReadings('行').includes('háng'))
  for (const mode of ['pinyin', 'word']) {
    const questions = createRound(bank, { mode, random: seededRandom(4) })
    const question = questions.find(({ answer }) => answer.char === '航')
    assert.ok(question)
    assert.ok(!question.options.some(({ char }) => char === '行'))
    assert.ok(questions.every(({ kind }) => kind === mode))
    for (const item of questions) {
      for (const option of item.options.filter(({ char }) => char !== item.answer.char)) {
        assert.notEqual(option.pinyin, item.answer.pinyin)
        assert.ok(!getReadings(option.char).includes(item.answer.pinyin))
      }
    }
  }
})

test('词语只替换目标字的第一次出现', () => {
  const bank = [makeEntry('人', 'rén', '人人'), ...entries.filter(({ char }) => char !== '人')]
  const question = createRound(bank, { mode: 'word' }).find(({ answer }) => answer.char === '人')
  assert.equal(question.word, '人人')
  assert.equal(question.prompt, '□人')
})

test('关卡每五字分组，尾关不补题，增加词条自动扩展关卡', () => {
  const targets = []
  for (let level = 1; level <= 3; level += 1) {
    const questions = createRound(entries, { level, random: seededRandom(level) })
    assert.equal(questions.length, level === 3 ? 3 : 5)
    assert.deepEqual(new Set(questions.map(({ answer }) => answer.char)), new Set(entries.slice((level - 1) * 5, level * 5).map(({ char }) => char)))
    targets.push(...questions.map(({ answer }) => answer.char))
  }
  assert.equal(new Set(targets).size, entries.length)
  assert.deepEqual(createRound(entries, { level: 4 }), [])
  const expanded = [...entries, makeEntry('田', 'tián', '田地'), makeEntry('禾', 'hé', '禾苗'), makeEntry('石', 'shí', '石头')]
  const nextLevel = createRound(expanded, { level: 4 })
  assert.equal(nextLevel.length, 1)
  assert.equal(nextLevel[0].answer.char, '石')
})

test('干扰选项可以来自其他关卡，小字库不重复凑选项', () => {
  const question = createRound(entries, { level: 3, random: () => 0 })[0]
  assert.ok(question.options.some(({ char }) => entries.slice(0, 10).some((entry) => entry.char === char)))
  assert.deepEqual(createRound([]), [])
  const single = createRound(entries.slice(0, 1))
  assert.equal(single[0].options.length, 1)
  assert.equal(single[0].options[0].char, entries[0].char)
})

test('指定三字目标优先于旧关卡分组，打乱目标且仅从已学习字库取三选项', () => {
  const learnedEntries = entries.slice(0, 8)
  const targets = entries.slice(5, 8)
  const original = structuredClone({ learnedEntries, targets })
  const questions = createRound(learnedEntries, { targets, optionCount: 3, level: 3, random: () => 0 })

  assert.equal(questions.length, 3)
  assert.deepEqual(new Set(questions.map(({ answer }) => answer.char)), new Set(targets.map(({ char }) => char)))
  assert.notDeepEqual(questions.map(({ answer }) => answer.char), targets.map(({ char }) => char))
  assert.deepEqual(questions.map(({ kind }) => kind), ['pinyin', 'word', 'pinyin'])
  for (const question of questions) {
    assert.equal(question.options.length, 3)
    assert.equal(new Set(question.options.map(({ char }) => char)).size, 3)
    assert.ok(question.options.every((option) => learnedEntries.includes(option)))
    assert.equal(question.options.filter(({ char }) => char === question.answer.char).length, 1)
    for (const option of question.options.filter(({ char }) => char !== question.answer.char)) {
      assert.notEqual(option.pinyin, question.answer.pinyin)
      assert.ok(!getReadings(option.char).includes(question.answer.pinyin))
    }
  }
  assert.deepEqual({ learnedEntries, targets }, original)
  assert.equal(createRound(learnedEntries, { targets })[0].options.length, 4)
  assert.deepEqual(createRound(learnedEntries, { targets: [], optionCount: 3 }), [])
})

test('指定目标的三选项题也排除同音字与多音字，合法干扰项不足时不凑数', () => {
  const target = makeEntry('航', 'háng', '航行')
  const learnedEntries = [target, makeEntry('行', 'xíng', '行走'), entries[0]]
  for (const mode of ['pinyin', 'word']) {
    const [question] = createRound(learnedEntries, { targets: [target], optionCount: 3, mode })
    assert.equal(question.kind, mode)
    assert.deepEqual(new Set(question.options.map(({ char }) => char)), new Set(['航', '山']))
  }
  const homophones = [makeEntry('木', 'mù', '木头'), makeEntry('目', 'mù', '目光')]
  const [question] = createRound(homophones, { targets: homophones.slice(0, 1), optionCount: 3 })
  assert.deepEqual(question.options, [homophones[0]])
})

test('同音字占满字库时仍不把歧义字用作干扰项', () => {
  const bank = [
    makeEntry('木', 'mù', '木头'),
    makeEntry('目', 'mù', '目光'),
    makeEntry('牧', 'mù', '牧场'),
    makeEntry('山', 'shān', '山水'),
  ]
  for (const mode of ['pinyin', 'word']) {
    const question = createRound(bank, { mode }).find(({ answer }) => answer.char === '木')
    assert.equal(question.options.length, 2)
    assert.deepEqual(new Set(question.options.map(({ char }) => char)), new Set(['木', '山']))
  }
})

test('100 个可复现随机种子保持题目、答案与读音约束', () => {
  const orderings = new Set()
  for (let seed = 0; seed < 100; seed += 1) {
    for (const mode of ['mixed', 'pinyin', 'word']) {
      for (let level = 1; level <= 3; level += 1) {
        const questions = createRound(entries, { mode, level, random: seededRandom(seed) })
        orderings.add(questions.map(({ answer }) => answer.char).join(''))
        for (const question of questions) {
          assert.equal(question.options.length, 4)
          assert.equal(new Set(question.options.map(({ char }) => char)).size, 4)
          assert.equal(question.options.filter(({ char }) => char === question.answer.char).length, 1)
          for (const option of question.options.filter(({ char }) => char !== question.answer.char)) {
            assert.ok(!getReadings(option.char).includes(question.answer.pinyin))
          }
        }
      }
    }
  }
  assert.ok(orderings.size > 3)
})
