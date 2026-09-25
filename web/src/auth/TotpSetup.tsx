import QRCode from 'qrcode'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'

/**
 * Şirketsiz platform hesabının (superadmin) ilk girişte iki adımlı doğrulamayı kurması: anahtar + karekod üretilir, authenticator
 * uygulamasındaki 6 haneli kod girilerek etkinleştirilir; sonra yeniden giriş yapılır.
 */
export function TotpSetup({ onDone }: { onDone: () => void }) {
  const [secret, setSecret] = useState<string | null>(null)
  const [qr, setQr] = useState<string | null>(null)
  const [code, setCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [backupCodes, setBackupCodes] = useState<string[] | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    apiClient
      .post<{ secret: string; otpAuthUri: string }>('/api/users/me/totp/enroll')
      .then(async (r) => {
        setSecret(r.data.secret)
        setQr(await QRCode.toDataURL(r.data.otpAuthUri, { margin: 1, width: 200 }))
      })
      .catch(() => setError('Doğrulama kurulumu başlatılamadı. Lütfen tekrar giriş yapın.'))
  }, [])

  const enable = async () => {
    setBusy(true)
    setError(null)
    try {
      const r = await apiClient.post<{ backupCodes: string[] }>('/api/users/me/totp/enable', { code })
      setBackupCodes(r.data.backupCodes)
    } catch {
      setError('Doğrulama kodu hatalı; uygulamadaki güncel kodu girin.')
    } finally {
      setBusy(false)
    }
  }

  if (backupCodes) {
    return (
      <div className="login-form">
        <h1>Doğrulama etkinleştirildi</h1>
        <p className="login-subtitle">Yedek kodlarınızı güvenli bir yerde saklayın; telefonunuza erişemezseniz her kod bir kez kullanılabilir.</p>
        <div className="lx-backup">{backupCodes.map((c) => <code key={c}>{c}</code>)}</div>
        <button type="button" onClick={onDone}>Giriş ekranına dön</button>
      </div>
    )
  }

  return (
    <div className="login-form">
      <h1>İki adımlı doğrulamayı kurun</h1>
      <p className="login-subtitle">Platform yöneticisi hesabı için zorunludur. Karekodu authenticator uygulamanızla (Google/Microsoft Authenticator vb.) okutun.</p>
      {qr && <img src={qr} alt="Doğrulama karekodu" className="lx-qr" />}
      {secret && <p className="lx-secret">Elle giriş anahtarı: <code>{secret}</code></p>}
      <label>
        Uygulamadaki 6 haneli kod
        <input value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))} inputMode="numeric" placeholder="123456" autoFocus />
      </label>
      {error && <p className="login-error">{error}</p>}
      <button type="button" disabled={busy || code.length !== 6 || !secret} onClick={enable}>
        {busy ? 'Doğrulanıyor…' : 'Etkinleştir'}
      </button>
    </div>
  )
}
