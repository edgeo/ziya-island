import { BUILTIN_CHARACTERS, validateEntry } from './dictionary.js'

const STORAGE_KEY = 'ziya-island:v1'
const ENTRY_LIMIT = 1000
const STORAGE_WARNING = '本地存储不可用或空间不足，进度暂时无法保存，仍可继续游戏。'
const CORRUPT_WARNING = '本地存档损坏或版本不受支持，原始数据已保留，已拒绝覆盖；请手动恢复存档后再保存。'

export const DEFAULT_PROGRESS = {
  version: 1,
  known: [],
  traced: [],
  stars: 0,
  completedLevels: [],
  reviewedThrough: 0,
  activity: { date: '', characters: [], streak: 0 },
  sound: true,
  lastChar: null,
}

const isRecord = (value) => value !== null && typeof value === 'object' && !Array.isArray(value)
const isText = (value) => typeof value === 'string' && value.trim().length > 0
const isChar = (value) => typeof value === 'string' && /^\p{Script=Han}$/u.test(value)
const isCount = (value) => Number.isSafeInteger(value) && value >= 0

function requireArray(value, limit = ENTRY_LIMIT) {
  if (!Array.isArray(value) || value.length > limit) throw new Error('列表格式或长度无效')
  return value
}

function isCalendarDate(value) {
  if (typeof value !== 'string' || value.length !== 10 || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const [year, month, day] = value.split('-').map(Number)
  const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0)
  const days = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
  return year > 0 && month >= 1 && month <= 12 && day >= 1 && day <= days[month - 1]
}

function validateActivity(activity) {
  if (!isRecord(activity) || !isCount(activity.streak)) throw new Error('每日练习记录无效')
  const characters = requireArray(activity.characters, 10000)
  if (!characters.every(char => isChar(char) && Array.from(char).length === 1) || (activity.date === ''
    ? characters.length !== 0 || activity.streak !== 0
    : !isCalendarDate(activity.date) || characters.length === 0 || activity.streak === 0)) {
    throw new Error('每日练习记录无效')
  }
  return { date: activity.date, characters: [...new Set(characters)], streak: activity.streak }
}

function emptyState() {
  return {
    progress: {
      ...DEFAULT_PROGRESS, known: [], traced: [], completedLevels: [],
      activity: { ...DEFAULT_PROGRESS.activity, characters: [] },
    },
    customEntries: [],
    pending: [],
    settings: { endpoint: '', model: '' },
    warning: null,
  }
}

function validateState(value) {
  if (!isRecord(value) || (Object.hasOwn(value, 'version') && value.version !== 1)) throw new Error('存档格式或版本无效')
  const customEntries = requireArray(value.customEntries)
  const pending = requireArray(value.pending)
  const { progress, settings } = value
  if (!isRecord(progress) || progress.version !== 1
    || !isCount(progress.stars) || typeof progress.sound !== 'boolean'
    || (Object.hasOwn(progress, 'reviewedThrough') && !isCount(progress.reviewedThrough))
    || !(progress.lastChar === null || isChar(progress.lastChar))) throw new Error('进度格式或版本无效')
  const traced = Object.hasOwn(progress, 'traced') ? progress.traced : []
  if (!requireArray(progress.known, 10000).every(isChar)
    || !requireArray(traced, 10000).every(isChar)
    || !requireArray(progress.completedLevels, 10000).every((level) => isCount(level) && level > 0)) throw new Error('进度列表无效')
  if (!isRecord(settings) || typeof settings.endpoint !== 'string' || typeof settings.model !== 'string') throw new Error('设置格式无效')

  const approved = new Map()
  const builtinChars = new Set(BUILTIN_CHARACTERS.map(entry => entry.char))
  for (const candidate of customEntries) {
    // 旧版已确认的词条缺少笔顺时仍保留，新增候选继续严格检查。
    const { entry, issues } = validateEntry(candidate, { requireStrokes: false })
    if (issues.length > 0) throw new Error('正式词条无效')
    if (builtinChars.has(entry.char)) throw new Error('正式词条与内置字库重复')
    if (approved.has(entry.char) && JSON.stringify(approved.get(entry.char)) !== JSON.stringify(entry)) throw new Error('正式词条存在冲突')
    approved.set(entry.char, entry)
  }

  const ids = new Set()
  const seen = new Set([...builtinChars, ...approved.keys()])
  const candidates = pending.map((candidate) => {
    if (!isRecord(candidate) || !isText(candidate.id) || ids.has(candidate.id)
      || !Object.hasOwn(candidate, 'entry') || candidate.entry === undefined
      || !['pending', 'invalid', 'duplicate'].includes(candidate.status)
      || !requireArray(candidate.issues).every(isText)) throw new Error('待审核词条格式无效')
    ids.add(candidate.id)
    const { entry, issues } = validateEntry(candidate.entry)
    const duplicate = issues.length === 0 && seen.has(entry.char)
    if (issues.length === 0) seen.add(entry.char)
    return {
      id: candidate.id,
      entry,
      issues: [...new Set([...candidate.issues, ...issues])],
      status: issues.length > 0 ? 'invalid' : duplicate ? 'duplicate' : candidate.status,
    }
  })

  return {
    progress: {
      version: 1,
      known: [...new Set(progress.known)],
      traced: [...new Set(traced)],
      stars: progress.stars,
      completedLevels: [...new Set(progress.completedLevels)],
      reviewedThrough: Object.hasOwn(progress, 'reviewedThrough') ? progress.reviewedThrough : 0,
      activity: validateActivity(Object.hasOwn(progress, 'activity') ? progress.activity : DEFAULT_PROGRESS.activity),
      sound: progress.sound,
      lastChar: progress.lastChar,
    },
    customEntries: [...approved.values()],
    pending: candidates,
    settings: { endpoint: settings.endpoint, model: settings.model },
  }
}

export function loadLocalState(storage) {
  const empty = emptyState()
  let raw
  try {
    raw = (storage === undefined ? globalThis.localStorage : storage).getItem(STORAGE_KEY)
  } catch {
    return { ...empty, warning: STORAGE_WARNING }
  }
  if (raw === null) return empty
  try {
    return { ...validateState(JSON.parse(raw)), warning: null }
  } catch {
    return { ...empty, warning: CORRUPT_WARNING }
  }
}

export function saveLocalState(state, storage) {
  let target
  let raw
  try {
    target = storage === undefined ? globalThis.localStorage : storage
    raw = target.getItem(STORAGE_KEY)
  } catch {
    return STORAGE_WARNING
  }
  if (raw !== null) {
    try {
      validateState(JSON.parse(raw))
    } catch {
      return CORRUPT_WARNING
    }
  }
  let serialized
  try {
    serialized = JSON.stringify(validateState(state))
  } catch {
    return '当前进度或词条格式无效，未保存；仍可继续游戏。'
  }
  try {
    target.setItem(STORAGE_KEY, serialized)
    return null
  } catch {
    return STORAGE_WARNING
  }
}
