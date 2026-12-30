import { useEffect, useState } from 'react'
import { trackPosting } from '../applications/applications'
import ReferralBox from './ReferralBox'
import {
  fetchPostingDetail, fetchReferral, scoreClass, setHidden, skillCoverage, timeAgo, type PostingDetail, type ReferralDraft,
} from './postings'

/** What changed in the panel, so the list behind it can update without reloading. */
export interface DrawerChange {
  id: number
  applicationStatus?: string
  hidden?: boolean
}

interface Props {
  postingId: number
  onClose: () => void
  onChange: (change: DrawerChange) => void
}

/** A posting's details in a side panel: the description, how your skills compare, and what you can do next. */
export default function PostingDrawer({ postingId, onClose, onChange }: Props) {
  const [detail, setDetail] = useState<PostingDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [referral, setReferral] = useState<ReferralDraft | null>(null)

  useEffect(() => {
    setDetail(null)
    setReferral(null)
    fetchPostingDetail(postingId).then(setDetail).catch((e: Error) => setError(e.message))
  }, [postingId])

  // Escape closes the panel, like any dialog.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  async function run(action: () => Promise<Partial<PostingDetail>>) {
    try {
      const patch = await action()
      setDetail((d) => d && { ...d, ...patch })
      onChange({ ...(patch as DrawerChange), id: postingId })
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const track = () => run(async () => ({ applicationStatus: (await trackPosting(postingId)).status }))
  const toggleHidden = () => run(async () => {
    await setHidden(postingId, !detail!.hidden)
    return { hidden: !detail!.hidden }
  })

  async function toggleReferral() {
    if (referral) return setReferral(null)
    try {
      setReferral(await fetchReferral(postingId))
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const coverage = detail && skillCoverage(detail.skills)
  return (
    <div className="drawer-backdrop" onClick={onClose}>
      <aside className="drawer" role="dialog" aria-modal="true" aria-label="Posting details" onClick={(e) => e.stopPropagation()}>
        <button className="drawer-close ghost" onClick={onClose} aria-label="Close">✕</button>
        {error && <p className="error-box">{error}</p>}
        {!detail && !error && <p className="muted">Loading…</p>}
        {detail && (
          <>
            <header className="drawer-head">
              {detail.score !== null && <span className={scoreClass(detail.score)}>{detail.score}</span>}
              <div>
                <h2>{detail.title}</h2>
                <p className="muted">
                  <strong className="company">{detail.company}</strong> · {detail.location ?? 'Location not given'} ·{' '}
                  {timeAgo(detail.postedAt ?? detail.firstSeenAt)}
                </p>
                {detail.closed && <span className="tag due-tag">No longer open</span>}
                {!detail.internship && <span className="tag muted-tag">not an internship</span>}
              </div>
            </header>

            <div className="drawer-actions">
              {detail.url && (
                <a className="button primary" href={detail.url} target="_blank" rel="noreferrer">Apply on company site ↗</a>
              )}
              {detail.applicationStatus ? (
                <span className={`status status-${detail.applicationStatus}`}>{detail.applicationStatus}</span>
              ) : (
                <button onClick={track}>+ Track</button>
              )}
              <button onClick={toggleReferral}>{referral ? 'Hide referral message' : 'Ask for a referral'}</button>
              <button className="ghost" onClick={toggleHidden}>{detail.hidden ? 'Show in my list again' : 'Not interested'}</button>
            </div>
            {referral && <ReferralBox draft={referral} />}

            <section className="drawer-section">
              <h3>
                Your skills{' '}
                {coverage !== null && <span className="muted">· you have {coverage}% of the skills it names</span>}
              </h3>
              {coverage === null ? (
                <p className="muted">This posting doesn't name specific technical skills.</p>
              ) : (
                <>
                  {detail.skills.matched.length > 0 && (
                    <div className="chips labeled">
                      <span className="chips-label">You have</span>
                      {detail.skills.matched.map((s) => <span key={s} className="chip have">✓ {s}</span>)}
                    </div>
                  )}
                  {detail.skills.missing.length > 0 && (
                    <>
                      <div className="chips labeled">
                        <span className="chips-label">Not on your profile</span>
                        {detail.skills.missing.map((s) => <span key={s} className="chip missing">{s}</span>)}
                      </div>
                      <p className="drawer-hint">
                        If you know any of these, add them to your resume. If not, they're worth learning for roles
                        like this one.
                      </p>
                    </>
                  )}
                </>
              )}
            </section>

            {detail.reasons.length > 0 && (
              <section className="drawer-section">
                <h3>Why it scored {detail.score}</h3>
                <ul className="reasons">{detail.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
              </section>
            )}

            <section className="drawer-section">
              <h3>Description</h3>
              {detail.description ? (
                <div className="description">{detail.description}</div>
              ) : (
                <p className="muted">
                  This source doesn't include the description.{' '}
                  {detail.url && <a href={detail.url} target="_blank" rel="noreferrer">Read it on the company site ↗</a>}
                </p>
              )}
            </section>
          </>
        )}
      </aside>
    </div>
  )
}
