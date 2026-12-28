import { describe, expect, it } from 'vitest'
import { isNewSince, rememberVisit } from './visits'

/** A tiny in-memory stand-in for the browser's localStorage. */
function memoryStorage(): Storage {
  const data = new Map<string, string>()
  return {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => void data.set(k, v),
    removeItem: (k) => void data.delete(k),
    clear: () => data.clear(),
    key: () => null,
    get length() {
      return data.size
    },
  }
}

describe('rememberVisit', () => {
  it('returns the previous visit and records this one', () => {
    const storage = memoryStorage()
    expect(rememberVisit(storage, new Date('2027-01-01T00:00:00Z'))).toBeNull()
    expect(rememberVisit(storage, new Date('2027-01-02T00:00:00Z'))).toBe('2027-01-01T00:00:00.000Z')
  })
})

describe('isNewSince', () => {
  it('is never new on a first visit', () => {
    expect(isNewSince('2027-01-02T00:00:00Z', null)).toBe(false)
  })

  it('compares with the last visit', () => {
    expect(isNewSince('2027-01-02T00:00:00Z', '2027-01-01T00:00:00Z')).toBe(true)
    expect(isNewSince('2026-12-31T00:00:00Z', '2027-01-01T00:00:00Z')).toBe(false)
  })
})
