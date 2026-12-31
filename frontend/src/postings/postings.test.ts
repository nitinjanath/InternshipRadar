import { describe, expect, it } from 'vitest'
import {
  defaultFilters, fetchPostings, filtersChanged, ratingFilters, skillCoverage, nextLabel, pageCount, postingsUrl, scoreClass, sourceKind, timeAgo,
  type PostingPage,
} from './postings'

describe('postingsUrl', () => {
  it('leaves default filters out of the URL, except the posted-within window', () => {
    expect(postingsUrl(2, 50)).toBe('/api/postings?page=2&size=50&postedWithinDays=30')
    expect(postingsUrl(2, 50, { ...defaultFilters, postedWithin: 0 })).toBe('/api/postings?page=2&size=50')
  })

  it('includes filters that are set', () => {
    const url = postingsUrl(0, 50, {
      ...defaultFilters,
      internshipsOnly: false,
      minScore: 40,
      company: ' Acme ',
      location: 'New York',
      source: 'greenhouse:acme',
      newSince: '2027-01-15T12:00:00.000Z',
      postedWithin: 7,
      sort: 'newest',
    })
    expect(url).toBe(
      '/api/postings?page=0&size=50&internshipsOnly=false&minScore=40&company=Acme&location=New+York' +
        '&source=greenhouse%3Aacme&newSince=2027-01-15T12%3A00%3A00.000Z&postedWithinDays=7&sort=newest',
    )
  })
})

describe('pageCount', () => {
  const page = (total: number): PostingPage => ({ items: [], page: 0, size: 50, total, hasProfile: true })

  it('rounds up and never returns zero', () => {
    expect(pageCount(page(0))).toBe(1)
    expect(pageCount(page(50))).toBe(1)
    expect(pageCount(page(51))).toBe(2)
  })
})

describe('scoreClass', () => {
  it('buckets scores', () => {
    expect(scoreClass(85)).toBe('score strong')
    expect(scoreClass(70)).toBe('score strong')
    expect(scoreClass(45)).toBe('score medium')
    expect(scoreClass(10)).toBe('score weak')
  })
})

describe('timeAgo', () => {
  const now = new Date('2027-01-15T12:00:00Z')

  it('describes recent times in words', () => {
    expect(timeAgo('2027-01-15T11:59:40Z', now)).toBe('just now')
    expect(timeAgo('2027-01-15T11:55:00Z', now)).toBe('5 min ago')
    expect(timeAgo('2027-01-15T09:00:00Z', now)).toBe('3 h ago')
    expect(timeAgo('2027-01-14T11:00:00Z', now)).toBe('1 day ago')
    expect(timeAgo('2027-01-05T12:00:00Z', now)).toBe('10 days ago')
  })
})

describe('fetchPostings', () => {
  it('throws the server message on an error', async () => {
    const fakeFetch = async () => new Response(JSON.stringify({ error: 'Nope' }), { status: 400 })
    await expect(fetchPostings(0, 50, defaultFilters, fakeFetch as typeof fetch)).rejects.toThrow('Nope')
  })
})

describe('sourceKind', () => {
  it('keeps the kind of source and drops the board or repo name', () => {
    expect(sourceKind('Greenhouse: figma')).toBe('Greenhouse')
    expect(sourceKind('GitHub list: vanshb03/Summer2027-Internships')).toBe('GitHub list')
    expect(sourceKind('Added by hand')).toBe('Added by hand')
  })
})

describe('labels', () => {
  it('toggles: the same label clears, the other switches', () => {
    expect(nextLabel(null, 'good')).toBe('good')
    expect(nextLabel('good', 'good')).toBeNull()
    expect(nextLabel('good', 'bad')).toBe('bad')
  })

  it('puts the labeling options in the URL', () => {
    const url = postingsUrl(0, 50, { ...defaultFilters, unlabeledOnly: true, sort: 'shuffled' })
    expect(url).toContain('unlabeledOnly=true')
    expect(url).toContain('sort=shuffled')
  })
})

describe('filters', () => {
  it('knows when filters were changed', () => {
    expect(filtersChanged(defaultFilters)).toBe(false)
    expect(filtersChanged({ ...defaultFilters, company: '  ' })).toBe(false)
    expect(filtersChanged({ ...defaultFilters, company: 'Acme' })).toBe(true)
    expect(filtersChanged({ ...defaultFilters, minScore: 40 })).toBe(true)
  })

  it('rating mode shuffles and hides rated postings but keeps other filters', () => {
    const f = ratingFilters({ ...defaultFilters, company: 'Acme' })
    // Tracked postings are included, so the rated sample isn't missing the ones you applied to.
    expect(f).toMatchObject({ sort: 'shuffled', unlabeledOnly: true, includeTracked: true, company: 'Acme' })
    expect(postingsUrl(0, 50, f)).toContain('includeTracked=true')
  })
})

describe('skill coverage', () => {
  it('is the share of named skills you have', () => {
    expect(skillCoverage({ matched: ['Java', 'SQL', 'Git'], missing: ['AWS'] })).toBe(75)
    expect(skillCoverage({ matched: [], missing: [] })).toBeNull()
  })

  it('puts hidden-only in the URL', () => {
    expect(postingsUrl(0, 50, { ...defaultFilters, hiddenOnly: true })).toContain('hiddenOnly=true')
  })
})
