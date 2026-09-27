import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { apiClient, clearLegacyToken, clearSessionField, readSessionField, writeSessionField } from '../api/client'
import { invalidatePermissionsCache } from '../hooks/usePermissions'
import type { LoginResponse } from '../api/types'

const USERNAME_FIELD_KEY = 'serp.username'
const ROLE_FIELD_KEY = 'serp.role'
const COMPANY_FIELD_KEY = 'serp.companyId'
const SCOPE_FIELD_KEY = 'serp.scope'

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
  /** Çoklu şirket: giriş sonrası (requiresCompanySelection) ya da uygulama içinde şirketi seçer/değiştirir; oturum sunucuda yeni şirket için yeniden açılır. */
  selectCompany: (companyId: number) => Promise<LoginResponse>
  /** Platform yöneticisi: gerekçeyle şirket adına süreli destek oturumu açar / bitirir. */
  startSupport: (companyId: number, reason: string) => Promise<LoginResponse>
  endSupport: () => Promise<LoginResponse>
  /** Yapılandırma erişimi: destek oturumundan AYRI, dar kapsamlı - şirketin ortamına girmeden yalnızca
   * Sistem ayarlarını (Kontrol Paneli/İş Akışı/Numaratör/Entegrasyonlar/E-Mail-SMS) düzenler. */
  startConfig: (companyId: number, reason: string) => Promise<LoginResponse>
  endConfig: () => Promise<LoginResponse>
  /** Aktif şirket kimliği (oturum açık değilse null). */
  companyId: number | null
  /** Oturum kapsamı: 'COMPANY' (şirket uygulaması) ya da 'PLATFORM' (şirket üstü panel). */
  scope: string | null
  logout: () => void
}

const AuthContext = createContext<AuthState | undefined>(undefined)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [username, setUsername] = useState<string | null>(readSessionField(USERNAME_FIELD_KEY))
  const [role, setRole] = useState<string | null>(readSessionField(ROLE_FIELD_KEY))
  const [scope, setScope] = useState<string | null>(readSessionField(SCOPE_FIELD_KEY))
  const [companyId, setCompanyId] = useState<number | null>(() => {
    const raw = readSessionField(COMPANY_FIELD_KEY)
    return raw ? Number(raw) : null
  })
  // Belirteç JS'ye verilmez (HttpOnly çerez); oturum var mı bilgisi görüntü alanından türetilir, süresi dolmuşsa ilk istek 401 ile temizler.
  const token = username ? 'cookie' : null

  const login = async (loginUsername: string, password: string, totpCode?: string, rememberMe = false) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/login', {
      username: loginUsername,
      password,
      totpCode,
      rememberMe,
      chooseCompany: true,
    })
    if (response.data.requiresTotp || response.data.requiresCompanySelection || response.data.scope === 'SETUP') {
      // Şirket seçilene kadar oturum yalnızca seçim içindir; henüz "giriş yapılmış" sayılmaz.
      return response.data
    }
    // Önceki oturumun (başka kullanıcının) önbelleklenmiş izinleri yeni kullanıcıya taşınmasın.
    invalidatePermissionsCache()
    clearLegacyToken()
    writeSessionField(USERNAME_FIELD_KEY, response.data.username, rememberMe)
    writeSessionField(ROLE_FIELD_KEY, response.data.role, rememberMe)
    writeSessionField(COMPANY_FIELD_KEY, String(response.data.companyId ?? ''), rememberMe)
    writeSessionField(SCOPE_FIELD_KEY, response.data.scope ?? 'COMPANY', rememberMe)
    setUsername(response.data.username)
    setRole(response.data.role)
    setCompanyId(response.data.companyId)
    setScope(response.data.scope ?? 'COMPANY')
    return response.data
  }

  /** Oturum alanlarını (kullanıcı, rol, şirket, kapsam) yazar; destek ve platform geçişlerinde ortak kullanılır. */
  const applySession = (data: LoginResponse) => {
    invalidatePermissionsCache()
    writeSessionField(USERNAME_FIELD_KEY, data.username, false)
    writeSessionField(ROLE_FIELD_KEY, data.role, false)
    writeSessionField(COMPANY_FIELD_KEY, String(data.companyId ?? ''), false)
    writeSessionField(SCOPE_FIELD_KEY, data.scope ?? 'COMPANY', false)
    setUsername(data.username)
    setRole(data.role)
    setCompanyId(data.companyId)
    setScope(data.scope ?? 'COMPANY')
  }

  /** Platform yöneticisi: gerekçe göstererek şirket adına süreli (60 dk) destek oturumu açar. */
  const startSupport = async (targetCompanyId: number, reason: string) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/support/start', { companyId: targetCompanyId, reason })
    applySession(response.data)
    return response.data
  }

  /** Destek oturumunu bitirir; platform paneline döner. */
  const endSupport = async () => {
    const response = await apiClient.post<LoginResponse>('/api/auth/support/end')
    applySession(response.data)
    return response.data
  }

  /** Yapılandırma erişimi: şirketin ortamına girmeden yalnızca Sistem ayarlarını düzenlemek için dar kapsamlı oturum. */
  const startConfig = async (targetCompanyId: number, reason: string) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/config/start', { companyId: targetCompanyId, reason })
    applySession(response.data)
    return response.data
  }

  const endConfig = async () => {
    const response = await apiClient.post<LoginResponse>('/api/auth/config/end')
    applySession(response.data)
    return response.data
  }

  const selectCompany = async (targetCompanyId: number) => {
    const response = await apiClient.post<LoginResponse>('/api/auth/select-company', { companyId: targetCompanyId })
    invalidatePermissionsCache()
    // Kalıcılık girişte seçilen "Beni Hatırla"ya uyar: kalıcı depoda kayıt varsa oraya yazılır.
    const remember = Boolean(localStorage.getItem(USERNAME_FIELD_KEY))
    writeSessionField(USERNAME_FIELD_KEY, response.data.username, remember)
    writeSessionField(ROLE_FIELD_KEY, response.data.role, remember)
    writeSessionField(COMPANY_FIELD_KEY, String(response.data.companyId ?? ''), remember)
    writeSessionField(SCOPE_FIELD_KEY, response.data.scope ?? 'COMPANY', remember)
    setScope(response.data.scope ?? 'COMPANY')
    setUsername(response.data.username)
    setRole(response.data.role)
    setCompanyId(response.data.companyId)
    return response.data
  }

  const logout = () => {
    invalidatePermissionsCache()
    // HttpOnly çerezi yalnızca sunucu silebilir; oturum da sunucuda iptal edilir.
    void apiClient.post('/api/auth/logout').catch(() => undefined)
    clearLegacyToken()
    clearSessionField(USERNAME_FIELD_KEY)
    clearSessionField(ROLE_FIELD_KEY)
    clearSessionField(COMPANY_FIELD_KEY)
    clearSessionField(SCOPE_FIELD_KEY)
    setScope(null)
    setUsername(null)
    setRole(null)
    setCompanyId(null)
  }

  // bkz. PROGRESS madde 135 BÖLÜM E ([TC-UI-050]) - SEC_SESSION_TIMEOUT_MINUTES koda bağlandı:
  // parametre dakikası kadar işlem yapılmazsa oturum otomatik sonlandırılır.
  const idleTimer = useRef<number | undefined>(undefined)
  const timeoutMinutes = useRef<number>(0)
  useEffect(() => {
    if (!token || scope === 'PLATFORM') return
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
  }, [token, scope])

  const value = useMemo(() => ({ token, username, role, companyId, scope, login, selectCompany, startSupport, endSupport, startConfig, endConfig, logout }), [token, username, role, companyId, scope])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) {
    throw new Error('useAuth, AuthProvider içinde kullanılmalı')
  }
  return ctx
}
