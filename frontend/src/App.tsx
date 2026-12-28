import { useEffect, useState } from 'react'
import { ApiError } from './api'
import ApplicationsPage from './applications/ApplicationsPage'
import LoginPage from './auth/LoginPage'
import { logout, me, type Me } from './auth/auth'
import HealthPage from './health/HealthPage'
import PostingsPage from './postings/PostingsPage'
import ProfilePage from './profile/ProfilePage'
import { rememberVisit } from './visits'

type Tab = 'postings' | 'applications' | 'profile' | 'health'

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

  if (startupError) return <main><p className="bad">{startupError}</p></main>
  if (user === undefined) return <main><p>Loading…</p></main>

  return (
    <main>
      <header>
        <h1>Internship Radar</h1>
        {user && (
          <nav className="tabs">
            {(['postings', 'applications', 'profile', 'health'] as Tab[]).map((t) => (
              <button key={t} className={tab === t ? 'active' : ''} onClick={() => setTab(t)}>
                {t[0].toUpperCase() + t.slice(1)}
              </button>
            ))}
            <button onClick={() => logout().finally(() => setUser(null))} title={user.email}>Log out</button>
          </nav>
        )}
      </header>
      {!user && <LoginPage onLoggedIn={setUser} />}
      {user && tab === 'postings' && (
        <PostingsPage key={listVersion} lastVisit={lastVisit} onEditProfile={() => setTab('profile')} />
      )}
      {user && tab === 'applications' && <ApplicationsPage />}
      {user && tab === 'profile' && (
        <ProfilePage onSaved={() => setListVersion((v) => v + 1)} />
      )}
      {user && tab === 'health' && <HealthPage />}
    </main>
  )
}
