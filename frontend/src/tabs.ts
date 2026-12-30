// Which tab is open lives in the address (#/applications), so refresh and the Back button work.
export const TABS = ['home', 'postings', 'applications', 'profile', 'autofill', 'health'] as const
export type Tab = (typeof TABS)[number]

export function tabFromHash(hash: string): Tab {
  const name = hash.replace(/^#\/?/, '')
  return (TABS as readonly string[]).includes(name) ? (name as Tab) : 'home'
}

export const hashFor = (tab: Tab) => `#/${tab}`
