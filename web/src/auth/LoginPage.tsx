import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from './AuthContext'
import { ForcedPasswordChangePage } from './ForcedPasswordChangePage'

export function LoginPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const [username, setUsername] = useState('admin')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
  // REFACTORING" bölüm 9.C "2FA / MFA" - backend `requiresTotp:true` dönerse (bkz.
  // AuthContext#login) kullanıcı adı/şifre alanları gizlenip 6 haneli kod adımına geçilir.
  const [requiresTotp, setRequiresTotp] = useState(false)
  const [totpCode, setTotpCode] = useState('')
  // bkz. GÖREV bölüm 9.A "İlk Girişte Şifre Değiştirme Zorunluluğu" - bkz.
  // ForcedPasswordChangePage.tsx sınıf yorumu.
  const [mustChangePassword, setMustChangePassword] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setLoading(true)
    try {
      const result = await login(username, password, requiresTotp ? totpCode : undefined)
      if (result.requiresTotp) {
        setRequiresTotp(true)
        return
      }
      if (result.mustChangePassword) {
        setMustChangePassword(true)
        return
      }
      navigate('/')
    } catch {
      setError(requiresTotp ? 'Doğrulama kodu hatalı' : 'Kullanici adi veya parola hatali')
    } finally {
      setLoading(false)
    }
  }

  if (mustChangePassword) {
    return <ForcedPasswordChangePage currentPassword={password} />
  }

  return (
    <div className="login-page">
      <form className="login-form" onSubmit={onSubmit}>
        <h1>VertiCore</h1>
        <p className="login-subtitle">Parametrik KOBI ERP</p>
        {!requiresTotp ? (
          <>
            <label>
              Kullanici adi
              <input value={username} onChange={(e) => setUsername(e.target.value)} autoFocus />
            </label>
            <label>
              Parola
              <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} />
            </label>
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
          {loading ? 'Giris yapiliyor...' : requiresTotp ? 'Doğrula' : 'Giris Yap'}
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
