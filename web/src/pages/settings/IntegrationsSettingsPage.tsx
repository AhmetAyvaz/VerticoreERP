import { useState } from 'react'
import { Save, ShieldCheck, TestTube2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { useSystemSettings } from '../../layout/SystemSettingsContext'

/**
 * bkz. kullanıcının "MASTER PROMPT: E-DÖNÜŞÜM (E-FATURA & E-İRSALİYE) MİMARİSİ VE ENTEGRASYON
 * REFACTORING" bölüm 2 - "Sistem Modülü Altına 'Entegrasyonlar' adında yeni bir yönetim sayfası
 * ekle." `E_INTEGRATION_BASE_URL`/`API_KEY`/`WEBHOOK_SECRET`/`IS_TEST_MODE` (V66,
 * system_parameters, module=SYSTEM) için dedike, odaklı bir form - genel Kontrol Paneli
 * (SystemControlPanelPage) tablosunda da GÖRÜNÜRLER (aynı module='SYSTEM' etiketiyle, bu
 * projedeki tüm parametrelerle aynı ilke) ama buradaki bespoke form (açıklamalı, gruplu,
 * şifre-tipi API anahtarı alanı) gerçek kullanım için çok daha uygun.
 */
const KEYS = {
  baseUrl: 'E_INTEGRATION_BASE_URL',
  apiKey: 'E_INTEGRATION_API_KEY',
  webhookSecret: 'E_INTEGRATION_WEBHOOK_SECRET',
  testMode: 'E_INTEGRATION_IS_TEST_MODE',
} as const

export function IntegrationsSettingsPage() {
  const { parameters, loading, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  const byKey = (key: string) => parameters.find((p) => p.paramKey === key)

  const [baseUrl, setBaseUrl] = useState<string | null>(null)
  const [apiKey, setApiKey] = useState<string | null>(null)
  const [webhookSecret, setWebhookSecret] = useState<string | null>(null)
  const [testMode, setTestMode] = useState<boolean | null>(null)

  const currentBaseUrl = baseUrl ?? byKey(KEYS.baseUrl)?.paramValue ?? ''
  const currentApiKey = apiKey ?? byKey(KEYS.apiKey)?.paramValue ?? ''
  const currentWebhookSecret = webhookSecret ?? byKey(KEYS.webhookSecret)?.paramValue ?? ''
  const currentTestMode = testMode ?? (byKey(KEYS.testMode)?.paramValue ?? 'true') === 'true'

  const onSave = async () => {
    setSaving(true)
    try {
      await Promise.all([
        apiClient.put(`/api/settings/parameters/${KEYS.baseUrl}`, { value: currentBaseUrl.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.apiKey}`, { value: currentApiKey.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.webhookSecret}`, { value: currentWebhookSecret.trim() }),
        apiClient.put(`/api/settings/parameters/${KEYS.testMode}`, { value: String(currentTestMode) }),
      ])
      await refresh()
      showNotification({ type: 'success', title: 'Ayarlar Kaydedildi', message: 'Entegrasyon ayarları başarıyla kaydedildi.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Ayarlar Kaydedilemedi', message: err.response?.data?.message ?? 'Entegrasyon ayarları kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  if (loading) return <div>Yükleniyor...</div>

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'Entegrasyonlar']}
        title="e-Dönüşüm Entegrasyonları"
        badge={currentTestMode ? { icon: TestTube2, text: 'TEST MODU' } : { icon: ShieldCheck, text: 'CANLI MOD' }}
      />
      <p className="form-hint" style={{ marginBottom: '1rem' }}>
        Satış/Alış Faturası ve e-İrsaliye için "GİB'e Gönder"/"Sorgula" aksiyonlarının ve gelen webhook
        bildirimlerinin kullandığı entegratör bağlantı bilgileri. Adres boş bırakılırsa hiçbir dış çağrı
        yapılmaz (gönderim/sorgu aksiyonları hata döner).
      </p>

      <div className="form-grid-2" style={{ maxWidth: '640px' }}>
        <label className="form-col-span-2">
          Entegratör Adresi (E_INTEGRATION_BASE_URL)
          <input
            type="text"
            placeholder="https://entegrator.ornek.com/api/v1"
            value={currentBaseUrl}
            onChange={(e) => setBaseUrl(e.target.value)}
          />
        </label>
        <label className="form-col-span-2">
          API Anahtarı (E_INTEGRATION_API_KEY)
          <input type="password" autoComplete="off" value={currentApiKey} onChange={(e) => setApiKey(e.target.value)} />
        </label>
        <label className="form-col-span-2">
          Webhook Gizli Anahtarı (E_INTEGRATION_WEBHOOK_SECRET)
          <input
            type="password"
            autoComplete="off"
            value={currentWebhookSecret}
            onChange={(e) => setWebhookSecret(e.target.value)}
          />
        </label>
        <p className="form-hint form-col-span-2">
          Entegratörün <code>/api/v1/efatura/webhook</code> ve <code>/api/v1/eirsaliye/webhook</code>'a gönderdiği
          isteklerin <code>X-Signature</code> (HMAC-SHA256) veya <code>Authorization: Bearer</code> başlığını
          doğrulamak için kullanılır. Boşsa TÜM webhook istekleri reddedilir.
        </p>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={currentTestMode} onChange={(e) => setTestMode(e.target.checked)} />
          Test Modu (E_INTEGRATION_IS_TEST_MODE)
        </label>

        <div className="form-col-span-2" style={{ display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
          <button type="button" className="btn btn-primary" disabled={saving} onClick={onSave}>
            <Save size={16} /> {saving ? 'Kaydediliyor...' : 'Kaydet'}
          </button>
        </div>
      </div>
    </div>
  )
}
