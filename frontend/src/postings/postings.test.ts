import { describe, expect, it } from 'vitest'
import { defaultFilters, fetchPostings, pageCount, postingsUrl, scoreClass, sourceKind, timeAgo, type PostingPage } from './postings'

describe('postingsUrl', () => {
  it('leaves default filters out of the URL', () => {
    expect(postingsUrl(2, 50)).toBe('/api/postings?page=2&size=50')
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
      sort: 'newest',
    })
    expect(url).toBe(
      '/api/postings?page=0&size=50&internshipsOnly=false&minScore=40&company=Acme&location=New+York' +
        '&source=greenhouse%3Aacme&newSince=2027-01-15T12%3A00%3A00.000Z&sort=newest',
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
