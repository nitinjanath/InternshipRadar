import { describe, expect, it } from 'vitest'
import { joinList, parseYear, splitList } from './profile'

describe('splitList', () => {
  it('splits on commas and new lines and drops blanks', () => {
    expect(splitList('Java, Python\nSQL,, \n')).toEqual(['Java', 'Python', 'SQL'])
    expect(splitList('')).toEqual([])
  })

  it('round-trips with joinList', () => {
    expect(splitList(joinList(['New York', 'Remote']))).toEqual(['New York', 'Remote'])
  })
})

describe('parseYear', () => {
  it('returns null for empty or invalid input', () => {
    expect(parseYear('2029')).toBe(2029)
    expect(parseYear('')).toBeNull()
    expect(parseYear('soon')).toBeNull()
  })
})
