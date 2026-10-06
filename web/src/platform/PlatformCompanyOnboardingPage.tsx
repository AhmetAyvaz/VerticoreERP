import { Building2, Copy, Layers, Mail, MapPin, Package, User } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../api/client'
import type { CompanyProfile } from '../api/types'
import { FormPageHeader } from '../components/FormPageHeader'
import { FormSectionCard } from '../components/FormSectionCard'
import { useNotification } from '../layout/NotificationContext'
import { MODULE_LABEL } from './platformLabels'

interface ProvisionResult {
  company: CompanyProfile
  adminUser: { id: number; username: string; fullName?: string }
  inviteToken?: string | null
  inviteTokenExpiresAt?: string | null
}
interface Template { code: string; name: string; description: string; planCode: string | null }
interface Plan { code: string; name: string; description: string; modules: string[] }

const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const inviteLinkOf = (token: string) => `${window.location.origin}/accept-invite?token=${encodeURIComponent(token)}`

const blank = () => ({
  name: '', taxNumber: '', taxOffice: '', mersisNo: '', tradeRegistryNo: '',
  legalType: 'LIMITED', naceCode: '', kepAddress: '', hasMaliMuhur: false,
  address: '', city: '', district: '', postalCode: '', country: 'Türkiye',
  phone: '', email: '', website: '', iban: '', defaultCurrency: 'TRY',
  adminFullName: '', adminUsername: '', adminEmail: '',
})

/**
 * Yeni şirket kurulumu: tam sayfa, çok adımlı sihirbaz (bkz. GÖREV "Tam Sayfa Form Dönüşümü" - modal/tek pencere
 * DEĞİL). Ürün/ERP mimarisi gereği bir şirket kurmak yalnızca unvan girmek değildir: kimlik (VKN/MERSİS/ticaret
 * sicil), adres/iletişim, finansal (IBAN/para birimi), paket+şablon ve ilk yönetici birlikte toplanır - hepsi
 * `CompanyProfileDto`'nun zaten desteklediği alanlar (bkz. CompanyProvisioningService).
 */
export function PlatformCompanyOnboardingPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [step, setStep] = useState(0)
  const [saving, setSaving] = useState(false)
  const [form, setForm] = useState(blank())
  const [templates, setTemplates] = useState<Template[]>([])
  const [plans, setPlans] = useState<Plan[]>([])
  const [templateCode, setTemplateCode] = useState('')
  const [planCode, setPlanCode] = useState('')
  const [startAsTrial, setStartAsTrial] = useState(true)
  const [trialDays, setTrialDays] = useState('14')
  // bkz. Faz S / S2e - E-Ticaret (ayrıca satılan modül): açık mı, hangi vitrin tipleri
  const [storefront, setStorefront] = useState({ enabled: false, b2b: true, b2c: true })
  // bkz. PROGRESS Faz T / T7 - vitrin kurulum soruları: şirket kendi tercihini bildirir, değerler şirket parametrelerine yazılır (sonradan Kontrol Paneli'nden değişir).
  const [storeParams, setStoreParams] = useState({ onAccount: 'BLOCK', portfolioRisk: 'false', chequeOverdue: 'WARN', holdDays: '3' })
  const [result, setResult] = useState<ProvisionResult | null>(null)

  useEffect(() => {
    apiClient.get<Template[]>('/api/platform/templates').then((r) => setTemplates(r.data)).catch(() => {})
    apiClient.get<Plan[]>('/api/platform/plans').then((r) => setPlans(r.data)).catch(() => {})
  }, [])

  const set = <K extends keyof ReturnType<typeof blank>>(key: K, value: string) => setForm((f) => ({ ...f, [key]: value }))
  const toggleMaliMuhur = () => setForm((f) => ({ ...f, hasMaliMuhur: !f.hasMaliMuhur }))

  const STEPS = ['Firma Kimliği', 'Adres & İletişim', 'Finansal', 'Paket & Şablon', 'İlk Yönetici', 'Özet ve Onay']

  const stepValid = (s: number) => {
    if (s === 0) return form.name.trim().length > 0 && (form.taxNumber === '' || /^\d{10}(\d)?$/.test(form.taxNumber))
    if (s === 3) return !storefront.enabled || storefront.b2b || storefront.b2c
    if (s === 4) return form.adminUsername.trim().length > 0
    return true
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (step < STEPS.length - 1) {
      setStep(step + 1)
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<ProvisionResult>('/api/platform/companies', {
        company: {
          name: form.name.trim(),
          taxNumber: form.taxNumber || undefined,
          taxOffice: form.taxOffice || undefined,
          mersisNo: form.mersisNo || undefined,
          tradeRegistryNo: form.tradeRegistryNo || undefined,
          legalType: form.legalType || undefined,
          naceCode: form.naceCode || undefined,
          kepAddress: form.kepAddress || undefined,
          hasMaliMuhur: form.hasMaliMuhur,
          address: form.address || undefined,
          city: form.city || undefined,
          district: form.district || undefined,
          postalCode: form.postalCode || undefined,
          country: form.country || undefined,
          phone: form.phone || undefined,
          email: form.email || undefined,
          website: form.website || undefined,
          iban: form.iban || undefined,
          defaultCurrency: form.defaultCurrency || undefined,
        },
        adminFullName: form.adminFullName || undefined,
        // bkz. ISLETME_KURULUM_BULGULARI.md madde 2 - kullanıcı adı girildiği halde e-posta
        // sessizce onun yerine geçiyordu (UserDto'da ayrı bir email sütunu YOK, bkz. UserDto
        // yorumu - kullanıcı adı = e-posta kabul edilir). Kullanıcının girdiği kullanıcı adı
        // her zaman ÖNCELİKLİDİR; e-posta yalnızca kullanıcı adı boş bırakıldıysa yedek olur.
        adminUsername: form.adminUsername.trim() || form.adminEmail.trim(),
        templateCode: templateCode || undefined,
        planCode: planCode || undefined,
        trialDays: startAsTrial ? Number(trialDays) || 14 : undefined,
      })
      if (storefront.enabled) {
        try {
          await apiClient.put(`/api/platform/companies/${res.data.company.id}/storefront-settings?force=true`,
            { enabled: true, allowB2b: storefront.b2b, allowB2c: storefront.b2c })
          const answers: [string, string][] = [['STORE_ON_ACCOUNT_LIMIT_ACTION', storeParams.onAccount], ['SALES_RISK_INCLUDE_PORTFOLIO_CHECKS', storeParams.portfolioRisk],
            ['STORE_CHEQUE_OVERDUE_ACTION', storeParams.chequeOverdue], ['STORE_TRANSFER_HOLD_DAYS', storeParams.holdDays]]
          for (const [key, value] of answers) {
            await apiClient.put(`/api/platform/companies/${res.data.company.id}/parameters/${key}`, { value })
          }
        } catch (e2) {
          showNotification({ type: 'error', title: 'E-Ticaret açılamadı', message: errMsg(e2, 'Şirket oluşturuldu ancak E-Ticaret modülü açılamadı; Şirket Yönetimi > Vitrin sekmesinden açın.') })
        }
      }
      setResult(res.data)
      showNotification({ type: 'success', title: 'Şirket Oluşturuldu', message: `${res.data.company.name} oluşturuldu.` })
    } catch (err) {
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: errMsg(err, 'Şirket oluşturulamadı.') })
    } finally {
      setSaving(false)
    }
  }

  if (result) {
    return (
      <div>
        <FormPageHeader backRoute="/platform/companies" backLabel="Şirketlere Dön" title={`${result.company.name} oluşturuldu`} hideActions />
        <div className="form-page-body">
          <FormSectionCard icon={Mail} title="İlk Yönetici Daveti">
            <p className="form-hint" style={{ marginTop: 0 }}>
              Kullanıcı adı: <strong>{result.adminUser.username}</strong>. Şifre belirleme bağlantısını kopyalayıp yöneticiye iletin
              (e-posta yalnızca şirketin SMTP'si varsa otomatik gönderilir; yeni şirkette henüz yoktur).
            </p>
            {result.inviteToken && (
              <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
                <input value={inviteLinkOf(result.inviteToken)} readOnly style={{ flex: 1 }} aria-label="Davet bağlantısı" />
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => {
                    navigator.clipboard?.writeText(inviteLinkOf(result.inviteToken!))
                    showNotification({ type: 'info', title: 'Kopyalandı', message: 'Davet bağlantısı panoya kopyalandı.' })
                  }}
                >
                  <Copy size={14} /> Kopyala
                </button>
              </div>
            )}
            <div className="card-actions" style={{ marginTop: '1rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => navigate(`/platform/companies/${result.company.id}/manage`)}>
                Şirketi Yönet
              </button>
              <button type="button" className="btn btn-primary" onClick={() => navigate('/platform/companies')}>
                Şirket Listesine Dön
              </button>
            </div>
          </FormSectionCard>
        </div>
      </div>
    )
  }

  return (
    <div>
      <FormPageHeader
        backRoute="/platform/companies"
        backLabel="Vazgeç"
        title={`Yeni Şirket Kurulumu — Adım ${step + 1}/${STEPS.length}: ${STEPS[step]}`}
        hideActions
        extraActions={
          <>
            {step > 0 && (
              <button type="button" className="btn btn-secondary" onClick={() => setStep(step - 1)}>
                Geri
              </button>
            )}
            <button type="submit" form="onboarding-form" className="btn btn-primary" disabled={saving || !stepValid(step)}>
              {step < STEPS.length - 1 ? 'İleri' : saving ? 'Oluşturuluyor...' : 'Şirketi Oluştur'}
            </button>
          </>
        }
      />
      <div className="tab-bar" style={{ display: 'flex', gap: 4, flexWrap: 'wrap', padding: '0 var(--space-4)', marginTop: '0.5rem' }}>
        {STEPS.map((s, i) => (
          <span key={s} className={`pill-tab${i === step ? ' pill-tab-active' : ''}`} style={{ opacity: i > step ? 0.5 : 1 }}>
            {i + 1}. {s}
          </span>
        ))}
      </div>
      <form id="onboarding-form" onSubmit={onSubmit} className="form-page-body">
        {step === 0 && (
          <FormSectionCard icon={Building2} title="Firma Kimliği">
            <div className="form-grid-3">
              <label className="form-col-span-2">
                Unvan <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={form.name} onChange={(e) => set('name', e.target.value)} required />
              </label>
              <label>
                VKN / TCKN
                <input value={form.taxNumber} onChange={(e) => set('taxNumber', e.target.value.replace(/\D/g, ''))} maxLength={11} placeholder="10 veya 11 hane" />
              </label>
              <label className="form-col-span-2">
                Vergi Dairesi
                <input value={form.taxOffice} onChange={(e) => set('taxOffice', e.target.value)} />
              </label>
              <label>
                Şirket Türü
                <select value={form.legalType} onChange={(e) => set('legalType', e.target.value)}>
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
                MERSİS No
                <input value={form.mersisNo} onChange={(e) => set('mersisNo', e.target.value)} />
              </label>
              <label>
                Ticaret Sicil No
                <input value={form.tradeRegistryNo} onChange={(e) => set('tradeRegistryNo', e.target.value)} />
              </label>
              <label>
                Faaliyet Kodu (NACE)
                <input value={form.naceCode} onChange={(e) => set('naceCode', e.target.value)} />
              </label>
              <label className="form-col-span-2">
                KEP Adresi
                <input value={form.kepAddress} onChange={(e) => set('kepAddress', e.target.value)} placeholder="ornek@hs01.kep.tr" />
              </label>
              <label className="field-checkbox form-col-span-3">
                <input type="checkbox" checked={form.hasMaliMuhur} onChange={toggleMaliMuhur} />
                Mali Mühür / e-İmza temin edildi (e-Fatura başvurusunun ön koşulu)
              </label>
            </div>
          </FormSectionCard>
        )}

        {step === 1 && (
          <FormSectionCard icon={MapPin} title="Adres ve İletişim">
            <div className="form-grid-3">
              <label className="form-col-span-3">
                Açık Adres
                <textarea rows={2} value={form.address} onChange={(e) => set('address', e.target.value)} />
              </label>
              <label>
                İl
                <input value={form.city} onChange={(e) => set('city', e.target.value)} />
              </label>
              <label>
                İlçe
                <input value={form.district} onChange={(e) => set('district', e.target.value)} />
              </label>
              <label>
                Posta Kodu
                <input value={form.postalCode} onChange={(e) => set('postalCode', e.target.value)} maxLength={10} />
              </label>
              <label>
                Telefon
                <input value={form.phone} onChange={(e) => set('phone', e.target.value)} />
              </label>
              <label>
                Şirket E-Postası
                <input type="email" value={form.email} onChange={(e) => set('email', e.target.value)} />
              </label>
              <label>
                Web Sitesi
                <input value={form.website} onChange={(e) => set('website', e.target.value)} placeholder="https://..." />
              </label>
            </div>
          </FormSectionCard>
        )}

        {step === 2 && (
          <FormSectionCard icon={Building2} title="Finansal">
            <div className="form-grid-3">
              <label className="form-col-span-2">
                IBAN
                <input value={form.iban} onChange={(e) => set('iban', e.target.value.toUpperCase())} maxLength={34} />
              </label>
              <label>
                Para Birimi
                <select value={form.defaultCurrency} onChange={(e) => set('defaultCurrency', e.target.value)}>
                  <option value="TRY">TRY — Türk Lirası</option>
                  <option value="USD">USD — Amerikan Doları</option>
                  <option value="EUR">EUR — Euro</option>
                  <option value="GBP">GBP — İngiliz Sterlini</option>
                </select>
              </label>
            </div>
          </FormSectionCard>
        )}

        {step === 3 && (
          <FormSectionCard icon={Package} title="Paket ve Sektör Ön Ayarı">
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Sektör Ön Ayarı (parametre varsayılanları)
                <select
                  value={templateCode}
                  onChange={(e) => {
                    setTemplateCode(e.target.value)
                    setPlanCode(templates.find((t) => t.code === e.target.value)?.planCode ?? planCode)
                  }}
                >
                  <option value="">Ön ayar yok</option>
                  {templates.map((t) => <option key={t.code} value={t.code}>{t.name}</option>)}
                </select>
                <span className="form-hint">
                  {templates.find((t) => t.code === templateCode)?.description ?? 'Yalnızca birkaç başlangıç parametresini (POS, açık irsaliye vb.) ayarlar.'}
                </span>
              </label>
              <label className="form-col-span-2">
                Paket
                <select value={planCode} onChange={(e) => setPlanCode(e.target.value)}>
                  <option value="">Tüm modüller açık (paket yok)</option>
                  {plans.map((p) => <option key={p.code} value={p.code}>{p.name}</option>)}
                </select>
                <span className="form-hint">
                  {plans.find((p) => p.code === planCode)
                    ? `Modüller: ${plans.find((p) => p.code === planCode)!.modules.map((m) => MODULE_LABEL[m] ?? m).join(', ')}`
                    : 'Ekran istisnalarını kurulumdan sonra Şirket Yönetimi > Paket & Erişim bölümünden ayarlayabilirsiniz.'}
                </span>
              </label>
              <label className="field-checkbox form-col-span-2">
                <input type="checkbox" checked={startAsTrial} onChange={(e) => setStartAsTrial(e.target.checked)} />
                Deneme olarak başlat (süre dolunca giriş otomatik kapanır)
              </label>
              {startAsTrial && (
                <label>
                  Deneme süresi (gün)
                  <input type="number" min={1} max={365} value={trialDays} onChange={(e) => setTrialDays(e.target.value)} style={{ width: 100 }} />
                </label>
              )}
              {!startAsTrial && <p className="form-hint form-col-span-2" style={{ margin: 0 }}>İşaretlenmezse şirket doğrudan tam erişimli (Aktif) açılır.</p>}
              <label className="field-checkbox form-col-span-2">
                <input type="checkbox" checked={storefront.enabled} onChange={(e) => setStorefront({ ...storefront, enabled: e.target.checked })} />
                E-Ticaret (vitrin) modülünü aç — ayrıca satılan modül
              </label>
              {storefront.enabled && (
                <>
                  <label className="field-checkbox"><input type="checkbox" checked={storefront.b2b} onChange={(e) => setStorefront({ ...storefront, b2b: e.target.checked })} /> B2B bayi portalı</label>
                  <label className="field-checkbox"><input type="checkbox" checked={storefront.b2c} onChange={(e) => setStorefront({ ...storefront, b2c: e.target.checked })} /> B2C mağaza</label>
                  <label className="form-col-span-2">
                    Bayi açık hesap (vadeli) siparişi risk limitini aşarsa
                    <select value={storeParams.onAccount} onChange={(e) => setStoreParams({ ...storeParams, onAccount: e.target.value })}>
                      <option value="BLOCK">Sipariş reddedilsin</option>
                      <option value="REVIEW">Sipariş alınsın, onayıma düşsün</option>
                    </select>
                  </label>
                  <label className="form-col-span-2">
                    Müşteriden alınan, henüz tahsil edilmemiş çek/senetler bayi riskine
                    <select value={storeParams.portfolioRisk} onChange={(e) => setStoreParams({ ...storeParams, portfolioRisk: e.target.value })}>
                      <option value="false">Dahil edilmesin (teminat gibi limiti rahatlatır)</option>
                      <option value="true">Dahil edilsin (tahsil edilene kadar risk sürer)</option>
                    </select>
                  </label>
                  <label className="form-col-span-2">
                    Onaylanan çek/senetin fiziksel teslim süresi dolunca
                    <select value={storeParams.chequeOverdue} onChange={(e) => setStoreParams({ ...storeParams, chequeOverdue: e.target.value })}>
                      <option value="WARN">Finans'a uyarı verilsin</option>
                      <option value="CANCEL">Sipariş otomatik iptal edilsin</option>
                    </select>
                  </label>
                  <label>
                    Havale ödemesi kaç gün beklensin
                    <input type="number" min={1} max={30} value={storeParams.holdDays} onChange={(e) => setStoreParams({ ...storeParams, holdDays: e.target.value })} style={{ width: 100 }} />
                  </label>
                </>
              )}
            </div>
          </FormSectionCard>
        )}

        {step === 4 && (
          <FormSectionCard icon={User} title="İlk Yönetici">
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Ad Soyad
                <input value={form.adminFullName} onChange={(e) => set('adminFullName', e.target.value)} />
              </label>
              <label>
                Kullanıcı Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={form.adminUsername} onChange={(e) => set('adminUsername', e.target.value)} required />
              </label>
              <label>
                E-Posta (varsa, davet için önerilir)
                <input type="email" value={form.adminEmail} onChange={(e) => set('adminEmail', e.target.value)} placeholder="ör. yönetici@sirket.com" />
              </label>
              <p className="form-hint form-col-span-2" style={{ margin: 0 }}>
                Oluşturulunca şifre belirleme bağlantısı bir sonraki ekranda gösterilir; kopyalayıp yöneticiye iletin.
              </p>
            </div>
          </FormSectionCard>
        )}

        {step === 5 && (
          <FormSectionCard icon={Layers} title="Özet">
            <dl style={{ margin: 0, display: 'grid', gridTemplateColumns: '180px 1fr', gap: '0.5rem 1rem', fontSize: '0.875rem' }}>
              <dt className="form-hint">Unvan</dt><dd style={{ margin: 0 }}>{form.name}</dd>
              <dt className="form-hint">VKN / Vergi Dairesi</dt><dd style={{ margin: 0 }}>{[form.taxNumber, form.taxOffice].filter(Boolean).join(' / ') || '—'}</dd>
              <dt className="form-hint">Şirket Türü</dt><dd style={{ margin: 0 }}>{form.legalType}{form.hasMaliMuhur ? ' · Mali Mühür var' : ''}</dd>
              <dt className="form-hint">Adres</dt><dd style={{ margin: 0 }}>{[form.address, form.district, form.city].filter(Boolean).join(', ') || '—'}</dd>
              <dt className="form-hint">İletişim</dt><dd style={{ margin: 0 }}>{[form.phone, form.email].filter(Boolean).join(' · ') || '—'}</dd>
              <dt className="form-hint">Finansal</dt><dd style={{ margin: 0 }}>{form.iban || '—'} ({form.defaultCurrency})</dd>
              <dt className="form-hint">Sektör Ön Ayarı</dt><dd style={{ margin: 0 }}>{templates.find((t) => t.code === templateCode)?.name ?? 'Yok'}</dd>
              <dt className="form-hint">Paket</dt><dd style={{ margin: 0 }}>{plans.find((p) => p.code === planCode)?.name ?? 'Tüm modüller'}</dd>
              <dt className="form-hint">E-Ticaret</dt><dd style={{ margin: 0 }}>{storefront.enabled ? [storefront.b2b && 'B2B bayi portalı', storefront.b2c && 'B2C mağaza'].filter(Boolean).join(' + ') : 'Kapalı'}</dd>
              <dt className="form-hint">Durum</dt><dd style={{ margin: 0 }}>{startAsTrial ? `Deneme — ${trialDays} gün` : 'Aktif (tam erişim)'}</dd>
              <dt className="form-hint">İlk yönetici</dt><dd style={{ margin: 0 }}>{form.adminUsername}{form.adminFullName ? ` (${form.adminFullName})` : ''}{form.adminEmail ? ` — ${form.adminEmail}` : ''}</dd>
            </dl>
          </FormSectionCard>
        )}
      </form>
    </div>
  )
}
