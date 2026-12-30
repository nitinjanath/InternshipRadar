import { describe, expect, it } from 'vitest'
import { applicationsCsv, csvCell, formatRate, isFollowUpDue, localToday, statusChange, statusLabel, type Application } from './applications'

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

describe('CSV export', () => {
  it('quotes cells with commas, quotes or line breaks', () => {
    expect(csvCell('plain')).toBe('plain')
    expect(csvCell('New York, NY')).toBe('"New York, NY"')
    expect(csvCell('say "hi"')).toBe('"say ""hi"""')
    expect(csvCell('line\nbreak')).toBe('"line\nbreak"')
  })

  it('stops spreadsheet formulas from running', () => {
    expect(csvCell('=HYPERLINK("x")')).toBe(`"'=HYPERLINK(""x"")"`)
    expect(csvCell('+1 555')).toBe("'+1 555")
    expect(csvCell('@sum')).toBe("'@sum")
  })

  it('writes a header and one row per application', () => {
    const app = {
      company: 'Acme', title: 'SWE Intern', location: 'Austin, TX', status: 'applied', appliedOn: '2026-12-20',
      followUpOn: null, postingClosed: false, url: 'https://acme.com/1', notes: 'Met at career fair',
    } as unknown as Application
    expect(applicationsCsv([app]).split('\r\n')).toEqual([
      'Company,Role,Location,Status,Applied on,Follow up on,Posting closed,Link,Notes',
      'Acme,SWE Intern,"Austin, TX",Applied,2026-12-20,,no,https://acme.com/1,Met at career fair',
      '',
    ])
  })
})
