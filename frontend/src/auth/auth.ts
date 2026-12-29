import { api } from '../api'

export interface Me {
  id: number
  email: string
}

export const me = () => api<Me>('/api/auth/me')

export const login = (email: string, password: string) =>
  api<Me>('/api/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) })

export const register = (email: string, password: string) =>
  api<Me>('/api/auth/register', { method: 'POST', body: JSON.stringify({ email, password }) })

export const logout = () => api<void>('/api/auth/logout', { method: 'POST' })

/** Deletes the account and all its data (R18). The password is asked again as a confirmation. */
export const deleteAccount = (password: string) =>
  api<void>('/api/account', { method: 'DELETE', body: JSON.stringify({ password }) })
