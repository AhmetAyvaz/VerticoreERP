import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A "İlk Girişte Şifre Değiştirme Zorunluluğu" - `mustChangePassword`
 * bayrağı açık bir kullanıcı giriş yaptığında (bkz. LoginPage.tsx) doğrudan buraya
 * yönlendirilir; şifre değiştirilmeden ana uygulamaya geçilemez.
 */
export function ForcedPasswordChangePage({ currentPassword }: { currentPassword: string }) {
  const navigate = useNavigate()
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (newPassword !== confirmPassword) {
      setError('Şifreler eşleşmiyor')
      return
    }
    setLoading(true)
    try {
      await apiClient.post('/api/users/me/change-password', { currentPassword, newPassword })
      navigate('/')
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Şifre değiştirilemedi')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="login-page">
      <form className="login-form" onSubmit={onSubmit}>
        <h1>VertiCore</h1>
        <p className="login-subtitle">Devam etmeden önce şifrenizi değiştirmeniz gerekiyor</p>
        <label>
          Yeni Şifre
          <input type="password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} autoFocus />
        </label>
        <label>
          Yeni Şifre (Tekrar)
          <input type="password" value={confirmPassword} onChange={(e) => setConfirmPassword(e.target.value)} />
        </label>
        {error && <p className="login-error">{error}</p>}
        <button type="submit" disabled={loading}>
          {loading ? 'Kaydediliyor...' : 'Şifreyi Değiştir ve Devam Et'}
        </button>
      </form>
    </div>
  )
}
