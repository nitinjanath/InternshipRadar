import { useState } from 'react'
import HealthPage from './health/HealthPage'
import PostingsPage from './postings/PostingsPage'

type Tab = 'postings' | 'health'

export default function App() {
  const [tab, setTab] = useState<Tab>('postings')

  return (
    <main>
      <header>
        <h1>Internship Radar</h1>
        <nav className="tabs">
          <button className={tab === 'postings' ? 'active' : ''} onClick={() => setTab('postings')}>Postings</button>
          <button className={tab === 'health' ? 'active' : ''} onClick={() => setTab('health')}>Health</button>
        </nav>
      </header>
      {tab === 'postings' ? <PostingsPage /> : <HealthPage />}
    </main>
  )
}
