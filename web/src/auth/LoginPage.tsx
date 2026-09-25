import { ArrowRight, Boxes, Building2, Eye, EyeOff, Lock, ShieldCheck, User } from 'lucide-react'
import { useState, type FormEvent, type ReactNode } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient, getRememberedUsername, setRememberedUsername } from '../api/client'
import type { CompanyOption } from '../api/types'
import { useAuth } from './AuthContext'
import { ForcedPasswordChangePage } from './ForcedPasswordChangePage'
import './login.css'
import { LoginShowcase } from './LoginShowcase'
import { TotpSetup } from './TotpSetup'

/** Giriş düzeni: solda 5 sn'de bir değişen kurumsal vitrin, sağda giriş adımları. */
function Shell({ children }: { children: ReactNode }) {
  return (
    <div className="lx-shell">
      <LoginShowcase />
      <main className="lx-panel">
        <div className="lx-panel-inner">{children}</div>
        <footer className="lx-panel-foot">© {new Date().getFullYear()} VertiCore · Parametrik KOBİ ERP</footer>
      </main>
    </div>
  )
}

/** Panelin üstünde her adımda görünen marka satırı. */
function PanelBrand() {
  return (
    <div className="lx-panel-brand">
      <span className="lx-panel-brand-mark">
        <Boxes size={20} strokeWidth={2.25} />
      </span>
      <span>VertiCore</span>
    </div>
  )
}

export function LoginPage() {
  const { login, selectCompany, logout } = useAuth()
  const navigate = useNavigate()
  // Çoklu şirket: kimlik doğrulandıktan sonra kullanıcı kendi şirketini (logo + ad) buradan seçer; tek şirketi olsa da görür.
  const [companyChoices, setCompanyChoices] = useState<CompanyOption[] | null>(null)
  const [selecting, setSelecting] = useState<number | null>(null)
  const [username, setUsername] = useState(getRememberedUsername() || '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [showPassword, setShowPassword] = useState(false)
  const [rememberMe, setRememberMe] = useState(() => Boolean(getRememberedUsername()))
  const [forgotPasswordMode, setForgotPasswordMode] = useState(false)
  const [forgotUsername, setForgotUsername] = useState('')
  const [forgotSubmitting, setForgotSubmitting] = useState(false)
  const [forgotMessage, setForgotMessage] = useState<string | null>(null)
  const [requiresTotp, setRequiresTotp] = useState(false)
  const [totpCode, setTotpCode] = useState('')
  const [mustChangePassword, setMustChangePassword] = useState(false)
  // Şirketsiz platform hesabı iki adımlı doğrulamayı henüz kurmadıysa önce kurulum (bkz. TotpSetup).
  const [needsTotpSetup, setNeedsTotpSetup] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  // Girişten hemen sonra hangi şirkete girildiğini kısaca gösterir.
  const [loggedInCompany, setLoggedInCompany] = useState<{ name: string; logoDataUri?: string | null } | null>(null)

  const resetToLogin = () => {
    setCompanyChoices(null)
    setRequiresTotp(false)
    setTotpCode('')
    setNeedsTotpSetup(false)
    setPassword('')
    setError(null)
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setNotice(null)
    setLoading(true)
    try {
      const result = await login(username.trim(), password, requiresTotp ? totpCode : undefined, rememberMe)
      if (result.requiresTotp) {
        setRequiresTotp(true)
        return
      }
      setRememberedUsername(username.trim(), rememberMe)
      if (result.scope === 'SETUP') {
        setNeedsTotpSetup(true)
        return
      }
      if (result.requiresCompanySelection) {
        setCompanyChoices(result.companies ?? [])
        return
      }
      if (result.mustChangePassword) {
        setMustChangePassword(true)
        return
      }
      if (result.scope === 'PLATFORM') {
        navigate('/platform')
        return
      }
      try {
        const profile = await apiClient.get<{ name: string; logoDataUri?: string }>('/api/company/profile')
        setLoggedInCompany(profile.data)
        window.setTimeout(() => navigate('/'), 900)
      } catch {
        navigate('/')
      }
    } catch (e) {
      // Sunucu kilit / askıya alınmış şirket gibi açıklayıcı bir mesaj döndüyse onu göster.
      const serverMessage = (e as { response?: { data?: { message?: string } } }).response?.data?.message
      const generic = requiresTotp ? 'Doğrulama kodu hatalı' : 'Kullanıcı adı veya parola hatalı'
      setError(serverMessage && !/parola hatal/i.test(serverMessage) ? serverMessage : generic)
    } finally {
      setLoading(false)
    }
  }

  const onPickCompany = async (option: CompanyOption) => {
    setError(null)
    setSelecting(option.companyId)
    try {
      const result = await selectCompany(option.companyId)
      if (result.mustChangePassword) {
        setCompanyChoices(null)
        setMustChangePassword(true)
        return
      }
      if (result.scope === 'PLATFORM') {
        navigate('/platform')
        return
      }
      setLoggedInCompany({ name: option.name, logoDataUri: option.logoDataUri })
      window.setTimeout(() => navigate('/'), 700)
    } catch (e) {
      const serverMessage = (e as { response?: { data?: { message?: string } } }).response?.data?.message
      setError(serverMessage ?? 'Şirkete geçilemedi')
    } finally {
      setSelecting(null)
    }
  }

  const onForgotPasswordSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setForgotSubmitting(true)
    setForgotMessage(null)
    try {
      const res = await apiClient.post<{ message?: string }>('/api/auth/forgot-password', { username: forgotUsername })
      setForgotMessage(res.data.message ?? 'Bu kullanıcı adına kayıtlı bir hesap varsa şifre sıfırlama bağlantısı gönderildi.')
    } catch {
      setForgotMessage('İstek gönderilemedi, lütfen daha sonra tekrar deneyin.')
    } finally {
      setForgotSubmitting(false)
    }
  }

  if (mustChangePassword) {
    return <ForcedPasswordChangePage currentPassword={password} />
  }

  if (needsTotpSetup) {
    return (
      <Shell>
        <PanelBrand />
        <TotpSetup
          onDone={() => {
            logout()
            resetToLogin()
            setNotice('İki adımlı doğrulama etkinleştirildi. Şimdi tekrar giriş yapabilirsiniz.')
          }}
        />
      </Shell>
    )
  }

  if (loggedInCompany) {
    return (
      <Shell>
        <div className="lx-welcome">
          {loggedInCompany.logoDataUri ? (
            <img src={loggedInCompany.logoDataUri} alt="" className="lx-welcome-logo" />
          ) : (
            <span className="lx-company-icon lx-company-icon-lg">
              <Building2 size={30} />
            </span>
          )}
          <h1>{loggedInCompany.name}</h1>
          <p className="login-subtitle">Hesabınıza giriş yapıldı, yönlendiriliyorsunuz…</p>
          <div className="lx-spinner" />
        </div>
      </Shell>
    )
  }

  if (companyChoices) {
    const single = companyChoices.length === 1
    return (
      <Shell>
        <PanelBrand />
        <h1 className="lx-title">{single ? 'Şirketinize devam edin' : 'Hangi şirkete girmek istiyorsunuz?'}</h1>
        <p className="lx-lead">{single ? 'Hesabınıza bağlı şirketi seçerek uygulamaya girin.' : 'Hesabınız birden çok şirkete bağlı; devam etmek istediğiniz şirketi seçin.'}</p>
        <div className="lx-company-list">
          {companyChoices.map((c) => (
            <button key={c.companyId} type="button" className="lx-company" disabled={selecting !== null} onClick={() => void onPickCompany(c)}>
              {c.logoDataUri ? (
                <img src={c.logoDataUri} alt="" className="lx-company-logo" />
              ) : (
                <span className="lx-company-icon">
                  {c.companyId === 0 ? <ShieldCheck size={22} /> : <Building2 size={22} />}
                </span>
              )}
              <span className="lx-company-body">
                <strong>{c.name}</strong>
                <small>{c.companyId === 0 ? 'Şirket üstü yönetim' : c.role}</small>
              </span>
              {selecting === c.companyId ? <span className="lx-spinner lx-spinner-sm" /> : <ArrowRight size={18} className="lx-company-go" />}
            </button>
          ))}
        </div>
        {error && <p className="login-error">{error}</p>}
        <button
          type="button"
          className="lx-link"
          onClick={() => {
            logout()
            resetToLogin()
          }}
        >
          Farklı kullanıcıyla giriş yap
        </button>
      </Shell>
    )
  }

  if (forgotPasswordMode) {
    return (
      <Shell>
        <PanelBrand />
        <h1 className="lx-title">Şifre sıfırlama</h1>
        <p className="lx-lead">Kullanıcı adınızı girin; hesabınız varsa sıfırlama bağlantısı gönderilir.</p>
        <form className="lx-form" onSubmit={onForgotPasswordSubmit}>
          {!forgotMessage ? (
            <>
              <label className="lx-field">
                <span>Kullanıcı adı</span>
                <div className="lx-input">
                  <User size={17} />
                  <input value={forgotUsername} onChange={(e) => setForgotUsername(e.target.value)} autoFocus />
                </div>
              </label>
              <button type="submit" className="lx-primary" disabled={forgotSubmitting || !forgotUsername.trim()}>
                {forgotSubmitting ? 'Gönderiliyor…' : 'Sıfırlama bağlantısı gönder'}
              </button>
            </>
          ) : (
            <p className="lx-lead">{forgotMessage}</p>
          )}
        </form>
        <button
          type="button"
          className="lx-link"
          onClick={() => {
            setForgotPasswordMode(false)
            setForgotUsername('')
            setForgotMessage(null)
          }}
        >
          ← Girişe dön
        </button>
      </Shell>
    )
  }

  return (
    <Shell>
      <PanelBrand />
      <h1 className="lx-title">{requiresTotp ? 'Doğrulama kodu' : 'Hoş geldiniz'}</h1>
      <p className="lx-lead">
        {requiresTotp ? 'Authenticator uygulamanızdaki 6 haneli kodu girin.' : 'Hesabınıza giriş yaparak işinizi yönetmeye devam edin.'}
      </p>
      {notice && <p className="lx-notice">{notice}</p>}
      <form className="lx-form" onSubmit={onSubmit}>
        {!requiresTotp ? (
          <>
            <label className="lx-field">
              <span>Kullanıcı adı</span>
              <div className="lx-input">
                <User size={17} />
                <input value={username} onChange={(e) => setUsername(e.target.value)} autoFocus autoComplete="username" placeholder="Kullanıcı adınız" />
              </div>
            </label>
            <label className="lx-field">
              <span>Parola</span>
              <div className="lx-input">
                <Lock size={17} />
                <input
                  type={showPassword ? 'text' : 'password'}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  autoComplete="current-password"
                  placeholder="Parolanız"
                />
                <button type="button" className="lx-eye" onClick={() => setShowPassword((v) => !v)} title={showPassword ? 'Şifreyi gizle' : 'Şifreyi göster'} tabIndex={-1}>
                  {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
                </button>
              </div>
            </label>
            <div className="lx-options">
              <label className="lx-check">
                <input type="checkbox" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} />
                Beni hatırla
              </label>
              <button type="button" className="lx-link" onClick={() => setForgotPasswordMode(true)}>
                Şifremi unuttum?
              </button>
            </div>
          </>
        ) : (
          <label className="lx-field">
            <span>Doğrulama kodu (Authenticator)</span>
            <div className="lx-input">
              <ShieldCheck size={17} />
              <input
                value={totpCode}
                onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                autoFocus
                inputMode="numeric"
                placeholder="6 haneli kod"
              />
            </div>
          </label>
        )}
        {error && <p className="login-error">{error}</p>}
        <button type="submit" className="lx-primary" disabled={loading}>
          {loading ? 'Giriş yapılıyor…' : requiresTotp ? 'Doğrula' : 'Giriş yap'}
        </button>
        {requiresTotp && (
          <button
            type="button"
            className="lx-link"
            onClick={() => {
              setRequiresTotp(false)
              setTotpCode('')
            }}
          >
            ← Geri dön
          </button>
        )}
      </form>
    </Shell>
  )
}
