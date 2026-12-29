import { useEffect, useState } from 'react'
import { fetchHealth, type SourceHealth } from '../health/health'
import { isNewSince } from '../visits'
import { trackPosting } from '../applications/applications'
import AddPostingForm from './AddPostingForm'
import {
  defaultFilters, fetchLabelSummary, fetchPostings, labelProgress, nextLabel, pageCount, scoreClass, setLabel, sourceKind,
  fetchReferral, timeAgo, type Filters, type Label, type LabelSummary, type PostingPage, type PostingSummary,
  type ReferralDraft,
} from './postings'

const PAGE_SIZE = 50

export default function PostingsPage({ lastVisit, onEditProfile }: { lastVisit: string | null; onEditProfile: () => void }) {
  const [page, setPage] = useState(0)
  const [filters, setFilters] = useState<Filters>(defaultFilters)
  const [data, setData] = useState<PostingPage | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [sources, setSources] = useState<SourceHealth[]>([])
  const [adding, setAdding] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [reload, setReload] = useState(0)
  const [labels, setLabels] = useState<LabelSummary | null>(null)
  const [referral, setReferral] = useState<{ postingId: number; draft: ReferralDraft } | null>(null)

  useEffect(() => {
    fetchHealth().then((h) => setSources(h.sources)).catch(() => setSources([]))
    fetchLabelSummary().then(setLabels).catch(() => setLabels(null))
  }, [])

  useEffect(() => {
    let cancelled = false
    // Wait a moment after typing in a filter box before asking the server.
    const timer = setTimeout(() => {
      fetchPostings(page, PAGE_SIZE, filters)
        .then((d) => !cancelled && (setData(d), setError(null)))
        .catch((e: Error) => !cancelled && setError(e.message))
    }, 250)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [page, filters, reload])

  async function track(postingId: number) {
    try {
      const app = await trackPosting(postingId)
      setData((d) => d && { ...d, items: d.items.map((p) => (p.id === postingId ? { ...p, applicationStatus: app.status } : p)) })
    } catch (e) {
      setError((e as Error).message)
    }
  }

  async function label(posting: PostingSummary, clicked: Label) {
    const next = nextLabel(posting.label, clicked)
    try {
      await setLabel(posting.id, next)
      setData((d) => d && { ...d, items: d.items.map((p) => (p.id === posting.id ? { ...p, label: next } : p)) })
      setLabels(await fetchLabelSummary())
    } catch (e) {
      setError((e as Error).message)
    }
  }

  async function toggleReferral(postingId: number) {
    if (referral?.postingId === postingId) return setReferral(null)
    try {
      setReferral({ postingId, draft: await fetchReferral(postingId) })
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const update = (change: Partial<Filters>) => {
    setFilters({ ...filters, ...change })
    setPage(0)
  }

  if (error) return <p className="error-box">{error}</p>
  if (!data) return <p className="muted">Loading…</p>
  if (!data.hasProfile) {
    return (
      <div className="card empty">
        <h2>Let's rank postings for you</h2>
        <p>Paste your resume and preferences, and every internship gets a score from 0 to 100 with reasons.</p>
        <button className="primary" onClick={onEditProfile}>Set up my profile</button>
      </div>
    )
  }

  const pages = pageCount(data)
  const added = (message: string) => {
    setAdding(false)
    setNotice(message)
    setReload((n) => n + 1)
  }
  return (
    <>
      <div className="page-head">
        <div>
          <h2>Your matches</h2>
          <p className="muted">Best fits first. Postings your profile's hard filters rule out aren't shown.</p>
        </div>
        {!adding && <button onClick={() => (setAdding(true), setNotice(null))}>+ Add a posting</button>}
      </div>
      {adding && <AddPostingForm onAdded={added} onCancel={() => setAdding(false)} />}
      {notice && <p className="notice">{notice}</p>}

      <section className="card toolbar">
        <div className="toolbar-row">
          <input placeholder="Company" value={filters.company} onChange={(e) => update({ company: e.target.value })} />
          <input placeholder="Location" value={filters.location} onChange={(e) => update({ location: e.target.value })} />
          <select value={filters.source} onChange={(e) => update({ source: e.target.value })}>
            <option value="">All sources</option>
            {sources.map((s) => (
              <option key={s.id} value={s.id}>{s.name}</option>
            ))}
          </select>
          <select value={filters.sort} onChange={(e) => update({ sort: e.target.value as Filters['sort'] })}>
            <option value="score">Best match first</option>
            <option value="newest">Newest first</option>
            <option value="shuffled">Shuffled (for labeling)</option>
          </select>
        </div>
        <div className="toolbar-options">
          <label className="min-score">
            Min score
            <input type="range" min={0} max={100} step={5} value={filters.minScore}
              onChange={(e) => update({ minScore: Number(e.target.value) })} />
            <strong>{filters.minScore}</strong>
          </label>
          <label title={lastVisit ? undefined : 'Available from your second visit'}>
            <input type="checkbox" checked={filters.newSince !== null} disabled={lastVisit === null}
              onChange={(e) => update({ newSince: e.target.checked ? lastVisit : null })} />
            New since last visit
          </label>
          <label>
            <input type="checkbox" checked={!filters.internshipsOnly}
              onChange={(e) => update({ internshipsOnly: !e.target.checked })} />
            Include non-internships
          </label>
          <label title="Hide postings you've already labeled">
            <input type="checkbox" checked={filters.unlabeledOnly}
              onChange={(e) => update({ unlabeledOnly: e.target.checked })} />
            Unlabeled only
          </label>
        </div>
      </section>

      <div className="results-head">
        <span><strong>{data.total.toLocaleString()}</strong> {data.total === 1 ? 'match' : 'matches'}</span>
        {labels && <span className="muted label-progress">{labelProgress(labels)}</span>}
        {pages > 1 && <span className="muted">Page {page + 1} of {pages}</span>}
      </div>
      {data.items.length === 0 && (
        <div className="card empty"><p>Nothing matches these filters. Try loosening them.</p></div>
      )}
      <ul className="postings">
        {data.items.map((p) => (
          <li key={p.id} className="card posting">
            <span className={scoreClass(p.score)} title="Match score out of 100">{p.score}</span>
            <div className="posting-main">
              <div className="posting-title">
                {p.url ? <a href={p.url} target="_blank" rel="noreferrer">{p.title}</a> : p.title}
                {isNewSince(p.firstSeenAt, lastVisit) && <span className="tag new">New</span>}
                {!p.internship && <span className="tag muted-tag">not an internship</span>}
              </div>
              <div className="posting-meta">
                <span className="company">{p.company}</span> · {p.location ?? 'Location not given'} ·{' '}
                {timeAgo(p.postedAt ?? p.firstSeenAt)}
                <span className="via" title={p.source}> · via {sourceKind(p.source)}</span>
              </div>
              {p.reasons.length > 0 && (
                <div className="chips">{p.reasons.map((r) => <span key={r} className="chip">{r}</span>)}</div>
              )}
            </div>
            <div className="posting-side">
              {p.applicationStatus ? (
                <span className={`status status-${p.applicationStatus}`}>{p.applicationStatus}</span>
              ) : (
                <button onClick={() => track(p.id)} title="Add to your applications">Track</button>
              )}
              <button className="link-button" onClick={() => toggleReferral(p.id)}
                title="A message asking someone at the company for a referral, for you to copy">
                {referral?.postingId === p.id ? 'Hide referral draft' : 'Referral draft'}
              </button>
              <div className="label-buttons" role="group" aria-label="Label this posting">
                <button className={p.label === 'good' ? 'label-good active' : 'label-good'} aria-pressed={p.label === 'good'}
                  onClick={() => label(p, 'good')} title="Good fit for me (used to measure ranking)">Good fit</button>
                <button className={p.label === 'bad' ? 'label-bad active' : 'label-bad'} aria-pressed={p.label === 'bad'}
                  onClick={() => label(p, 'bad')} title="Bad fit for me (used to measure ranking)">Bad fit</button>
              </div>
            </div>
            {referral?.postingId === p.id && <ReferralBox draft={referral.draft} />}
          </li>
        ))}
      </ul>
      {pages > 1 && (
        <nav className="pager">
          <button disabled={page === 0} onClick={() => setPage(page - 1)}>← Previous</button>
          <span>Page {page + 1} of {pages}</span>
          <button disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>Next →</button>
        </nav>
      )}
    </>
  )
}

/** The referral draft under a posting: editable here, copied with one click, never sent by the app. */
function ReferralBox({ draft }: { draft: ReferralDraft }) {
  const [text, setText] = useState(draft.message)
  const [copied, setCopied] = useState(false)
  const copy = () => navigator.clipboard?.writeText(text).then(() => setCopied(true))
  return (
    <div className="referral">
      <div className="referral-head">
        <strong>{draft.subject}</strong>
        <span className="hint">Fill in the [brackets], then send it yourself. Internship Radar never sends it.</span>
      </div>
      <textarea value={text} rows={10} onChange={(e) => { setText(e.target.value); setCopied(false) }} />
      <div className="row-buttons">
        <button onClick={copy}>{copied ? 'Copied' : 'Copy message'}</button>
      </div>
    </div>
  )
}
