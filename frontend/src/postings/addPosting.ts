// The "add a posting by hand" form (POST /api/postings): the fallback source that always works.
import { api } from '../api'

export interface NewPosting {
  company: string
  title: string
  location: string
  url: string
  description: string
}

export const emptyPosting: NewPosting = { company: '', title: '', location: '', url: '', description: '' }

export interface Added {
  id: number
  /** false when another source already lists the same job; that copy is shown instead. */
  visible: boolean
}

/** Problems to fix before sending, or an empty list. The server checks the same rules. */
export function validatePosting(p: NewPosting): string[] {
  const problems: string[] = []
  if (!p.company.trim()) problems.push('Company is required.')
  if (!p.title.trim()) problems.push('Title is required.')
  if (!/^https?:\/\/\S+$/.test(p.url.trim())) problems.push('URL must start with http:// or https://.')
  return problems
}

export const addPosting = (p: NewPosting, fetchFn: typeof fetch = fetch) =>
  api<Added>('/api/postings', {
    method: 'POST',
    body: JSON.stringify({
      company: p.company.trim(),
      title: p.title.trim(),
      location: p.location.trim() || null,
      url: p.url.trim(),
      description: p.description.trim(),
    }),
  }, fetchFn)
