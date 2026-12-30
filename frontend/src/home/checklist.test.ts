import { describe, expect, it } from 'vitest'
import type { ApplicantDetails } from '../autofill/autofill'
import type { Profile } from '../profile/profile'
import { percentDone, profileChecklist } from './checklist'

const empty: Profile = {
  resumeText: '', skills: [], locations: [], gradYear: null, degree: null,
  includeKeywords: [], excludeKeywords: [], alertThreshold: 70, dailyAlertCap: 0,
}

describe('profile checklist', () => {
  it('starts with nothing done', () => {
    const items = profileChecklist(empty, null)
    expect(items.every((i) => !i.done)).toBe(true)
    expect(percentDone(items)).toBe(0)
  })

  it('ticks items off as the profile fills in', () => {
    const profile = { ...empty, resumeText: 'Java', skills: ['Java', 'SQL', 'React'], locations: ['US'], gradYear: 2029, dailyAlertCap: 10 }
    const details = { firstName: 'Ada', school: 'State' } as ApplicantDetails
    expect(percentDone(profileChecklist(profile, details))).toBe(100)
    expect(percentDone(profileChecklist({ ...profile, skills: ['Java'] }, details))).toBe(83)
  })

  it('points each item at the tab that fixes it', () => {
    expect(profileChecklist(empty, null).find((i) => i.label.includes('autofill'))?.tab).toBe('autofill')
  })
})
