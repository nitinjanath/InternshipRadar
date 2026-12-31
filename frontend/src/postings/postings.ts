// Types and helpers for GET /api/postings. Kept free of React so they are easy to unit test.
import { api } from '../api'

export interface PostingSummary {
  id: number
  company: string
  title: string
  location: string | null
  url: string | null
  sourceId: string
  source: string
  internship: boolean
  postedAt: string | null
  firstSeenAt: string
  score: number
  reasons: string[]
  applicationStatus: string | null
  label: Label | null
}

/** Your judgment of a posting (R16). Labels don't change the ranking; they measure it. */
export type Label = 'good' | 'bad'

export interface PostingPage {
  items: PostingSummary[]
  page: number
  size: number
  total: number
  hasProfile: boolean
}

export interface Filters {
  internshipsOnly: boolean
  minScore: number
  company: string
  location: string
  source: string
  newSince: string | null
  unlabeledOnly: boolean
  hiddenOnly: boolean // only postings you marked Not interested
  postedWithin: number // days; 0 = any time
  includeTracked: boolean // postings you applied to or saved; they normally live on the Applications tab
  sort: 'score' | 'newest' | 'shuffled'
}

export const defaultFilters: Filters = {
  internshipsOnly: true,
  minScore: 0,
  company: '',
  location: '',
  source: '',
  newSince: null,
  unlabeledOnly: false,
  hiddenOnly: false,
  includeTracked: false,
  postedWithin: 30, // most listings stay up for months, so default to the last month
  sort: 'score',
}

/** Choices for the "Posted" filter, in days (0 = any time). */
export const POSTED_WITHIN: { days: number; label: string }[] = [
  { days: 1, label: 'Past 24 hours' },
  { days: 3, label: 'Past 3 days' },
  { days: 7, label: 'Past week' },
  { days: 30, label: 'Past month' },
  { days: 90, label: 'Past 3 months' },
  { days: 0, label: 'Any time' },
]

/** Only parameters that differ from the server's defaults go in the URL, to keep it readable. */
export function postingsUrl(page: number, size: number, filters: Filters = defaultFilters): string {
  const params = new URLSearchParams({ page: String(page), size: String(size) })
  if (!filters.internshipsOnly) params.set('internshipsOnly', 'false')
  if (filters.minScore > 0) params.set('minScore', String(filters.minScore))
  if (filters.company.trim()) params.set('company', filters.company.trim())
  if (filters.location.trim()) params.set('location', filters.location.trim())
  if (filters.source) params.set('source', filters.source)
  if (filters.newSince) params.set('newSince', filters.newSince)
  if (filters.unlabeledOnly) params.set('unlabeledOnly', 'true')
  if (filters.hiddenOnly) params.set('hiddenOnly', 'true')
  if (filters.includeTracked) params.set('includeTracked', 'true')
  if (filters.postedWithin > 0) params.set('postedWithinDays', String(filters.postedWithin))
  if (filters.sort !== 'score') params.set('sort', filters.sort)
  return `/api/postings?${params}`
}

export const fetchPostings = (page: number, size: number, filters: Filters, fetchFn: typeof fetch = fetch) =>
  api<PostingPage>(postingsUrl(page, size, filters), {}, fetchFn)

export function pageCount(page: PostingPage): number {
  return Math.max(1, Math.ceil(page.total / page.size))
}

/** CSS class for a score badge: strong (70+), medium (40–69) or weak. */
export function scoreClass(score: number): string {
  if (score >= 70) return 'score strong'
  if (score >= 40) return 'score medium'
  return 'score weak'
}

/** "just now", "5 min ago", "3 h ago", "2 days ago", or a date for anything older than 30 days. */
export function timeAgo(iso: string, now: Date = new Date()): string {
  const then = new Date(iso)
  const minutes = Math.floor((now.getTime() - then.getTime()) / 60_000)
  if (minutes < 1) return 'just now'
  if (minutes < 60) return `${minutes} min ago`
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return `${hours} h ago`
  const days = Math.floor(hours / 24)
  if (days <= 30) return days === 1 ? '1 day ago' : `${days} days ago`
  return then.toLocaleDateString()
}

/** "Greenhouse: figma" → "Greenhouse", "GitHub list: owner/repo" → "GitHub list"; the full name goes in a tooltip. */
export function sourceKind(sourceName: string): string {
  return sourceName.split(':')[0].trim()
}

/** Set a label, or clear it with null. */
export const setLabel = (postingId: number, label: Label | null) =>
  label === null
    ? api<void>(`/api/labels/${postingId}`, { method: 'DELETE' })
    : api<void>(`/api/labels/${postingId}`, { method: 'PUT', body: JSON.stringify({ label }) })

export interface LabelSummary {
  good: number
  bad: number
}

export const fetchLabelSummary = () => api<LabelSummary>('/api/labels/summary')

/** Clicking the label a posting already has clears it; clicking the other one switches. */
export function nextLabel(current: Label | null, clicked: Label): Label | null {
  return current === clicked ? null : clicked
}


/** A referral-request message to copy (R15). Shown only; the app never sends it. */
export interface ReferralDraft {
  subject: string
  message: string
}

export const fetchReferral = (postingId: number) => api<ReferralDraft>(`/api/draft/referral?postingId=${postingId}`)

/** True when any filter differs from the defaults, so the page can offer "Clear filters". */
export function filtersChanged(f: Filters): boolean {
  return (Object.keys(defaultFilters) as (keyof Filters)[]).some((k) =>
    typeof f[k] === 'string' ? (f[k] as string).trim() !== defaultFilters[k] : f[k] !== defaultFilters[k])
}

/**
 * Rating mode: a fair sample for measuring the ranking. Shuffled order (so neither scorer's top list is
 * favoured) and only postings you haven't rated yet; the other filters still apply.
 */
export const ratingFilters = (f: Filters): Filters => ({ ...f, sort: 'shuffled', unlabeledOnly: true, includeTracked: true })

/** One posting with its description and how your skills compare (GET /api/postings/{id}). */
export interface PostingDetail {
  id: number
  title: string
  company: string
  location: string | null
  url: string | null
  internship: boolean
  closed: boolean
  postedAt: string | null
  firstSeenAt: string
  description: string | null
  score: number | null
  reasons: string[]
  applicationStatus: string | null
  applicationId: number | null
  hidden: boolean
  skills: { matched: string[]; missing: string[] }
}

export const fetchPostingDetail = (id: number) => api<PostingDetail>(`/api/postings/${id}`)

/** "Not interested": hide a posting from your list, or bring it back. */
export const setHidden = (id: number, hidden: boolean) =>
  api<void>(`/api/postings/${id}/hidden`, { method: hidden ? 'PUT' : 'DELETE' })

/** Share of the skills a posting names that you have, as a whole percent; null if it names none. */
export function skillCoverage(skills: { matched: string[]; missing: string[] }): number | null {
  const total = skills.matched.length + skills.missing.length
  return total === 0 ? null : Math.round((100 * skills.matched.length) / total)
}

/** When the sources were last read, and how many internships were posted in the last day and week. */
export interface Freshness {
  lastCheckedAt: string | null
  postedLastDay: number
  postedLastWeek: number
}

export const fetchFreshness = () => api<Freshness>('/api/postings/freshness')
