import { useEffect, useState } from 'react'
import { fetchHealth, type SourceHealth } from '../health/health'
import { isNewSince } from '../visits'
import { markApplied, removeApplication, statusLabel, trackPosting, type Status } from '../applications/applications'
import AddPostingForm from './AddPostingForm'
import {
  defaultFilters, fetchLabelSummary, filtersChanged, POSTED_WITHIN, ratingFilters, fetchPostings, nextLabel, pageCount, scoreClass, setLabel, sourceKind,
  setHidden, timeAgo, type Filters, type Label, type LabelSummary, type PostingPage, type PostingSummary,
} from './postings'
import PostingDrawer, { type DrawerChange } from './PostingDrawer'
import FreshnessLine from './FreshnessLine'

const PAGE_SIZE = 50

/** The last thing that took a posting out of the list, so it can be undone. */
type Undo =
  | { kind: 'hidden'; posting: PostingSummary }
  | { kind: 'moved'; posting: PostingSummary; applicationId: number; status: string }

interface Props {
  lastVisit: string | null
  onEditProfile: () => void
  onOpenApplications: () => void
}

export default function PostingsPage({ lastVisit, onEditProfile, onOpenApplications }: Props) {
  const [page, setPage] = useState(0)
  const [filters, setFilters] = useState<Filters>(defaultFilters)
  const [data, setData] = useState<PostingPage | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [sources, setSources] = useState<SourceHealth[]>([])
  const [adding, setAdding] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [reload, setReload] = useState(0)
  const [labels, setLabels] = useState<LabelSummary | null>(null)
  const [openId, setOpenId] = useState<number | null>(null) // posting shown in the details panel
  const [undo, setUndo] = useState<Undo | null>(null)
  const [rating, setRating] = useState(false) // rating mode: Good fit / Bad fit on a shuffled sample

  useEffect(() => {
    fetchHealth().then((h) => setSources(h.sources)).catch(() => setSources([]))
    fetchLabelSummary().then(setLabels).catch(() => setLabels(null))
  }, [])

  useEffect(() => {
    let cancelled = false
    // Wait a moment after typing in a filter box before asking the server.
    const timer = setTimeout(() => {
      fetchPostings(page, PAGE_SIZE, rating ? ratingFilters(filters) : filters)
        .then((d) => !cancelled && (setData(d), setError(null)))
        .catch((e: Error) => !cancelled && setError(e.message))
    }, 250)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [page, filters, reload, rating])

  // "I applied" or "Save": the posting moves to the Applications tab, so it leaves this list at once.
  async function track(posting: PostingSummary, how: 'applied' | 'saved') {
    try {
      const app = how === 'applied' ? await markApplied(posting.id) : await trackPosting(posting.id)
      movedOut(posting, app.id, app.status)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  function movedOut(posting: PostingSummary, applicationId: number, status: string) {
    removeFromList(posting.id)
    setUndo({ kind: 'moved', posting, applicationId, status })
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

  // Hiding (or un-hiding, in the hidden view) takes the posting out of this list at once; Undo puts it back.
  async function toggleHidden(posting: PostingSummary) {
    try {
      await setHidden(posting.id, !filters.hiddenOnly)
      removeFromList(posting.id)
      setUndo(filters.hiddenOnly ? null : { kind: 'hidden', posting })
    } catch (e) {
      setError((e as Error).message)
    }
  }

  async function undoLast() {
    if (!undo) return
    const undone = undo.kind === 'hidden' ? setHidden(undo.posting.id, false) : removeApplication(undo.applicationId)
    await undone.catch((e: Error) => setError(e.message))
    setUndo(null)
    setReload((n) => n + 1)
  }

  function removeFromList(id: number) {
    setData((d) => d && { ...d, items: d.items.filter((p) => p.id !== id), total: d.total - 1 })
  }

  function drawerChanged(change: DrawerChange) {
    const posting = data?.items.find((p) => p.id === change.id)
    if (change.applicationId !== undefined && change.applicationStatus && posting && !rating) {
      movedOut(posting, change.applicationId, change.applicationStatus) // it now lives on the Applications tab
      return
    }
    setReload((n) => n + 1) // anything else: refresh the list behind the panel
  }

  const update = (change: Partial<Filters>) => {
    setFilters({ ...filters, ...change })
    setPage(0)
  }

  function goToPage(n: number) {
    setPage(n)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  function toggleRating() {
    setRating(!rating)
    setPage(0)
    setReload((n) => n + 1) // on leaving, rated postings come back into the list
  }

  if (error) return <p className="error-box">{error}</p>
  if (!data) return <p className="muted">Loading…</p>
  if (!data.hasProfile) {
    return (
      <div className="card empty">
        <h2>Let's rank postings for you</h2>
        <p>Upload your resume and set your preferences, and every internship gets a score from 0 to 100 with reasons.</p>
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
          <p className="muted">Best fits first. Postings you applied to or saved move to the Applications tab.</p>
          <FreshnessLine />
        </div>
        {!adding && <button onClick={() => (setAdding(true), setNotice(null))}>+ Add a posting</button>}
      </div>
      {adding && <AddPostingForm onAdded={added} onCancel={() => setAdding(false)} />}
      {notice && <p className="notice">{notice}</p>}
      {undo && (
        <p className="notice undo">
          {undo.kind === 'hidden' ? (
            <>Hidden “{undo.posting.title}” at {undo.posting.company}. You won't see it in your list.</>
          ) : (
            <>
              Moved “{undo.posting.title}” at {undo.posting.company} to Applications as{' '}
              <strong>{statusLabel(undo.status as Status)}</strong>
              <button className="link-button" onClick={onOpenApplications}>See applications →</button>
            </>
          )}
          <button className="link-button" onClick={undoLast}>Undo</button>
          <button className="link-button muted" onClick={() => setUndo(null)} aria-label="Dismiss">✕</button>
        </p>
      )}

      <section className="card toolbar">
        <div className="toolbar-row">
          <input type="search" placeholder="Filter by company" aria-label="Filter by company" value={filters.company}
            onChange={(e) => update({ company: e.target.value })} />
          <input type="search" placeholder="Filter by location" aria-label="Filter by location" value={filters.location}
            onChange={(e) => update({ location: e.target.value })} />
          <select aria-label="Source" value={filters.source} onChange={(e) => update({ source: e.target.value })}>
            <option value="">All sources</option>
            {sources.map((s) => (
              <option key={s.id} value={s.id}>{s.name}</option>
            ))}
          </select>
          <select aria-label="Posted" value={filters.postedWithin}
            onChange={(e) => update({ postedWithin: Number(e.target.value) })}>
            {POSTED_WITHIN.map((o) => <option key={o.days} value={o.days}>{o.label}</option>)}
          </select>
          <select aria-label="Sort" value={rating ? 'shuffled' : filters.sort} disabled={rating}
            onChange={(e) => update({ sort: e.target.value as Filters['sort'] })}>
            <option value="score">Best match first</option>
            <option value="newest">Newest first</option>
            {rating && <option value="shuffled">Shuffled</option>}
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
          <label title="Postings you marked Not interested">
            <input type="checkbox" checked={filters.hiddenOnly} disabled={rating}
              onChange={(e) => (update({ hiddenOnly: e.target.checked }), setUndo(null))} />
            Show only postings I hid
          </label>
          <span className="spacer" />
          {filtersChanged(filters) && (
            <button className="link-button" onClick={() => (setFilters(defaultFilters), setPage(0))}>Clear filters</button>
          )}
        </div>
      </section>

      {rating && (
        <div className="rating-banner">
          <div>
            <strong>Rating postings</strong>
            <span>
              Mark each one Good fit or Bad fit for you. They come in random order so the comparison of the two
              ranking methods is fair. Scores are hidden so they don't sway you.
            </span>
            {labels && <span className="rating-count">{labels.good + labels.bad} of 100 rated</span>}
          </div>
          <button onClick={toggleRating}>Done rating</button>
        </div>
      )}
      <div className="results-head">
        <span>
          <strong>{data.total.toLocaleString()}</strong>{' '}
          {rating ? 'left to rate' : data.total === 1 ? 'match' : 'matches'}
        </span>
        {pages > 1 && <span className="muted">Page {page + 1} of {pages}</span>}
        {!rating && (
          <button className="link-button" onClick={toggleRating}
            title="Rate a random sample to measure how good the ranking is">
            Rate postings{labels ? ` (${labels.good + labels.bad} of 100)` : ''}
          </button>
        )}
      </div>
      {data.items.length === 0 && (
        <div className="card empty">
          {rating ? <p>You've rated everything that matches these filters. Thank you!</p> : (
            <>
              <p>Nothing matches these filters.</p>
              {filters.postedWithin > 0 && filters.postedWithin < 90 && (
                <button className="link-button" onClick={() => update({ postedWithin: 90 })}>Look back 3 months instead</button>
              )}
              {filtersChanged(filters) && <button onClick={() => (setFilters(defaultFilters), setPage(0))}>Clear filters</button>}
            </>
          )}
        </div>
      )}
      <ul className="postings">
        {data.items.map((p) => (
          <li key={p.id} className="card posting">
            {!rating && <span className={scoreClass(p.score)} title="How well this fits your profile, out of 100. The tags explain why.">
              {p.score}
            </span>}
            <div className="posting-main">
              <div className="posting-title">
                <button className="title-button" onClick={() => setOpenId(p.id)} title="See details and how your skills compare">
                  {p.title}
                </button>
                {isNewSince(p.firstSeenAt, lastVisit) && <span className="tag new">New</span>}
                {!p.internship && <span className="tag muted-tag">not an internship</span>}
              </div>
              <div className="posting-meta">
                <span className="company">{p.company}</span> · {p.location ?? 'Location not given'} ·{' '}
                {timeAgo(p.postedAt ?? p.firstSeenAt)}
                <span className="via" title={p.source}> · via {sourceKind(p.source)}</span>
              </div>
              {!rating && p.reasons.length > 0 && (
                <div className="chips">{p.reasons.map((r) => <span key={r} className="chip">{r}</span>)}</div>
              )}
            </div>
            <div className="posting-side">
              {rating ? null : (
                <button className="track applied-btn" onClick={() => track(p, 'applied')}
                  title="Moves it to your Applications tab, applied today">✓ I applied</button>
              )}
              {!rating && (
                <div className="row-buttons small">
                  <button className="link-button" onClick={() => setOpenId(p.id)}>Details</button>
                  <button className="link-button" onClick={() => track(p, 'saved')}
                    title="Keep it on your Applications tab to apply later">Save</button>
                  <button className="link-button muted" onClick={() => toggleHidden(p)}
                    title={filters.hiddenOnly ? 'Put it back in your list' : "Hide it; you won't see it again"}>
                    {filters.hiddenOnly ? 'Show again' : 'Not interested'}
                  </button>
                </div>
              )}
              {rating && <div className="label-buttons" role="group" aria-label="Rate this posting">
                <button className={p.label === 'good' ? 'label-good active' : 'label-good'} aria-pressed={p.label === 'good'}
                  onClick={() => label(p, 'good')} title="Good fit for me (used to measure ranking)">Good fit</button>
                <button className={p.label === 'bad' ? 'label-bad active' : 'label-bad'} aria-pressed={p.label === 'bad'}
                  onClick={() => label(p, 'bad')} title="Bad fit for me (used to measure ranking)">Bad fit</button>
              </div>}
            </div>
          </li>
        ))}
      </ul>
      {openId !== null && <PostingDrawer postingId={openId} onClose={() => setOpenId(null)} onChange={drawerChanged} />}
      {pages > 1 && (
        <nav className="pager">
          <button disabled={page === 0} onClick={() => goToPage(page - 1)}>← Previous</button>
          <span>Page {page + 1} of {pages}</span>
          <button disabled={page + 1 >= pages} onClick={() => goToPage(page + 1)}>Next →</button>
        </nav>
      )}
    </>
  )
}
