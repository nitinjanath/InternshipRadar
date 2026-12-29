import { useEffect, useState } from 'react'
import { fetchHealth, type SourceHealth } from '../health/health'
import { isNewSince } from '../visits'
import { trackPosting } from '../applications/applications'
import AddPostingForm from './AddPostingForm'
import { defaultFilters, fetchPostings, pageCount, scoreClass, timeAgo, type Filters, type PostingPage } from './postings'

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

  useEffect(() => {
    fetchHealth().then((h) => setSources(h.sources)).catch(() => setSources([]))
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

  const update = (change: Partial<Filters>) => {
    setFilters({ ...filters, ...change })
    setPage(0)
  }

  if (error) return <p className="bad">{error}</p>
  if (!data) return <p>Loading…</p>
  if (!data.hasProfile) {
    return (
      <div className="card">
        <p>Fill in your profile to see postings ranked for you.</p>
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
      {adding ? (
        <AddPostingForm onAdded={added} onCancel={() => setAdding(false)} />
      ) : (
        <p>
          <button onClick={() => (setAdding(true), setNotice(null))}>+ Add a posting by hand</button>
          {notice && <span className="muted"> {notice}</span>}
        </p>
      )}
      <div className="filters">
        <input placeholder="Company" value={filters.company} onChange={(e) => update({ company: e.target.value })} />
        <input placeholder="Location" value={filters.location} onChange={(e) => update({ location: e.target.value })} />
        <select value={filters.source} onChange={(e) => update({ source: e.target.value })}>
          <option value="">All sources</option>
          {sources.map((s) => (
            <option key={s.id} value={s.id}>{s.name}</option>
          ))}
        </select>
        <label>
          Min score{' '}
          <input type="number" min={0} max={100} step={5} value={filters.minScore}
            onChange={(e) => update({ minScore: Number(e.target.value) || 0 })} />
        </label>
        <select value={filters.sort} onChange={(e) => update({ sort: e.target.value as Filters['sort'] })}>
          <option value="score">Best match first</option>
          <option value="newest">Newest first</option>
        </select>
        <label>
          <input type="checkbox" checked={filters.newSince !== null} disabled={lastVisit === null}
            onChange={(e) => update({ newSince: e.target.checked ? lastVisit : null })} />{' '}
          New since last visit
        </label>
        <label>
          <input type="checkbox" checked={!filters.internshipsOnly}
            onChange={(e) => update({ internshipsOnly: !e.target.checked })} />{' '}
          Include non-internships
        </label>
      </div>
      <p className="muted">{data.total.toLocaleString()} matches. Postings your hard filters exclude aren't shown.</p>
      <ul className="postings">
        {data.items.map((p) => (
          <li key={p.id}>
            <span className={scoreClass(p.score)} title="Match score out of 100">{p.score}</span>
            <div>
              <div>
                {p.url ? <a href={p.url} target="_blank" rel="noreferrer"><strong>{p.title}</strong></a> : <strong>{p.title}</strong>}
                {isNewSince(p.firstSeenAt, lastVisit) && <span className="tag">new</span>}
                {!p.internship && <span className="tag muted-tag">not an internship</span>}
              </div>
              <div className="muted">
                {p.company} · {p.location ?? 'Location not given'} · {timeAgo(p.postedAt ?? p.firstSeenAt)}
              </div>
              <div className="reasons">{p.reasons.join(' · ')}</div>
            </div>
            <div className="track">
              {p.applicationStatus ? (
                <span className="tag">{p.applicationStatus}</span>
              ) : (
                <button onClick={() => track(p.id)} title="Add to your applications">Track</button>
              )}
            </div>
          </li>
        ))}
      </ul>
      <nav className="pager">
        <button disabled={page === 0} onClick={() => setPage(page - 1)}>← Previous</button>
        <span>Page {page + 1} of {pages}</span>
        <button disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>Next →</button>
      </nav>
    </>
  )
}
