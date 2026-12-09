export const JOURNEY_SIZE = 3

export function getJourney(entries, progress) {
  const start = Math.min(progress.reviewedThrough || 0, entries.length)
  const end = Math.min(start + JOURNEY_SIZE, entries.length)
  const batch = entries.slice(start, end)
  const next = batch.find((entry) => !progress.known.includes(entry.char) || !progress.traced.includes(entry.char))
  const complete = start >= entries.length
  return {
    start,
    end,
    batch,
    next,
    readyForReview: !complete && !next,
    complete,
    chapter: Math.floor(start / JOURNEY_SIZE) + 1,
  }
}
