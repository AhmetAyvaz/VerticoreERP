import { ArrowLeft, Plus, Save, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { AgreementRule, Category, CommercialAgreement, Customer, Product, Supplier } from '../../api/types'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

/** bkz. PROGRESS madde 126 FAZ 4 - Cari Anlaşma başlık + İskonto/Fiyat Matrisi editörü. */
type Row = AgreementRule & { key: number }

const RULE_TYPES: { v: AgreementRule['ruleType']; label: string }[] = [
  { v: 'FIXED_PRICE', label: 'Sabit Fiyat' },
  { v: 'DISCOUNT_PERCENT', label: 'Yüzde İskonto' },
  { v: 'DISCOUNT_AMOUNT', label: 'Tutar İskonto' },
  { v: 'QUANTITY_TIER', label: 'Miktar Kademesi (%)' },
  { v: 'PROMOTIONAL_FREE', label: 'Bedelsiz (FOC)' },
]
const SCOPES: { v: AgreementRule['scopeType']; label: string }[] = [
  { v: 'ALL_PRODUCTS', label: 'Tüm Ürünler' },
  { v: 'CATEGORY', label: 'Kategori' },
  { v: 'PRODUCT_GROUP', label: 'Ürün Grubu (Kategori Alt Ağacı)' },
  { v: 'PRODUCT', label: 'Ürün' },
]

/** bkz. PROGRESS madde 155 FAZ 8 — KURAL TİPİ'ne göre DEĞER hücresinin birim eki + ipucu. */
function valueHint(ruleType: AgreementRule['ruleType'], currency: string): { suffix: string; title: string } {
  switch (ruleType) {
    case 'FIXED_PRICE':
      return { suffix: currency || 'TRY', title: 'Kapsamdaki ürün için sabit birim fiyat (liste fiyatını ezer).' }
    case 'DISCOUNT_PERCENT':
      return { suffix: '%', title: 'Yüzde iskonto (0–100). Belge satırının İSK % alanına yansır.' }
    case 'QUANTITY_TIER':
      return { suffix: '%', title: 'Min/Maks miktar aralığında ek yüzde iskonto.' }
    case 'DISCOUNT_AMOUNT':
      return { suffix: currency || 'TRY', title: 'Birim başına düşülecek sabit tutar.' }
    case 'PROMOTIONAL_FREE':
      return { suffix: '', title: 'Kapsamdaki satır bedelsiz (numune / promosyon). Değer alınmaz.' }
    default:
      return { suffix: '', title: '' }
  }
}

export function AgreementDetailPage() {
  const { id: idParam } = useParams()
  const id = idParam && idParam !== 'new' ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  // bkz. PROGRESS madde 155 FAZ 8 — dinamik Kapsam seçimi için ürün + kategori listeleri.
  const [products, setProducts] = useState<Product[]>([])
  const [categories, setCategories] = useState<Category[]>([])

  const [agreementNo, setAgreementNo] = useState('')
  const [version, setVersion] = useState(1)
  const [status, setStatus] = useState('DRAFT')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>('CUSTOMER')
  const [partyId, setPartyId] = useState<number | ''>('')
  const [currency, setCurrency] = useState('TRY')
  const [priority, setPriority] = useState('100')
  const [validFrom, setValidFrom] = useState(todayLocalDate())
  const [validTo, setValidTo] = useState('')
  const [notes, setNotes] = useState('')
  const [vatIncluded, setVatIncluded] = useState(false) // bkz. madde 158 F4
  const [rows, setRows] = useState<Row[]>([])
  const [saving, setSaving] = useState(false)
  const keyRef = useMemo(() => ({ n: 1 }), [])
  const readOnly = !!id && status !== 'DRAFT' && status !== 'PENDING_APPROVAL'

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data))
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data)).catch(() => {})
    apiClient.get<Category[]>('/api/inventory/categories').then((r) => setCategories(r.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<CommercialAgreement>(`/api/v1/pricing/agreements/${id}`).then((res) => {
      const a = res.data
      setAgreementNo(a.agreementNo)
      setVersion(a.version ?? 1)
      setStatus(a.status ?? 'DRAFT')
      setPartyType(a.partyType)
      setPartyId(a.partyId)
      setCurrency(a.currency ?? 'TRY')
      setPriority(String(a.priority ?? 100))
      setValidFrom((a.validFrom ?? '').slice(0, 10) || todayLocalDate())
      setValidTo((a.validTo ?? '').slice(0, 10))
      setNotes(a.notes ?? '')
      setVatIncluded(!!a.vatIncluded)
      setRows((a.rules ?? []).map((r) => ({ ...r, key: keyRef.n++ })))
    })
  }, [id, keyRef])

  const addRow = () =>
    setRows((prev) => [
      ...prev,
      {
        key: keyRef.n++,
        scopeType: 'ALL_PRODUCTS',
        scopeId: null,
        ruleType: 'DISCOUNT_PERCENT',
        minimumQuantity: 0,
        maximumQuantity: null,
        tierEvaluationScope: 'LINE_LEVEL',
        value: 0,
        currency: null,
        calculationOrder: prev.length + 1,
        isActive: true,
      },
    ])
  const setRow = (key: number, patch: Partial<Row>) =>
    setRows((prev) => prev.map((r) => (r.key === key ? { ...r, ...patch } : r)))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload = {
        // bkz. PROGRESS madde 155 FAZ 8 — yeni kayıtta Sözleşme No backend'de otomatik üretilir
        // (AGR-{yıl}-NNNNNN); yalnızca mevcut kayıt güncellenirken gönderilir.
        agreementNo: id ? agreementNo.trim() : undefined,
        version,
        partyType,
        partyId: Number(partyId),
        currency,
        priority: Number(priority) || 100,
        validFrom: `${validFrom}T00:00:00`,
        validTo: validTo ? `${validTo}T00:00:00` : `${todayLocalDate()}T00:00:00`,
        notes: notes || undefined,
        vatIncluded,
        rules: rows.map((r) => ({
          scopeType: r.scopeType,
          scopeId: r.scopeType === 'ALL_PRODUCTS' ? null : r.scopeId ?? null,
          ruleType: r.ruleType,
          minimumQuantity: Number(r.minimumQuantity) || 0,
          maximumQuantity: r.maximumQuantity === null || r.maximumQuantity === undefined ? null : Number(r.maximumQuantity),
          tierEvaluationScope: r.tierEvaluationScope ?? 'LINE_LEVEL',
          value: Number(r.value) || 0,
          currency: r.currency || null,
          calculationOrder: Number(r.calculationOrder) || 1,
          isActive: r.isActive ?? true,
        })),
      }
      const res = id
        ? await apiClient.put<CommercialAgreement>(`/api/v1/pricing/agreements/${id}`, payload)
        : await apiClient.post<CommercialAgreement>('/api/v1/pricing/agreements', payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${res.data.agreementNo} kaydedildi.` })
      navigate('/pricing/agreements')
    } catch (err: any) {
      const d = err.response?.data
      showNotification({
        type: 'error',
        title: d?.errorCode === 'CONFLICTING_PRICING_RULE' ? 'Çakışan Fiyat Kuralı' : 'Kaydedilemedi',
        message: d?.message ?? 'Anlaşma kaydedilemedi.',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: '0.75rem', marginBottom: '1rem' }}>
        <button type="button" className="form-page-back" onClick={() => navigate('/pricing/agreements')}>
          <ArrowLeft size={16} /> Cari Anlaşmalar
        </button>
        <h2 style={{ margin: 0 }}>
          {id ? `Anlaşma: ${agreementNo} v${version}` : 'Yeni Cari Anlaşma'}
          {readOnly && <span className="status-badge status-badge-amber" style={{ marginLeft: '0.5rem' }}>Salt Okunur ({status})</span>}
        </h2>
      </div>

      <form onSubmit={onSubmit}>
        <div className="card">
          <div className="form-grid-2">
            <label>
              Sözleşme No
              <input
                value={id ? agreementNo : 'Otomatik atanacak (AGR-…)'}
                readOnly
                disabled
                title="Sözleşme No kayıt sırasında otomatik üretilir."
              />
            </label>
            <label>
              Cari Tipi
              <select value={partyType} onChange={(e) => { setPartyType(e.target.value as 'CUSTOMER' | 'SUPPLIER'); setPartyId('') }} disabled={!!id || readOnly}>
                <option value="CUSTOMER">Müşteri</option>
                <option value="SUPPLIER">Tedarikçi</option>
              </select>
            </label>
            <label className="form-col-span-2">
              Cari <span style={{ color: 'var(--color-danger)' }}>*</span>
              <SearchableSelect
                options={partyType === 'CUSTOMER' ? customers : suppliers}
                getId={(p: any) => p.id}
                getLabel={(p: any) => p.companyName}
                value={partyId}
                onChange={(v) => setPartyId(v)}
                placeholder="Cari ara..."
                disabled={readOnly}
              />
            </label>
            <label>
              Para Birimi
              <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} maxLength={3} disabled={readOnly} />
            </label>
            <label>
              Öncelik
              <input type="number" value={priority} onChange={(e) => setPriority(e.target.value)} disabled={readOnly} />
              <span className="form-hint">Yüksek öncelik → belgede İSK 1; düşük öncelik → İSK 2.</span>
            </label>
            <label>
              Geçerlilik Başlangıç
              <DateField value={validFrom} onChange={(e) => setValidFrom(e.target.value)} disabled={readOnly} />
            </label>
            <label>
              Geçerlilik Bitiş
              <DateField value={validTo} onChange={(e) => setValidTo(e.target.value)} disabled={readOnly} />
            </label>
            <label className="field-checkbox form-col-span-2">
              <input
                type="checkbox"
                checked={vatIncluded}
                onChange={(e) => setVatIncluded(e.target.checked)}
                disabled={readOnly}
              />
              Sabit fiyat (FIXED_PRICE) değerleri KDV dahil — motor KDV hariç'e çevirir
            </label>
            <label className="form-col-span-2">
              Notlar
              <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} disabled={readOnly} />
            </label>
          </div>
        </div>

        <div className="card" style={{ marginTop: '1rem' }}>
          <h3 style={{ marginTop: 0 }}>İskonto / Fiyat Matrisi ({rows.length})</h3>
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table" style={{ minWidth: '1080px' }}>
              <thead>
                <tr>
                  <th>Kapsam</th>
                  <th>Kapsam Hedefi</th>
                  <th>Kural Tipi</th>
                  <th>Değer</th>
                  <th>Min. Mik.</th>
                  <th>Maks. Mik.</th>
                  <th>Kademe Bazı</th>
                  <th>Sıra</th>
                  <th>Aktif</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.key}>
                    <td>
                      <select value={r.scopeType} onChange={(e) => setRow(r.key, { scopeType: e.target.value as AgreementRule['scopeType'] })} disabled={readOnly}>
                        {SCOPES.map((s) => (
                          <option key={s.v} value={s.v}>{s.label}</option>
                        ))}
                      </select>
                    </td>
                    <td style={{ minWidth: '220px' }}>
                      {r.scopeType === 'ALL_PRODUCTS' ? (
                        <span className="form-hint">Tüm ürünler</span>
                      ) : r.scopeType === 'PRODUCT' ? (
                        <SearchableSelect
                          options={products}
                          getId={(p) => p.id!}
                          getLabel={(p) => `${p.productName}${p.stockCode ? ` (${p.stockCode})` : ''}`}
                          value={r.scopeId ?? ''}
                          onChange={(v) => setRow(r.key, { scopeId: v ? Number(v) : null })}
                          placeholder="Ürün ara..."
                          tableCell
                          disabled={readOnly}
                        />
                      ) : (
                        <SearchableSelect
                          options={categories}
                          getId={(c) => c.id!}
                          getLabel={(c) => c.pathLabel || c.name}
                          value={r.scopeId ?? ''}
                          onChange={(v) => setRow(r.key, { scopeId: v ? Number(v) : null })}
                          placeholder={r.scopeType === 'PRODUCT_GROUP' ? 'Ana kategori ara (alt ağaç dahil)...' : 'Kategori ara...'}
                          tableCell
                          disabled={readOnly}
                        />
                      )}
                    </td>
                    <td>
                      <select value={r.ruleType} onChange={(e) => setRow(r.key, { ruleType: e.target.value as AgreementRule['ruleType'] })} disabled={readOnly}>
                        {RULE_TYPES.map((t) => (
                          <option key={t.v} value={t.v}>{t.label}</option>
                        ))}
                      </select>
                    </td>
                    <td>
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.3rem' }}>
                        <input
                          type="number"
                          step="0.0001"
                          min={r.ruleType === 'DISCOUNT_PERCENT' || r.ruleType === 'QUANTITY_TIER' ? 0 : undefined}
                          max={r.ruleType === 'DISCOUNT_PERCENT' || r.ruleType === 'QUANTITY_TIER' ? 100 : undefined}
                          value={r.value ?? 0}
                          onChange={(e) => setRow(r.key, { value: Number(e.target.value) })}
                          disabled={readOnly || r.ruleType === 'PROMOTIONAL_FREE'}
                          title={valueHint(r.ruleType, currency).title}
                          style={{ width: '92px' }}
                        />
                        <span className="form-hint" style={{ whiteSpace: 'nowrap' }}>{valueHint(r.ruleType, currency).suffix}</span>
                      </span>
                    </td>
                    <td>
                      <input
                        type="number"
                        step="0.0001"
                        value={r.minimumQuantity ?? 0}
                        onChange={(e) => setRow(r.key, { minimumQuantity: Number(e.target.value) })}
                        disabled={readOnly}
                        required={r.ruleType === 'QUANTITY_TIER'}
                        style={{ width: '80px' }}
                      />
                    </td>
                    <td>
                      <input
                        type="number"
                        step="0.0001"
                        value={r.maximumQuantity ?? ''}
                        onChange={(e) => setRow(r.key, { maximumQuantity: e.target.value === '' ? null : Number(e.target.value) })}
                        disabled={readOnly}
                        required={r.ruleType === 'QUANTITY_TIER'}
                        placeholder="∞"
                        style={{ width: '80px' }}
                      />
                    </td>
                    <td>
                      <select value={r.tierEvaluationScope ?? 'LINE_LEVEL'} onChange={(e) => setRow(r.key, { tierEvaluationScope: e.target.value as AgreementRule['tierEvaluationScope'] })} disabled={readOnly || r.ruleType !== 'QUANTITY_TIER'}>
                        <option value="LINE_LEVEL">Satır</option>
                        <option value="DOCUMENT_LEVEL">Belge</option>
                      </select>
                    </td>
                    <td>
                      <input type="number" value={r.calculationOrder ?? 1} onChange={(e) => setRow(r.key, { calculationOrder: Number(e.target.value) })} disabled={readOnly} style={{ width: '55px' }} />
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <input type="checkbox" checked={r.isActive ?? true} onChange={(e) => setRow(r.key, { isActive: e.target.checked })} disabled={readOnly} />
                    </td>
                    <td>
                      {!readOnly && (
                        <button type="button" className="btn-icon" onClick={() => setRows((prev) => prev.filter((x) => x.key !== r.key))}>
                          <Trash2 size={15} />
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!readOnly && (
            <button type="button" className="btn btn-secondary" style={{ marginTop: '0.5rem' }} onClick={addRow}>
              <Plus size={14} /> Kural Ekle
            </button>
          )}
        </div>

        {!readOnly && (
          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              <Save size={15} /> {saving ? 'Kaydediliyor...' : 'Kaydet'}
            </button>
          </div>
        )}
      </form>
    </div>
  )
}
