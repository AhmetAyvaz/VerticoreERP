import { FlaskConical, Megaphone, Plus, ShoppingCart, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type {
  Campaign,
  CampaignCondition,
  CampaignReward,
  CampaignSimulationLineResult,
  CampaignSimulationResult,
  Category,
  Customer,
  PartyGroup,
  Product,
} from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { SearchableSelect } from '../../components/SearchableSelect'
import { LookupField } from '../../components/LookupField'
import { customerLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

type ConditionRow = CampaignCondition & { key: number }
type RewardRow = CampaignReward & { key: number }
type TargetKind = 'ALL' | 'PRODUCT' | 'CATEGORY' | 'CUSTOMER_GROUP' | 'CUSTOMER'
type EvalKind = 'QUANTITY' | 'AMOUNT' | 'TRIGGER'

const TYPE_OPTIONS: { v: Campaign['campaignType']; label: string }[] = [
  { v: 'PERCENTAGE', label: 'Yüzde İndirim' },
  { v: 'AMOUNT', label: 'Tutar İndirim' },
  { v: 'TIERED', label: 'Kademeli (Miktar Bazlı)' },
  { v: 'PROMOTION', label: 'Hediye Ürün' },
  { v: 'BASKET', label: 'Sepet Kampanyası (Min. Tutar Eşikli)' },
]

/** bkz. UI/UX Yeniden Tasarım Paketi madde 8 - Koşullar sekmesindeki bir satırın Hedef Tipi'ni
 * (Adım 1) mevcut hedef alanlarından türetir - ayrı bir UI-only state tutulmaz. */
function targetKindOf(c: CampaignCondition): TargetKind {
  // bkz. setTargetKind - henüz seçim yapılmamış bir hedef tipi 0 PLACEHOLDER ile işaretlenir,
  // bu yüzden burada truthy kontrolü DEĞİL (0 falsy olduğundan hep 'ALL'e düşerdi) null/undefined
  // kontrolü yapılır.
  if (c.targetProductId != null) return 'PRODUCT'
  if (c.targetCategoryId != null) return 'CATEGORY'
  if (c.targetCustomerGroupId != null) return 'CUSTOMER_GROUP'
  if (c.targetCustomerId != null) return 'CUSTOMER'
  return 'ALL'
}

/** bkz. madde 8 - bir satırın Değerlendirme Tipi'ni (Adım 2) mevcut alanlardan türetir. */
function evalKindOf(c: CampaignCondition): EvalKind {
  if (c.triggerByOtherLine) return 'TRIGGER'
  if (c.minAmount != null) return 'AMOUNT'
  return 'QUANTITY'
}

let simKeySeq = 1

/** bkz. PROGRESS madde 143 FAZ 1 + UI/UX Yeniden Tasarım Paketi madde 8 - Kampanya tanımlama: 3
 * sekme (Temel Bilgiler/Koşullar/İndirim ve Hediye). Koşullar ve İndirim/Hediye sekmeleri artık
 * adım-adım (progressive disclosure) - önce NE sorusu sorulur, yalnızca ilgili alan(lar) açılır;
 * boş-durum gate butonları kaldırıldı (Ortak Desen #1). Canlı Simülatör artık gerçek bir "sepet"
 * (çoklu satır) test eder - "Sepete Başka Ürün Eklenince Tetiklenen" kampanyaları da gerçekçi
 * test edilebilir. */
export function CampaignFormPage() {
  const { id: idParam } = useParams()
  const id = idParam && idParam !== 'new' ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  // bkz. UI/UX Yeniden Tasarım Paketi madde 7 ek düzeltme - Temel Bilgiler/Koşullar/İndirim ve
  // Hediye artık TAB DEĞİL, tek sayfada ALT ALTA (stacked) 3 ayrı kart; TEK üst-seviye tab ayrımı
  // Kampanya Tanımı ile Canlı Simülatör arasında (simülatör görsel olarak ayrı bir iş, form
  // doldurma adımı değil).
  const [tab, setTab] = useState<'definition' | 'simulator'>('definition')
  const [products, setProducts] = useState<Product[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  const [customerGroups, setCustomerGroups] = useState<PartyGroup[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])

  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [campaignType, setCampaignType] = useState<Campaign['campaignType']>('PERCENTAGE')
  const [startDate, setStartDate] = useState(todayLocalDate())
  const [endDate, setEndDate] = useState('')
  const [priority, setPriority] = useState('1')
  const [isStackable, setIsStackable] = useState(false)
  const [isActive, setIsActive] = useState(true)
  const [maxUsageLimit, setMaxUsageLimit] = useState('')
  const [validChannels, setValidChannels] = useState<string[]>([]) // bkz. Faz S / S1d
  const [couponCode, setCouponCode] = useState('')
  const [currentUsageCount, setCurrentUsageCount] = useState(0)
  const [conditions, setConditions] = useState<ConditionRow[]>([])
  const [rewards, setRewards] = useState<RewardRow[]>([])
  const [saving, setSaving] = useState(false)
  const keyRef = useMemo(() => ({ n: 1 }), [])

  // bkz. madde 8 - Canlı Simülatör "sepet" (çoklu satır) durumu.
  const [simCustomerId, setSimCustomerId] = useState<number | ''>('')
  const [simLines, setSimLines] = useState<{ key: number; productId: number | ''; quantity: string; unitPrice: string }[]>([
    { key: simKeySeq++, productId: '', quantity: '1', unitPrice: '' },
  ])
  const [simBusy, setSimBusy] = useState(false)
  const [simResult, setSimResult] = useState<CampaignSimulationResult | null>(null)

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
    apiClient.get<Category[]>('/api/inventory/categories').then((r) => setCategories(r.data)).catch(() => {})
    apiClient.get<PartyGroup[]>('/api/customer-groups').then((r) => setCustomerGroups(r.data)).catch(() => {})
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<Campaign>(`/api/v1/pricing/campaigns/${id}`).then((res) => {
      const c = res.data
      setCode(c.code)
      setName(c.name)
      setCampaignType(c.campaignType)
      setStartDate((c.startDate ?? '').slice(0, 10) || todayLocalDate())
      setEndDate((c.endDate ?? '').slice(0, 10))
      setPriority(String(c.priority ?? 1))
      setIsStackable(!!c.isStackable)
      setIsActive(c.isActive !== false)
      setMaxUsageLimit(c.maxUsageLimit != null ? String(c.maxUsageLimit) : '')
      setValidChannels((c.validChannels ?? '').split(',').filter(Boolean))
      setCouponCode(c.couponCode ?? '')
      setCurrentUsageCount(c.currentUsageCount ?? 0)
      setConditions((c.conditions ?? []).map((x) => ({ ...x, key: keyRef.n++ })))
      setRewards((c.rewards ?? []).map((x) => ({ ...x, key: keyRef.n++ })))
    })
  }, [id, keyRef])

  const addCondition = () => setConditions((prev) => [...prev, { key: keyRef.n++, minQuantity: 1 }])
  const setCondition = (key: number, patch: Partial<ConditionRow>) =>
    setConditions((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  const removeCondition = (key: number) => setConditions((prev) => prev.filter((r) => r.key !== key))

  // bkz. madde 8 - RewardRowEditor'daki "Hediye/Hedef Ürün" desenindeki gibi, henüz seçim
  // yapılmamış bir hedef tipi için 0 PLACEHOLDER yazılır (targetKindOf onu ilgili tipe göre
  // ayırt edebilsin, ilgili arama kutusu hemen görünsün diye) - kayıt öncesi buildPayload
  // bunu null'a çevirir (bkz. giftProductId ile aynı desen).
  const setTargetKind = (key: number, kind: TargetKind) =>
    setCondition(key, {
      targetProductId: kind === 'PRODUCT' ? 0 : null,
      targetCategoryId: kind === 'CATEGORY' ? 0 : null,
      targetCustomerGroupId: kind === 'CUSTOMER_GROUP' ? 0 : null,
      targetCustomerId: kind === 'CUSTOMER' ? 0 : null,
    })

  const setEvalKind = (key: number, kind: EvalKind) => {
    if (kind === 'TRIGGER') {
      // bkz. madde 8 - tetikleyici koşul her zaman bir ÜRÜNÜN belgede varlığını kontrol eder.
      setCondition(key, {
        triggerByOtherLine: true, minAmount: null, minQuantity: null,
        targetCategoryId: null, targetCustomerGroupId: null, targetCustomerId: null,
      })
    } else if (kind === 'AMOUNT') {
      setCondition(key, { triggerByOtherLine: false, minQuantity: null, minAmount: 0 })
    } else {
      setCondition(key, { triggerByOtherLine: false, minAmount: null, minQuantity: 1 })
    }
  }

  const addReward = () => setRewards((prev) => [...prev, { key: keyRef.n++ }])
  const setReward = (key: number, patch: Partial<RewardRow>) =>
    setRewards((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  const removeReward = (key: number) => setRewards((prev) => prev.filter((r) => r.key !== key))

  const buildPayload = (): Campaign => ({
    // bkz. PROGRESS madde 158 — "Kampanya Kodu" elle girilmez; yeni kayıtta backend KMP-{yıl}-NNNNNN üretir.
    code: id ? code.trim() : (undefined as unknown as string),
    name: name.trim(),
    campaignType: campaignType!,
    startDate: `${startDate}T00:00:00`,
    endDate: `${endDate || startDate}T23:59:59`,
    priority: Number(priority) || 1,
    isStackable,
    isActive,
    maxUsageLimit: maxUsageLimit === '' ? null : Number(maxUsageLimit),
    validChannels: validChannels.join(',') || null,
    couponCode: couponCode.trim() || null,
    // bkz. setTargetKind - henüz seçim yapılmamış hedef tipi 0 PLACEHOLDER olarak tutulur,
    // gerçek bir seçim yoksa null'a çevrilir (giftProductId ile aynı desen).
    conditions: conditions.map(({ key: _key, ...rest }) => ({
      ...rest,
      targetProductId: rest.targetProductId || null,
      targetCategoryId: rest.targetCategoryId || null,
      targetCustomerGroupId: rest.targetCustomerGroupId || null,
      targetCustomerId: rest.targetCustomerId || null,
    })),
    // bkz. RewardRowEditor sınıf yorumu - "Hediye / Hedef Ürün" butonu henüz ürün seçilmeden
    // giftProductId=0 (placeholder) yazar; kayıt öncesi gerçek bir seçim yoksa null'a çevrilir.
    rewards: rewards.map(({ key: _key, ...rest }) => ({ ...rest, giftProductId: rest.giftProductId || null })),
  })

  const addSimLine = () => setSimLines((prev) => [...prev, { key: simKeySeq++, productId: '', quantity: '1', unitPrice: '' }])
  const removeSimLine = (key: number) => setSimLines((prev) => prev.filter((l) => l.key !== key))
  const setSimLine = (key: number, patch: Partial<{ productId: number | ''; quantity: string; unitPrice: string }>) =>
    setSimLines((prev) => prev.map((l) => (l.key === key ? { ...l, ...patch } : l)))

  const runSimulation = async () => {
    const validLines = simLines.filter((l) => l.productId)
    if (validLines.length === 0) {
      showNotification({ type: 'error', title: 'Eksik bilgi', message: 'Simülasyon için sepete en az bir ürün ekleyin.' })
      return
    }
    setSimBusy(true)
    try {
      const { data } = await apiClient.post<CampaignSimulationResult>('/api/v1/pricing/campaigns/simulate', {
        campaign: buildPayload(),
        customerId: simCustomerId || null,
        lines: validLines.map((l) => ({
          productId: l.productId,
          quantity: Number(l.quantity) || 1,
          unitPrice: l.unitPrice === '' ? null : Number(l.unitPrice),
        })),
      })
      setSimResult(data)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Simülasyon başarısız', message: err.response?.data?.message ?? 'Kampanya simüle edilemedi.' })
    } finally {
      setSimBusy(false)
    }
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload: Campaign = buildPayload()
      if (id) {
        await apiClient.put(`/api/v1/pricing/campaigns/${id}`, payload)
      } else {
        await apiClient.post('/api/v1/pricing/campaigns', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${payload.name} başarıyla kaydedildi.` })
      navigate('/pricing/campaigns')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Kampanya kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <form id="campaign-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/pricing/campaigns"
          backLabel="Kampanyalar"
          title={id ? `Kampanya: ${code}` : 'Yeni Kampanya'}
          formId="campaign-form"
          saving={saving}
        />

        <div className="pill-tabs" style={{ margin: '0 0 var(--space-4)' }}>
          <button type="button" className={`pill-tab${tab === 'definition' ? ' pill-tab-active' : ''}`} onClick={() => setTab('definition')}>
            Kampanya Tanımı
          </button>
          <button type="button" className={`pill-tab${tab === 'simulator' ? ' pill-tab-active' : ''}`} onClick={() => setTab('simulator')}>
            Canlı Simülatör
          </button>
        </div>

        <div className="form-page-body" style={{ display: tab === 'definition' ? undefined : 'none' }}>
          <FormSectionCard icon={Megaphone} title="1. Temel Bilgiler">
              <div className="form-grid-3">
                <label>
                  Kampanya Kodu
                  <input
                    value={id ? code : ''}
                    disabled
                    placeholder="Otomatik atanacak (KMP-...)"
                    title="Kampanya kodu kayıt sırasında otomatik üretilir."
                  />
                </label>
                <label>
                  Kampanya Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <input value={name} onChange={(e) => setName(e.target.value)} required />
                </label>
                <label>
                  Kampanya Türü <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <select value={campaignType} onChange={(e) => setCampaignType(e.target.value as Campaign['campaignType'])}>
                    {TYPE_OPTIONS.map((t) => (
                      <option key={t.v} value={t.v}>
                        {t.label}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Öncelik
                  <input type="number" min={1} value={priority} onChange={(e) => setPriority(e.target.value)} />
                </label>
                <label>
                  Başlangıç Tarihi <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <DateField value={startDate} onChange={(e) => setStartDate(e.target.value)} required />
                </label>
                <label>
                  Bitiş Tarihi <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <DateField value={endDate} onChange={(e) => setEndDate(e.target.value)} required />
                </label>
                <label>
                  Kullanım Limiti <span className="form-hint">(boş = sınırsız)</span>
                  <input type="number" min={1} value={maxUsageLimit} onChange={(e) => setMaxUsageLimit(e.target.value)} />
                </label>
                <label>
                  Kupon Kodu <span className="form-hint">(boş = otomatik uygulanır; dolu = yalnız kod girilince)</span>
                  <input value={couponCode} maxLength={40} onChange={(e) => setCouponCode(e.target.value.toUpperCase())} placeholder="örn. YAZ25" />
                </label>
                <label>
                  Geçerli Kanallar <span className="form-hint">(hiçbiri seçili değilse tüm kanallar)</span>
                  <span style={{ display: 'flex', flexWrap: 'wrap', gap: '0.6rem' }}>
                    {[['POS', 'POS'], ['SALES_ORDER', 'Satış Siparişi'], ['B2B', 'B2B'], ['B2C', 'B2C'], ['MARKETPLACE', 'Pazaryeri']].map(([v, label]) => (
                      <label key={v} style={{ whiteSpace: 'nowrap' }}>
                        <input
                          type="checkbox"
                          checked={validChannels.includes(v)}
                          onChange={(e) => setValidChannels((p) => (e.target.checked ? [...p, v] : p.filter((x) => x !== v)))}
                        />{' '}{label}
                      </label>
                    ))}
                  </span>
                </label>
                {id && (
                  <label>
                    Kullanım Sayısı <span className="form-hint">(salt-okunur)</span>
                    <input value={currentUsageCount} disabled />
                  </label>
                )}
                <label className="field-checkbox">
                  <input type="checkbox" checked={isStackable} onChange={(e) => setIsStackable(e.target.checked)} />
                  Diğer indirimlerle birleşir (Stackable)
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
                  Aktif
                </label>
              </div>
          </FormSectionCard>

          <FormSectionCard icon={Megaphone} title="2. Koşullar">
              <p className="form-hint" style={{ marginTop: 0 }}>
                Her koşul satırı önce <strong>Hedef Tipi</strong>'ni (kimin/neyin kapsama gireceğini), sonra{' '}
                <strong>Değerlendirme Tipi</strong>'ni (nasıl tetikleneceğini) sorar. Hiç koşul yoksa kampanya TÜM
                ürünlere uygulanır.
              </p>
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
                {conditions.map((row) => (
                  <ConditionRowEditor
                    key={row.key}
                    row={row}
                    campaignType={campaignType}
                    products={products}
                    categories={categories}
                    customerGroups={customerGroups}
                    customers={customers}
                    onChange={(patch) => setCondition(row.key, patch)}
                    onSetTargetKind={(k) => setTargetKind(row.key, k)}
                    onSetEvalKind={(k) => setEvalKind(row.key, k)}
                    onRemove={() => removeCondition(row.key)}
                  />
                ))}
              </div>
              <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 'var(--space-3)' }} onClick={addCondition}>
                <Plus size={13} /> Koşul Ekle
              </button>
          </FormSectionCard>

          <FormSectionCard icon={Megaphone} title="3. İndirim ve Hediye">
              <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
                {rewards.map((row) => (
                  <RewardRowEditor
                    key={row.key}
                    row={row}
                    products={products}
                    onChange={(patch) => setReward(row.key, patch)}
                    onRemove={() => removeReward(row.key)}
                  />
                ))}
              </div>
              <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 'var(--space-3)' }} onClick={addReward}>
                <Plus size={13} /> Ödül Ekle
              </button>
          </FormSectionCard>
        </div>

        {/* bkz. madde 8 - Canlı Simülatör artık gerçek bir "sepet" (çoklu satır) - Satış Sipariş/
            Fatura satır-giriş deneyimini taklit eder; "Sepete Başka Ürün Eklenince Tetiklenen"
            kampanyalar da gerçekçi test edilebilir (tetikleyici + hedef ürün AYNI sepette).
            bkz. madde 7 ek düzeltme - artık kendi üst-seviye tabında (form doldurma adımlarından
            AYRI), Müşteri seçimi netleştirildi (kampanyalar yalnızca SATIŞ/müşteri tarafında
            çalışır - tedarikçi kavramı bu motorda yok), her satırda KDV ve indirim tutarı gösterilir. */}
        <div className="form-page-body" style={{ display: tab === 'simulator' ? undefined : 'none' }}>
          <FormSectionCard icon={FlaskConical} title="Canlı Simülatör">
            <p className="form-hint" style={{ marginTop: 0 }}>
              Bu kampanya taslağını kaydetmeden gerçek bir satış sepeti gibi test edin.
            </p>
            <label style={{ maxWidth: '22rem', display: 'block', marginBottom: '0.75rem' }}>
              Müşteri <span className="form-hint">(opsiyonel - kampanyalar yalnızca satış/müşteri tarafında çalışır)</span>
              <LookupField
                options={customers}
                getId={(c) => c.id!}
                columns={customerLookupColumns}
                getDisplayLabel={partyDisplayLabel}
                searchText={partySearchText}
                value={simCustomerId}
                onChange={(v) => setSimCustomerId(v)}
                placeholder="Müşteri seçin…"
              />
            </label>

            <div style={{ overflowX: 'auto' }}>
              <table className="items-table" style={{ minWidth: '760px', marginTop: 0 }}>
                <thead>
                  <tr>
                    <th style={{ minWidth: '220px' }}>
                      <ShoppingCart size={13} style={{ marginRight: '0.3rem', verticalAlign: 'text-bottom' }} />
                      Ürün
                    </th>
                    <th className="num" style={{ minWidth: '90px' }}>Miktar</th>
                    <th className="num" style={{ minWidth: '120px' }}>Birim Fiyat</th>
                    <th style={{ minWidth: '240px' }}>Sonuç (İndirim / KDV Dahil)</th>
                    <th style={{ width: '48px' }} />
                  </tr>
                </thead>
                <tbody>
                  {simLines.map((l) => {
                    const lineResult = simResult?.lines?.find((lr) => lr.productId === l.productId)
                    const vatRate = products.find((p) => p.id === l.productId)?.salesVatRate ?? 0
                    return (
                      <tr key={l.key}>
                        <td>
                          <LookupField
                            options={products}
                            getId={(p) => p.id!}
                            columns={productLookupColumns}
                            getDisplayLabel={productDisplayLabel}
                            searchText={productSearchText}
                            value={l.productId}
                            onChange={(v) => setSimLine(l.key, { productId: v })}
                            placeholder="Ürün seçin…"
                            tableCell
                          />
                        </td>
                        <td className="num">
                          <input
                            type="number" min={0.001} step="0.001" style={{ width: '80px', textAlign: 'right' }}
                            value={l.quantity} onChange={(e) => setSimLine(l.key, { quantity: e.target.value })}
                          />
                        </td>
                        <td className="num">
                          <input
                            type="number" min={0} step="0.01" style={{ width: '100px', textAlign: 'right' }}
                            placeholder="Ürün fiyatı"
                            value={l.unitPrice} onChange={(e) => setSimLine(l.key, { unitPrice: e.target.value })}
                          />
                        </td>
                        <td>
                          <SimLineResultCell result={lineResult} vatRate={vatRate} />
                        </td>
                        <td className="center">
                          <button type="button" className="btn-icon" onClick={() => removeSimLine(l.key)}>
                            <Trash2 size={14} />
                          </button>
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
            <div style={{ display: 'flex', gap: '0.5rem', marginTop: 'var(--space-3)' }}>
              <button type="button" className="btn btn-secondary btn-sm" onClick={addSimLine}>
                <Plus size={13} /> Satıra Ürün Ekle
              </button>
              <button type="button" className="btn btn-primary btn-sm" onClick={runSimulation} disabled={simBusy}>
                {simBusy ? 'Hesaplanıyor…' : 'Simüle Et'}
              </button>
            </div>

            {simResult && !simResult.matched && (
              <p style={{ marginTop: 'var(--space-3)', color: 'var(--color-text-muted, #666)', fontWeight: 700 }}>
                ✗ Kampanya bu sepette hiçbir satıra uygulanmadı.
              </p>
            )}
          </FormSectionCard>
        </div>
      </form>
    </div>
  )
}

// bkz. UI/UX Yeniden Tasarım Paketi madde 7 ek düzeltme - Canlı Simülatör sonuçları artık yalnızca
// taban→sonuç fiyatı değil, İNDİRİM TUTARINI (backend basePrice/finalPrice farkından hesaplanır -
// unitDiscount/lineDiscount alanları motorda henüz doldurulmuyor) ve ürünün kendi KDV oranından
// hesaplanan KDV DAHİL tutarı da gösteriyor (kullanıcı birim fiyatı KDV'yle karıştırmasın diye,
// bkz. Ortak Desen #3 - VatInclusionBadge ile AYNI amaç, burada satır-içi metin olarak).
function SimLineResultCell({ result, vatRate }: { result?: CampaignSimulationLineResult; vatRate: number }) {
  if (!result) return <span className="form-hint">-</span>
  if (!result.matched) {
    return <span className="form-hint">{result.messages?.[0] ?? 'Uygulanmadı'}</span>
  }
  const base = result.basePrice ?? 0
  const final = result.finalPrice ?? 0
  const discount = base - final
  const finalWithVat = final * (1 + vatRate / 100)
  const fmt = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2 })
  return (
    <div style={{ fontSize: '0.82rem' }}>
      <div style={{ fontWeight: 700, color: 'var(--color-primary, #2563eb)' }}>
        {fmt(base)} → {fmt(final)}
      </div>
      {discount > 0 && (
        <div style={{ color: 'var(--color-success, #16a34a)' }}>
          İndirim: {fmt(discount)} ({base ? fmt((discount / base) * 100) : '0'}%)
        </div>
      )}
      <div className="form-hint">KDV Dahil (%{vatRate}): {fmt(finalWithVat)}</div>
      {result.giftProductName && (
        <div>🎁 {result.giftProductName} × {result.giftQuantity ?? 1}</div>
      )}
      {result.messages?.slice(result.giftProductName ? 1 : 0).map((m, i) => (
        <div key={i} className="form-hint">{m}</div>
      ))}
    </div>
  )
}

const TARGET_KIND_OPTIONS: { v: TargetKind; label: string }[] = [
  { v: 'ALL', label: 'Tümü' },
  { v: 'PRODUCT', label: 'Ürün' },
  { v: 'CATEGORY', label: 'Kategori' },
  { v: 'CUSTOMER_GROUP', label: 'Müşteri Grubu' },
  { v: 'CUSTOMER', label: 'Müşteri' },
]

function ConditionRowEditor({
  row,
  campaignType,
  products,
  categories,
  customerGroups,
  customers,
  onChange,
  onSetTargetKind,
  onSetEvalKind,
  onRemove,
}: {
  row: ConditionRow
  campaignType: Campaign['campaignType']
  products: Product[]
  categories: Category[]
  customerGroups: PartyGroup[]
  customers: Customer[]
  onChange: (patch: Partial<ConditionRow>) => void
  onSetTargetKind: (kind: TargetKind) => void
  onSetEvalKind: (kind: EvalKind) => void
  onRemove: () => void
}) {
  const targetKind = targetKindOf(row)
  const evalKind = evalKindOf(row)
  const isBasket = campaignType === 'BASKET'

  return (
    <div className="card" style={{ padding: '0.85rem 1rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.5rem' }}>
        <div style={{ flex: 1 }}>
          <div className="form-hint" style={{ fontWeight: 600, marginBottom: '0.3rem' }}>1. Hedef Tipi</div>
          <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap' }}>
            {TARGET_KIND_OPTIONS.map((opt) => (
              <button
                key={opt.v}
                type="button"
                className={`btn btn-sm ${targetKind === opt.v ? 'btn-primary' : 'btn-secondary'}`}
                disabled={evalKind === 'TRIGGER' && opt.v !== 'PRODUCT'}
                onClick={() => onSetTargetKind(opt.v)}
              >
                {opt.label}
              </button>
            ))}
          </div>

          {targetKind === 'PRODUCT' && (
            <div style={{ marginTop: '0.5rem', maxWidth: '24rem' }}>
              <LookupField
                options={products}
                getId={(p) => p.id!}
                columns={productLookupColumns}
                getDisplayLabel={productDisplayLabel}
                searchText={productSearchText}
                value={row.targetProductId ?? ''}
                onChange={(v) => onChange({ targetProductId: v })}
                placeholder={evalKind === 'TRIGGER' ? 'Tetikleyici ürün seçin...' : 'Ürün seçin...'}
              />
            </div>
          )}
          {targetKind === 'CATEGORY' && (
            <div style={{ marginTop: '0.5rem', maxWidth: '24rem' }}>
              <SearchableSelect
                options={categories}
                getId={(c) => c.id!}
                getLabel={(c) => c.name}
                value={row.targetCategoryId ?? ''}
                onChange={(v) => onChange({ targetCategoryId: v })}
                placeholder="Kategori seçin..."
              />
            </div>
          )}
          {targetKind === 'CUSTOMER_GROUP' && (
            <div style={{ marginTop: '0.5rem', maxWidth: '24rem' }}>
              <SearchableSelect
                options={customerGroups}
                getId={(g) => g.id!}
                getLabel={(g) => g.name}
                value={row.targetCustomerGroupId ?? ''}
                onChange={(v) => onChange({ targetCustomerGroupId: v })}
                placeholder="Müşteri grubu seçin..."
              />
            </div>
          )}
          {targetKind === 'CUSTOMER' && (
            <div style={{ marginTop: '0.5rem', maxWidth: '24rem' }}>
              <LookupField
                options={customers}
                getId={(c) => c.id!}
                columns={customerLookupColumns}
                getDisplayLabel={partyDisplayLabel}
                searchText={partySearchText}
                value={row.targetCustomerId ?? ''}
                onChange={(v) => onChange({ targetCustomerId: v })}
                placeholder="Müşteri seçin..."
              />
            </div>
          )}

          <div className="form-hint" style={{ fontWeight: 600, margin: '0.75rem 0 0.3rem' }}>2. Değerlendirme Tipi</div>
          <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap' }}>
            <button
              type="button"
              className={`btn btn-sm ${evalKind === 'QUANTITY' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={isBasket}
              title={isBasket ? 'Sepet kampanyalarında yalnızca Sepet Tutarına Göre kullanılır.' : undefined}
              onClick={() => onSetEvalKind('QUANTITY')}
            >
              Miktara Göre
            </button>
            <button
              type="button"
              className={`btn btn-sm ${evalKind === 'AMOUNT' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!isBasket}
              title={!isBasket ? 'Sepet tutarı eşiği yalnızca Sepet Kampanyası türünde kullanılır.' : undefined}
              onClick={() => onSetEvalKind('AMOUNT')}
            >
              Sepet Tutarına Göre
            </button>
            <button
              type="button"
              className={`btn btn-sm ${evalKind === 'TRIGGER' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={isBasket}
              title={isBasket ? 'Sepet kampanyalarında kullanılamaz.' : 'Sepette bu ürün varsa, İndirim ve Hediye sekmesindeki ödül BAŞKA bir ürünün satırına uygulanır.'}
              onClick={() => onSetEvalKind('TRIGGER')}
            >
              Sepete Başka Ürün Eklenince Tetiklenen
            </button>
          </div>

          {evalKind === 'QUANTITY' && (
            <label style={{ marginTop: '0.5rem', display: 'block', maxWidth: '10rem' }}>
              Min. Miktar
              <input
                type="number" step="0.001" min={0}
                value={row.minQuantity ?? ''}
                onChange={(e) => onChange({ minQuantity: e.target.value ? Number(e.target.value) : null })}
              />
            </label>
          )}
          {evalKind === 'AMOUNT' && (
            <label style={{ marginTop: '0.5rem', display: 'block', maxWidth: '10rem' }}>
              Min. Sepet Tutarı
              <input
                type="number" step="0.01" min={0}
                value={row.minAmount ?? ''}
                onChange={(e) => onChange({ minAmount: e.target.value ? Number(e.target.value) : null })}
              />
            </label>
          )}
        </div>
        <button type="button" className="btn-icon" onClick={onRemove} title="Koşulu Sil">
          <Trash2 size={15} />
        </button>
      </div>
    </div>
  )
}

function RewardRowEditor({
  row,
  products,
  onChange,
  onRemove,
}: {
  row: RewardRow
  products: Product[]
  onChange: (patch: Partial<RewardRow>) => void
  onRemove: () => void
}) {
  const hasRate = row.discountRate != null
  const hasAmount = row.discountAmount != null
  const hasGift = row.giftProductId != null

  return (
    <div className="card" style={{ padding: '0.85rem 1rem' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.5rem' }}>
        <div style={{ flex: 1 }}>
          <div className="form-hint" style={{ fontWeight: 600, marginBottom: '0.3rem' }}>
            Bu koşul sağlanınca ne verilecek?
          </div>
          <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap' }}>
            <button
              type="button"
              className={`btn btn-sm ${hasRate ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => onChange({ discountRate: hasRate ? null : 10 })}
            >
              İndirim Oranı (%)
            </button>
            <button
              type="button"
              className={`btn btn-sm ${hasAmount ? 'btn-primary' : 'btn-secondary'}`}
              onClick={() => onChange({ discountAmount: hasAmount ? null : 0 })}
            >
              İndirim Tutarı (₺)
            </button>
            <button
              type="button"
              className={`btn btn-sm ${hasGift ? 'btn-primary' : 'btn-secondary'}`}
              // bkz. sınıf yorumu - 0, gerçek bir ürün id'si olamayacağından "seçildi ama henüz ürün
              // belirtilmedi" durumunu işaretlemek için kullanılır (submit'te 0 ise null'a çevrilir).
              onClick={() => onChange(hasGift ? { giftProductId: null, giftQuantity: null } : { giftProductId: 0 })}
            >
              Hediye / Hedef Ürün
            </button>
          </div>

          <div style={{ display: 'flex', gap: '1rem', flexWrap: 'wrap', marginTop: '0.6rem' }}>
            {hasRate && (
              <label style={{ maxWidth: '10rem' }}>
                İndirim Oranı (%)
                <input
                  type="number" step="0.01" min={0} max={100}
                  value={row.discountRate ?? ''}
                  onChange={(e) => onChange({ discountRate: e.target.value ? Number(e.target.value) : null })}
                />
              </label>
            )}
            {hasAmount && (
              <label style={{ maxWidth: '10rem' }}>
                İndirim Tutarı (₺)
                <input
                  type="number" step="0.01" min={0}
                  value={row.discountAmount ?? ''}
                  onChange={(e) => onChange({ discountAmount: e.target.value ? Number(e.target.value) : null })}
                />
              </label>
            )}
            {hasGift && (
              <>
                <label style={{ maxWidth: '20rem' }}>
                  Hediye / Hedef Ürün
                  <LookupField
                    options={products}
                    getId={(p) => p.id!}
                    columns={productLookupColumns}
                    getDisplayLabel={productDisplayLabel}
                    searchText={productSearchText}
                    value={row.giftProductId ?? ''}
                    onChange={(v) => onChange({ giftProductId: v })}
                    placeholder="Ürün seçin..."
                  />
                </label>
                {!hasRate && !hasAmount && (
                  <label style={{ maxWidth: '8rem' }}>
                    Kaç Adet?
                    <input
                      type="number" step="0.001" min={0}
                      value={row.giftQuantity ?? ''}
                      onChange={(e) => onChange({ giftQuantity: e.target.value ? Number(e.target.value) : null })}
                    />
                  </label>
                )}
              </>
            )}
          </div>
        </div>
        <button type="button" className="btn-icon" onClick={onRemove} title="Ödülü Sil">
          <Trash2 size={15} />
        </button>
      </div>
    </div>
  )
}
