import { describe, expect, it } from 'vitest'
import { hashFor, tabFromHash } from './tabs'

describe('tabs in the address', () => {
  it('reads the tab from the hash', () => {
    expect(tabFromHash('#/applications')).toBe('applications')
    expect(tabFromHash('#profile')).toBe('profile')
  })
  it('falls back to home for anything else', () => {
    expect(tabFromHash('')).toBe('home')
    expect(tabFromHash('#/nope')).toBe('home')
  })
  it('round-trips', () => expect(tabFromHash(hashFor('autofill'))).toBe('autofill'))
})
