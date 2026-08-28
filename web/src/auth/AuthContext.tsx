import { createContext, useContext, useMemo, useState, type ReactNode } from 'react'
import { apiClient, clearSessionField, clearToken, readSessionField, readToken, writeSessionField, writeToken } from '../api/client'
import type { LoginResponse } from '../api/types'

const USERNAME_FIELD_KEY = 'serp.username'
const ROLE_FIELD_KEY = 'serp.role'

interface AuthState {
  token: string | null
  username: string | null
  role: string | null
  /** bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
   * REFACTORING" bölüm 9.C "2FA / MFA" - `totpCode` boş geçilirse ve kullanıcının 2FA'sı
   * açıksa backend `requiresTotp:true` (token=null) döner; LoginPage bu durumda 6 haneli kod
   * alanını gösterip AYNI username/password ile bu fonksiyonu TEKRAR çağırır.
   * bkz. "MASTER PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE LOGİN EKRANI YENİLEMESİ" bölüm 2 -
   * `rememberMe` (varsayılan false) oturumun `localStorage` (kalıcı) mı yoksa `sessionStorage`
   * (sekme ömürlü) mü saklanacağını belirler - bkz. api/client.ts'teki writeToken/
   * writeSessionField yardımcıları. */
  login: (username: string, password: string, totpCode?: string, rememberMe?: boolean) => Promise<LoginResponse>
  logout: () => void
}

const AuthContext = createContext<AuthState | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(readToken())
  const [username, setUsername] = useState<string | null>(readSessionField(USERNAME_FIELD_KEY))
  const [role, setRole] = useState<string | null>(readSessionField(ROLE_FIELD_KEY))

  const login = async (loginUsername: string, password: string, totpCode?: string, rememberMe = false) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', {
      username: loginUsername,
      password,
      totpCode,
    })
    if (response.data.requiresTotp || !response.data.token) {
      return response.data
    }
    writeToken(response.data.token, rememberMe)
    writeSessionField(USERNAME_FIELD_KEY, response.data.username, rememberMe)
    writeSessionField(ROLE_FIELD_KEY, response.data.role, rememberMe)
    setToken(response.data.token)
    setUsername(response.data.username)
    setRole(response.data.role)
    return response.data
  }

  const logout = () => {
    clearToken()
    clearSessionField(USERNAME_FIELD_KEY)
    clearSessionField(ROLE_FIELD_KEY)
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
