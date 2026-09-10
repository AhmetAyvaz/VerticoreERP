import { FileSignature, Plus, Table2, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type {
  AgreementPartyType,
  AgreementRule,
  Category,
  CommercialAgreement,
  Customer,
  PartyGroup,
  Product,
  Supplier,
} from '../../api/types'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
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
/** bkz. PROGRESS madde 158 — CATEGORY = seçilen kategoriye TAM eşleşen ürünler; PRODUCT_GROUP =
 * seçilen kategori + TÜM alt kategorilerindeki ürünler (daha geniş, daha yüksek spesiflik). */
const SCOPES: { v: AgreementRule['scopeType']; label: string; hint: string }[] = [
  { v: 'ALL_PRODUCTS', label: 'Tüm Ürünler', hint: 'Kural katalogdaki tüm ürünlere uygulanır.' },
  { v: 'PRODUCT', label: 'Ürün', hint: 'Kural yalnızca seçilen tek ürüne uygulanır (en spesifik).' },
  { v: 'CATEGORY', label: 'Kategori (Tam Eşleşme)', hint: 'Kural yalnızca kategorisi TAM olarak seçilen kategori olan ürünlere uygulanır.' },
  { v: 'PRODUCT_GROUP', label: 'Kategori + Alt Kategoriler', hint: 'Kural seçilen kategori VE tüm alt kategorilerindeki ürünlere uygulanır.' },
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

/**
 * bkz. PROGRESS madde 126 FAZ 4 + madde 158 — Cari Anlaşma / Grup Bazlı Anlaşma formu.
 * {@code group=true} iken taraf = müşteri/tedarikçi GRUBU (party_groups); Pricing Engine cariye
 * doğrudan anlaşma yoksa grup anlaşmasına düşer.
 */
export function AgreementDetailPage({ group = false }: { group?: boolean } = {}) {
  const { id: idParam } = useParams()
  const id = idParam && idParam !== 'new' ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const uiBase = group ? '/pricing/group-agreements' : '/pricing/agreements'
  const backLabel = group ? 'Grup Bazlı Anlaşmalar' : 'Cari Anlaşmalar'

  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [customerGroups, setCustomerGroups] = useState<PartyGroup[]>([])
  const [supplierGroups, setSupplierGroups] = useState<PartyGroup[]>([])
  // bkz. PROGRESS madde 155 FAZ 8 — dinamik Kapsam seçimi için ürün + kategori listeleri.
  const [products, setProducts] = useState<Product[]>([])
  const [categories, setCategories] = useState<Category[]>([])

  const [agreementNo, setAgreementNo] = useState('')
  const [version, setVersion] = useState(1)
  const [status, setStatus] = useState('DRAFT')
  const [partyType, setPartyType] = useState<AgreementPartyType>(group ? 'CUSTOMER_GROUP' : 'CUSTOMER')
  const [partyId, setPartyId] = useState<number | ''>('')
  const isCustomerSide = partyType === 'CUSTOMER' || partyType === 'CUSTOMER_GROUP'
  const partyOptions: { id?: number; companyName: string }[] = group
    ? (isCustomerSide ? customerGroups : supplierGroups).map((g) => ({ id: g.id, companyName: g.name }))
    : (isCustomerSide ? customers : suppliers)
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
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data)).catch(() => {})
    apiClient.get<Category[]>('/api/inventory/categories').then((r) => setCategories(r.data)).catch(() => {})
    if (group) {
      apiClient.get<PartyGroup[]>('/api/customer-groups').then((r) => setCustomerGroups(r.data)).catch(() => {})
      apiClient.get<PartyGroup[]>('/api/supplier-groups').then((r) => setSupplierGroups(r.data)).catch(() => {})
    } else {
      apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
      apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
    }
  }, [group])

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
      navigate(uiBase)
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
      <form id="agreement-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute={uiBase}
          backLabel={backLabel}
          title={id ? `Anlaşma: ${agreementNo} v${version}` : group ? 'Yeni Grup Bazlı Anlaşma' : 'Yeni Cari Anlaşma'}
          formId="agreement-form"
          saving={saving}
          hideSave={readOnly}
          extraActions={
            readOnly ? (
              <span className="status-badge status-badge-amber">Salt Okunur ({status})</span>
            ) : undefined
          }
        />

        <div className="form-page-body">
          <FormSectionCard icon={FileSignature} title="Anlaşma Bilgileri">
          <div className="form-grid-3">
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
              {group ? 'Grup Tipi' : 'Cari Tipi'}
              <select
                value={partyType}
                onChange={(e) => { setPartyType(e.target.value as AgreementPartyType); setPartyId('') }}
                disabled={!!id || readOnly}
              >
                {group ? (
                  <>
                    <option value="CUSTOMER_GROUP">Müşteri Grubu</option>
                    <option value="SUPPLIER_GROUP">Tedarikçi Grubu</option>
                  </>
                ) : (
                  <>
                    <option value="CUSTOMER">Müşteri</option>
                    <option value="SUPPLIER">Tedarikçi</option>
                  </>
                )}
              </select>
            </label>
            <label className="form-col-span-3">
              {group ? (isCustomerSide ? 'Müşteri Grubu' : 'Tedarikçi Grubu') : 'Cari'}{' '}
              <span style={{ color: 'var(--color-danger)' }}>*</span>
              <SearchableSelect
                options={partyOptions}
                getId={(p: { id?: number }) => p.id!}
                getLabel={(p: { companyName: string }) => p.companyName}
                value={partyId}
                onChange={(v) => setPartyId(v)}
                placeholder={group ? (isCustomerSide ? 'Müşteri grubu seçin...' : 'Tedarikçi grubu seçin...') : 'Cari ara...'}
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
              <span className="form-hint">
                Küçük sayı daha yüksek önceliğe sahiptir (örn. 1 &gt; 10). Aynı ürün/kapsam için birden
                fazla anlaşma kuralı eşleşirse önceliği yüksek olan uygulanır.
              </span>
            </label>
            <label>
              Geçerlilik Başlangıç
              <DateField value={validFrom} onChange={(e) => setValidFrom(e.target.value)} disabled={readOnly} />
            </label>
            <label>
              Geçerlilik Bitiş
              <DateField value={validTo} onChange={(e) => setValidTo(e.target.value)} disabled={readOnly} />
            </label>
            <label className="field-checkbox form-col-span-3">
              <input
                type="checkbox"
                checked={vatIncluded}
                onChange={(e) => setVatIncluded(e.target.checked)}
                disabled={readOnly}
              />
              Sabit fiyat (FIXED_PRICE) değerleri KDV dahil — motor KDV hariç'e çevirir
            </label>
            <label className="form-col-span-3">
              Notlar
              <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} disabled={readOnly} />
            </label>
          </div>
          </FormSectionCard>

          <FormSectionCard
            icon={Table2}
            title={`İskonto / Fiyat Matrisi (${rows.length})`}
            description="Her satır bir fiyat/iskonto kuralıdır. KAPSAM ile kuralın hangi ürünlere uygulanacağını, KURAL TİPİ ile de nasıl bir fiyat etkisi olacağını belirlersiniz. Boş bırakırsanız kural TÜM ürünlere uygulanır."
          >
          {rows.length === 0 ? (
            <div className="matrix-empty">
              <p>Henüz kural eklenmedi. Başlamak için "+ Kural Ekle" butonuna basın.</p>
              {!readOnly && (
                <button type="button" className="btn btn-primary btn-sm" onClick={addRow}>
                  <Plus size={14} /> Kural Ekle
                </button>
              )}
            </div>
          ) : (
          <>
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table" style={{ minWidth: '1080px', marginTop: 0 }}>
              <thead>
                <tr>
                  <th style={{ minWidth: '150px' }}>Kapsam</th>
                  <th style={{ minWidth: '220px' }}>Kapsam Hedefi</th>
                  <th style={{ minWidth: '140px' }}>Kural Tipi</th>
                  <th className="num" style={{ minWidth: '130px' }}>Değer</th>
                  <th className="num" style={{ minWidth: '90px' }}>Min. Mik.</th>
                  <th className="num" style={{ minWidth: '90px' }}>Maks. Mik.</th>
                  <th style={{ minWidth: '110px' }} title="Miktar kontrolünün 'Satır Miktarı'na mı yoksa belgedeki aynı ürünün 'Toplam Miktarı'na mı bakacağını belirler.">
                    Kademe Bazı
                  </th>
                  <th className="num" style={{ minWidth: '70px' }}>Sıra</th>
                  <th className="center" style={{ minWidth: '60px' }}>Aktif</th>
                  <th style={{ width: '48px' }} />
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.key}>
                    <td>
                      <select
                        value={r.scopeType}
                        onChange={(e) => setRow(r.key, { scopeType: e.target.value as AgreementRule['scopeType'], scopeId: null })}
                        disabled={readOnly}
                        title={SCOPES.find((s) => s.v === r.scopeType)?.hint}
                      >
                        {SCOPES.map((s) => (
                          <option key={s.v} value={s.v} title={s.hint}>{s.label}</option>
                        ))}
                      </select>
                    </td>
                    <td style={{ minWidth: '220px' }}>
                      {r.scopeType === 'ALL_PRODUCTS' ? (
                        <span className="form-hint">Tüm ürünler kapsama dahil</span>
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
                          placeholder={r.scopeType === 'PRODUCT_GROUP' ? 'Kategori ara (alt kategoriler dahil)...' : 'Kategori ara (tam eşleşme)...'}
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
                    <td className="num">
                      <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.3rem', justifyContent: 'flex-end' }}>
                        <input
                          type="number"
                          step="0.0001"
                          min={r.ruleType === 'DISCOUNT_PERCENT' || r.ruleType === 'QUANTITY_TIER' ? 0 : undefined}
                          max={r.ruleType === 'DISCOUNT_PERCENT' || r.ruleType === 'QUANTITY_TIER' ? 100 : undefined}
                          value={r.value ?? 0}
                          onChange={(e) => setRow(r.key, { value: Number(e.target.value) })}
                          disabled={readOnly || r.ruleType === 'PROMOTIONAL_FREE'}
                          title={valueHint(r.ruleType, currency).title}
                          style={{ width: '92px', textAlign: 'right' }}
                        />
                        <span className="form-hint" style={{ whiteSpace: 'nowrap' }}>{valueHint(r.ruleType, currency).suffix}</span>
                      </span>
                    </td>
                    <td className="num">
                      <input
                        type="number"
                        step="0.0001"
                        value={r.minimumQuantity ?? 0}
                        onChange={(e) => setRow(r.key, { minimumQuantity: Number(e.target.value) })}
                        disabled={readOnly}
                        required={r.ruleType === 'QUANTITY_TIER'}
                        style={{ width: '80px', textAlign: 'right' }}
                      />
                    </td>
                    <td className="num">
                      <input
                        type="number"
                        step="0.0001"
                        value={r.maximumQuantity ?? ''}
                        onChange={(e) => setRow(r.key, { maximumQuantity: e.target.value === '' ? null : Number(e.target.value) })}
                        disabled={readOnly}
                        required={r.ruleType === 'QUANTITY_TIER'}
                        placeholder="∞"
                        style={{ width: '80px', textAlign: 'right' }}
                      />
                    </td>
                    <td>
                      <select
                        value={r.tierEvaluationScope ?? 'LINE_LEVEL'}
                        onChange={(e) => setRow(r.key, { tierEvaluationScope: e.target.value as AgreementRule['tierEvaluationScope'] })}
                        disabled={readOnly || r.ruleType !== 'QUANTITY_TIER'}
                        title="Satır: yalnızca bu satırın miktarına bakılır. Belge: belgedeki aynı ürünün toplam miktarına bakılır."
                      >
                        <option value="LINE_LEVEL">Satır Miktarı</option>
                        <option value="DOCUMENT_LEVEL">Belge Toplam Miktarı</option>
                      </select>
                    </td>
                    <td className="num">
                      <input type="number" value={r.calculationOrder ?? 1} onChange={(e) => setRow(r.key, { calculationOrder: Number(e.target.value) })} disabled={readOnly} style={{ width: '55px', textAlign: 'right' }} />
                    </td>
                    <td className="center">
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
            <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: '0.75rem' }} onClick={addRow}>
              <Plus size={14} /> Kural Ekle
            </button>
          )}
          </>
          )}
          </FormSectionCard>
        </div>
      </form>
    </div>
  )
}
