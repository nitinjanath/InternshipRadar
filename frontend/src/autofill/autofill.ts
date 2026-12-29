import { api } from '../api'

/** The facts application forms ask for. The Chrome extension fills forms with these. */
export interface ApplicantDetails {
  firstName: string
  lastName: string
  phone: string
  city: string
  linkedinUrl: string
  githubUrl: string
  websiteUrl: string
  school: string
  major: string
  gpa: string
  workAuthorized: boolean | null
  needsSponsorship: boolean | null
}

export interface TokenStatus {
  connected: boolean
  createdAt: string | null
  lastUsedAt: string | null
  aiDraftsEnabled: boolean
  draftsPerDay: number
}

export const loadDetails = () => api<ApplicantDetails>('/api/autofill/details')

export const saveDetails = (details: ApplicantDetails) =>
  api<ApplicantDetails>('/api/autofill/details', { method: 'PUT', body: JSON.stringify(details) })

export const loadTokenStatus = () => api<TokenStatus>('/api/autofill/token')

/** Makes a new extension token (the old one stops working). The token is shown only this once. */
export const createToken = () => api<{ token: string }>('/api/autofill/token', { method: 'POST' })

export const revokeToken = () => api<void>('/api/autofill/token', { method: 'DELETE' })

export const draftAnswer = (question: string, company: string, jobTitle: string, jobDescription: string) =>
  api<{ draft: string }>('/api/autofill/draft', {
    method: 'POST',
    body: JSON.stringify({ question, company, jobTitle, jobDescription }),
  })

/** Yes/no questions are kept as "yes", "no" or "" (not answered) in the form's dropdowns. */
export function toChoice(value: boolean | null): string {
  return value === null ? '' : value ? 'yes' : 'no'
}

export function fromChoice(choice: string): boolean | null {
  return choice === '' ? null : choice === 'yes'
}

/** One line about the extension connection, e.g. "Connected. Last used 2 Jan 2027." */
export function connectionText(status: TokenStatus, locale?: string): string {
  if (!status.connected) return 'Not connected.'
  const day = (iso: string) => new Date(iso).toLocaleDateString(locale, { day: 'numeric', month: 'short', year: 'numeric' })
  return status.lastUsedAt ? `Connected. Last used ${day(status.lastUsedAt)}.` : 'Connected. Not used yet.'
}
