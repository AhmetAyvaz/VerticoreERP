import { FlaskConical, Megaphone, Plus, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Campaign, CampaignCondition, CampaignReward, Category, Customer, PartyGroup, Product } from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

type ConditionRow = CampaignCondition & { key: number }
type RewardRow = CampaignReward & { key: number }

const TYPE_OPTIONS: { v: Campaign['campaignType']; label: string }[] = [
  { v: 'PERCENTAGE', label: 'Yüzde İndirim' },
  { v: 'AMOUNT', label: 'Tutar İndirim' },
  { v: 'TIERED', label: 'Kademeli (Miktar Bazlı)' },
  { v: 'PROMOTION', label: 'Hediye Ürün' },
  { v: 'BASKET', label: 'Sepet Kampanyası (Min. Tutar Eşikli)' },
]

/** bkz. PROGRESS madde 143 FAZ 1 - Kampanya tanımlama: 3 sekme (Temel Bilgiler/Koşullar/İndirim
 * ve Hediye - `AgreementDetailPage.tsx`'teki tam-sayfa deseniyle AYNI). Canlı Simülatör Panel
 * FAZ 3'te eklenir (sepet/kullanım-limiti motoru hazır olunca anlamlı hale gelir). */
export function CampaignFormPage() {
  const { id: idParam } = useParams()
  const id = idParam && idParam !== 'new' ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const [tab, setTab] = useState<'basic' | 'conditions' | 'rewards'>('basic')
  const [products, setProducts] = useState<Product[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  const [customerGroups, setCustomerGroups] = useState<PartyGroup[]>([])

  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [campaignType, setCampaignType] = useState<Campaign['campaignType']>('PERCENTAGE')
  const [startDate, setStartDate] = useState(todayLocalDate())
  const [endDate, setEndDate] = useState('')
  const [priority, setPriority] = useState('1')
  const [isStackable, setIsStackable] = useState(false)
  const [isActive, setIsActive] = useState(true)
  const [maxUsageLimit, setMaxUsageLimit] = useState('')
  const [currentUsageCount, setCurrentUsageCount] = useState(0)
  const [conditions, setConditions] = useState<ConditionRow[]>([])
  const [rewards, setRewards] = useState<RewardRow[]>([])
  const [saving, setSaving] = useState(false)
  const keyRef = useMemo(() => ({ n: 1 }), [])

  // bkz. PROGRESS madde 143 FAZ 3 - Canlı Simülatör Panel durumu.
  const [customers, setCustomers] = useState<Customer[]>([])
  const [simCustomerId, setSimCustomerId] = useState<number | ''>('')
  const [simProductId, setSimProductId] = useState<number | ''>('')
  const [simQty, setSimQty] = useState('1')
  const [simUnitPrice, setSimUnitPrice] = useState('')
  const [simBusy, setSimBusy] = useState(false)
  const [simResult, setSimResult] = useState<{
    matched: boolean; basePrice: number; finalPrice: number; unitDiscount: number
    lineDiscount: number; giftProductName?: string; giftQuantity?: number; messages: string[]
  } | null>(null)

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
      setCurrentUsageCount(c.currentUsageCount ?? 0)
      setConditions((c.conditions ?? []).map((x) => ({ ...x, key: keyRef.n++ })))
      setRewards((c.rewards ?? []).map((x) => ({ ...x, key: keyRef.n++ })))
    })
  }, [id, keyRef])

  const addCondition = () => setConditions((prev) => [...prev, { key: keyRef.n++ }])
  const setCondition = (key: number, patch: Partial<ConditionRow>) =>
    setConditions((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))
  const removeCondition = (key: number) => setConditions((prev) => prev.filter((r) => r.key !== key))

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
    conditions: conditions.map(({ key: _key, ...rest }) => rest),
    rewards: rewards.map(({ key: _key, ...rest }) => rest),
  })

  const runSimulation = async () => {
    if (!simProductId) {
      showNotification({ type: 'error', title: 'Eksik bilgi', message: 'Simülasyon için bir ürün seçin.' })
      return
    }
    setSimBusy(true)
    try {
      const { data } = await apiClient.post('/api/v1/pricing/campaigns/simulate', {
        campaign: buildPayload(),
        customerId: simCustomerId || null,
        productId: simProductId,
        quantity: Number(simQty) || 1,
        unitPrice: simUnitPrice === '' ? null : Number(simUnitPrice),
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

        <div className="form-page-body">
          <FormSectionCard icon={Megaphone} title="Kampanya Tanımı">
            <div className="pill-tabs" style={{ marginBottom: 'var(--space-4)' }}>
              <button type="button" className={`pill-tab${tab === 'basic' ? ' pill-tab-active' : ''}`} onClick={() => setTab('basic')}>
                1. Temel Bilgiler
              </button>
              <button type="button" className={`pill-tab${tab === 'conditions' ? ' pill-tab-active' : ''}`} onClick={() => setTab('conditions')}>
                2. Koşullar
              </button>
              <button type="button" className={`pill-tab${tab === 'rewards' ? ' pill-tab-active' : ''}`} onClick={() => setTab('rewards')}>
                3. İndirim ve Hediye
              </button>
            </div>

            {tab === 'basic' && (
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
                  <span className="form-hint">
                    Küçük sayı daha yüksek önceliğe sahiptir (örn. 1 &gt; 10). Birleşmeyen (non-stackable)
                    kampanyalardan biri seçilirken önce müşteriye en yüksek indirimi sağlayan, eşitlikte
                    önceliği yüksek olan uygulanır.
                  </span>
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
            )}

            {tab === 'conditions' && (
              <div>
                <p className="form-hint" style={{ marginTop: 0 }}>
                  {campaignType === 'BASKET'
                    ? 'Sepet kampanyası: en az bir koşulda Min. Sepet Tutarı doldurulmalıdır.'
                    : 'Ürün/kategori/müşteri grubu kapsamı - hiçbiri seçilmezse kampanya TÜM ürünlere uygulanır.'}
                </p>
                {conditions.length === 0 ? (
                  <div className="matrix-empty">
                    <p>Henüz koşul eklenmedi. Kapsam belirlemek için "+ Koşul Ekle" butonuna basın (koşulsuz kampanya tüm ürünlere uygulanır).</p>
                    <button type="button" className="btn btn-primary btn-sm" onClick={addCondition}>
                      <Plus size={13} /> Koşul Ekle
                    </button>
                  </div>
                ) : (
                <>
                <div style={{ overflowX: 'auto' }}>
                <table className="items-table" style={{ minWidth: '860px', marginTop: 0 }}>
                  <thead>
                    <tr>
                      <th className="num" style={{ minWidth: '130px' }}>Min. Sepet Tutarı</th>
                      <th className="num" style={{ minWidth: '110px' }}>Min. Miktar</th>
                      <th style={{ minWidth: '160px' }}>Müşteri Grubu</th>
                      <th style={{ minWidth: '160px' }}>Kategori</th>
                      <th style={{ minWidth: '200px' }}>Ürün</th>
                      <th style={{ width: '48px' }} />
                    </tr>
                  </thead>
                  <tbody>
                    {conditions.map((row) => (
                      <tr key={row.key}>
                        <td className="num">
                          <input
                            type="number"
                            step="0.01"
                            style={{ textAlign: 'right' }}
                            value={row.minAmount ?? ''}
                            onChange={(e) => setCondition(row.key, { minAmount: e.target.value ? Number(e.target.value) : null })}
                          />
                        </td>
                        <td className="num">
                          <input
                            type="number"
                            step="0.001"
                            style={{ textAlign: 'right' }}
                            value={row.minQuantity ?? ''}
                            onChange={(e) => setCondition(row.key, { minQuantity: e.target.value ? Number(e.target.value) : null })}
                          />
                        </td>
                        <td>
                          <SearchableSelect
                            options={customerGroups}
                            getId={(g) => g.id!}
                            getLabel={(g) => g.name}
                            value={row.targetCustomerGroupId ?? ''}
                            onChange={(v) => setCondition(row.key, { targetCustomerGroupId: v })}
                            placeholder="Tümü"
                            tableCell
                          />
                        </td>
                        <td>
                          <SearchableSelect
                            options={categories}
                            getId={(c) => c.id!}
                            getLabel={(c) => c.name}
                            value={row.targetCategoryId ?? ''}
                            onChange={(v) => setCondition(row.key, { targetCategoryId: v })}
                            placeholder="Tümü"
                            tableCell
                          />
                        </td>
                        <td>
                          <SearchableSelect
                            options={products}
                            getId={(p) => p.id!}
                            getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName}`}
                            value={row.targetProductId ?? ''}
                            onChange={(v) => setCondition(row.key, { targetProductId: v })}
                            placeholder="Tümü"
                            tableCell
                          />
                        </td>
                        <td className="center">
                          <button type="button" className="btn-icon" onClick={() => removeCondition(row.key)}>
                            <Trash2 size={14} />
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                </div>
                <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 'var(--space-3)' }} onClick={addCondition}>
                  <Plus size={13} /> Koşul Ekle
                </button>
                </>
                )}
              </div>
            )}

            {tab === 'rewards' && (
              <div>
                <p className="form-hint" style={{ marginTop: 0 }}>
                  {campaignType === 'PROMOTION'
                    ? 'Hediye ürün kampanyası: en az bir ödülde Hediye Ürün + Miktar doldurulmalıdır.'
                    : 'İndirim oranı (%) veya sabit tutar (TL) - kampanya türüne göre yorumlanır.'}
                </p>
                {rewards.length === 0 ? (
                  <div className="matrix-empty">
                    <p>Henüz ödül eklenmedi. İndirim veya hediye tanımlamak için "+ Ödül Ekle" butonuna basın.</p>
                    <button type="button" className="btn btn-primary btn-sm" onClick={addReward}>
                      <Plus size={13} /> Ödül Ekle
                    </button>
                  </div>
                ) : (
                <>
                <div style={{ overflowX: 'auto' }}>
                <table className="items-table" style={{ minWidth: '760px', marginTop: 0 }}>
                  <thead>
                    <tr>
                      <th className="num" style={{ minWidth: '130px' }}>İndirim Oranı (%)</th>
                      <th className="num" style={{ minWidth: '140px' }}>İndirim Tutarı (₺)</th>
                      <th style={{ minWidth: '220px' }}>Hediye Ürün</th>
                      <th className="num" style={{ minWidth: '110px' }}>Hediye Miktarı</th>
                      <th style={{ width: '48px' }} />
                    </tr>
                  </thead>
                  <tbody>
                    {rewards.map((row) => (
                      <tr key={row.key}>
                        <td className="num">
                          <input
                            type="number"
                            step="0.01"
                            style={{ textAlign: 'right' }}
                            value={row.discountRate ?? ''}
                            onChange={(e) => setReward(row.key, { discountRate: e.target.value ? Number(e.target.value) : null })}
                          />
                        </td>
                        <td className="num">
                          <input
                            type="number"
                            step="0.01"
                            style={{ textAlign: 'right' }}
                            value={row.discountAmount ?? ''}
                            onChange={(e) => setReward(row.key, { discountAmount: e.target.value ? Number(e.target.value) : null })}
                          />
                        </td>
                        <td>
                          <SearchableSelect
                            options={products}
                            getId={(p) => p.id!}
                            getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName}`}
                            value={row.giftProductId ?? ''}
                            onChange={(v) => setReward(row.key, { giftProductId: v })}
                            placeholder="Seçin..."
                            tableCell
                          />
                        </td>
                        <td className="num">
                          <input
                            type="number"
                            step="0.001"
                            style={{ textAlign: 'right' }}
                            value={row.giftQuantity ?? ''}
                            onChange={(e) => setReward(row.key, { giftQuantity: e.target.value ? Number(e.target.value) : null })}
                          />
                        </td>
                        <td className="center">
                          <button type="button" className="btn-icon" onClick={() => removeReward(row.key)}>
                            <Trash2 size={14} />
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
                </div>
                <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 'var(--space-3)' }} onClick={addReward}>
                  <Plus size={13} /> Ödül Ekle
                </button>
                </>
                )}
              </div>
            )}
          </FormSectionCard>

          {/* bkz. PROGRESS madde 143 FAZ 3 - Canlı Simülatör: kampanya taslağını kaydetmeden test et. */}
          <FormSectionCard icon={FlaskConical} title="Canlı Simülatör">
        <div style={{ marginTop: 'calc(-1 * var(--space-2))' }}>
        <p className="form-hint" style={{ marginTop: 0 }}>Bu kampanya taslağını kaydetmeden bir Cari + Ürün üzerinde test edin.</p>
        <div className="form-grid-3">
          <label>
            Cari <span className="form-hint">(opsiyonel)</span>
            <SearchableSelect
              options={customers}
              getId={(c) => c.id!}
              getLabel={(c) => `${c.customerCode ?? ''} — ${c.companyName ?? ''}`}
              value={simCustomerId}
              onChange={(v) => setSimCustomerId(v)}
              placeholder="Cari seçin…"
            />
          </label>
          <label>
            Ürün <span style={{ color: 'var(--color-danger)' }}>*</span>
            <SearchableSelect
              options={products}
              getId={(p) => p.id!}
              getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName}`}
              value={simProductId}
              onChange={(v) => setSimProductId(v)}
              placeholder="Ürün seçin…"
            />
          </label>
          <label>
            Miktar
            <input type="number" min={1} step="0.001" value={simQty} onChange={(e) => setSimQty(e.target.value)} />
          </label>
          <label>
            Birim Fiyat <span className="form-hint">(boş = ürün satış fiyatı)</span>
            <input type="number" min={0} step="0.01" value={simUnitPrice} onChange={(e) => setSimUnitPrice(e.target.value)} />
          </label>
        </div>
        <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 'var(--space-2)' }} onClick={runSimulation} disabled={simBusy}>
          {simBusy ? 'Hesaplanıyor…' : 'Simüle Et'}
        </button>

        {simResult && (
          <div style={{ marginTop: 'var(--space-3)', padding: 'var(--space-3)', borderRadius: 'var(--radius-md, 8px)', background: 'var(--color-surface-2, #f5f3ff)' }}>
            <div style={{ fontWeight: 700, color: simResult.matched ? 'var(--color-primary, #7c3aed)' : 'var(--color-text-muted, #666)' }}>
              {simResult.matched ? '✓ Kampanya uygulanır' : '✗ Kampanya bu senaryoda uygulanmaz'}
            </div>
            {simResult.matched && (
              <div style={{ marginTop: '0.5rem', display: 'grid', gridTemplateColumns: 'auto auto', gap: '0.25rem 1.5rem', width: 'fit-content' }}>
                <span>Liste Birim Fiyat</span><span style={{ textAlign: 'right' }}>{simResult.basePrice?.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}</span>
                <span>Kampanyalı Birim Fiyat</span><span style={{ textAlign: 'right', fontWeight: 700 }}>{simResult.finalPrice?.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}</span>
                <span>Birim İndirim</span><span style={{ textAlign: 'right' }}>{simResult.unitDiscount?.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}</span>
                <span>Satır Toplam İndirim</span><span style={{ textAlign: 'right' }}>{simResult.lineDiscount?.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}</span>
                {simResult.giftProductName && (
                  <>
                    <span>Hediye Ürün</span><span style={{ textAlign: 'right' }}>{simResult.giftProductName} × {simResult.giftQuantity ?? 1}</span>
                  </>
                )}
              </div>
            )}
            {simResult.messages?.length > 0 && (
              <ul style={{ margin: '0.5rem 0 0', paddingLeft: '1.1rem', fontSize: '0.85rem', color: 'var(--color-text-muted, #666)' }}>
                {simResult.messages.map((m, i) => <li key={i}>{m}</li>)}
              </ul>
            )}
          </div>
        )}
        </div>
          </FormSectionCard>
        </div>
      </form>
    </div>
  )
}
