import { useState, type FormEvent } from 'react'
import { deleteAccount } from '../auth/auth'

/** "Delete my account": hidden behind a first click, then asks for the password. */
export default function DeleteAccount({ onDeleted }: { onDeleted: () => void }) {
  const [open, setOpen] = useState(false)
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await deleteAccount(password)
      onDeleted()
    } catch (err) {
      setError((err as Error).message)
      setBusy(false)
    }
  }

  return (
    <section className="card stack danger-zone">
      <h3>Delete account</h3>
      <p className="hint">
        Permanently deletes your account and everything in it: resume and profile, scores, applications, labels,
        alert history and autofill details. This can't be undone. Postings you added by hand stay for others.
      </p>
      {!open ? (
        <div><button type="button" className="danger" onClick={() => setOpen(true)}>Delete my account…</button></div>
      ) : (
        <form className="row-buttons" onSubmit={submit}>
          <input type="password" placeholder="Your password" value={password} autoComplete="current-password"
            onChange={(e) => setPassword(e.target.value)} aria-label="Your password, to confirm" />
          <button type="submit" className="danger" disabled={busy || !password}>
            {busy ? 'Deleting…' : 'Delete everything'}
          </button>
          <button type="button" onClick={() => { setOpen(false); setPassword(''); setError(null) }}>Cancel</button>
          {error && <span className="bad">{error}</span>}
        </form>
      )}
    </section>
  )
}
