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

  if (error) return <p className="bad">Could not reach the API: {error}</p>
  if (!health) return <p>Checking…</p>

  return (
    <>
      <p className={health.databaseUp ? 'good' : 'bad'}>{summarize(health)}</p>
      <p className="muted">Checked at {new Date(health.checkedAt).toLocaleString()}</p>
      {health.sources.length > 0 && (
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
                <td className={!s.enabled ? 'muted' : s.stale ? 'bad' : 'good'}>
                  {!s.enabled ? 'off' : s.stale ? 'stale' : 'fresh'}
                </td>
                <td>{s.lastSuccessAt ? new Date(s.lastSuccessAt).toLocaleString() : 'never'}</td>
                <td>{s.consecutiveFailures}</td>
                <td className="muted">{s.lastError ?? ''}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
