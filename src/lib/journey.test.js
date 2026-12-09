import test from 'node:test'
import assert from 'node:assert/strict'
import { getJourney, JOURNEY_SIZE } from './journey.js'

const entries = Array.from({ length: 8 }, (_, index) => ({ char: String.fromCodePoint(0x4e00 + index) }))
const progress = (overrides = {}) => ({ known: [], traced: [], reviewedThrough: 0, ...overrides })

test('旅程每三字一组，从 reviewedThrough 开始且不修改输入', () => {
  assert.equal(JOURNEY_SIZE, 3)
  const state = progress({ reviewedThrough: 3 })
  const original = structuredClone({ entries, state })
  assert.deepEqual(getJourney(entries, state), {
    start: 3,
    end: 6,
    batch: entries.slice(3, 6),
    next: entries[3],
    readyForReview: false,
    complete: false,
    chapter: 2,
  })
  assert.deepEqual({ entries, state }, original)
})

test('逐字认识和描红后才开放复习，复习确认前不进入下一组', () => {
  const state = progress()
  for (let start = 0; start < entries.length; start += JOURNEY_SIZE) {
    const batch = entries.slice(start, start + JOURNEY_SIZE)
    for (const entry of batch) {
      assert.equal(getJourney(entries, state).next, entry)
      state.known.push(entry.char)
      assert.equal(getJourney(entries, state).next, entry)
      assert.equal(getJourney(entries, state).readyForReview, false)
      state.traced.push(entry.char)
    }
    const review = getJourney(entries, state)
    assert.equal(review.start, start)
    assert.equal(review.end, Math.min(start + JOURNEY_SIZE, entries.length))
    assert.deepEqual(review.batch, batch)
    assert.equal(review.next, undefined)
    assert.equal(review.readyForReview, true)
    assert.equal(review.complete, false)
    state.reviewedThrough = review.end
  }
  assert.equal(getJourney(entries, state).complete, true)
})

test('旧版认识记录和五题关卡不跳过未描红字，也不推断复习进度', () => {
  const state = progress({ known: entries.map(({ char }) => char), completedLevels: [1, 2] })
  delete state.reviewedThrough
  const journey = getJourney(entries, state)
  assert.equal(journey.start, 0)
  assert.equal(journey.chapter, 1)
  assert.equal(journey.next, entries[0])
  assert.equal(journey.readyForReview, false)
})

test('next 跳过已认识且已描红的字，只有描红的字仍需学习', () => {
  const state = progress({ known: [entries[0].char], traced: [entries[0].char, entries[1].char] })
  assert.equal(getJourney(entries, state).next, entries[1])
  state.known.push(entries[1].char)
  assert.equal(getJourney(entries, state).next, entries[2])
})

test('尾组不足三字时保留原长度，不补字', () => {
  const journey = getJourney(entries, progress({ reviewedThrough: 6 }))
  assert.deepEqual(journey.batch, entries.slice(6))
  assert.equal(journey.start, 6)
  assert.equal(journey.end, 8)
  assert.equal(journey.chapter, 3)
  assert.equal(journey.complete, false)
})

test('尾组复习完成后追加批准词条，从已复习数量继续', () => {
  const approved = entries.slice(0, 5)
  const state = progress({
    reviewedThrough: approved.length,
    known: approved.map(({ char }) => char),
    traced: approved.map(({ char }) => char),
  })
  assert.equal(getJourney(approved, state).complete, true)
  const journey = getJourney(entries, state)
  assert.equal(journey.start, 5)
  assert.equal(journey.end, 8)
  assert.deepEqual(journey.batch, entries.slice(5))
  assert.equal(journey.next, entries[5])
  assert.equal(journey.chapter, 2)
  assert.equal(journey.complete, false)
})

test('全部完成、超出字库和空字库都返回空批次且不开放复习', () => {
  for (const [bank, reviewedThrough] of [[entries, entries.length], [entries, 20], [[], 0]]) {
    const journey = getJourney(bank, progress({ reviewedThrough }))
    assert.deepEqual(journey, {
      start: bank.length,
      end: bank.length,
      batch: [],
      next: undefined,
      readyForReview: false,
      complete: true,
      chapter: Math.floor(bank.length / JOURNEY_SIZE) + 1,
    })
  }
})
