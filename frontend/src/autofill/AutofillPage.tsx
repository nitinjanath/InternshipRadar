import { useEffect, useState, type FormEvent } from 'react'
import {
  connectionText, createToken, draftAnswer, fromChoice, loadDetails, loadTokenStatus, revokeToken, saveDetails,
  toChoice, type ApplicantDetails, type TokenStatus,
} from './autofill'

type TextField = Exclude<keyof ApplicantDetails, 'workAuthorized' | 'needsSponsorship'>

/** Details for filling forms, the Chrome extension connection, and a place to try an AI draft. */
export default function AutofillPage() {
  const [details, setDetails] = useState<ApplicantDetails | null>(null)
  const [status, setStatus] = useState<TokenStatus | null>(null)
  const [newToken, setNewToken] = useState<string | null>(null)
  const [saved, setSaved] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([loadDetails(), loadTokenStatus()])
      .then(([d, s]) => { setDetails(d); setStatus(s) })
      .catch((e: Error) => setError(e.message))
  }, [])

  if (error && !details) return <p className="bad">{error}</p>
  if (!details || !status) return <p>Loading…</p>

  const text = (field: TextField, label: string, hint?: string, placeholder?: string) => (
    <label>
      <span>{label} {hint && <span className="hint">{hint}</span>}</span>
      <input value={details[field]} placeholder={placeholder}
        onChange={(e) => setDetails({ ...details, [field]: e.target.value })} />
    </label>
  )

  const yesNo = (field: 'workAuthorized' | 'needsSponsorship', label: string) => (
    <label>
      {label}
      <select value={toChoice(details[field])} onChange={(e) => setDetails({ ...details, [field]: fromChoice(e.target.value) })}>
        <option value="">Leave for me to answer</option>
        <option value="yes">Yes</option>
        <option value="no">No</option>
      </select>
    </label>
  )

  async function submit(e: FormEvent) {
    e.preventDefault()
    setSaved(null)
    setError(null)
    try {
      setDetails(await saveDetails(details!))
      setSaved('Saved.')
    } catch (err) {
      setError((err as Error).message)
    }
  }

  async function connect() {
    if (status!.connected && !confirm('Make a new token? The extension stops working until you paste the new one.')) return
    try {
      setNewToken((await createToken()).token)
      setStatus(await loadTokenStatus())
    } catch (err) {
      setError((err as Error).message)
    }
  }

  async function disconnect() {
    try {
      await revokeToken()
      setNewToken(null)
      setStatus(await loadTokenStatus())
    } catch (err) {
      setError((err as Error).message)
    }
  }

  return (
    <div className="stack">
      <div className="page-head">
        <div>
          <h2>Autofill</h2>
          <p className="muted">
            The Internship Radar Chrome extension fills Greenhouse and Lever application forms with these details and can
            draft answers to written questions. It never submits anything: you check every field and press Submit yourself.
          </p>
        </div>
      </div>
      <div className="profile-grid">
        <form className="card stack" onSubmit={submit}>
          <h3>Your application details</h3>
          <p className="hint">Your email comes from your account, and graduation year and degree from your profile.
            Questions about gender, race, veterans or disability are never filled in.</p>
          <div className="row">{text('firstName', 'First name')}{text('lastName', 'Last name')}</div>
          <div className="row">{text('phone', 'Phone')}{text('city', 'City', undefined, 'Austin, TX')}</div>
          {text('linkedinUrl', 'LinkedIn', undefined, 'https://www.linkedin.com/in/…')}
          {text('githubUrl', 'GitHub', undefined, 'https://github.com/…')}
          {text('websiteUrl', 'Website or portfolio', undefined, 'https://…')}
          {text('school', 'School', undefined, 'University of …')}
          <div className="row">{text('major', 'Major')}{text('gpa', 'GPA', 'leave empty to skip')}</div>
          <div className="row">
            {yesNo('workAuthorized', 'Authorized to work in the US?')}
            {yesNo('needsSponsorship', 'Need visa sponsorship?')}
          </div>
          <div className="save-bar">
            <button type="submit" className="primary">Save details</button>
            {error && <span className="bad">{error}</span>}
            {saved && <span className="good">{saved}</span>}
          </div>
        </form>
        <div className="stack">
          <section className="card stack">
            <h3>Chrome extension</h3>
            <p><span className={status.connected ? 'good' : 'muted'}>{connectionText(status)}</span></p>
            {newToken && (
              <div className="token-box">
                <span className="hint">Copy this token into the extension's options. It is shown only once.</span>
                <code>{newToken}</code>
                <button type="button" onClick={() => navigator.clipboard?.writeText(newToken)}>Copy</button>
              </div>
            )}
            <div className="row-buttons">
              <button type="button" className="primary" onClick={connect}>
                {status.connected ? 'Make a new token' : 'Connect the extension'}
              </button>
              {status.connected && <button type="button" onClick={disconnect}>Disconnect</button>}
            </div>
            <ol className="hint steps">
              <li>In Chrome open <code>chrome://extensions</code> and turn on Developer mode.</li>
              <li>Press <strong>Load unpacked</strong> and choose the <code>extension</code> folder of this project.</li>
              <li>Open the extension's options, paste the token, and press <strong>Save and test</strong>.</li>
              <li>On a Greenhouse or Lever application, use the Internship Radar panel. On other sites, click the toolbar icon.</li>
            </ol>
          </section>
          <DraftTry status={status} />
        </div>
      </div>
    </div>
  )
}

/** Try the AI drafting here, without the extension. */
function DraftTry({ status }: { status: TokenStatus }) {
  const [question, setQuestion] = useState('')
  const [company, setCompany] = useState('')
  const [draft, setDraft] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (!status.aiDraftsEnabled) {
    return (
      <section className="card stack">
        <h3>AI drafts</h3>
        <p className="muted">Off. Set <code>ANTHROPIC_API_KEY</code> for the server and restart it to switch them on.</p>
      </section>
    )
  }

  async function run() {
    setBusy(true)
    setError(null)
    try {
      setDraft((await draftAnswer(question, company, '', '')).draft)
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card stack">
      <h3>AI drafts</h3>
      <p className="hint">Drafts use only your resume text and the job page, and mark anything they can't know as
        [placeholders]. Each draft sends your resume and the question to Anthropic. Up to {status.draftsPerDay} a day.</p>
      <label>Try a question<textarea rows={2} value={question} onChange={(e) => setQuestion(e.target.value)}
        placeholder="Why do you want to work here?" /></label>
      <label>Company <span className="hint">optional</span><input value={company} onChange={(e) => setCompany(e.target.value)} /></label>
      <div className="row-buttons">
        <button type="button" className="primary" disabled={busy || !question.trim()} onClick={run}>
          {busy ? 'Drafting…' : 'Draft an answer'}
        </button>
        {error && <span className="bad">{error}</span>}
      </div>
      {draft && <p className="draft">{draft}</p>}
    </section>
  )
}
