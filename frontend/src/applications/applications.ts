import { api } from '../api'

export const STATUSES = ['saved', 'applied', 'interviewing', 'offer', 'rejected', 'withdrawn'] as const
export type Status = (typeof STATUSES)[number]

export interface Application {
  id: number
  postingId: number
  title: string
  company: string
  location: string | null
  url: string | null
  postingClosed: boolean
  status: Status
  appliedOn: string | null // "2027-01-31"
  followUpOn: string | null
  notes: string
  respondedAt: string | null
  createdAt: string
  updatedAt: string
}

export interface Funnel {
  counts: Record<Status, number>
  total: number
  submitted: number
  responded: number
  responseRate: number | null
}

export type ApplicationChanges = Partial<Pick<Application, 'status' | 'appliedOn' | 'followUpOn' | 'notes'>>

export const listApplications = () => api<Application[]>('/api/applications')

export const trackPosting = (postingId: number) =>
  api<Application>('/api/applications', { method: 'POST', body: JSON.stringify({ postingId }) })

/** "I applied": track the posting as applied today, which moves it from your matches to Applications. */
export const markApplied = (postingId: number, today: string = localToday()) =>
  api<Application>('/api/applications', {
    method: 'POST', body: JSON.stringify({ postingId, status: 'applied', appliedOn: today }),
  })

/** Stop tracking: the posting goes back into your matches (used for Undo). */
export const removeApplication = (id: number) => api<void>(`/api/applications/${id}`, { method: 'DELETE' })

export const updateApplication = (id: number, changes: ApplicationChanges) =>
  api<Application>(`/api/applications/${id}`, { method: 'PATCH', body: JSON.stringify(changes) })

export const loadFunnel = () => api<Funnel>('/api/stats/funnel')

/** Today's date in the user's own time zone, as "YYYY-MM-DD". */
export function localToday(now: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
}

/**
 * What to send when the status changes. Moving to "applied" without an applied date fills in today,
 * because that's almost always when you applied.
 */
export function statusChange(app: Pick<Application, 'appliedOn'>, status: Status, today: string): ApplicationChanges {
  return status === 'applied' && !app.appliedOn ? { status, appliedOn: today } : { status }
}

/** Order on the Applications tab: offers and interviews first, then applied, saved, and finished ones last. */
const STATUS_ORDER: Record<Status, number> = { offer: 0, interviewing: 1, applied: 2, saved: 3, rejected: 4, withdrawn: 5 }

/**
 * Sorts a copy: by status (see STATUS_ORDER), then follow-ups due soonest, then most recently applied or changed.
 */
export function sortApplications(apps: Application[]): Application[] {
  const recent = (a: Application) => a.appliedOn ?? a.updatedAt.slice(0, 10)
  return [...apps].sort((a, b) =>
    STATUS_ORDER[a.status] - STATUS_ORDER[b.status]
    || (a.followUpOn ?? '9999').localeCompare(b.followUpOn ?? '9999')
    || recent(b).localeCompare(recent(a))
    || b.id - a.id)
}

/** A follow-up is due on or before today, for applications that are still open. */
export function isFollowUpDue(app: Pick<Application, 'followUpOn' | 'status'>, today: string): boolean {
  const open = app.status !== 'offer' && app.status !== 'rejected' && app.status !== 'withdrawn'
  return open && app.followUpOn !== null && app.followUpOn <= today // ISO dates compare correctly as strings
}

export function formatRate(rate: number | null): string {
  return rate === null ? '—' : `${Math.round(rate * 100)}%`
}

export function statusLabel(status: Status): string {
  return status[0].toUpperCase() + status.slice(1)
}

const CSV_COLUMNS: [string, (a: Application) => string][] = [
  ['Company', (a) => a.company],
  ['Role', (a) => a.title],
  ['Location', (a) => a.location ?? ''],
  ['Status', (a) => statusLabel(a.status)],
  ['Applied on', (a) => a.appliedOn ?? ''],
  ['Follow up on', (a) => a.followUpOn ?? ''],
  ['Posting closed', (a) => (a.postingClosed ? 'yes' : 'no')],
  ['Link', (a) => a.url ?? ''],
  ['Notes', (a) => a.notes],
]

/**
 * One CSV cell. Quotes when needed, and puts ' before text starting with = + - @ so a spreadsheet shows it
 * instead of running it as a formula (a posting title is text from the internet).
 */
export function csvCell(value: string): string {
  const safe = /^[=+\-@\t\r]/.test(value) ? `'${value}` : value
  return /[",\n\r]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe
}

/** Your applications as CSV for Excel or Google Sheets. Windows line ends, as spreadsheets expect. */
export function applicationsCsv(apps: Application[]): string {
  const rows = [CSV_COLUMNS.map(([name]) => name), ...apps.map((a) => CSV_COLUMNS.map(([, get]) => get(a)))]
  return rows.map((r) => r.map(csvCell).join(',')).join('\r\n') + '\r\n'
}
