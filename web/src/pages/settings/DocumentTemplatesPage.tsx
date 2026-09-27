import { useEffect, useState } from 'react'
import { FileText } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface Template {
  id?: number
  docType: string
  logoDataUrl?: string
  primaryColor: string
  accentColor: string
  footerNote?: string
  kvkkText?: string
  bankInfo?: string
  showSignatureArea: boolean
  signatureLabel: string
  docLanguage: string
  isActive: boolean
}

const DOC_TYPES: { key: string; label: string }[] = [
  { key: 'SALES_INVOICE', label: 'Satış Faturası' },
  { key: 'DELIVERY_NOTE', label: 'İrsaliye' },
  { key: 'OFFER', label: 'Teklif' },
  { key: 'PURCHASE_ORDER', label: 'Satın Alma Siparişi' },
]

const emptyFor = (docType: string): Template => ({
  docType, primaryColor: '#1f2937', accentColor: '#2563eb', showSignatureArea: true,
  signatureLabel: 'Kaşe / İmza', docLanguage: 'TR', isActive: true,
})

export function DocumentTemplatesPage() {
  return <DocumentTemplateManager apiBase="/api/settings/document-templates" />
}

/** bkz. PROGRESS madde 135 BÖLÜM E ([TC-EKRAN-036]) - belge şablonu özelleştirme: logo, renk, alt
 * not, KVKK metni, banka bilgileri, kaşe/imza alanı, dil. bkz. kullanıcı direktifi - "Sistem"
 * modülü şirket tarafından kaldırılır; bu ekran da yalnızca platform panelinden yönetilir - AYNI
 * bileşen `apiBase`'e göre hem eski şirket rotasında (kaldırılacak) hem platformda çalışır. */
export function DocumentTemplateManager({ apiBase, embedded }: { apiBase: string; embedded?: boolean }) {
  const { showNotification } = useNotification()
  const [docType, setDocType] = useState('SALES_INVOICE')
  const [form, setForm] = useState<Template>(emptyFor('SALES_INVOICE'))
  const [saving, setSaving] = useState(false)

  const load = (dt: string) => {
    apiClient.get<Template>(`${apiBase}/${dt}`).then((r) => setForm({ ...emptyFor(dt), ...r.data }))
  }
  useEffect(() => { load(docType) }, [docType, apiBase])

  const onLogoPick = (file?: File) => {
    if (!file) return
    if (file.size > 1_400_000) {
      showNotification({ type: 'error', title: 'Çok Büyük', message: 'Logo en fazla ~1,4 MB olabilir.' })
      return
    }
    const reader = new FileReader()
    reader.onload = () => setForm((f) => ({ ...f, logoDataUrl: String(reader.result) }))
    reader.readAsDataURL(file)
  }

  const save = async () => {
    setSaving(true)
    try {
      await apiClient.put(`${apiBase}/${docType}`, form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Belge şablonu güncellendi.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
    } finally { setSaving(false) }
  }

  return (
    <div>
      {embedded ? (
        <div className="card-actions" style={{ justifyContent: 'flex-end', marginBottom: 'var(--space-2)' }}>
          <button className="btn btn-primary" onClick={save} disabled={saving}>Kaydet</button>
        </div>
      ) : (
        <PageHeader
          breadcrumb={['Sistem', 'Kurulum', 'Belge Şablonları']}
          title="Belge Şablonu Özelleştirme"
          badge={{ icon: FileText, text: 'Logo / Renk / KVKK / İmza' }}
          actions={<button className="btn btn-primary" onClick={save} disabled={saving}>Kaydet</button>}
        />
      )}
      <div className="card">
        <div className="pill-tabs" style={{ marginBottom: 'var(--space-3)' }}>
          {DOC_TYPES.map((d) => (
            <button key={d.key} className={`pill-tab${docType === d.key ? ' pill-tab-active' : ''}`} onClick={() => setDocType(d.key)}>{d.label}</button>
          ))}
        </div>
        <div className="form-grid-2">
          <label>Logo (PNG/JPG, gömülü)
            <input type="file" accept="image/png,image/jpeg,image/svg+xml" onChange={(e) => onLogoPick(e.target.files?.[0])} />
          </label>
          <div style={{ display: 'flex', alignItems: 'center' }}>
            {form.logoDataUrl
              ? <img src={form.logoDataUrl} alt="logo" style={{ maxHeight: 64, maxWidth: 200, border: '1px solid var(--color-border)' }} />
              : <span style={{ color: 'var(--color-text-muted)' }}>Logo yok</span>}
            {form.logoDataUrl && <button className="btn btn-ghost btn-sm" onClick={() => setForm({ ...form, logoDataUrl: undefined })}>Kaldır</button>}
          </div>
          <label>Ana Renk<input type="color" value={form.primaryColor} onChange={(e) => setForm({ ...form, primaryColor: e.target.value })} /></label>
          <label>Vurgu Rengi<input type="color" value={form.accentColor} onChange={(e) => setForm({ ...form, accentColor: e.target.value })} /></label>
          <label>Belge Dili
            <select value={form.docLanguage} onChange={(e) => setForm({ ...form, docLanguage: e.target.value })}>
              <option value="TR">Türkçe</option><option value="EN">İngilizce</option><option value="TR_EN">Türkçe + İngilizce</option>
            </select>
          </label>
          <label>Kaşe/İmza Alanı Göster
            <select value={form.showSignatureArea ? '1' : '0'} onChange={(e) => setForm({ ...form, showSignatureArea: e.target.value === '1' })}>
              <option value="1">Evet</option><option value="0">Hayır</option>
            </select>
          </label>
          <label>İmza Etiketi<input value={form.signatureLabel} onChange={(e) => setForm({ ...form, signatureLabel: e.target.value })} /></label>
          <label>Aktif
            <select value={form.isActive ? '1' : '0'} onChange={(e) => setForm({ ...form, isActive: e.target.value === '1' })}>
              <option value="1">Evet</option><option value="0">Hayır</option>
            </select>
          </label>
          <label style={{ gridColumn: '1 / -1' }}>Banka / IBAN Bilgileri<textarea rows={2} value={form.bankInfo ?? ''} onChange={(e) => setForm({ ...form, bankInfo: e.target.value })} /></label>
          <label style={{ gridColumn: '1 / -1' }}>Alt Bilgi Notu<textarea rows={2} value={form.footerNote ?? ''} onChange={(e) => setForm({ ...form, footerNote: e.target.value })} /></label>
          <label style={{ gridColumn: '1 / -1' }}>KVKK Aydınlatma Metni<textarea rows={3} value={form.kvkkText ?? ''} onChange={(e) => setForm({ ...form, kvkkText: e.target.value })} /></label>
        </div>
      </div>
    </div>
  )
}
