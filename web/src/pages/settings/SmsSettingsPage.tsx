import { useState } from 'react'
import { MessageSquare, Save, Send } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { useSystemSettings } from '../../layout/SystemSettingsContext'

/**
 * bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS AYARLARI MODÜLÜ (KODA HİÇBİR ŞEY GÖMME)"
 * talimatı bölüm 3.b - "Sistem" başlığı altına "SMS Ayarları" (/system/sms-settings).
 * `EmailSettingsPage.tsx`/`IntegrationsSettingsPage.tsx` İLE AYNI bespoke-form desenini izler -
 * TÜM değerler `system_parameters` (module=SYSTEM, V68) tablosundan okunur/yazılır, kodda HİÇBİR
 * SMS API bilgisi yoktur. "Test SMS'i Gönder" butonu backend'in
 * `EmailSmsSettingsController#testSms` uç noktası üzerinden GERÇEK bir test SMS'i gönderir
 * (bkz. SmsService.java - generic/sağlayıcıdan bağımsız JSON sözleşme, kayıtlı ayarlar HER
 * gönderimde canlı okunur).
 */
const KEYS = {
  provider: 'SMS_PROVIDER',
  apiKey: 'SMS_API_KEY',
  apiSecret: 'SMS_API_SECRET',
  originator: 'SMS_ORIGINATOR',
  apiBaseUrl: 'SMS_API_BASE_URL',
} as const

const PROVIDER_OPTIONS = ['NETGSM', 'IYS', 'HEADER_APIVENDOR', 'DIGER']

export function SmsSettingsPage() {
  const { parameters, loading, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [testing, setTesting] = useState(false)
  const [testPhone, setTestPhone] = useState('')

  const byKey = (key: string) => parameters.find((p) => p.paramKey === key)

  const [provider, setProvider] = useState<string | null>(null)
  const [apiKey, setApiKey] = useState<string | null>(null)
  const [apiSecret, setApiSecret] = useState<string | null>(null)
  const [originator, setOriginator] = useState<string | null>(null)
  const [apiBaseUrl, setApiBaseUrl] = useState<string | null>(null)

  const currentProvider = provider ?? byKey(KEYS.provider)?.paramValue ?? 'NETGSM'
  const currentApiKey = apiKey ?? byKey(KEYS.apiKey)?.paramValue ?? ''
  const currentApiSecret = apiSecret ?? byKey(KEYS.apiSecret)?.paramValue ?? ''
  const currentOriginator = originator ?? byKey(KEYS.originator)?.paramValue ?? ''
  const currentApiBaseUrl = apiBaseUrl ?? byKey(KEYS.apiBaseUrl)?.paramValue ?? ''

  const onSave = async () => {
    setSaving(true)
    try {
      await Promise.all([
        apiClient.put(`/api/settings/parameters/${KEYS.provider}`, { value: currentProvider }),
        apiClient.put(`/api/settings/parameters/${KEYS.apiKey}`, { value: currentApiKey.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.apiSecret}`, { value: currentApiSecret.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.originator}`, { value: currentOriginator.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.apiBaseUrl}`, { value: currentApiBaseUrl.trim() }),
      ])
      await refresh()
      showNotification({ type: 'success', title: 'Ayarlar Kaydedildi', message: 'SMS ayarları başarıyla kaydedildi.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Ayarlar Kaydedilemedi', message: err.response?.data?.message ?? 'SMS ayarları kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const onTestSend = async () => {
    if (!testPhone.trim()) {
      showNotification({ type: 'error', title: 'Telefon Numarası Gerekli', message: 'Test SMS\'inin gönderileceği numarayı girin.' })
      return
    }
    setTesting(true)
    try {
      await apiClient.post('/api/system/sms-settings/test', { toPhone: testPhone.trim() })
      showNotification({ type: 'success', title: 'Test SMS\'i Gönderildi', message: `${testPhone.trim()} numarasına test SMS'i gönderildi.` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Test SMS\'i Gönderilemedi', message: err.response?.data?.message ?? 'Test SMS\'i gönderilemedi - ayarları kontrol edin' })
    } finally {
      setTesting(false)
    }
  }

  if (loading) return <div>Yükleniyor...</div>

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'SMS Ayarları']}
        title="SMS Ayarları"
        badge={{ icon: MessageSquare, text: currentApiBaseUrl ? 'Yapılandırıldı' : 'Yapılandırılmadı' }}
      />
      <p className="form-hint" style={{ marginBottom: '1rem' }}>
        Davet linkleri, şifre sıfırlama ve 2FA OTP kodları bu ayarlar üzerinden SMS ile
        gönderilebilir. API Base URL boş bırakılırsa hiçbir SMS gönderilmez (gönderim aksiyonları
        "yapılandırılmadı" hatası döner).
      </p>

      <div className="form-grid-2" style={{ maxWidth: '640px' }}>
        <label className="form-col-span-2">
          SMS Sağlayıcı
          <select value={currentProvider} onChange={(e) => setProvider(e.target.value)}>
            {PROVIDER_OPTIONS.map((opt) => (
              <option key={opt} value={opt}>
                {opt}
              </option>
            ))}
          </select>
        </label>
        <label>
          API Key
          <input type="password" autoComplete="off" value={currentApiKey} onChange={(e) => setApiKey(e.target.value)} />
        </label>
        <label>
          API Secret
          <input type="password" autoComplete="off" value={currentApiSecret} onChange={(e) => setApiSecret(e.target.value)} />
        </label>
        <label>
          Başlık / Originator
          <input type="text" value={currentOriginator} onChange={(e) => setOriginator(e.target.value)} />
        </label>
        <label>
          API Base URL
          <input
            type="text"
            placeholder="https://api.smssaglayici.com"
            value={currentApiBaseUrl}
            onChange={(e) => setApiBaseUrl(e.target.value)}
          />
        </label>

        <div className="form-col-span-2" style={{ display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
          <button type="button" className="btn btn-primary" disabled={saving} onClick={onSave}>
            <Save size={16} /> {saving ? 'Kaydediliyor...' : 'Kaydet'}
          </button>
        </div>
      </div>

      <div className="form-grid-2" style={{ maxWidth: '640px', marginTop: '1.5rem', paddingTop: '1.5rem', borderTop: '1px solid var(--border-color, #e5e7eb)' }}>
        <label className="form-col-span-2">
          Test SMS'i Gönder
          <input type="text" placeholder="05XX XXX XX XX" value={testPhone} onChange={(e) => setTestPhone(e.target.value)} />
        </label>
        <div className="form-col-span-2">
          <button type="button" className="btn btn-secondary" disabled={testing} onClick={onTestSend}>
            <Send size={16} /> {testing ? 'Gönderiliyor...' : 'Test SMS\'i Gönder'}
          </button>
        </div>
      </div>
    </div>
  )
}
