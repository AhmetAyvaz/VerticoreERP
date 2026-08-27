import { createContext, useContext, useMemo, useState, type ReactNode } from 'react'
import { apiClient, TOKEN_STORAGE_KEY } from '../api/client'
import type { LoginResponse } from '../api/types'

interface AuthState {
  token: string | null
  username: string | null
  role: string | null
  /** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
   * REFACTORING" bölüm 9.C "2FA / MFA" - `totpCode` boş geçilirse ve kullanıcının 2FA'sı
   * açıksa backend `requiresTotp:true` (token=null) döner; LoginPage bu durumda 6 haneli kod
   * alanını gösterip AYNI username/password ile bu fonksiyonu TEKRAR çağırır. */
  login: (username: string, password: string, totpCode?: string) => Promise<LoginResponse>
  logout: () => void
}

const AuthContext = createContext<AuthState | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  const [username, setUsername] = useState<string | null>(localStorage.getItem('serp.username'))
  const [role, setRole] = useState<string | null>(localStorage.getItem('serp.role'))

  const login = async (loginUsername: string, password: string, totpCode?: string) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', {
      username: loginUsername,
      password,
      totpCode,
    })
    if (response.data.requiresTotp || !response.data.token) {
      return response.data
    }
    localStorage.setItem(TOKEN_STORAGE_KEY, response.data.token)
    localStorage.setItem('serp.username', response.data.username)
    localStorage.setItem('serp.role', response.data.role)
    setToken(response.data.token)
    setUsername(response.data.username)
    setRole(response.data.role)
    return response.data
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
