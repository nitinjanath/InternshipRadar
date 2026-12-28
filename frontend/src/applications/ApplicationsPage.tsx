import { useCallback, useEffect, useState } from 'react'
import {
  STATUSES,
  formatRate,
  isFollowUpDue,
  listApplications,
  loadFunnel,
  localToday,
  statusChange,
  statusLabel,
  updateApplication,
  type Application,
  type ApplicationChanges,
  type Funnel,
  type Status,
} from './applications'

export default function ApplicationsPage() {
  const [apps, setApps] = useState<Application[] | null>(null)
  const [funnel, setFunnel] = useState<Funnel | null>(null)
  const [error, setError] = useState<string | null>(null)
  const today = localToday()

  const reload = useCallback(() => {
    Promise.all([listApplications(), loadFunnel()])
      .then(([a, f]) => (setApps(a), setFunnel(f), setError(null)))
      .catch((e: Error) => setError(e.message))
  }, [])

  useEffect(reload, [reload])

  async function change(app: Application, changes: ApplicationChanges) {
    try {
      const updated = await updateApplication(app.id, changes)
      setApps((list) => list?.map((a) => (a.id === updated.id ? updated : a)) ?? null)
      if (changes.status) setFunnel(await loadFunnel())
    } catch (e) {
      setError((e as Error).message)
    }
  }

  if (error && !apps) return <p className="bad">{error}</p>
  if (!apps || !funnel) return <p>Loading…</p>

  return (
    <>
      <section className="funnel">
        {STATUSES.map((s) => (
          <div key={s}>
            <strong>{funnel.counts[s]}</strong>
            <span>{statusLabel(s)}</span>
          </div>
        ))}
        <div title={`${funnel.responded} of ${funnel.submitted} sent applications got a response`}>
          <strong>{formatRate(funnel.responseRate)}</strong>
          <span>Response rate</span>
        </div>
      </section>
      {error && <p className="bad">{error}</p>}
      {apps.length === 0 ? (
        <p>No applications yet. Use <strong>Track</strong> on a posting to add it here.</p>
      ) : (
        <ul className="applications">
          {apps.map((a) => (
            <li key={a.id} className={isFollowUpDue(a, today) ? 'due' : ''}>
              <div>
                {a.url ? <a href={a.url} target="_blank" rel="noreferrer"><strong>{a.title}</strong></a> : <strong>{a.title}</strong>}
                {a.postingClosed && <span className="tag muted-tag">posting closed</span>}
                {isFollowUpDue(a, today) && <span className="tag due-tag">follow up</span>}
                <div className="muted">{a.company} · {a.location ?? 'Location not given'}</div>
              </div>
              <div className="app-fields">
                <label>
                  Status
                  <select value={a.status} onChange={(e) => change(a, statusChange(a, e.target.value as Status, today))}>
                    {STATUSES.map((s) => <option key={s} value={s}>{statusLabel(s)}</option>)}
                  </select>
                </label>
                <label>
                  Applied on
                  <input type="date" value={a.appliedOn ?? ''} onChange={(e) => change(a, { appliedOn: e.target.value || null })} />
                </label>
                <label>
                  Follow up on
                  <input type="date" value={a.followUpOn ?? ''} onChange={(e) => change(a, { followUpOn: e.target.value || null })} />
                </label>
              </div>
              <Notes app={a} onSave={(notes) => change(a, { notes })} />
            </li>
          ))}
        </ul>
      )}
    </>
  )
}

/** Notes save when you click away, so typing doesn't send a request per key. */
function Notes({ app, onSave }: { app: Application; onSave: (notes: string) => void }) {
  const [text, setText] = useState(app.notes)
  return (
    <label className="notes">
      Notes
      <textarea rows={2} maxLength={10000} value={text} onChange={(e) => setText(e.target.value)}
        onBlur={() => text !== app.notes && onSave(text)} />
    </label>
  )
}
