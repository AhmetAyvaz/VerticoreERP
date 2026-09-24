import { confirmDialog } from '../components/ConfirmDialog'
import { useEffect, useState } from 'react'
import { LogOut, ShieldCheck, ShieldOff, Smartphone } from 'lucide-react'
import { apiClient } from '../api/client'
import type { AppUser, UserSessionInfo } from '../api/types'
import { Modal } from '../components/Modal'
import { useNotification } from './NotificationContext'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.E - "Profil Yönetim Modalı (Tab Yapılı Pop-up)": Kişisel Bilgiler /
 * Güvenlik & Şifre (2FA) / Aktif Cihazlar & Oturumlar.
 */
export function ProfileModal({ onClose, initialTab = 'PROFILE' }: { onClose: () => void; initialTab?: 'PROFILE' | 'SECURITY' | 'SESSIONS' }) {
  const [tab, setTab] = useState<'PROFILE' | 'SECURITY' | 'SESSIONS'>(initialTab)
  const [me, setMe] = useState<AppUser | null>(null)

  const loadMe = () => apiClient.get<AppUser>('/api/users/me').then((res) => setMe(res.data))
  useEffect(() => {
    loadMe()
  }, [])

  return (
    <Modal title="Hesabım" onClose={onClose} wide>
      <div className="tabs-bar" style={{ marginBottom: '1rem' }}>
        <button type="button" className={`tabs-tab${tab === 'PROFILE' ? ' tabs-tab-active' : ''}`} onClick={() => setTab('PROFILE')}>
          Kişisel Bilgiler
        </button>
        <button type="button" className={`tabs-tab${tab === 'SECURITY' ? ' tabs-tab-active' : ''}`} onClick={() => setTab('SECURITY')}>
          Güvenlik & Şifre
        </button>
        <button type="button" className={`tabs-tab${tab === 'SESSIONS' ? ' tabs-tab-active' : ''}`} onClick={() => setTab('SESSIONS')}>
          Aktif Cihazlar & Oturumlar
        </button>
      </div>
      {!me ? (
        <p>Yükleniyor...</p>
      ) : tab === 'PROFILE' ? (
        <PersonalInfoTab me={me} onSaved={loadMe} />
      ) : tab === 'SECURITY' ? (
        <SecurityTab me={me} onChanged={loadMe} />
      ) : (
        <SessionsTab />
      )}
    </Modal>
  )
}

function PersonalInfoTab({ me, onSaved }: { me: AppUser; onSaved: () => void }) {
  const [fullName, setFullName] = useState(me.fullName ?? '')
  const [phone, setPhone] = useState(me.phone ?? '')
  const [title, setTitle] = useState(me.title ?? '')
  const [avatarDataUrl, setAvatarDataUrl] = useState(me.avatarDataUrl ?? '')
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()

  const onFileChange = (file: File | null) => {
    if (!file) return
    const reader = new FileReader()
    reader.onload = () => setAvatarDataUrl(String(reader.result))
    reader.readAsDataURL(file)
  }

  const save = async () => {
    setSaving(true)
    try {
      await apiClient.put('/api/users/me', { fullName, phone, title, avatarDataUrl })
      showNotification({ type: 'success', title: 'Profil Güncellendi', message: 'Kişisel bilgileriniz kaydedildi.' })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Profil Güncellenemedi', message: err.response?.data?.message ?? 'Profil güncellenemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <div style={{ display: 'flex', alignItems: 'center', gap: '1rem', marginBottom: '1rem' }}>
        {avatarDataUrl ? (
          <img src={avatarDataUrl} alt="Profil" style={{ width: 64, height: 64, borderRadius: '50%', objectFit: 'cover' }} />
        ) : (
          <span className="topbar-avatar" style={{ width: 64, height: 64, fontSize: '1.5rem' }}>
            {(me.fullName ?? me.username).slice(0, 1).toUpperCase()}
          </span>
        )}
        <label className="btn btn-secondary btn-sm" style={{ cursor: 'pointer' }}>
          Fotoğraf Yükle
          <input type="file" accept="image/*" style={{ display: 'none' }} onChange={(e) => onFileChange(e.target.files?.[0] ?? null)} />
        </label>
      </div>
      <div className="card-field-grid">
        <label>
          Ad Soyad
          <input value={fullName} onChange={(e) => setFullName(e.target.value)} />
        </label>
        <label>
          E-posta
          <input value={me.username} disabled />
        </label>
        <label>
          Telefon
          <input value={phone} onChange={(e) => setPhone(e.target.value)} />
        </label>
        <label>
          Unvan
          <input value={title} onChange={(e) => setTitle(e.target.value)} />
        </label>
      </div>
      <div className="card-actions" style={{ marginTop: '1rem' }}>
        <button type="button" className="btn btn-primary" disabled={saving} onClick={save}>
          {saving ? 'Kaydediliyor...' : 'Kaydet'}
        </button>
      </div>
    </div>
  )
}

function SecurityTab({ me, onChanged }: { me: AppUser; onChanged: () => void }) {
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [saving, setSaving] = useState(false)
  const [enrollment, setEnrollment] = useState<{ secret: string; otpAuthUri: string } | null>(null)
  const [totpCode, setTotpCode] = useState('')
  const [backupCodes, setBackupCodes] = useState<string[] | null>(null)
  const { showNotification } = useNotification()

  const changePassword = async () => {
    setSaving(true)
    try {
      await apiClient.post('/api/users/me/change-password', { currentPassword, newPassword })
      showNotification({ type: 'success', title: 'Şifre Değiştirildi', message: 'Şifreniz başarıyla güncellendi.' })
      setCurrentPassword('')
      setNewPassword('')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Şifre Değiştirilemedi', message: err.response?.data?.message ?? 'Şifre değiştirilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const startEnrollment = async () => {
    try {
      const res = await apiClient.post<{ secret: string; otpAuthUri: string }>('/api/users/me/totp/enroll')
      setEnrollment(res.data)
    } catch (err: any) {
      showNotification({ type: 'error', title: '2FA Başlatılamadı', message: err.response?.data?.message ?? '2FA kurulumu başlatılamadı' })
    }
  }

  const confirmEnrollment = async () => {
    try {
      const res = await apiClient.post<{ backupCodes: string[] }>('/api/users/me/totp/enable', { code: totpCode })
      setBackupCodes(res.data.backupCodes)
      setEnrollment(null)
      setTotpCode('')
      showNotification({ type: 'success', title: '2FA Etkinleştirildi', message: 'İki adımlı doğrulama açıldı.' })
      onChanged()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Doğrulama Başarısız', message: err.response?.data?.message ?? 'Doğrulama kodu hatalı' })
    }
  }

  const disableTotp = async () => {
    if (!await confirmDialog('2FA kapatılsın mı? Hesabınızın güvenliği azalacaktır.')) return
    await apiClient.post('/api/users/me/totp/disable')
    showNotification({ type: 'success', title: '2FA Devre Dışı Bırakıldı', message: 'İki adımlı doğrulama kapatıldı.' })
    onChanged()
  }

  return (
    <div>
      <h4 style={{ marginTop: 0 }}>Şifre Değiştir</h4>
      <div className="card-field-grid">
        <label>
          Mevcut Şifre
          <input type="password" value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} />
        </label>
        <label>
          Yeni Şifre
          <input type="password" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} />
        </label>
      </div>
      <div className="card-actions" style={{ marginTop: '0.75rem' }}>
        <button type="button" className="btn btn-primary" disabled={saving || !currentPassword || !newPassword} onClick={changePassword}>
          Şifreyi Değiştir
        </button>
      </div>

      <h4 style={{ marginTop: '1.5rem' }}>İki Adımlı Doğrulama (2FA)</h4>
      {backupCodes ? (
        <div className="card">
          <p>
            <strong>Acil durum yedek kurtarma kodlarınız (yalnızca bir kez gösterilir, güvenli bir yere kaydedin):</strong>
          </p>
          <pre style={{ background: 'var(--color-bg)', padding: '0.75rem', borderRadius: 'var(--radius-sm)' }}>{backupCodes.join('\n')}</pre>
          <button type="button" className="btn btn-primary" onClick={() => setBackupCodes(null)}>
            Kaydettim, Kapat
          </button>
        </div>
      ) : me.totpEnabled ? (
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
          <span className="status-badge status-approved">
            <ShieldCheck size={13} /> 2FA Açık
          </span>
          <button type="button" className="btn btn-secondary btn-sm" onClick={disableTotp}>
            <ShieldOff size={14} /> 2FA'yı Kapat
          </button>
        </div>
      ) : enrollment ? (
        <div className="card">
          <p className="form-hint">Authenticator uygulamanızla (Google/Microsoft Authenticator) aşağıdaki anahtarı manuel girin, ardından uygulamanın gösterdiği 6 haneli kodu doğrulayın.</p>
          <p>
            <strong>Gizli Anahtar:</strong> <code>{enrollment.secret}</code>
          </p>
          <label>
            Doğrulama Kodu
            <input value={totpCode} onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, '').slice(0, 6))} placeholder="6 haneli kod" />
          </label>
          <div className="card-actions" style={{ marginTop: '0.75rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setEnrollment(null)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={confirmEnrollment}>
              Doğrula ve Etkinleştir
            </button>
          </div>
        </div>
      ) : (
        <button type="button" className="btn btn-secondary" onClick={startEnrollment}>
          <ShieldCheck size={14} /> 2FA Kur
        </button>
      )}
    </div>
  )
}

function SessionsTab() {
  const [sessions, setSessions] = useState<UserSessionInfo[]>([])
  const { showNotification } = useNotification()

  const load = () => apiClient.get<UserSessionInfo[]>('/api/users/me/sessions').then((res) => setSessions(res.data))
  useEffect(() => {
    load()
  }, [])

  const revokeOne = async (id: number) => {
    await apiClient.post(`/api/users/me/sessions/${id}/revoke`)
    showNotification({ type: 'success', title: 'Oturum Kapatıldı', message: 'Seçilen cihazdaki oturum kapatıldı.' })
    load()
  }

  const revokeOthers = async () => {
    const res = await apiClient.post<{ count: number }>('/api/users/me/sessions/revoke-others')
    showNotification({ type: 'success', title: 'Diğer Oturumlar Kapatıldı', message: `${res.data.count} cihazdaki oturum kapatıldı.` })
    load()
  }

  return (
    <div>
      <div className="card-actions" style={{ marginBottom: '0.75rem' }}>
        <button type="button" className="btn btn-secondary" onClick={revokeOthers}>
          <LogOut size={14} /> Diğer Tüm Cihazlardaki Oturumları Kapat
        </button>
      </div>
      {sessions.map((s) => (
        <div key={s.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '0.6rem 0', borderBottom: '1px solid var(--color-border)' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <Smartphone size={16} />
            <div>
              <div style={{ fontWeight: 600, fontSize: '0.88rem' }}>
                {s.deviceLabel ?? 'Bilinmeyen Cihaz'} {s.current && <span className="status-badge status-approved">Bu Cihaz</span>}
              </div>
              <div className="form-hint">
                IP: {s.ipAddress ?? '-'} · Son Aktiflik: {s.lastSeenAt ? new Date(s.lastSeenAt).toLocaleString('tr-TR') : '-'}
              </div>
            </div>
          </div>
          {!s.current && (
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => revokeOne(s.id)}>
              Bu Cihazdan Çıkış Yap
            </button>
          )}
        </div>
      ))}
    </div>
  )
}
