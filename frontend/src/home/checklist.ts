// The profile checklist on the Home tab: what's left to set up for good matches and alerts.
import type { ApplicantDetails } from '../autofill/autofill'
import type { Profile } from '../profile/profile'

export type ChecklistTab = 'profile' | 'autofill'

export interface ChecklistItem {
  label: string
  done: boolean
  tab: ChecklistTab
}

export function profileChecklist(profile: Profile, details: ApplicantDetails | null): ChecklistItem[] {
  return [
    { label: 'Upload your resume', done: profile.resumeText.trim().length > 0, tab: 'profile' },
    { label: 'List at least 3 skills', done: profile.skills.length >= 3, tab: 'profile' },
    { label: 'Choose where you want to work', done: profile.locations.length > 0, tab: 'profile' },
    { label: 'Add your graduation year', done: profile.gradYear !== null, tab: 'profile' },
    { label: 'Turn on email alerts', done: profile.dailyAlertCap > 0, tab: 'profile' },
    { label: 'Fill in details for autofill', done: !!details?.firstName && !!details?.school, tab: 'autofill' },
  ]
}

export function percentDone(items: ChecklistItem[]): number {
  return items.length === 0 ? 100 : Math.round((100 * items.filter((i) => i.done).length) / items.length)
}
