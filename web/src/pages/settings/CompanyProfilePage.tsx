import { ArrowLeft, Building2, MapPin, Phone, Wallet } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CompanyProfile } from '../../api/types'
import { FormSectionCard } from '../../components/FormSectionCard'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. madde 159/160 (kullanıcı direktifi) — Çoklu Şirket FAZ 1: "Şirket Profili" artık
 * düzenlenebilir (V42'de "Kurulum ekranı kapsam dışı" notuyla salt-okunur bırakılmıştı, bkz.
 * CompanyController). Buradaki HER alan gerçekten GİB'e giden e-Fatura/e-Arşiv/e-İrsaliye/e-SMM
 * XML'lerindeki AccountingSupplierParty/Signature bloklarına yazılıyor (bkz. SalesInvoiceService/
 * PurchaseInvoiceService/DeliveryNoteService/ProfessionalReceiptService#sendToGib) - "Ülke"
 * dahil (öncesinde hardcoded "Türkiye" idi, artık buradan geliyor).
 *
 * <p>bkz. madde 160 devam - "Şirketler" tablosundan "istendiğinde o şirketin profilini ziyaret
 * edebilelim" talimatı: `/system/companies/:id` altında (route param VARSA) bu sayfa platform
 * admin'in {@code PlatformAdminController} üzerinden BAŞKA bir şirketi görüntülemesi/düzenlemesi
 * için de kullanılır; `/system/company-profile` (param YOK) her zaman KENDİ şirketi.
 */
export function CompanyProfilePage() {
  const { id: idParam } = useParams()
  const viewingOtherCompanyId = idParam ? Number(idParam) : null
  const { showNotification } = useNotification()
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [form, setForm] = useState<CompanyProfile>({ id: 0, name: '' })
  const fileInputRef = useRef<HTMLInputElement>(null)

  const apiPath = viewingOtherCompanyId ? `/api/platform/companies/${viewingOtherCompanyId}` : '/api/company/profile'

  const load = () => {
    setLoading(true)
    apiClient
      .get<CompanyProfile>(apiPath)
      .then((res) => setForm(res.data))
      .catch(() => showNotification({ type: 'error', title: 'Yüklenemedi', message: 'Şirket profili yüklenemedi.' }))
      .finally(() => setLoading(false))
  }
  useEffect(load, [apiPath]) // eslint-disable-line react-hooks/exhaustive-deps

  const set = <K extends keyof CompanyProfile>(key: K, value: CompanyProfile[K]) =>
    setForm((f) => ({ ...f, [key]: value }))

  const onLogoFile = (file: File) => {
    if (file.size > 1_500_000) {
      showNotification({ type: 'error', title: 'Çok Büyük', message: 'Logo en fazla ~1,4 MB olabilir.' })
      return
    }
    const reader = new FileReader()
    reader.onload = () => set('logoDataUri', String(reader.result))
    reader.readAsDataURL(file)
  }

  const onSave = async () => {
    if (!form.name?.trim()) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Şirket unvanı zorunludur.' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.put<CompanyProfile>(apiPath, form)
      setForm(res.data)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Şirket profili güncellendi.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Şirket profili kaydedilemedi.' })
    } finally {
      setSaving(false)
    }
  }

  if (loading) return <div>Yükleniyor...</div>

  return (
    <div>
      <PageHeader
        breadcrumb={viewingOtherCompanyId ? ['Sistem', 'Şirketler', form.name || '...'] : ['Sistem', 'Şirket Profili']}
        title={viewingOtherCompanyId ? form.name || 'Şirket Profili' : 'Şirket Profili'}
        actions={
          <>
            {/* bkz. sınıf yorumu - "Şirketler"e kendi sidebar kaydından ulaşılır (madde 160
                devam, kullanıcı direktifi); başka bir şirketi görüntülerken "geri" bağlantısı
                farklı bir amaç taşıdığından (o listeye dönüş) KORUNUR. */}
            {viewingOtherCompanyId && (
              <Link to="/platform/companies" className="btn btn-secondary">
                <ArrowLeft size={14} /> Şirketler
              </Link>
            )}
            <button type="button" className="btn btn-primary" onClick={onSave} disabled={saving}>
              {saving ? 'Kaydediliyor...' : 'Kaydet'}
            </button>
          </>
        }
      />

      <div className="form-page-body">
        <FormSectionCard icon={Building2} title="Genel Bilgiler">
          <div className="form-grid-3">
            <label className="form-col-span-2">
              Unvan <span style={{ color: 'var(--color-danger)' }}>*</span>
              <input value={form.name ?? ''} onChange={(e) => set('name', e.target.value)} required />
            </label>
            <label>
              Para Birimi
              <input
                value={form.defaultCurrency ?? 'TRY'}
                onChange={(e) => set('defaultCurrency', e.target.value.toUpperCase())}
                maxLength={3}
              />
            </label>
            <label>
              VKN
              <input value={form.taxNumber ?? ''} onChange={(e) => set('taxNumber', e.target.value)} maxLength={11} />
              <span className="form-hint">10 haneli VKN (sağlama hanesi doğrulanır).</span>
            </label>
            <label className="form-col-span-2">
              Vergi Dairesi
              <input value={form.taxOffice ?? ''} onChange={(e) => set('taxOffice', e.target.value)} />
            </label>
            <label>
              MERSİS No
              <input value={form.mersisNo ?? ''} onChange={(e) => set('mersisNo', e.target.value)} />
            </label>
            <label className="form-col-span-2">
              Ticaret Sicil No
              <input value={form.tradeRegistryNo ?? ''} onChange={(e) => set('tradeRegistryNo', e.target.value)} />
            </label>
          </div>
        </FormSectionCard>

        <FormSectionCard icon={MapPin} title="Adres" helpKey="company.address">
          <div className="form-grid-3">
            <label className="form-col-span-3">
              Açık Adres
              <textarea value={form.address ?? ''} onChange={(e) => set('address', e.target.value)} rows={2} />
            </label>
            <label>
              İl
              <input value={form.city ?? ''} onChange={(e) => set('city', e.target.value)} />
            </label>
            <label>
              İlçe
              <input value={form.district ?? ''} onChange={(e) => set('district', e.target.value)} />
            </label>
            <label>
              Posta Kodu
              <input value={form.postalCode ?? ''} onChange={(e) => set('postalCode', e.target.value)} maxLength={10} />
            </label>
            <label>
              Ülke
              <input value={form.country ?? 'Türkiye'} onChange={(e) => set('country', e.target.value)} />
              <span className="form-hint">GİB XML'inde Country olarak gönderilir (önceden sabit "Türkiye" idi).</span>
            </label>
          </div>
        </FormSectionCard>

        <FormSectionCard icon={Phone} title="İletişim">
          <div className="form-grid-3">
            <label>
              Telefon
              <input value={form.phone ?? ''} onChange={(e) => set('phone', e.target.value)} />
            </label>
            <label>
              Faks
              <input value={form.fax ?? ''} onChange={(e) => set('fax', e.target.value)} />
            </label>
            <label>
              E-Posta
              <input type="email" value={form.email ?? ''} onChange={(e) => set('email', e.target.value)} />
            </label>
            <label className="form-col-span-3">
              Web Sitesi
              <input value={form.website ?? ''} onChange={(e) => set('website', e.target.value)} placeholder="https://..." />
            </label>
          </div>
        </FormSectionCard>

        <FormSectionCard icon={Building2} title="e-Defter Bilgileri">
          <div className="form-grid-3">
            <label>
              Bina / Kapı No
              <input value={form.buildingNumber ?? ''} onChange={(e) => set('buildingNumber', e.target.value)} />
            </label>
            <label>
              Faaliyet Kodu (NACE)
              <input value={form.naceCode ?? ''} onChange={(e) => set('naceCode', e.target.value)} />
            </label>
            <label>
              Şirket Türü
              <select value={form.legalType ?? 'LIMITED'} onChange={(e) => set('legalType', e.target.value)}>
                <option value="SAHIS">Şahıs İşletmesi</option>
                <option value="LIMITED">Limited Şirket</option>
                <option value="ANONIM">Anonim Şirket</option>
                <option value="KOLEKTIF">Kolektif Şirket</option>
                <option value="KOMANDIT">Komandit Şirket</option>
              </select>
              <span className="form-hint">
                {form.legalType === 'SAHIS'
                  ? 'Gelir Vergisi mükellefi - Mali Yıl kapanışında sabit oranlı vergi karşılığı AYRILMAZ.'
                  : 'Kurumlar Vergisi mükellefi - Mali Yıl kapanışında sabit oranlı vergi karşılığı otomatik ayrılır.'}
              </span>
            </label>
            <label>
              KEP Adresi
              <input value={form.kepAddress ?? ''} onChange={(e) => set('kepAddress', e.target.value)} placeholder="ornek@hs01.kep.tr" />
            </label>
            <label className="field-checkbox">
              <input type="checkbox" checked={form.hasMaliMuhur ?? false} onChange={(e) => set('hasMaliMuhur', e.target.checked)} />
              Mali Mühür / e-İmza temin edildi
            </label>
            <label>
              Mali Müşavir Adı (SMMM/YMM)
              <input value={form.accountantName ?? ''} onChange={(e) => set('accountantName', e.target.value)} />
            </label>
            <label>
              Sözleşme Bilgisi (tür, tarih, no)
              <input value={form.accountantEngagement ?? ''} onChange={(e) => set('accountantEngagement', e.target.value)} />
            </label>
            <label>
              Mali Müşavir Telefon
              <input value={form.accountantPhone ?? ''} onChange={(e) => set('accountantPhone', e.target.value)} />
            </label>
            <label>
              Mali Müşavir E-Posta
              <input value={form.accountantEmail ?? ''} onChange={(e) => set('accountantEmail', e.target.value)} />
            </label>
            <label>
              Mali Müşavir Bina No
              <input value={form.accountantBuildingNo ?? ''} onChange={(e) => set('accountantBuildingNo', e.target.value)} />
            </label>
            <label>
              Mali Müşavir Cadde/Sokak
              <input value={form.accountantStreet ?? ''} onChange={(e) => set('accountantStreet', e.target.value)} />
            </label>
            <label>
              Mali Müşavir İl
              <input value={form.accountantCity ?? ''} onChange={(e) => set('accountantCity', e.target.value)} />
            </label>
            <label>
              Mali Müşavir Posta Kodu
              <input value={form.accountantZip ?? ''} onChange={(e) => set('accountantZip', e.target.value)} />
            </label>
            <label>
              Mali Müşavir Ülke
              <input value={form.accountantCountry ?? ''} onChange={(e) => set('accountantCountry', e.target.value)} />
            </label>
          </div>
        </FormSectionCard>

        <FormSectionCard icon={Wallet} title="Finansal">
          <div className="form-grid-3">
            <label className="form-col-span-2">
              IBAN (Varsayılan / Fatura Üzerinde Gösterilen)
              <input value={form.iban ?? ''} onChange={(e) => set('iban', e.target.value.toUpperCase())} maxLength={34} />
              <span className="form-hint">
                Birden fazla banka hesabı Kasa/Banka Hesapları ekranından yönetilir - bu alan yalnızca fatura
                üzerinde gösterilecek varsayılan IBAN'dır.
              </span>
            </label>
          </div>
        </FormSectionCard>

        <FormSectionCard icon={Building2} title="Logo" helpKey="company.logo">
          <div style={{ display: 'flex', alignItems: 'center', gap: '1rem' }}>
            {form.logoDataUri ? (
              <img src={form.logoDataUri} alt="Şirket logosu" style={{ height: 64, maxWidth: 220, objectFit: 'contain', border: '1px solid var(--color-border)', borderRadius: 6, padding: 4 }} />
            ) : (
              <div className="form-hint">Logo yüklenmedi.</div>
            )}
            <button type="button" className="btn btn-secondary" onClick={() => fileInputRef.current?.click()}>
              Logo Yükle
            </button>
            {form.logoDataUri && (
              <button type="button" className="btn btn-secondary" onClick={() => set('logoDataUri', undefined)}>
                Kaldır
              </button>
            )}
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*"
              style={{ display: 'none' }}
              onChange={(e) => {
                const f = e.target.files?.[0]
                e.target.value = ''
                if (f) onLogoFile(f)
              }}
            />
          </div>
        </FormSectionCard>
      </div>
    </div>
  )
}
