import { getReadings } from './dictionary.js'

export function shuffle(items, random = Math.random) {
  const result = [...items]
  for (let index = result.length - 1; index > 0; index -= 1) {
    const next = Math.floor(random() * (index + 1))
    ;[result[index], result[next]] = [result[next], result[index]]
  }
  return result
}

export function createRound(entries, { mode = 'mixed', level = 1, random = Math.random, targets, optionCount = 4 } = {}) {
  const start = (level - 1) * 5
  return shuffle(targets ?? entries.slice(start, start + 5), random).map((answer, index) => {
    const kind = mode === 'mixed' ? (index % 2 === 0 ? 'pinyin' : 'word') : mode
    const word = kind === 'word' ? answer.words.find((value) => value.includes(answer.char)) : null
    const distractors = entries.filter((entry) => entry.char !== answer.char
      && entry.pinyin !== answer.pinyin
      && !getReadings(entry.char).includes(answer.pinyin))

    // 合法干扰字不足时保留较少选项，避免同音字让题目出现多解。
    return {
      id: `${level}-${index + 1}-${answer.char}`,
      answer,
      options: shuffle([answer, ...shuffle(distractors, random).slice(0, optionCount - 1)], random),
      kind,
      prompt: kind === 'pinyin' ? answer.pinyin : word.replace(answer.char, '□'),
      word,
    }
  })
}
