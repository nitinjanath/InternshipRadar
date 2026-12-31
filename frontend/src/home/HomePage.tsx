import { useEffect, useState } from 'react'
import {
  formatRate, isFollowUpDue, listApplications, loadFunnel, localToday, statusLabel, type Application, type Funnel,
} from '../applications/applications'
import { loadDetails, type ApplicantDetails } from '../autofill/autofill'
import PostingDrawer from '../postings/PostingDrawer'
import FreshnessLine from '../postings/FreshnessLine'
import { defaultFilters, fetchPostings, scoreClass, timeAgo, type PostingPage } from '../postings/postings'
import { loadProfile, type Profile } from '../profile/profile'
import type { Tab } from '../tabs'
import { percentDone, profileChecklist } from './checklist'

interface Props {
  lastVisit: string | null
  go: (tab: Tab) => void
}

/** The first screen: what's new, what needs doing today, and how the search is going. */
export default function HomePage({ lastVisit, go }: Props) {
  const [profile, setProfile] = useState<Profile | null>(null)
  const [details, setDetails] = useState<ApplicantDetails | null>(null)
  const [matches, setMatches] = useState<PostingPage | null>(null)
  const [apps, setApps] = useState<Application[]>([])
  const [funnel, setFunnel] = useState<Funnel | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [openId, setOpenId] = useState<number | null>(null)
  const [reload, setReload] = useState(0)
  const today = localToday()

  useEffect(() => {
    loadProfile()
      .then(async (p) => {
        setProfile(p)
        // Strong matches: at or above your alert threshold. New ones since your last visit if there are any.
        const strong = { ...defaultFilters, minScore: p.alertThreshold }
        const fresh = lastVisit ? await fetchPostings(0, 5, { ...strong, newSince: lastVisit }) : null
        setMatches(fresh && fresh.total > 0 ? fresh : { ...(await fetchPostings(0, 5, strong)), page: -1 })
      })
      .catch((e: Error) => setError(e.message))
    loadDetails().then(setDetails).catch(() => setDetails(null))
    listApplications().then(setApps).catch(() => setApps([]))
    loadFunnel().then(setFunnel).catch(() => setFunnel(null))
  }, [lastVisit, reload])

  if (error) return <p className="error-box">{error}</p>
  if (!profile || !matches) return <p className="muted">Loading…</p>

  const checklist = profileChecklist(profile, details)
  const done = percentDone(checklist)
  const due = apps.filter((a) => isFollowUpDue(a, today))
  const showingNew = matches.page !== -1 // page -1 marks "no new ones, showing your best instead"
  const noResume = profile.resumeText.trim() === ''

  return (
    <>
      <div className="page-head">
        <div>
          <h2>{greeting()}</h2>
          <p className="muted">Here's what needs your attention today.</p>
          <FreshnessLine />
        </div>
      </div>

      {noResume && (
        <div className="card callout">
          <div>
            <strong>Start by uploading your resume</strong>
            <span>Every internship then gets a match score with reasons, and strong new ones can be emailed to you.</span>
          </div>
          <button className="primary" onClick={() => go('profile')}>Upload resume</button>
        </div>
      )}

      <section className="stat-row">
        <button className="card stat-tile" onClick={() => go('postings')}>
          <strong>{showingNew ? matches.total : 0}</strong>
          <span>new strong matches{lastVisit ? ' since your last visit' : ''}</span>
        </button>
        <button className={`card stat-tile${due.length ? ' alert' : ''}`} onClick={() => go('applications')}>
          <strong>{due.length}</strong>
          <span>follow-up{due.length === 1 ? '' : 's'} due</span>
        </button>
        <button className="card stat-tile" onClick={() => go('applications')}>
          <strong>{funnel?.submitted ?? 0}</strong>
          <span>applications sent</span>
        </button>
        <button className="card stat-tile" onClick={() => go('applications')}
          title={funnel ? `${funnel.responded} of ${funnel.submitted} sent applications got a response` : undefined}>
          <strong>{formatRate(funnel?.responseRate ?? null)}</strong>
          <span>response rate</span>
        </button>
      </section>

      <div className="home-grid">
        <section className="card stack">
          <div className="section-head">
            <h3>{showingNew ? 'New strong matches' : 'Your best matches'}</h3>
            <button className="link-button" onClick={() => go('postings')}>See all →</button>
          </div>
          {!showingNew && lastVisit && (
            <p className="hint">Nothing new above your alert threshold ({profile.alertThreshold}) since your last visit.</p>
          )}
          {matches.items.length === 0 ? (
            <p className="muted">
              No postings score {profile.alertThreshold} or more yet.{' '}
              {noResume ? 'Upload your resume to get scores.' : 'Try adding skills or lowering the alert threshold on your profile.'}
            </p>
          ) : (
            <ul className="mini-list">
              {matches.items.map((p) => (
                <li key={p.id}>
                  <button className="mini-posting" onClick={() => setOpenId(p.id)}>
                    <span className={`${scoreClass(p.score)} small`}>{p.score}</span>
                    <span className="mini-main">
                      <strong>{p.title}</strong>
                      <span className="muted">{p.company} · {p.location ?? 'Location not given'} · {timeAgo(p.postedAt ?? p.firstSeenAt)}</span>
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>

        <div className="stack">
          <section className="card stack">
            <div className="section-head">
              <h3>Follow-ups due</h3>
              <button className="link-button" onClick={() => go('applications')}>Applications →</button>
            </div>
            {due.length === 0 ? (
              <p className="muted">Nothing due. Set a follow-up date on an application and it shows up here.</p>
            ) : (
              <ul className="mini-list">
                {due.slice(0, 5).map((a) => (
                  <li key={a.id} className="due-item">
                    <strong>{a.company}</strong> · {a.title}
                    <span className="muted"> · {statusLabel(a.status)}, follow up {a.followUpOn === today ? 'today' : `since ${a.followUpOn}`}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          {done < 100 && (
            <section className="card stack">
              <div className="section-head">
                <h3>Finish setting up</h3>
                <span className="muted">{done}% done</span>
              </div>
              <div className="progress" role="progressbar" aria-valuenow={done} aria-valuemin={0} aria-valuemax={100}>
                <span style={{ width: `${done}%` }} />
              </div>
              <ul className="checklist">
                {checklist.map((item) => (
                  <li key={item.label} className={item.done ? 'done' : ''}>
                    {item.done ? <span>✓ {item.label}</span> : (
                      <button className="link-button" onClick={() => go(item.tab)}>{item.label} →</button>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>
      </div>

      {openId !== null && (
        <PostingDrawer postingId={openId} onClose={() => setOpenId(null)} onChange={() => setReload((n) => n + 1)} />
      )}
    </>
  )
}

function greeting(now: Date = new Date()): string {
  const h = now.getHours()
  return h < 12 ? 'Good morning' : h < 18 ? 'Good afternoon' : 'Good evening'
}
