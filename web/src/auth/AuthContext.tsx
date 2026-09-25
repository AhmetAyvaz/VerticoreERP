import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { apiClient, clearLegacyToken, clearSessionField, readSessionField, writeSessionField } from '../api/client'
import { invalidatePermissionsCache } from '../hooks/usePermissions'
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
  const [username, setUsername] = useState<string | null>(readSessionField(USERNAME_FIELD_KEY))
  const [role, setRole] = useState<string | null>(readSessionField(ROLE_FIELD_KEY))
  // Belirteç JS'ye verilmez (HttpOnly çerez); oturum var mı bilgisi görüntü alanından türetilir, süresi dolmuşsa ilk istek 401 ile temizler.
  const token = username ? 'cookie' : null

  const login = async (loginUsername: string, password: string, totpCode?: string, rememberMe = false) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', {
      username: loginUsername,
      password,
      totpCode,
      rememberMe,
    })
    if (response.data.requiresTotp) {
      return response.data
    }
    // Önceki oturumun (başka kullanıcının) önbelleklenmiş izinleri yeni kullanıcıya taşınmasın.
    invalidatePermissionsCache()
    clearLegacyToken()
    writeSessionField(USERNAME_FIELD_KEY, response.data.username, rememberMe)
    writeSessionField(ROLE_FIELD_KEY, response.data.role, rememberMe)
    setUsername(response.data.username)
    setRole(response.data.role)
    return response.data
  }

  const logout = () => {
    invalidatePermissionsCache()
    // HttpOnly çerezi yalnızca sunucu silebilir; oturum da sunucuda iptal edilir.
    void apiClient.post('/api/auth/logout').catch(() => undefined)
    clearLegacyToken()
    clearSessionField(USERNAME_FIELD_KEY)
    clearSessionField(ROLE_FIELD_KEY)
    setUsername(null)
    setRole(null)
  }

  // bkz. PROGRESS madde 135 BÖLÜM E ([TC-UI-050]) - SEC_SESSION_TIMEOUT_MINUTES koda bağlandı:
  // parametre dakikası kadar işlem yapılmazsa oturum otomatik sonlandırılır.
  const idleTimer = useRef<number | undefined>(undefined)
  const timeoutMinutes = useRef<number>(0)
  useEffect(() => {
    if (!token) return
    let cancelled = false
    const arm = () => {
      window.clearTimeout(idleTimer.current)
      if (timeoutMinutes.current > 0) {
        idleTimer.current = window.setTimeout(() => logout(), timeoutMinutes.current * 60_000)
      }
    }
    apiClient
      .get<Array<{ paramKey: string; value?: string; paramValue?: string }>>('/api/settings/parameters', { params: { module: 'SYSTEM' } })
      .then((r) => {
        if (cancelled) return
        const row = r.data.find((p) => p.paramKey === 'SEC_SESSION_TIMEOUT_MINUTES')
        const raw = row?.value ?? row?.paramValue
        timeoutMinutes.current = raw ? Number(raw) || 0 : 0
        arm()
      })
      .catch(() => { /* parametre okunamazsa idle-logout devre dışı */ })
    const events: (keyof WindowEventMap)[] = ['mousedown', 'keydown', 'scroll', 'touchstart']
    events.forEach((e) => window.addEventListener(e, arm, { passive: true }))
    return () => {
      cancelled = true
      window.clearTimeout(idleTimer.current)
      events.forEach((e) => window.removeEventListener(e, arm))
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [token])

  const value = useMemo(() => ({ token, username, role, login, logout }), [token, username, role])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth, AuthProvider içinde kullanılmalı')
  }
  return ctx
}
