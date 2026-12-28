// Types and helpers for GET /api/postings. Kept free of React so they are easy to unit test.

export interface PostingSummary {
  id: number
  company: string
  title: string
  location: string | null
  url: string | null
  source: string
  internship: boolean
  postedAt: string | null
  firstSeenAt: string
}

export interface PostingPage {
  items: PostingSummary[]
  page: number
  size: number
  total: number
}

export function postingsUrl(page: number, size: number, internshipsOnly = true): string {
  const params = new URLSearchParams({
    page: String(page),
    size: String(size),
    internshipsOnly: String(internshipsOnly),
  })
  return `/api/postings?${params}`
}

export async function fetchPostings(
  page: number,
  size: number,
  internshipsOnly = true,
  fetchFn: typeof fetch = fetch,
): Promise<PostingPage> {
  const response = await fetchFn(postingsUrl(page, size, internshipsOnly))
  if (!response.ok) {
    throw new Error(`Loading postings failed with HTTP ${response.status}`)
  }
  return (await response.json()) as PostingPage
}

export function pageCount(page: PostingPage): number {
  return Math.max(1, Math.ceil(page.total / page.size))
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
