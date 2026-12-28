import { useState, type FormEvent } from 'react'
import { login, register, type Me } from './auth'

export default function LoginPage({ onLoggedIn }: { onLoggedIn: (me: Me) => void }) {
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      onLoggedIn(await (mode === 'login' ? login(email, password) : register(email, password)))
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="card narrow" onSubmit={submit}>
      <h2>{mode === 'login' ? 'Log in' : 'Create an account'}</h2>
      <label>
        Email
        <input type="email" required autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />
      </label>
      <label>
        Password {mode === 'register' && <span className="muted">(at least 8 characters)</span>}
        <input
          type="password"
          required
          minLength={8}
          maxLength={72}
          autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
      </label>
      {error && <p className="bad">{error}</p>}
      <button type="submit" className="primary" disabled={busy}>
        {mode === 'login' ? 'Log in' : 'Create account'}
      </button>
      <p className="muted">
        {mode === 'login' ? 'No account yet? ' : 'Already have an account? '}
        <a href="#" onClick={(e) => (e.preventDefault(), setMode(mode === 'login' ? 'register' : 'login'))}>
          {mode === 'login' ? 'Create one' : 'Log in'}
        </a>
      </p>
    </form>
  )
}
