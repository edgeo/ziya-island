import test from 'node:test'
import assert from 'node:assert/strict'
import { DEFAULT_PROGRESS, loadLocalState, saveLocalState } from './storage.js'

const KEY = 'ziya-island:v1'
const makeEntry = (char = '春', pinyin = 'chūn', word = '春天') => ({ char, pinyin, words: [word], meaning: `${char}的意思`, category: 'custom' })
const freshState = () => ({
  progress: {
    ...DEFAULT_PROGRESS, known: [], traced: [], completedLevels: [],
    activity: { ...DEFAULT_PROGRESS.activity, characters: [] },
  },
  customEntries: [],
  pending: [],
  settings: { endpoint: '', model: '' },
})

function memoryStorage(initial = {}) {
  const data = new Map(Object.entries(initial))
  const writes = []
  return {
    data,
    writes,
    getItem: (key) => data.get(key) ?? null,
    setItem(key, value) {
      writes.push(key)
      data.set(key, value)
    },
  }
}

test('缺失存档返回独立默认值，不写入存储', () => {
  const storage = memoryStorage()
  const first = loadLocalState(storage)
  assert.deepEqual(first, { ...freshState(), warning: null })
  assert.notEqual(first.progress.traced, DEFAULT_PROGRESS.traced)
  assert.notEqual(first.progress.activity, DEFAULT_PROGRESS.activity)
  assert.notEqual(first.progress.activity.characters, DEFAULT_PROGRESS.activity.characters)
  first.progress.known.push('山')
  first.progress.traced.push('山')
  first.progress.completedLevels.push(1)
  first.progress.reviewedThrough = 3
  first.progress.activity.date = '2026-12-09'
  first.progress.activity.characters.push('山')
  first.progress.activity.streak = 1
  first.customEntries.push(makeEntry())
  const second = loadLocalState(storage)
  assert.deepEqual(second, { ...freshState(), warning: null })
  assert.notEqual(first.progress.traced, second.progress.traced)
  assert.notEqual(first.progress.activity, second.progress.activity)
  assert.notEqual(first.progress.activity.characters, second.progress.activity.characters)
  assert.deepEqual(DEFAULT_PROGRESS.known, [])
  assert.deepEqual(DEFAULT_PROGRESS.traced, [])
  assert.deepEqual(DEFAULT_PROGRESS.completedLevels, [])
  assert.equal(DEFAULT_PROGRESS.reviewedThrough, 0)
  assert.deepEqual(DEFAULT_PROGRESS.activity, { date: '', characters: [], streak: 0 })
  assert.equal(storage.writes.length, 0)
})

test('存档正常往返，仅写入统一 key 并保留其他数据', () => {
  const storage = memoryStorage({ unrelated: '保留' })
  const state = freshState()
  state.progress = {
    version: 1, known: ['山', '水'], traced: ['山'], stars: 9, completedLevels: [1, 2],
    reviewedThrough: 3, activity: { date: '2026-12-09', characters: ['山', '水'], streak: 4 },
    sound: false, lastChar: '水',
  }
  state.customEntries = [makeEntry()]
  state.pending = [{ id: 'draft-1', entry: makeEntry('秋', 'qiū', '秋天'), issues: [], status: 'pending' }]
  state.settings = { endpoint: 'https://example.com/v1', model: 'test-model' }
  assert.equal(saveLocalState(state, storage), null)
  assert.deepEqual(loadLocalState(storage), { ...state, warning: null })
  assert.deepEqual(storage.writes, [KEY])
  assert.equal(storage.data.get('unrelated'), '保留')
})

test('描红汉字读取和保存时去重', () => {
  const state = freshState()
  state.progress.traced = ['水', '山', '水']
  const storage = memoryStorage({ [KEY]: JSON.stringify(state) })
  assert.deepEqual(loadLocalState(storage), { ...state, progress: { ...state.progress, traced: ['水', '山'] }, warning: null })
  assert.equal(storage.writes.length, 0)
  assert.equal(saveLocalState(state, storage), null)
  assert.deepEqual(JSON.parse(storage.getItem(KEY)).progress.traced, ['水', '山'])
  assert.deepEqual(loadLocalState(storage).progress.traced, ['水', '山'])
  assert.deepEqual(state.progress.traced, ['水', '山', '水'])
})

test('真实旧存档缺少 traced、reviewedThrough 和 activity 时补默认值，保留旧数据并允许再次保存', () => {
  const legacy = {
    progress: { version: 1, known: ['山', '水'], stars: 9, completedLevels: [1, 2], sound: false, lastChar: '水' },
    customEntries: [makeEntry()],
    pending: [{ id: 'draft-1', entry: makeEntry('秋', 'qiū', '秋天'), issues: [], status: 'pending' }],
    settings: { endpoint: 'https://example.com/v1', model: 'test-model' },
  }
  assert.equal(Object.hasOwn(legacy.progress, 'traced'), false)
  assert.equal(Object.hasOwn(legacy.progress, 'activity'), false)
  const raw = JSON.stringify(legacy)
  const storage = memoryStorage({ [KEY]: raw })
  const migrated = {
    ...legacy,
    progress: { ...legacy.progress, traced: [], reviewedThrough: 0, activity: { date: '', characters: [], streak: 0 } },
  }
  const loaded = loadLocalState(storage)
  assert.deepEqual(loaded, { ...migrated, warning: null })
  assert.equal(storage.getItem(KEY), raw)
  assert.equal(storage.writes.length, 0)
  assert.equal(saveLocalState(loaded, storage), null)
  assert.deepEqual(JSON.parse(storage.getItem(KEY)), migrated)
  assert.deepEqual(loadLocalState(storage), loaded)
  assert.deepEqual(storage.writes, [KEY])
})

test('旧版已描红存档缺少 reviewedThrough 时补零，不从五题关卡推算', () => {
  const legacy = freshState()
  legacy.progress.known = ['山', '水']
  legacy.progress.traced = ['山']
  legacy.progress.stars = 12
  legacy.progress.completedLevels = [1, 2, 3]
  legacy.customEntries = [makeEntry()]
  delete legacy.progress.reviewedThrough
  const raw = JSON.stringify(legacy)
  const storage = memoryStorage({ [KEY]: raw })
  const loaded = loadLocalState(storage)
  assert.deepEqual(loaded, { ...legacy, progress: { ...legacy.progress, reviewedThrough: 0 }, warning: null })
  assert.equal(storage.getItem(KEY), raw)
  assert.deepEqual(storage.writes, [])
  assert.equal(saveLocalState(loaded, storage), null)
  assert.deepEqual(loadLocalState(storage), loaded)
})

test('reviewedThrough 非负安全整数可独立往返保存，不按已知字数或旧关卡截断', () => {
  const storage = memoryStorage()
  for (const reviewedThrough of [0, 3, 8, Number.MAX_SAFE_INTEGER]) {
    const state = freshState()
    state.progress.reviewedThrough = reviewedThrough
    assert.equal(saveLocalState(state, storage), null)
    assert.deepEqual(loadLocalState(storage), { ...state, warning: null })
  }
})

test('仅缺 activity 的旧存档保留已有学习记录，默认记录互不共享', () => {
  const legacy = freshState()
  legacy.progress.known = ['山', '水']
  legacy.progress.traced = ['山']
  legacy.progress.stars = 12
  legacy.progress.completedLevels = [1, 2]
  legacy.progress.reviewedThrough = 3
  delete legacy.progress.activity
  const raw = JSON.stringify(legacy)
  const storage = memoryStorage({ [KEY]: raw })
  const loaded = loadLocalState(storage)
  assert.deepEqual(loaded, {
    ...legacy, progress: { ...legacy.progress, activity: { date: '', characters: [], streak: 0 } }, warning: null,
  })
  assert.equal(storage.getItem(KEY), raw)
  assert.deepEqual(storage.writes, [])
  const second = loadLocalState(storage)
  loaded.progress.activity.characters.push('山')
  assert.deepEqual(second.progress.activity, { date: '', characters: [], streak: 0 })
  assert.equal(saveLocalState(second, storage), null)
  assert.deepEqual(loadLocalState(storage), second)
})

test('每日练习支持真实闰日和跨年日期，保存读取均去重且不修改输入', () => {
  for (const date of ['2000-02-29', '2024-02-29', '2026-02-28', '2026-12-31', '2027-01-01']) {
    const state = freshState()
    state.progress.activity = { date, characters: ['水', '山', '水'], streak: 4 }
    const original = structuredClone(state)
    const expected = { date, characters: ['水', '山'], streak: 4 }
    const storage = memoryStorage({ [KEY]: JSON.stringify(state) })
    assert.deepEqual(loadLocalState(storage).progress.activity, expected)
    assert.deepEqual(storage.writes, [])
    assert.equal(saveLocalState(state, storage), null)
    assert.deepEqual(JSON.parse(storage.getItem(KEY)).progress.activity, expected)
    assert.deepEqual(loadLocalState(storage).progress.activity, expected)
    assert.deepEqual(state, original)
  }
})

test('activity 显式为 undefined 时拒绝保存，缺失属性仍补初始值', () => {
  const storage = memoryStorage()
  assert.equal(saveLocalState(freshState(), storage), null)
  const original = storage.getItem(KEY)
  const state = freshState()
  state.progress.activity = undefined
  assert.match(saveLocalState(state, storage), /未保存/)
  assert.equal(storage.getItem(KEY), original)
  assert.deepEqual(storage.writes, [KEY])
  delete state.progress.activity
  assert.equal(saveLocalState(state, storage), null)
  assert.deepEqual(loadLocalState(storage).progress.activity, { date: '', characters: [], streak: 0 })
})

test('损坏每日练习记录、无效日期和非初始空值保留原档且拒绝覆盖', () => {
  const activity = { date: '2026-12-09', characters: ['山'], streak: 1 }
  const invalidActivities = [
    null, [], false, 1, '2026-12-09', {},
    ...[undefined, null, 20261209, '', '0000-01-01', '2026-2-09', '2026-12-9', '2026-00-01',
      '2026-13-01', '2026-01-00', '2026-01-32', '2026-04-31', '2026-02-29', '1900-02-29',
      '2024-02-30', '2026-12-09T00:00:00Z', ' 2026-12-09', '2026-12-09\n'].map(date => ({ ...activity, date })),
    ...[undefined, null, {}, '山', [], [1], [''], ['A'], ['山水'], ['山\n'], new Array(10001).fill('山')]
      .map(characters => ({ ...activity, characters })),
    ...[undefined, null, -1, 0, 1.5, NaN, Infinity, '1', true, Number.MAX_SAFE_INTEGER + 1]
      .map(streak => ({ ...activity, streak })),
    { date: '', characters: [], streak: 1 },
    { date: '', characters: ['山'], streak: 0 },
    { date: '2026-12-09', characters: [], streak: 0 },
  ]
  for (const invalidActivity of invalidActivities) {
    const storage = memoryStorage()
    assert.equal(saveLocalState(freshState(), storage), null)
    const original = storage.getItem(KEY)
    const state = freshState()
    state.progress.activity = invalidActivity
    assert.match(saveLocalState(state, storage), /未保存/)
    assert.equal(storage.getItem(KEY), original)
    assert.deepEqual(storage.writes, [KEY])
    const raw = JSON.stringify(state)
    const corrupt = memoryStorage({ [KEY]: raw })
    const loaded = loadLocalState(corrupt)
    assert.match(loaded.warning, /损坏/)
    assert.deepEqual(loaded.progress, DEFAULT_PROGRESS)
    assert.equal(corrupt.getItem(KEY), raw)
    assert.match(saveLocalState(freshState(), corrupt), /拒绝覆盖/)
    assert.equal(corrupt.getItem(KEY), raw)
    assert.deepEqual(corrupt.writes, [])
  }
})

test('设置只保存 endpoint 和 model，密钥和其他字段不会落盘', () => {
  const storage = memoryStorage()
  const state = freshState()
  state.settings = { endpoint: 'https://example.com', model: 'test', apiKey: 'secret-key', token: 'secret-token', headers: { Authorization: 'secret-header' } }
  state.apiKey = 'secret-root'
  state.progress.apiKey = 'secret-progress'
  assert.equal(saveLocalState(state, storage), null)
  const raw = storage.getItem(KEY)
  assert.ok(!raw.includes('secret'))
  assert.deepEqual(JSON.parse(raw).settings, { endpoint: 'https://example.com', model: 'test' })

  const legacy = freshState()
  legacy.settings.apiKey = 'existing-secret'
  const existing = memoryStorage({ [KEY]: JSON.stringify(legacy) })
  assert.deepEqual(loadLocalState(existing).settings, { endpoint: '', model: '' })
  assert.equal(saveLocalState(loadLocalState(existing), existing), null)
  assert.ok(!existing.getItem(KEY).includes('existing-secret'))
})

test('正式词条重新校验并去重，未审核词条始终留在 pending', () => {
  const storage = memoryStorage()
  const state = freshState()
  state.customEntries = [makeEntry(), makeEntry()]
  state.pending = [
    { id: 'valid', entry: makeEntry('秋', 'qiū', '秋天'), issues: [], status: 'pending' },
    { id: 'invalid', entry: makeEntry('火', 'shuǐ', '火山'), issues: [], status: 'pending' },
    { id: 'duplicate', entry: makeEntry(), issues: [], status: 'pending' },
    { id: 'pending-duplicate', entry: makeEntry('秋', 'qiū', '秋天'), issues: [], status: 'pending' },
  ]
  assert.equal(saveLocalState(state, storage), null)
  const loaded = loadLocalState(storage)
  assert.equal(loaded.warning, null)
  assert.deepEqual(loaded.customEntries, [makeEntry()])
  assert.deepEqual(loaded.pending.map(({ status }) => status), ['pending', 'invalid', 'duplicate', 'duplicate'])
  assert.ok(loaded.pending[1].issues.length > 0)
  assert.equal(loaded.pending[0].entry.char, '秋')
})

test('损坏 JSON、未知版本和错误形状保留原文且拒绝覆盖', () => {
  const invalidStates = [
    '',
    '{not-json',
    'null',
    '[]',
    JSON.stringify({}),
    JSON.stringify({ ...freshState(), version: 2 }),
    JSON.stringify({ ...freshState(), progress: { ...DEFAULT_PROGRESS, version: 2 } }),
    JSON.stringify({ ...freshState(), customEntries: {} }),
    JSON.stringify({ ...freshState(), pending: {} }),
    JSON.stringify({ ...freshState(), customEntries: [null] }),
    JSON.stringify({ ...freshState(), customEntries: [makeEntry('山', 'shuǐ')] }),
    JSON.stringify({ ...freshState(), settings: null }),
    JSON.stringify({ ...freshState(), pending: [{ id: 'broken', entry: makeEntry(), issues: '错误', status: 'pending' }] }),
    JSON.stringify({ ...freshState(), pending: [{ id: 'broken', entry: makeEntry(), issues: [], status: 'approved' }] }),
  ]
  for (const raw of invalidStates) {
    const storage = memoryStorage({ [KEY]: raw })
    const loaded = loadLocalState(storage)
    assert.equal(typeof loaded.warning, 'string')
    assert.deepEqual(loaded.progress, DEFAULT_PROGRESS)
    assert.equal(storage.getItem(KEY), raw)
    assert.match(saveLocalState(freshState(), storage), /拒绝覆盖/)
    assert.equal(storage.getItem(KEY), raw)
    assert.equal(storage.writes.length, 0)
  }
})

test('没有先 load 也不能覆盖损坏存档，用户手动恢复后可保存', () => {
  const storage = memoryStorage({ [KEY]: 'broken' })
  assert.match(saveLocalState(freshState(), storage), /拒绝覆盖/)
  storage.data.delete(KEY)
  assert.equal(saveLocalState(freshState(), storage), null)
  assert.equal(loadLocalState(storage).warning, null)
})

test('校验进度的数字、汉字列表、布尔值及关卡列表，失败不覆盖原档', () => {
  const invalidFields = [
    { stars: -1 }, { stars: 1.5 }, { stars: NaN }, { stars: Infinity }, { stars: '2' },
    { stars: Number.MAX_SAFE_INTEGER + 1 }, { known: '山' }, { known: [1] }, { known: ['山水'] },
    { traced: null }, { traced: '山' }, { traced: {} }, { traced: [1] },
    { traced: ['山水'] }, { traced: ['A'] }, { traced: [''] }, { traced: new Array(10001).fill('山') },
    { reviewedThrough: -1 }, { reviewedThrough: 1.5 }, { reviewedThrough: NaN },
    { reviewedThrough: Infinity }, { reviewedThrough: '2' }, { reviewedThrough: null },
    { reviewedThrough: true }, { reviewedThrough: {} }, { reviewedThrough: [] },
    { reviewedThrough: Number.MAX_SAFE_INTEGER + 1 },
    { completedLevels: ['1'] }, { completedLevels: [0] }, { completedLevels: [1.5] },
    { sound: 'true' }, { lastChar: 1 }, { lastChar: '' },
  ]
  for (const fields of invalidFields) {
    const storage = memoryStorage()
    assert.equal(saveLocalState(freshState(), storage), null)
    const original = storage.getItem(KEY)
    const invalid = { ...freshState(), progress: { ...DEFAULT_PROGRESS, ...fields } }
    assert.equal(typeof saveLocalState(invalid, storage), 'string')
    assert.equal(storage.getItem(KEY), original)
    const corrupt = memoryStorage({ [KEY]: JSON.stringify(invalid) })
    const corruptRaw = corrupt.getItem(KEY)
    assert.equal(typeof loadLocalState(corrupt).warning, 'string')
    assert.match(saveLocalState(freshState(), corrupt), /拒绝覆盖/)
    assert.equal(corrupt.getItem(KEY), corruptRaw)
    assert.equal(corrupt.writes.length, 0)
  }
})

test('traced 显式为 undefined 时拒绝覆盖，而属性缺失仍允许保存', () => {
  const storage = memoryStorage()
  assert.equal(saveLocalState(freshState(), storage), null)
  const original = storage.getItem(KEY)
  const state = freshState()
  state.progress.traced = undefined
  assert.match(saveLocalState(state, storage), /未保存/)
  assert.equal(storage.getItem(KEY), original)
  assert.deepEqual(storage.writes, [KEY])
  delete state.progress.traced
  assert.equal(saveLocalState(state, storage), null)
  assert.deepEqual(loadLocalState(storage).progress.traced, [])
})

test('reviewedThrough 显式为 undefined 时拒绝保存，缺失字段仍补零', () => {
  const storage = memoryStorage()
  assert.equal(saveLocalState(freshState(), storage), null)
  const original = storage.getItem(KEY)
  const state = freshState()
  state.progress.reviewedThrough = undefined
  assert.match(saveLocalState(state, storage), /未保存/)
  assert.equal(storage.getItem(KEY), original)
  assert.deepEqual(storage.writes, [KEY])
  delete state.progress.reviewedThrough
  assert.equal(saveLocalState(state, storage), null)
  assert.equal(loadLocalState(storage).progress.reviewedThrough, 0)
})

test('数组先检查类型和长度，超过限制时拒绝保存而非截断', () => {
  for (const field of ['customEntries', 'pending']) {
    const storage = memoryStorage()
    const state = freshState()
    state[field] = { length: 1, map() { throw new Error('不应遍历非数组') } }
    assert.equal(typeof saveLocalState(state, storage), 'string')
    assert.equal(storage.data.size, 0)
    state[field] = new Array(1001).fill(null)
    assert.equal(typeof saveLocalState(state, storage), 'string')
    assert.equal(storage.data.size, 0)
  }
})

test('旧版已确认的罕见字缺少笔顺时仍保留整个存档', () => {
  const storage = memoryStorage()
  const state = freshState()
  state.customEntries = [{ char: '珺', pinyin: 'jùn', words: ['珺玉'], meaning: '一种美丽的玉。', category: 'custom' }]
  state.progress.known = ['珺']
  state.progress.stars = 8
  delete state.progress.traced
  storage.data.set(KEY, JSON.stringify(state))
  const loaded = loadLocalState(storage)
  assert.equal(loaded.warning, null)
  assert.deepEqual(loaded.customEntries, state.customEntries)
  assert.deepEqual(loaded.progress.known, ['珺'])
  assert.equal(loaded.progress.stars, 8)
  assert.deepEqual(loaded.progress.traced, [])
  assert.equal(saveLocalState(loaded, storage), null)
})

test('同一汉字的冲突正式词条不能静默丢弃', () => {
  const storage = memoryStorage()
  const state = freshState()
  state.customEntries = [makeEntry(), { ...makeEntry(), meaning: '另一个解释' }]
  assert.equal(typeof saveLocalState(state, storage), 'string')
  assert.equal(storage.data.size, 0)
})

test('存储不可用、读取抛错及写入失败返回中文提示，游戏可继续', () => {
  const blocked = { getItem() { throw new Error('SecurityError') } }
  const full = { getItem: () => null, setItem() { throw new Error('QuotaExceededError') } }
  for (const storage of [null, {}, blocked]) {
    const loaded = loadLocalState(storage)
    assert.deepEqual(loaded.progress, DEFAULT_PROGRESS)
    assert.match(loaded.warning, /本地存储/)
    assert.match(saveLocalState(freshState(), storage), /本地存储/)
  }
  assert.match(saveLocalState(freshState(), full), /本地存储/)
  assert.equal(loadLocalState(full).warning, null)
})

test('默认 localStorage 的访问器抛错也不会中断游戏', () => {
  const descriptor = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, get() { throw new Error('SecurityError') } })
  try {
    assert.match(loadLocalState().warning, /本地存储/)
    assert.match(saveLocalState(freshState()), /本地存储/)
  } finally {
    if (descriptor) Object.defineProperty(globalThis, 'localStorage', descriptor)
    else delete globalThis.localStorage
  }
})
