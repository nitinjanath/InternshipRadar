import { useEffect, useState } from 'react'
import { fetchHealth, summarize, type HealthResponse } from './health/health'

export default function App() {
  const [health, setHealth] = useState<HealthResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetchHealth()
      .then(setHealth)
      .catch((e: Error) => setError(e.message))
  }, [])

  return (
    <main>
      <h1>Internship Radar</h1>
      <h2>System health</h2>
      {error && <p className="bad">Could not reach the API: {error}</p>}
      {!error && !health && <p>Checking…</p>}
      {health && (
        <>
          <p className={health.databaseUp ? 'good' : 'bad'}>{summarize(health)}</p>
          <p className="muted">Checked at {new Date(health.checkedAt).toLocaleString()}</p>
          {health.sources.length > 0 && (
            <table>
              <thead>
                <tr>
                  <th>Source</th>
                  <th>Enabled</th>
                  <th>Last success</th>
                  <th>Failures in a row</th>
                </tr>
              </thead>
              <tbody>
                {health.sources.map((s) => (
                  <tr key={s.name}>
                    <td>{s.name}</td>
                    <td>{s.enabled ? 'yes' : 'no'}</td>
                    <td>{s.lastSuccessAt ? new Date(s.lastSuccessAt).toLocaleString() : 'never'}</td>
                    <td>{s.consecutiveFailures}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}
    </main>
  )
}
