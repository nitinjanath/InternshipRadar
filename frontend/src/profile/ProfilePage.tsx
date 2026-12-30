import { useEffect, useState, type FormEvent } from 'react'
import DeleteAccount from './DeleteAccount'
import ResumeUpload from './ResumeUpload'
import { joinList, loadProfile, parseYear, saveProfile, splitList, type Degree, type Profile } from './profile'

/** The profile form keeps lists as plain text while editing, and converts when saving. */
interface Form {
  resumeText: string
  skills: string
  locations: string
  gradYear: string
  degree: string
  includeKeywords: string
  excludeKeywords: string
  alertThreshold: number
  dailyAlertCap: number
}

const toForm = (p: Profile): Form => ({
  resumeText: p.resumeText,
  skills: joinList(p.skills),
  locations: joinList(p.locations),
  gradYear: p.gradYear?.toString() ?? '',
  degree: p.degree ?? '',
  includeKeywords: joinList(p.includeKeywords),
  excludeKeywords: joinList(p.excludeKeywords),
  alertThreshold: p.alertThreshold,
  dailyAlertCap: p.dailyAlertCap,
})

const fromForm = (f: Form): Profile => ({
  resumeText: f.resumeText,
  skills: splitList(f.skills),
  locations: splitList(f.locations),
  gradYear: parseYear(f.gradYear),
  degree: (f.degree || null) as Degree | null,
  includeKeywords: splitList(f.includeKeywords),
  excludeKeywords: splitList(f.excludeKeywords),
  alertThreshold: f.alertThreshold,
  dailyAlertCap: f.dailyAlertCap,
})

interface Props {
  onSaved: () => void
  onDirtyChange: (dirty: boolean) => void
  onSeeMatches: () => void
  onDeleted: () => void
}

export default function ProfilePage({ onSaved, onDirtyChange, onSeeMatches, onDeleted }: Props) {
  const [form, setForm] = useState<Form | null>(null)
  const [saved, setSaved] = useState<Form | null>(null) // what the server has, to spot unsaved edits
  const [justSaved, setJustSaved] = useState(false)
  const [status, setStatus] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    loadProfile()
      .then((p) => (setForm(toForm(p)), setSaved(toForm(p))))
      .catch((e: Error) => setError(e.message))
  }, [])

  const dirty = form !== null && saved !== null && JSON.stringify(form) !== JSON.stringify(saved)
  useEffect(() => onDirtyChange(dirty), [dirty, onDirtyChange])

  if (error && !form) return <p className="error-box">{error}</p>
  if (!form) return <p className="muted">Loading…</p>

  const set = (field: keyof Form) => (e: { target: { value: string } }) =>
    (setForm({ ...form, [field]: e.target.value }), setJustSaved(false))

  // An upload saves the resume text at once; other unsaved edits stay unsaved.
  function uploaded(p: Profile) {
    setForm((f) => f && { ...f, resumeText: p.resumeText })
    setSaved((s) => s && { ...s, resumeText: p.resumeText })
    setError(null)
    setStatus('Resume read and saved. Your matches have been re-ranked.')
    setJustSaved(true)
    onSaved()
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    setStatus('Saving and re-ranking…')
    setError(null)
    try {
      const fresh = toForm(await saveProfile(fromForm(form!)))
      setForm(fresh)
      setSaved(fresh)
      setStatus('Saved. Your matches have been re-ranked.')
      setJustSaved(true)
      onSaved()
    } catch (err) {
      setStatus(null)
      setError((err as Error).message)
    }
  }

  return (
    <>
    <form onSubmit={submit}>
      <div className="page-head">
        <div>
          <h2>Your profile</h2>
          <p className="muted">Private to your account and never written to logs. Separate list items with commas.</p>
        </div>
      </div>
      <div className="profile-grid">
        <section className="card stack resume">
          <h3>Resume</h3>
          <ResumeUpload text={form.resumeText} onUploaded={uploaded}
            onTextChange={(text) => (setForm({ ...form, resumeText: text }), setJustSaved(false))} />
        </section>
        <div className="stack">
          <section className="card stack">
            <h3>What you're looking for</h3>
            <label>
              <span>Skills <span className="hint">e.g. Java, Python, SQL, React</span></span>
              <input value={form.skills} onChange={set('skills')} />
            </label>
            <label>
              <span>Preferred locations <span className="hint">e.g. New York, Remote, US; empty = anywhere</span></span>
              <input value={form.locations} onChange={set('locations')} />
            </label>
            <div className="row">
              <label>
                Graduation year
                <input inputMode="numeric" value={form.gradYear} onChange={set('gradYear')} placeholder="2029" />
              </label>
              <label>
                Degree
                <select value={form.degree} onChange={set('degree')}>
                  <option value="">Not set</option>
                  <option value="bachelors">Bachelor's</option>
                  <option value="masters">Master's</option>
                  <option value="phd">PhD</option>
                </select>
              </label>
            </div>
            <label>
              <span>Keywords to boost <span className="hint">e.g. software engineer, backend</span></span>
              <input value={form.includeKeywords} onChange={set('includeKeywords')} />
            </label>
            <label>
              <span>Keywords to hide <span className="hint">postings mentioning these are removed</span></span>
              <input value={form.excludeKeywords} onChange={set('excludeKeywords')} />
            </label>
          </section>
          <section className="card stack">
            <h3>Email alerts</h3>
            <label>
              <span>Alert threshold <span className="hint">email me about new postings scoring at least</span></span>
              <div className="threshold">
                <input type="range" min={0} max={100} step={5} value={form.alertThreshold}
                  onChange={(e) => (setForm({ ...form, alertThreshold: Number(e.target.value) }), setJustSaved(false))} />
                <output>{form.alertThreshold}</output>
              </div>
            </label>
            <label>
              <span>Daily limit <span className="hint">most postings emailed per day; 0 turns alerts off</span></span>
              <input type="number" min={0} max={50} value={form.dailyAlertCap}
                onChange={(e) => (setForm({ ...form, dailyAlertCap: Math.max(0, Math.min(50, Number(e.target.value) || 0)) }),
                  setJustSaved(false))} />
            </label>
          </section>
        </div>
      </div>
      <div className="save-bar">
        <button type="submit" className="primary" disabled={!dirty || status === 'Saving and re-ranking…'}>
          Save profile
        </button>
        {error && <span className="bad">{error}</span>}
        {!error && dirty && <span className="muted">You have unsaved changes.</span>}
        {!error && !dirty && status && <span className="good">{status}</span>}
        {justSaved && !dirty && <button type="button" className="see-matches" onClick={onSeeMatches}>See my matches →</button>}
      </div>
    </form>
    <DeleteAccount onDeleted={onDeleted} />
    </>
  )
}
