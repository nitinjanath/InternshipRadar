import { useEffect, useState } from 'react'
import { fetchHealth, summarize, type HealthResponse } from './health'

export default function HealthPage() {
  const [health, setHealth] = useState<HealthResponse | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    fetchHealth()
      .then(setHealth)
      .catch((e: Error) => setError(e.message))
  }, [])

  if (error) return <p className="error-box">Could not reach the API: {error}</p>
  if (!health) return <p className="muted">Checking…</p>

  return (
    <>
      <div className="page-head">
        <div>
          <h2>Sources</h2>
          <p className="muted">Where postings come from and whether each one is fetching on time.</p>
        </div>
        <span className="muted">Checked {new Date(health.checkedAt).toLocaleTimeString()}</span>
      </div>
      <p className="card health-summary">
        <span className={`dot ${health.databaseUp ? 'good' : 'bad'}`} />
        {summarize(health)}
      </p>
      {health.sources.length > 0 && (
        <div className="card table-wrap">
          <table>
            <thead>
              <tr>
                <th>Source</th>
                <th>Status</th>
                <th>Last success</th>
                <th>Failures in a row</th>
                <th>Last error</th>
              </tr>
            </thead>
            <tbody>
              {health.sources.map((s) => (
                <tr key={s.id}>
                  <td>{s.name}</td>
                  <td>
                    <span className="state">
                      <span className={`dot ${!s.enabled ? 'off' : s.stale ? 'bad' : 'good'}`} />
                      {!s.enabled ? 'off' : s.stale ? 'stale' : 'fresh'}
                    </span>
                  </td>
                  <td>{s.lastSuccessAt ? new Date(s.lastSuccessAt).toLocaleString() : 'never'}</td>
                  <td>{s.consecutiveFailures}</td>
                  <td className="muted">{s.lastError ?? ''}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  )
}
