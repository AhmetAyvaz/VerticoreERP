import { useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../api/client'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A "E-posta ile Davet Et" - davet bağlantısındaki `?token=` ile şifre
 * belirleme. LoginPage.tsx ile AYNI, kimliksiz erişilebilir sayfa (App.tsx'te
 * `AuthProvider`/`ProtectedRoute` DIŞINDA, `/login` ile AYNI seviyede).
 */
export function AcceptInvitePage() {
  const [searchParams] = useSearchParams()
  const token = searchParams.get('token') ?? ''
  const navigate = useNavigate()
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)
  const [done, setDone] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (password !== confirmPassword) {
      setError('Şifreler eşleşmiyor')
      return
    }
    setLoading(true)
    try {
      await apiClient.post('/api/auth/accept-invite', { token, password })
      setDone(true)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Davet bağlantısı geçersiz veya süresi dolmuş')
    } finally {
      setLoading(false)
    }
  }

  if (!token) {
    return (
      <div className="login-page">
        <div className="login-form">
          <h1>VertiCore</h1>
          <p className="login-error">Geçersiz davet bağlantısı.</p>
        </div>
      </div>
    )
  }

  if (done) {
    return (
      <div className="login-page">
        <div className="login-form">
          <h1>VertiCore</h1>
          <p>Şifreniz oluşturuldu. Şimdi giriş yapabilirsiniz.</p>
          <button type="button" onClick={() => navigate('/login')}>
            Giriş Sayfasına Git
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="login-page">
      <form className="login-form" onSubmit={onSubmit}>
        <h1>VertiCore</h1>
        <p className="login-subtitle">Hesabınız için bir şifre belirleyin</p>
        <label>
          Şifre
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoFocus />
        </label>
        <label>
          Şifre (Tekrar)
          <input type="password" value={confirmPassword} onChange={(e) => setConfirmPassword(e.target.value)} />
        </label>
        {error && <p className="login-error">{error}</p>}
        <button type="submit" disabled={loading}>
          {loading ? 'Kaydediliyor...' : 'Şifreyi Belirle ve Hesabımı Etkinleştir'}
        </button>
      </form>
    </div>
  )
}
