// "New since last visit" (R11): the browser remembers when you last opened the list.

const KEY = 'radar.lastVisit'

/** Records this visit and returns the previous one (null on a first visit). */
export function rememberVisit(storage: Storage, now: Date = new Date()): string | null {
  const previous = storage.getItem(KEY)
  storage.setItem(KEY, now.toISOString())
  return previous
}

export function isNewSince(firstSeenAt: string, lastVisit: string | null): boolean {
  return lastVisit !== null && new Date(firstSeenAt) > new Date(lastVisit)
}
