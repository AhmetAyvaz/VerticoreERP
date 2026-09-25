import { Building2, Eye, EyeOff } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient, getRememberedUsername, setRememberedUsername } from '../api/client'
import type { CompanyOption } from '../api/types'
import { useAuth } from './AuthContext'
import { ForcedPasswordChangePage } from './ForcedPasswordChangePage'

export function LoginPage() {
  const { login, selectCompany, logout } = useAuth()
  // Çoklu şirket: birden çok şirkete üye kullanıcı kimliğini doğruladıktan sonra şirketini buradan seçer.
  const [companyChoices, setCompanyChoices] = useState<CompanyOption[] | null>(null)
  const [selecting, setSelecting] = useState<number | null>(null)
  const navigate = useNavigate()
  const [username, setUsername] = useState(getRememberedUsername() || 'admin')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  // bkz. "MASTER PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE LOGİN EKRANI YENİLEMESİ" bölüm 2 - "Şifre
  // Göster / Gizle" - salt istemci tarafı bir UI durumu, sunucuya hiçbir etkisi yok.
  const [showPassword, setShowPassword] = useState(false)
  // bkz. AYNI bölüm - "Beni Hatırla" - varsayılan, önceden hatırlanmış bir kullanıcı adı VARSA
  // işaretli başlar (bir önceki oturumda da işaretlenmiş olduğunun doğal göstergesi).
  const [rememberMe, setRememberMe] = useState(() => Boolean(getRememberedUsername()))
  // bkz. AYNI bölüm - "Şifremi Unuttum?" - AuthController#forgotPassword'u (mevcut, GERÇEK
  // e-posta gönderen uç nokta - bkz. PROGRESS.md madde 112) tetikleyen KİMLİKSİZ mini akış;
  // requiresTotp adımıyla AYNI "formu yerinde değiştir" deseniyle, ayrı bir rota AÇILMADI.
  const [forgotPasswordMode, setForgotPasswordMode] = useState(false)
  const [forgotUsername, setForgotUsername] = useState('')
  const [forgotSubmitting, setForgotSubmitting] = useState(false)
  const [forgotMessage, setForgotMessage] = useState<string | null>(null)
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.C "2FA / MFA" - backend `requiresTotp:true` dönerse (bkz.
  // AuthContext#login) kullanıcı adı/şifre alanları gizlenip 6 haneli kod adımına geçilir.
  const [requiresTotp, setRequiresTotp] = useState(false)
  const [totpCode, setTotpCode] = useState('')
  // bkz. GÖREV bölüm 9.A "İlk Girişte Şifre Değiştirme Zorunluluğu" - bkz.
  // ForcedPasswordChangePage.tsx sınıf yorumu.
  const [mustChangePassword, setMustChangePassword] = useState(false)
  // bkz. kullanıcının "login ekranı hangi şirkete gireceğimizi anlayamıyor" talimatı (madde 160
  // devam) - başarılı girişten HEMEN sonra (önceden hiçbir yerde gösterilmiyordu), hangi şirket
  // hesabına girildiğini kısaca gösterir. Kullanıcı adı/şifre alanları DEĞİL - önceden kimlik
  // doğrulanmadan şirket bilgisi sorgulanmaz (kullanıcı-adı numaralandırma riski).
  const [loggedInCompany, setLoggedInCompany] = useState<{ name: string; logoDataUri?: string } | null>(null)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setLoading(true)
    try {
      const result = await login(username, password, requiresTotp ? totpCode : undefined, rememberMe)
      if (result.requiresTotp) {
        setRequiresTotp(true)
        return
      }
      setRememberedUsername(username, rememberMe)
      if (result.requiresCompanySelection) {
        setCompanyChoices(result.companies ?? [])
        return
      }
      if (result.mustChangePassword) {
        setMustChangePassword(true)
        return
      }
      // bkz. yukarıdaki loggedInCompany yorumu - token zaten yazıldığından (bkz. AuthContext#login)
      // bu istek doğru şirkete scope'lu döner.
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
      setLoggedInCompany({ name: option.name })
      window.setTimeout(() => navigate(result.scope === 'PLATFORM' ? '/platform' : '/'), 700)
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
      // bkz. AuthController#forgotPassword yorumu - backend zaten kullanıcı-adı numaralandırmasını
      // önlemek için HER ZAMAN 200/success döner; buraya düşülmesi yalnızca ağ/sunucu hatası
      // anlamına gelir.
      setForgotMessage('İstek gönderilemedi, lütfen daha sonra tekrar deneyin.')
    } finally {
      setForgotSubmitting(false)
    }
  }

  if (mustChangePassword) {
    return <ForcedPasswordChangePage currentPassword={password} />
  }

  if (loggedInCompany) {
    return (
      <div className="login-page">
        <div className="login-form" style={{ textAlign: 'center', gap: '0.75rem' }}>
          {loggedInCompany.logoDataUri ? (
            <img
              src={loggedInCompany.logoDataUri}
              alt=""
              style={{ height: 56, maxWidth: 220, objectFit: 'contain', margin: '0 auto' }}
            />
          ) : (
            <h1 style={{ margin: 0 }}>VertiCore</h1>
          )}
          <p className="login-subtitle" style={{ margin: 0 }}>
            ✅ <strong>{loggedInCompany.name}</strong> hesabına giriş yapıldı
          </p>
          <p className="login-subtitle" style={{ margin: 0, fontSize: '0.82rem' }}>
            Yönlendiriliyor...
          </p>
        </div>
      </div>
    )
  }

  if (companyChoices) {
    return (
      <div className="login-page">
        <div className="login-form">
          <h1>VertiCore</h1>
          <p className="login-subtitle">Hangi şirkete girmek istiyorsunuz?</p>
          <div className="login-company-list">
            {companyChoices.map((c) => (
              <button
                key={c.companyId}
                type="button"
                className="login-company-option"
                disabled={selecting !== null}
                onClick={() => void onPickCompany(c)}
              >
                <Building2 size={18} />
                <span className="login-company-name">{c.name}</span>
                <span className="login-company-role">{c.role}</span>
                {selecting === c.companyId && <span className="login-company-role">…</span>}
              </button>
            ))}
          </div>
          {error && <p className="login-error">{error}</p>}
          <button
            type="button"
            className="login-secondary"
            onClick={() => {
              logout()
              setCompanyChoices(null)
              setPassword('')
            }}
          >
            Farklı kullanıcıyla giriş yap
          </button>
        </div>
      </div>
    )
  }

  if (forgotPasswordMode) {
    return (
      <div className="login-page">
        <form className="login-form" onSubmit={onForgotPasswordSubmit}>
          <h1>VertiCore</h1>
          <p className="login-subtitle">Şifre Sıfırlama</p>
          {!forgotMessage ? (
            <>
              <label>
                Kullanıcı adı
                <input value={forgotUsername} onChange={(e) => setForgotUsername(e.target.value)} autoFocus />
              </label>
              <button type="submit" disabled={forgotSubmitting || !forgotUsername.trim()}>
                {forgotSubmitting ? 'Gönderiliyor...' : 'Sıfırlama Bağlantısı Gönder'}
              </button>
            </>
          ) : (
            <p className="login-subtitle" style={{ margin: 0 }}>
              {forgotMessage}
            </p>
          )}
          <button
            type="button"
            className="login-secondary"
            onClick={() => {
              setForgotPasswordMode(false)
              setForgotUsername('')
              setForgotMessage(null)
            }}
          >
            Girişe Dön
          </button>
        </form>
      </div>
    )
  }

  return (
    <div className="login-page">
      <form className="login-form" onSubmit={onSubmit}>
        <h1>VertiCore</h1>
        <p className="login-subtitle">Parametrik KOBİ ERP</p>
        {!requiresTotp ? (
          <>
            <label>
              Kullanıcı adı
              <input value={username} onChange={(e) => setUsername(e.target.value)} autoFocus />
            </label>
            <label>
              Parola
              <div className="login-password-field">
                <input
                  type={showPassword ? 'text' : 'password'}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                />
                <button
                  type="button"
                  className="login-password-toggle"
                  onClick={() => setShowPassword((v) => !v)}
                  title={showPassword ? 'Şifreyi gizle' : 'Şifreyi göster'}
                  tabIndex={-1}
                >
                  {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
                </button>
              </div>
            </label>
            <div className="login-form-options">
              <label className="login-remember-me">
                <input type="checkbox" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} />
                Beni Hatırla
              </label>
              <button type="button" className="login-forgot-link" onClick={() => setForgotPasswordMode(true)}>
                Şifremi Unuttum?
              </button>
            </div>
          </>
        ) : (
          <label>
            Doğrulama Kodu (Authenticator App)
            <input
              value={totpCode}
              onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
              autoFocus
              inputMode="numeric"
              placeholder="6 haneli kod"
            />
          </label>
        )}
        {error && <p className="login-error">{error}</p>}
        <button type="submit" disabled={loading}>
          {loading ? 'Giriş yapılıyor...' : requiresTotp ? 'Doğrula' : 'Giriş Yap'}
        </button>
        {requiresTotp && (
          <button
            type="button"
            className="login-secondary"
            onClick={() => {
              setRequiresTotp(false)
              setTotpCode('')
            }}
          >
            Geri Dön
          </button>
        )}
      </form>
    </div>
  )
}
