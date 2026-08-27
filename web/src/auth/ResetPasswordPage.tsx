import { useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../api/client'

/** bkz. AcceptInvitePage.tsx sınıf yorumu - GÖREV bölüm 9.A "Şifre Sıfırlama Bağlantısı
 * Gönder" akışının AYNI kimliksiz sayfası, `/api/auth/reset-password` uç noktasına bağlanır. */
export function ResetPasswordPage() {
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
      await apiClient.post('/api/auth/reset-password', { token, password })
      setDone(true)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Bağlantı geçersiz veya süresi dolmuş')
    } finally {
      setLoading(false)
    }
  }

  if (!token) {
    return (
      <div className="login-page">
        <div className="login-form">
          <h1>VertiCore</h1>
          <p className="login-error">Geçersiz şifre sıfırlama bağlantısı.</p>
        </div>
      </div>
    )
  }

  if (done) {
    return (
      <div className="login-page">
        <div className="login-form">
          <h1>VertiCore</h1>
          <p>Şifreniz sıfırlandı. Şimdi yeni şifrenizle giriş yapabilirsiniz.</p>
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
        <p className="login-subtitle">Yeni şifrenizi belirleyin</p>
        <label>
          Yeni Şifre
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoFocus />
        </label>
        <label>
          Yeni Şifre (Tekrar)
          <input type="password" value={confirmPassword} onChange={(e) => setConfirmPassword(e.target.value)} />
        </label>
        {error && <p className="login-error">{error}</p>}
        <button type="submit" disabled={loading}>
          {loading ? 'Kaydediliyor...' : 'Şifreyi Sıfırla'}
        </button>
      </form>
    </div>
  )
}
