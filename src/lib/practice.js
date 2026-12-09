function localDate(date) {
  return `${String(date.getFullYear()).padStart(4, '0')}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

export function getDailyPractice(progress, now = new Date()) {
  const activity = progress.activity
  const today = localDate(now)
  const yesterday = new Date(now)
  yesterday.setDate(yesterday.getDate() - 1)
  return {
    count: activity?.date === today ? new Set(activity.characters).size : 0,
    goal: 3,
    streak: activity?.date === today || activity?.date === localDate(yesterday) ? activity.streak : 0,
  }
}

export function recordDailyPractice(progress, char, now = new Date()) {
  const date = localDate(now)
  const sameDay = progress.activity?.date === date
  if (sameDay && progress.activity.characters.includes(char)) return progress
  return {
    ...progress,
    activity: {
      date,
      characters: sameDay ? [...progress.activity.characters, char] : [char],
      streak: sameDay ? progress.activity.streak : getDailyPractice(progress, now).streak + 1,
    },
  }
}
