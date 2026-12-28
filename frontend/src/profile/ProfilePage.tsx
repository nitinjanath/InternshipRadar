import { useEffect, useState, type FormEvent } from 'react'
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

export default function ProfilePage({ onSaved }: { onSaved: () => void }) {
  const [form, setForm] = useState<Form | null>(null)
  const [status, setStatus] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    loadProfile()
      .then((p) => setForm(toForm(p)))
      .catch((e: Error) => setError(e.message))
  }, [])

  if (error && !form) return <p className="bad">{error}</p>
  if (!form) return <p>Loading…</p>

  const set = (field: keyof Form) => (e: { target: { value: string } }) =>
    setForm({ ...form, [field]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    setStatus('Saving and re-ranking…')
    setError(null)
    try {
      setForm(toForm(await saveProfile(fromForm(form!))))
      setStatus('Saved. Your list has been re-ranked.')
      onSaved()
    } catch (err) {
      setStatus(null)
      setError((err as Error).message)
    }
  }

  return (
    <form className="card" onSubmit={submit}>
      <p className="muted">
        Your profile is private to your account. Lists can be separated by commas or new lines.
      </p>
      <label>
        Resume text <span className="muted">(paste it in; technical terms in it count as skills)</span>
        <textarea rows={10} value={form.resumeText} onChange={set('resumeText')} maxLength={50000} />
      </label>
      <label>
        Skills <span className="muted">(e.g. Java, Python, SQL, React)</span>
        <input value={form.skills} onChange={set('skills')} />
      </label>
      <label>
        Preferred locations{' '}
        <span className="muted">(e.g. New York, Remote, US; leave empty for anywhere)</span>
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
        Keywords to include <span className="muted">(boost postings that mention them, e.g. backend, fintech)</span>
        <input value={form.includeKeywords} onChange={set('includeKeywords')} />
      </label>
      <label>
        Keywords to exclude{' '}
        <span className="muted">(hide postings whose title, company or description mention them)</span>
        <input value={form.excludeKeywords} onChange={set('excludeKeywords')} />
      </label>
      {error && <p className="bad">{error}</p>}
      {status && <p className="good">{status}</p>}
      <button type="submit" className="primary">Save profile</button>
    </form>
  )
}
