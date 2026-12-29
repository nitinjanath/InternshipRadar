import { describe, expect, it } from 'vitest'
import { connectionText, fromChoice, toChoice, type TokenStatus } from './autofill'

describe('yes/no choices', () => {
  it('keep "not answered" apart from "no"', () => {
    expect(toChoice(null)).toBe('')
    expect(toChoice(true)).toBe('yes')
    expect(toChoice(false)).toBe('no')
    expect(fromChoice('')).toBeNull()
    expect(fromChoice('yes')).toBe(true)
    expect(fromChoice('no')).toBe(false)
  })
})

describe('connectionText', () => {
  const base: TokenStatus = { connected: true, createdAt: '2027-01-01T10:00:00Z', lastUsedAt: null, aiDraftsEnabled: true, draftsPerDay: 30 }

  it('describes each state', () => {
    expect(connectionText({ ...base, connected: false, createdAt: null })).toBe('Not connected.')
    expect(connectionText(base)).toBe('Connected. Not used yet.')
    expect(connectionText({ ...base, lastUsedAt: '2027-01-02T12:00:00Z' }, 'en-GB')).toBe('Connected. Last used 2 Jan 2027.')
  })
})
