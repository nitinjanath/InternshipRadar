import { api } from '../api'

export type Degree = 'bachelors' | 'masters' | 'phd'

export interface Profile {
  resumeText: string
  skills: string[]
  locations: string[]
  gradYear: number | null
  degree: Degree | null
  includeKeywords: string[]
  excludeKeywords: string[]
  alertThreshold: number
  dailyAlertCap: number
}

export const loadProfile = () => api<Profile>('/api/profile')

export const saveProfile = (profile: Profile) =>
  api<Profile>('/api/profile', { method: 'PUT', body: JSON.stringify(profile) })

export const MAX_RESUME_BYTES = 5 * 1024 * 1024
const RESUME_TYPES = ['.pdf', '.docx', '.txt']

/** Checked before uploading, so a wrong file gets a message at once. The server checks again. */
export function resumeFileProblem(file: { name: string; size: number }): string | null {
  const name = file.name.toLowerCase()
  if (name.endsWith('.doc')) return 'Old Word .doc files can’t be read. Save it as .docx or PDF and upload that.'
  if (!RESUME_TYPES.some((t) => name.endsWith(t))) return 'Upload your resume as a PDF, Word (.docx) or .txt file.'
  if (file.size > MAX_RESUME_BYTES) return 'That file is too large (5 MB at most).'
  return null
}

/** Sends the file; the server keeps only its text, saves it to your profile and re-ranks. */
export function uploadResume(file: File, fetchFn: typeof fetch = fetch): Promise<Profile> {
  const body = new FormData()
  body.append('file', file)
  return api<Profile>('/api/profile/resume', { method: 'POST', body }, fetchFn)
}

export function wordCount(text: string): number {
  return text.split(/\s+/).filter(Boolean).length
}

/** "Java, Python\nSQL" → ["Java", "Python", "SQL"]. Commas or new lines separate items. */
export function splitList(text: string): string[] {
  return text
    .split(/[,\n]/)
    .map((s) => s.trim())
    .filter((s) => s.length > 0)
}

export function joinList(items: string[]): string {
  return items.join(', ')
}

/** Empty or non-numeric input means "not set". */
export function parseYear(text: string): number | null {
  const n = Number.parseInt(text, 10)
  return Number.isFinite(n) ? n : null
}
