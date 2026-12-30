import { useCallback, useEffect, useState } from 'react'
import {
  STATUSES,
  applicationsCsv,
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

export default function ApplicationsPage({ onFindPostings }: { onFindPostings: () => void }) {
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

  if (error && !apps) return <p className="error-box">{error}</p>
  if (!apps || !funnel) return <p className="muted">Loading…</p>

  const due = apps.filter((a) => isFollowUpDue(a, today)).length
  return (
    <>
      <div className="page-head">
        <div>
          <h2>Applications</h2>
          <p className="muted">
            {due > 0 ? `${due} follow-up${due === 1 ? ' is' : 's are'} due. ` : ''}
            Changes save as you make them.
          </p>
        </div>
        {apps.length > 0 && (
          <button onClick={() => download(applicationsCsv(apps), `applications-${today}.csv`)}
            title="Open it in Excel or Google Sheets">
            Export CSV
          </button>
        )}
      </div>
      <section className="funnel">
        {STATUSES.map((s) => (
          <div key={s} className="card stat">
            <strong>{funnel.counts[s]}</strong>
            <span>{statusLabel(s)}</span>
          </div>
        ))}
        <div className="card stat rate" title={`${funnel.responded} of ${funnel.submitted} sent applications got a response`}>
          <strong>{formatRate(funnel.responseRate)}</strong>
          <span>Response rate</span>
        </div>
      </section>
      {error && <p className="error-box">{error}</p>}
      {apps.length === 0 ? (
        <div className="card empty">
          <h2>No applications yet</h2>
          <p>Press <strong>Track</strong> on a posting to follow it here.</p>
          <button className="primary" onClick={onFindPostings}>Browse postings</button>
        </div>
      ) : (
        <ul className="applications">
          {apps.map((a) => (
            <li key={a.id} className={`card app${isFollowUpDue(a, today) ? ' due' : ''}`}>
              <div className="app-head">
                <div>
                  <div className="posting-title">
                    {a.url ? <a href={a.url} target="_blank" rel="noreferrer">{a.title}</a> : a.title}
                    {a.postingClosed && <span className="tag muted-tag">posting closed</span>}
                    {isFollowUpDue(a, today) && <span className="tag due-tag">follow up</span>}
                  </div>
                  <div className="posting-meta">
                    <span className="company">{a.company}</span> · {a.location ?? 'Location not given'}
                  </div>
                </div>
                <select className={`status-${a.status}`} value={a.status} aria-label="Status"
                  onChange={(e) => change(a, statusChange(a, e.target.value as Status, today))}>
                  {STATUSES.map((s) => <option key={s} value={s}>{statusLabel(s)}</option>)}
                </select>
              </div>
              <div className="app-fields">
                <label>
                  Applied on
                  <input type="date" value={a.appliedOn ?? ''} onChange={(e) => change(a, { appliedOn: e.target.value || null })} />
                </label>
                <label>
                  Follow up on
                  <input type="date" value={a.followUpOn ?? ''} onChange={(e) => change(a, { followUpOn: e.target.value || null })} />
                </label>
                <Notes app={a} onSave={(notes) => change(a, { notes })} />
              </div>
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
      <textarea rows={1} maxLength={10000} placeholder="Recruiter name, referral, interview prep…" value={text} onChange={(e) => setText(e.target.value)}
        onBlur={() => text !== app.notes && onSave(text)} />
    </label>
  )
}

/** Saves text as a file through the browser; nothing is uploaded. */
function download(text: string, fileName: string) {
  // The byte-order mark makes Excel read the file as UTF-8 (accents, “smart quotes”).
  const url = URL.createObjectURL(new Blob(['\uFEFF' + text], { type: 'text/csv;charset=utf-8' }))
  const link = Object.assign(document.createElement('a'), { href: url, download: fileName })
  link.click()
  URL.revokeObjectURL(url)
}
