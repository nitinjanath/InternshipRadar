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
