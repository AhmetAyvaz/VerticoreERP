import { useState } from 'react'
import { Mail, Save, Send } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { useSystemSettings } from '../../layout/SystemSettingsContext'

/**
 * bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ (KODA HİÇBİR ŞEY GÖMME)"
 * talimatı bölüm 3.a - "Sistem" başlığı altına "E-Mail (SMTP) Ayarları" (/system/email-settings).
 * `IntegrationsSettingsPage.tsx` (V66/e-Dönüşüm) İLE AYNI, kanıtlanmış bespoke-form desenini
 * izler (genel `ParameterCard` grid'i yerine, açıklamalı/gruplu/şifre-tipi alanlı özel form) -
 * TÜM değerler `system_parameters` (module=SYSTEM, V68) tablosundan okunur/yazılır, kodda HİÇBİR
 * SMTP bilgisi yoktur. "Bağlantıyı Test Et / Test E-postası Gönder" butonu ayrı bir alandaki
 * adrese, backend'in `EmailSmsSettingsController#testEmail` uç noktası üzerinden GERÇEK bir
 * test e-postası gönderir (bkz. EmailService.java - kayıtlı ayarlar HER gönderimde canlı okunur).
 */
const KEYS = {
  host: 'SMTP_HOST',
  port: 'SMTP_PORT',
  username: 'SMTP_USERNAME',
  password: 'SMTP_PASSWORD',
  tlsEnabled: 'SMTP_TLS_ENABLED',
  fromName: 'SMTP_FROM_NAME',
  fromEmail: 'SMTP_FROM_EMAIL',
  publicBaseUrl: 'APP_PUBLIC_BASE_URL',
} as const

export function EmailSettingsPage() {
  const { parameters, loading, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [testing, setTesting] = useState(false)
  const [testEmail, setTestEmail] = useState('')

  const byKey = (key: string) => parameters.find((p) => p.paramKey === key)

  const [host, setHost] = useState<string | null>(null)
  const [port, setPort] = useState<string | null>(null)
  const [username, setUsername] = useState<string | null>(null)
  const [password, setPassword] = useState<string | null>(null)
  const [tlsEnabled, setTlsEnabled] = useState<boolean | null>(null)
  const [fromName, setFromName] = useState<string | null>(null)
  const [fromEmail, setFromEmail] = useState<string | null>(null)
  const [publicBaseUrl, setPublicBaseUrl] = useState<string | null>(null)

  const currentHost = host ?? byKey(KEYS.host)?.paramValue ?? ''
  const currentPort = port ?? byKey(KEYS.port)?.paramValue ?? '587'
  const currentUsername = username ?? byKey(KEYS.username)?.paramValue ?? ''
  const currentPassword = password ?? byKey(KEYS.password)?.paramValue ?? ''
  const currentTlsEnabled = tlsEnabled ?? (byKey(KEYS.tlsEnabled)?.paramValue ?? 'true') === 'true'
  const currentFromName = fromName ?? byKey(KEYS.fromName)?.paramValue ?? ''
  const currentFromEmail = fromEmail ?? byKey(KEYS.fromEmail)?.paramValue ?? ''
  const currentPublicBaseUrl = publicBaseUrl ?? byKey(KEYS.publicBaseUrl)?.paramValue ?? ''

  const onSave = async () => {
    setSaving(true)
    try {
      await Promise.all([
        apiClient.put(`/api/settings/parameters/${KEYS.host}`, { value: currentHost.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.port}`, { value: currentPort.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.username}`, { value: currentUsername.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.password}`, { value: currentPassword }),
        apiClient.put(`/api/settings/parameters/${KEYS.tlsEnabled}`, { value: String(currentTlsEnabled) }),
        apiClient.put(`/api/settings/parameters/${KEYS.fromName}`, { value: currentFromName.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.fromEmail}`, { value: currentFromEmail.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.publicBaseUrl}`, { value: currentPublicBaseUrl.trim() }),
      ])
      await refresh()
      showNotification({ type: 'success', title: 'Ayarlar Kaydedildi', message: 'SMTP e-posta ayarları başarıyla kaydedildi.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Ayarlar Kaydedilemedi', message: err.response?.data?.message ?? 'SMTP ayarları kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const onTestSend = async () => {
    if (!testEmail.trim()) {
      showNotification({ type: 'error', title: 'E-posta Adresi Gerekli', message: 'Test e-postasının gönderileceği adresi girin.' })
      return
    }
    setTesting(true)
    try {
      await apiClient.post('/api/system/email-settings/test', { toEmail: testEmail.trim() })
      showNotification({ type: 'success', title: 'Test E-postası Gönderildi', message: `${testEmail.trim()} adresine test e-postası gönderildi.` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Test E-postası Gönderilemedi', message: err.response?.data?.message ?? 'Test e-postası gönderilemedi - ayarları kontrol edin' })
    } finally {
      setTesting(false)
    }
  }

  if (loading) return <div>Yükleniyor...</div>

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'E-Mail (SMTP) Ayarları']}
        title="E-Mail (SMTP) Ayarları"
        badge={{ icon: Mail, text: currentHost ? 'Yapılandırıldı' : 'Yapılandırılmadı' }}
      />
      <p className="form-hint" style={{ marginBottom: '1rem' }}>
        Davet linkleri, şifre sıfırlama bağlantıları ve 2FA OTP kodları bu ayarlar üzerinden
        gönderilir. Host boş bırakılırsa hiçbir e-posta gönderilmez (gönderim aksiyonları
        "yapılandırılmadı" hatası döner).
      </p>

      <div className="form-grid-2" style={{ maxWidth: '640px' }}>
        <label>
          Host
          <input type="text" placeholder="smtp.gmail.com" value={currentHost} onChange={(e) => setHost(e.target.value)} />
        </label>
        <label>
          Port
          <input type="number" value={currentPort} onChange={(e) => setPort(e.target.value)} />
        </label>
        <label>
          Kullanıcı Adı
          <input type="text" autoComplete="off" value={currentUsername} onChange={(e) => setUsername(e.target.value)} />
        </label>
        <label>
          Şifre
          <input type="password" autoComplete="off" value={currentPassword} onChange={(e) => setPassword(e.target.value)} />
        </label>
        <label>
          Gönderen Adı (From Name)
          <input type="text" value={currentFromName} onChange={(e) => setFromName(e.target.value)} />
        </label>
        <label>
          Gönderen E-Posta (From Email)
          <input type="email" value={currentFromEmail} onChange={(e) => setFromEmail(e.target.value)} />
        </label>
        <label className="form-col-span-2">
          Uygulama Genel Adresi (davet/şifre sıfırlama bağlantıları için)
          <input
            type="text"
            placeholder="https://erp.sirketiniz.com"
            value={currentPublicBaseUrl}
            onChange={(e) => setPublicBaseUrl(e.target.value)}
          />
        </label>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={currentTlsEnabled} onChange={(e) => setTlsEnabled(e.target.checked)} />
          TLS/SSL Aktif
        </label>

        <div className="form-col-span-2" style={{ display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
          <button type="button" className="btn btn-primary" disabled={saving} onClick={onSave}>
            <Save size={16} /> {saving ? 'Kaydediliyor...' : 'Kaydet'}
          </button>
        </div>
      </div>

      <div className="form-grid-2" style={{ maxWidth: '640px', marginTop: '1.5rem', paddingTop: '1.5rem', borderTop: '1px solid var(--border-color, #e5e7eb)' }}>
        <label className="form-col-span-2">
          Bağlantıyı Test Et / Test E-postası Gönder
          <input type="email" placeholder="test@ornek.com" value={testEmail} onChange={(e) => setTestEmail(e.target.value)} />
        </label>
        <div className="form-col-span-2">
          <button type="button" className="btn btn-secondary" disabled={testing} onClick={onTestSend}>
            <Send size={16} /> {testing ? 'Gönderiliyor...' : 'Test E-postası Gönder'}
          </button>
        </div>
      </div>
    </div>
  )
}
