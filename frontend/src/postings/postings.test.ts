import { describe, expect, it } from 'vitest'
import { fetchPostings, pageCount, postingsUrl, timeAgo, type PostingPage } from './postings'

describe('postingsUrl', () => {
  it('builds the query string', () => {
    expect(postingsUrl(2, 50)).toBe('/api/postings?page=2&size=50&internshipsOnly=true')
    expect(postingsUrl(0, 50, false)).toBe('/api/postings?page=0&size=50&internshipsOnly=false')
  })
})

describe('pageCount', () => {
  const page = (total: number): PostingPage => ({ items: [], page: 0, size: 50, total })

  it('rounds up and never returns zero', () => {
    expect(pageCount(page(0))).toBe(1)
    expect(pageCount(page(50))).toBe(1)
    expect(pageCount(page(51))).toBe(2)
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
  it('throws on an HTTP error', async () => {
    const fakeFetch = async () => new Response('', { status: 503 })
    await expect(fetchPostings(0, 50, true, fakeFetch as typeof fetch)).rejects.toThrow('HTTP 503')
  })
})
