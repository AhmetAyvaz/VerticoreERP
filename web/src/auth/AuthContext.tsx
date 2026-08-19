import { createContext, useContext, useMemo, useState, type ReactNode } from 'react'
import { apiClient, TOKEN_STORAGE_KEY } from '../api/client'
import type { LoginResponse } from '../api/types'

interface AuthState {
  token: string | null
  username: string | null
  role: string | null
  login: (username: string, password: string) => Promise<void>
  logout: () => void
}

const AuthContext = createContext<AuthState | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  const [username, setUsername] = useState<string | null>(localStorage.getItem('serp.username'))
  const [role, setRole] = useState<string | null>(localStorage.getItem('serp.role'))

  const login = async (loginUsername: string, password: string) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', {
      username: loginUsername,
      password,
    })
    localStorage.setItem(TOKEN_STORAGE_KEY, response.data.token)
    localStorage.setItem('serp.username', response.data.username)
    localStorage.setItem('serp.role', response.data.role)
    setToken(response.data.token)
    setUsername(response.data.username)
    setRole(response.data.role)
  }

  const logout = () => {
    localStorage.removeItem(TOKEN_STORAGE_KEY)
    localStorage.removeItem('serp.username')
    localStorage.removeItem('serp.role')
    setToken(null)
    setUsername(null)
    setRole(null)
  }

  const value = useMemo(() => ({ token, username, role, login, logout }), [token, username, role])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth, AuthProvider icinde kullanilmali')
  }
  return ctx
}
