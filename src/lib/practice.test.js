import test from 'node:test'
import assert from 'node:assert/strict'
import { getDailyPractice, recordDailyPractice } from './practice.js'

test('旧进度和初始记录的每日统计为空，第一次完成保留全部已有进度', () => {
  const now = new Date(2026, 11, 9, 12)
  const legacy = Object.freeze({
    version: 1, known: Object.freeze(['日']), traced: Object.freeze(['日']), stars: 8,
    completedLevels: Object.freeze([1]), reviewedThrough: 3, sound: false, lastChar: '日',
  })
  const expected = { count: 0, goal: 3, streak: 0 }
  assert.deepEqual(getDailyPractice(legacy, now), expected)
  assert.deepEqual(getDailyPractice({ ...legacy, activity: { date: '', characters: [], streak: 0 } }, now), expected)
  const next = recordDailyPractice(legacy, '日', now)
  assert.deepEqual(next, { ...legacy, activity: { date: '2026-12-09', characters: ['日'], streak: 1 } })
  assert.equal(Object.hasOwn(legacy, 'activity'), false)
  assert.equal(now.getTime(), new Date(2026, 11, 9, 12).getTime())
})

test('同一天同一字不重复计数，新字超过三个仍保留实际数量且不修改输入', () => {
  const now = new Date(2026, 11, 9, 12)
  const activity = Object.freeze({ date: '2026-12-09', characters: Object.freeze(['日']), streak: 7 })
  const original = Object.freeze({ known: Object.freeze(['日']), stars: 8, activity })
  assert.equal(recordDailyPractice(original, '日', now), original)
  let progress = original
  for (const char of ['月', '山', '月', '水']) progress = recordDailyPractice(progress, char, now)
  assert.deepEqual(progress.activity, { date: '2026-12-09', characters: ['日', '月', '山', '水'], streak: 7 })
  assert.deepEqual(getDailyPractice(progress, now), { count: 4, goal: 3, streak: 7 })
  assert.deepEqual(original.activity, { date: '2026-12-09', characters: ['日'], streak: 7 })
  assert.notEqual(progress.activity, original.activity)
  assert.notEqual(progress.activity.characters, original.activity.characters)
})

test('统计只计当天唯一汉字，仅当天和昨天保留连续天数', () => {
  const now = new Date(2026, 11, 9, 12)
  for (const [date, count, streak] of [
    ['2026-12-09', 2, 5], ['2026-12-08', 0, 5], ['2026-12-07', 0, 0], ['2026-12-10', 0, 0],
  ]) {
    const progress = { activity: { date, characters: ['日', '月', '日'], streak: 5 } }
    const original = structuredClone(progress)
    assert.deepEqual(getDailyPractice(progress, now), { count, goal: 3, streak })
    assert.deepEqual(progress, original)
  }
})

test('本地午夜清零当日数量，同一字在新的一天重新计数且延续连续天数', () => {
  const beforeMidnight = new Date(2026, 11, 9, 23, 59, 59, 999)
  const afterMidnight = new Date(2026, 11, 10, 0, 0, 0, 0)
  const first = recordDailyPractice({}, '日', beforeMidnight)
  assert.deepEqual(first.activity, { date: '2026-12-09', characters: ['日'], streak: 1 })
  assert.deepEqual(getDailyPractice(first, afterMidnight), { count: 0, goal: 3, streak: 1 })
  const next = recordDailyPractice(first, '日', afterMidnight)
  assert.deepEqual(next.activity, { date: '2026-12-10', characters: ['日'], streak: 2 })
  assert.deepEqual(getDailyPractice(next, afterMidnight), { count: 1, goal: 3, streak: 2 })
  assert.deepEqual(first.activity, { date: '2026-12-09', characters: ['日'], streak: 1 })
  assert.equal(beforeMidnight.getTime(), new Date(2026, 11, 9, 23, 59, 59, 999).getTime())
  assert.equal(afterMidnight.getTime(), new Date(2026, 11, 10, 0, 0, 0, 0).getTime())
})

test('连续本地日完成第一个字即增加连续天数，中断一天后从一开始', () => {
  const first = recordDailyPractice({}, '日', new Date(2026, 11, 7, 12))
  const second = recordDailyPractice(first, '月', new Date(2026, 11, 8, 12))
  const third = recordDailyPractice(second, '山', new Date(2026, 11, 9, 12))
  assert.deepEqual(third.activity, { date: '2026-12-09', characters: ['山'], streak: 3 })
  assert.deepEqual(getDailyPractice(third, new Date(2026, 11, 11, 12)), { count: 0, goal: 3, streak: 0 })
  const restarted = recordDailyPractice(third, '水', new Date(2026, 11, 11, 12))
  assert.deepEqual(restarted.activity, { date: '2026-12-11', characters: ['水'], streak: 1 })
  assert.equal(third.activity.streak, 3)
})

test('跨年、闰日、普通二月和夏令时边界均按相邻本地日期延续', () => {
  for (const [previous, now, date] of [
    [new Date(2026, 11, 31, 23), new Date(2027, 0, 1, 0, 30), '2027-01-01'],
    [new Date(2024, 1, 28, 23), new Date(2024, 1, 29, 0, 30), '2024-02-29'],
    [new Date(2024, 1, 29, 23), new Date(2024, 2, 1, 0, 30), '2024-03-01'],
    [new Date(2026, 1, 28, 23), new Date(2026, 2, 1, 0, 30), '2026-03-01'],
    [new Date(2026, 2, 8, 0, 30), new Date(2026, 2, 9, 0, 30), '2026-03-09'],
    [new Date(2026, 10, 1, 0, 30), new Date(2026, 10, 2, 0, 30), '2026-11-02'],
  ]) {
    const first = recordDailyPractice({}, '日', previous)
    assert.deepEqual(getDailyPractice(first, now), { count: 0, goal: 3, streak: 1 })
    const next = recordDailyPractice(first, '月', now)
    assert.deepEqual(next.activity, { date, characters: ['月'], streak: 2 })
  }
})
