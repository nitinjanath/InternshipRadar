import { useEffect, useState } from 'react'
import { ApiError } from './api'
import ApplicationsPage from './applications/ApplicationsPage'
import AutofillPage from './autofill/AutofillPage'
import LoginPage from './auth/LoginPage'
import Logo from './Logo'
import { logout, me, type Me } from './auth/auth'
import HealthPage from './health/HealthPage'
import HomePage from './home/HomePage'
import PostingsPage from './postings/PostingsPage'
import ProfilePage from './profile/ProfilePage'
import { hashFor, tabFromHash, TABS, type Tab } from './tabs'
import { rememberVisit } from './visits'

const TAB_LABELS: Record<Tab, string> = {
  home: 'Home',
  postings: 'Postings',
  applications: 'Applications',
  profile: 'Profile',
  autofill: 'Autofill',
  health: 'Sources',
}

export default function App() {
  const [user, setUser] = useState<Me | null | undefined>(undefined) // undefined = still checking
  const [tab, setTabState] = useState<Tab>(() => tabFromHash(window.location.hash))
  const [profileDirty, setProfileDirty] = useState(false) // unsaved edits on the Profile tab
  const [lastVisit] = useState(() => rememberVisit(window.localStorage))
  const [listVersion, setListVersion] = useState(0) // bump to reload the list after a profile save
  const [startupError, setStartupError] = useState<string | null>(null)

  useEffect(() => {
    me()
      .then(setUser)
      .catch((e: Error) => {
        if (e instanceof ApiError && e.status === 401) setUser(null) // not logged in
        else setStartupError(`Could not reach the API: ${e.message}`)
      })
  }, [])

  // Back and Forward move between tabs.
  useEffect(() => {
    const onHash = () => setTabState(tabFromHash(window.location.hash))
    window.addEventListener('hashchange', onHash)
    return () => window.removeEventListener('hashchange', onHash)
  }, [])

  // Closing or reloading the page with unsaved profile edits asks first.
  useEffect(() => {
    if (!profileDirty) return
    const warn = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [profileDirty])

  function setTab(next: Tab) {
    if (next === tab) return
    if (tab === 'profile' && profileDirty && !window.confirm('You have unsaved profile changes. Leave without saving?')) return
    setProfileDirty(false)
    setTabState(next)
    window.history.pushState(null, '', hashFor(next))
    window.scrollTo(0, 0)
  }

  if (startupError) return <main><p className="error-box">{startupError}</p></main>
  if (user === undefined) return <main><p className="muted">Loading…</p></main>
  if (!user) return <main><LoginPage onLoggedIn={setUser} /></main>

  return (
    <>
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand"><Logo /> Internship Radar</div>
          <nav className="tabs">
            {TABS.map((t) => (
              <button key={t} className={tab === t ? 'active' : ''} aria-current={tab === t ? 'page' : undefined}
                onClick={() => setTab(t)}>
                {TAB_LABELS[t]}
              </button>
            ))}
          </nav>
          <div className="account">
            <span className="email">{user.email}</span>
            <button className="ghost" onClick={() => logout().finally(() => setUser(null))}>Log out</button>
          </div>
        </div>
      </header>
      <main>
        {tab === 'home' && <HomePage lastVisit={lastVisit} go={setTab} />}
        {tab === 'postings' && (
          <PostingsPage key={listVersion} lastVisit={lastVisit} onEditProfile={() => setTab('profile')}
            onOpenApplications={() => setTab('applications')} />
        )}
        {tab === 'applications' && <ApplicationsPage onFindPostings={() => setTab('postings')} />}
        {tab === 'profile' && (
          <ProfilePage
            onSaved={() => setListVersion((v) => v + 1)}
            onDirtyChange={setProfileDirty}
            onSeeMatches={() => setTab('postings')}
            onDeleted={() => setUser(null)}
          />
        )}
        {tab === 'autofill' && <AutofillPage />}
        {tab === 'health' && <HealthPage />}
      </main>
    </>
  )
}
