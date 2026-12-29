import { useEffect, useState } from 'react'
import { ApiError } from './api'
import ApplicationsPage from './applications/ApplicationsPage'
import AutofillPage from './autofill/AutofillPage'
import LoginPage from './auth/LoginPage'
import Logo from './Logo'
import { logout, me, type Me } from './auth/auth'
import HealthPage from './health/HealthPage'
import PostingsPage from './postings/PostingsPage'
import ProfilePage from './profile/ProfilePage'
import { rememberVisit } from './visits'

type Tab = 'postings' | 'applications' | 'profile' | 'autofill' | 'health'

const TAB_LABELS: Record<Tab, string> = {
  postings: 'Postings',
  applications: 'Applications',
  profile: 'Profile',
  autofill: 'Autofill',
  health: 'Sources',
}

export default function App() {
  const [user, setUser] = useState<Me | null | undefined>(undefined) // undefined = still checking
  const [tab, setTab] = useState<Tab>('postings')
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

  if (startupError) return <main><p className="error-box">{startupError}</p></main>
  if (user === undefined) return <main><p className="muted">Loading…</p></main>
  if (!user) return <main><LoginPage onLoggedIn={setUser} /></main>

  return (
    <>
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand"><Logo /> Internship Radar</div>
          <nav className="tabs">
            {(Object.keys(TAB_LABELS) as Tab[]).map((t) => (
              <button key={t} className={tab === t ? 'active' : ''} onClick={() => setTab(t)}>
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
        {tab === 'postings' && (
          <PostingsPage key={listVersion} lastVisit={lastVisit} onEditProfile={() => setTab('profile')} />
        )}
        {tab === 'applications' && <ApplicationsPage onFindPostings={() => setTab('postings')} />}
        {tab === 'profile' && (
          <ProfilePage onSaved={() => setListVersion((v) => v + 1)} onDeleted={() => setUser(null)} />
        )}
        {tab === 'autofill' && <AutofillPage />}
        {tab === 'health' && <HealthPage />}
      </main>
    </>
  )
}
