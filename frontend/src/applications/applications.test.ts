import { describe, expect, it } from 'vitest'
import { formatRate, isFollowUpDue, localToday, statusChange, statusLabel } from './applications'

describe('localToday', () => {
  it('uses the local calendar date', () => {
    expect(localToday(new Date(2027, 0, 5, 23, 30))).toBe('2027-01-05')
  })
})

describe('statusChange', () => {
  it('fills in the applied date when moving to applied', () => {
    expect(statusChange({ appliedOn: null }, 'applied', '2027-01-15')).toEqual({ status: 'applied', appliedOn: '2027-01-15' })
  })

  it('keeps an existing applied date', () => {
    expect(statusChange({ appliedOn: '2027-01-02' }, 'applied', '2027-01-15')).toEqual({ status: 'applied' })
  })

  it('only changes the status otherwise', () => {
    expect(statusChange({ appliedOn: null }, 'interviewing', '2027-01-15')).toEqual({ status: 'interviewing' })
  })
})

describe('isFollowUpDue', () => {
  it('is due on or before today for open applications', () => {
    expect(isFollowUpDue({ followUpOn: '2027-01-15', status: 'applied' }, '2027-01-15')).toBe(true)
    expect(isFollowUpDue({ followUpOn: '2027-01-10', status: 'interviewing' }, '2027-01-15')).toBe(true)
    expect(isFollowUpDue({ followUpOn: '2027-01-16', status: 'applied' }, '2027-01-15')).toBe(false)
    expect(isFollowUpDue({ followUpOn: null, status: 'applied' }, '2027-01-15')).toBe(false)
  })

  it('is never due for finished applications', () => {
    expect(isFollowUpDue({ followUpOn: '2027-01-01', status: 'rejected' }, '2027-01-15')).toBe(false)
  })
})

describe('formatting', () => {
  it('formats rates and labels', () => {
    expect(formatRate(4 / 6)).toBe('67%')
    expect(formatRate(null)).toBe('—')
    expect(statusLabel('interviewing')).toBe('Interviewing')
  })
})
