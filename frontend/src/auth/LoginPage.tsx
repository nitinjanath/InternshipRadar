import { useState, type FormEvent } from 'react'
import Logo from '../Logo'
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
    <div className="login">
      <div className="login-box">
        <div className="login-intro">
          <Logo size={44} />
          <h1>Internship Radar</h1>
          <p>New internships, ranked for your resume, in one place.</p>
        </div>
        <form className="card stack" onSubmit={submit}>
          <h2>{mode === 'login' ? 'Log in' : 'Create your account'}</h2>
          <label>
            Email
            <input type="email" required autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />
          </label>
          <label>
            <span>Password {mode === 'register' && <span className="hint">(at least 8 characters)</span>}</span>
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
          {error && <p className="error-box">{error}</p>}
          <button type="submit" className="primary" disabled={busy}>
            {busy ? 'One moment…' : mode === 'login' ? 'Log in' : 'Create account'}
          </button>
          <p className="muted switch">
            {mode === 'login' ? 'No account yet? ' : 'Already have an account? '}
            <a href="#" onClick={(e) => (e.preventDefault(), setError(null), setMode(mode === 'login' ? 'register' : 'login'))}>
              {mode === 'login' ? 'Create one' : 'Log in'}
            </a>
          </p>
        </form>
      </div>
    </div>
  )
}
