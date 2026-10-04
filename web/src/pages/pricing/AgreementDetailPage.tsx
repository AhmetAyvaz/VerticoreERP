import { FileSignature, Layers, Plus, Table2, Trash2 } from 'lucide-react'
import { Fragment, useEffect, useMemo, useState, type FormEvent } from 'react'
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
import { LookupField } from '../../components/LookupField'
import { partyLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

/** bkz. PROGRESS madde 126 FAZ 4 - Cari Anlaşma başlık + Anlaşma Fiyat/İskonto Listesi editörü.
 * bkz. UI/UX Yeniden Tasarım Paketi madde 6/7 - "Grup Bazlı Anlaşmalar" artık AYRI bir ekran/route
 * değil: bu form kendi içinde "Cari Türü" (Cari Bazlı / Cari Grubu Bazlı) seçimiyle ikisini de
 * kapsar (route/prop seviyesindeki eski `group` ayrımı kaldırıldı, form-içi state'e taşındı).
 * Ayrıca: boş-durum gate butonu kaldırıldı, Min/Maks Miktar varsayılan gizli (satır bazlı "Kademe
 * Ekle" ikonuyla açılır), "Kademe Bazı" kolonu yalnızca Miktar Kademesi satırlarında dolu, "Cari"
 * alanı tek-kolonlu hale geldi, KDV checkbox'ı KDV Hariç/Dahil ikili seçime döndü. */
type Row = AgreementRule & { key: number }

const RULE_TYPES: { v: AgreementRule['ruleType']; label: string }[] = [
  { v: 'FIXED_PRICE', label: 'Sabit Fiyat' },
  { v: 'DISCOUNT_PERCENT', label: 'Yüzde İskonto' },
  { v: 'DISCOUNT_AMOUNT', label: 'Tutar İskonto' },
  { v: 'QUANTITY_TIER', label: 'Miktar Kademesi (%)' },
  { v: 'PROMOTIONAL_FREE', label: 'Bedelsiz (FOC)' },
  // bkz. Faz S / S1c - fiyat değil, ticari kısıt (vitrin/sipariş kontrolü)
  { v: 'MIN_QUANTITY', label: 'Asgari Adet' },
  { v: 'QUANTITY_STEP', label: 'Adet Adımı (Koli)' },
  { v: 'MIN_CART_AMOUNT', label: 'Asgari Sepet Tutarı' },
  { v: 'CATALOG_VISIBLE', label: 'Katalogda Görünür' },
  { v: 'CATALOG_HIDDEN', label: 'Katalogda Gizli' },
]
/** bkz. Faz S / S1c - geçerli kanal seçenekleri (kural türü ticari kısıtsa gösterilir). */
const CONSTRAINT_TYPES: AgreementRule['ruleType'][] = ['MIN_QUANTITY', 'QUANTITY_STEP', 'MIN_CART_AMOUNT', 'CATALOG_VISIBLE', 'CATALOG_HIDDEN']
const CHANNELS: { v: string; label: string }[] = [
  { v: 'POS', label: 'POS' },
  { v: 'SALES_ORDER', label: 'Satış Siparişi' },
  { v: 'B2B', label: 'B2B' },
  { v: 'B2C', label: 'B2C' },
  { v: 'MARKETPLACE', label: 'Pazaryeri' },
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
    case 'MIN_QUANTITY':
      return { suffix: 'adet', title: 'Bu cari için kapsamdaki üründen en az bu kadar sipariş edilebilir.' }
    case 'QUANTITY_STEP':
      return { suffix: 'adet', title: 'Sipariş adedi bu sayının katı olmalı (koli adedi).' }
    case 'MIN_CART_AMOUNT':
      return { suffix: currency || 'TRY', title: 'Sepet/sipariş toplamı en az bu tutar olmalı (yalnız Tüm Ürünler kapsamı).' }
    case 'CATALOG_VISIBLE':
    case 'CATALOG_HIDDEN':
      return { suffix: '', title: 'Kapsamdaki ürünlerin bu cariye vitrinde görünürlüğü. Değer alınmaz; aynı özgüllükte Gizli kazanır.' }
    default:
      return { suffix: '', title: '' }
  }
}

/**
 * bkz. PROGRESS madde 126 FAZ 4 + madde 158 + UI/UX Paketi madde 6/7 — Cari Anlaşma formu (Grup
 * Bazlı Anlaşmalar da dahil - "Cari Türü" seçimiyle aynı ekranda).
 */
export function AgreementDetailPage() {
  const { id: idParam } = useParams()
  const id = idParam && idParam !== 'new' ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { showNotification } = useNotification()

  const uiBase = '/pricing/agreements'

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
  // bkz. madde 6/7 — "Cari Tipi" (Müşteri/Tedarikçi) ve "Cari Türü" (Cari Bazlı/Cari Grubu Bazlı)
  // artık İKİ AYRI, birbirinden bağımsız seçim; ikisi birlikte `partyType` enum'unu belirler.
  const [partySide, setPartySide] = useState<'CUSTOMER' | 'SUPPLIER'>('CUSTOMER')
  const [partyKind, setPartyKind] = useState<'PARTY' | 'GROUP'>('PARTY')
  const partyType: AgreementPartyType =
    partyKind === 'GROUP' ? (partySide === 'CUSTOMER' ? 'CUSTOMER_GROUP' : 'SUPPLIER_GROUP') : partySide
  const [partyId, setPartyId] = useState<number | ''>('')
  const partyOptions: { id?: number; companyName: string }[] =
    partyKind === 'GROUP'
      ? (partySide === 'CUSTOMER' ? customerGroups : supplierGroups).map((g) => ({ id: g.id, companyName: g.name }))
      : partySide === 'CUSTOMER' ? customers : suppliers
  // bkz. madde 6.3 — header "Para Birimi" alanı formdan kaldırıldı; state, kural değer-suffix'i ve
  // backend'in zorunlu header alanı için içeride tutulur (yeni kayıtta TRY, düzenlemede mevcut değer).
  const [currency, setCurrency] = useState('TRY')
  const [priority, setPriority] = useState('100')
  const [validFrom, setValidFrom] = useState(todayLocalDate())
  const [validTo, setValidTo] = useState('')
  const [notes, setNotes] = useState('')
  const [vatIncluded, setVatIncluded] = useState(false) // bkz. madde 158 F4
  const [rows, setRows] = useState<Row[]>([])
  const [expandedKeys, setExpandedKeys] = useState<Set<number>>(new Set())
  const [saving, setSaving] = useState(false)
  const keyRef = useMemo(() => ({ n: 1 }), [])
  const readOnly = !!id && status !== 'DRAFT' && status !== 'PENDING_APPROVAL'

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data)).catch(() => {})
    apiClient.get<Category[]>('/api/inventory/categories').then((r) => setCategories(r.data)).catch(() => {})
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
    apiClient.get<PartyGroup[]>('/api/customer-groups').then((r) => setCustomerGroups(r.data)).catch(() => {})
    apiClient.get<PartyGroup[]>('/api/supplier-groups').then((r) => setSupplierGroups(r.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<CommercialAgreement>(`/api/v1/pricing/agreements/${id}`).then((res) => {
      const a = res.data
      setAgreementNo(a.agreementNo)
      setVersion(a.version ?? 1)
      setStatus(a.status ?? 'DRAFT')
      setPartySide(a.partyType === 'SUPPLIER' || a.partyType === 'SUPPLIER_GROUP' ? 'SUPPLIER' : 'CUSTOMER')
      setPartyKind(a.partyType === 'CUSTOMER_GROUP' || a.partyType === 'SUPPLIER_GROUP' ? 'GROUP' : 'PARTY')
      setPartyId(a.partyId)
      setCurrency(a.currency ?? 'TRY')
      setPriority(String(a.priority ?? 100))
      setValidFrom((a.validFrom ?? '').slice(0, 10) || todayLocalDate())
      setValidTo((a.validTo ?? '').slice(0, 10))
      setNotes(a.notes ?? '')
      setVatIncluded(!!a.vatIncluded)
      const loadedRows = (a.rules ?? []).map((r) => ({ ...r, key: keyRef.n++ }))
      setRows(loadedRows)
      setExpandedKeys(
        new Set(
          loadedRows
            .filter((r) => (r.minimumQuantity != null && r.minimumQuantity !== 0) || r.maximumQuantity != null)
            .map((r) => r.key),
        ),
      )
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
  const toggleExpand = (key: number) =>
    setExpandedKeys((prev) => {
      const next = new Set(prev)
      if (next.has(key)) next.delete(key)
      else next.add(key)
      return next
    })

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
          validChannels: CONSTRAINT_TYPES.includes(r.ruleType) ? r.validChannels || null : null,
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
          backLabel="Cari Anlaşmalar"
          title={id ? `Anlaşma: ${agreementNo} v${version}` : 'Yeni Cari Anlaşma'}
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
              Cari Tipi
              <select
                value={partySide}
                onChange={(e) => { setPartySide(e.target.value as 'CUSTOMER' | 'SUPPLIER'); setPartyId('') }}
                disabled={!!id || readOnly}
              >
                <option value="CUSTOMER">Müşteri</option>
                <option value="SUPPLIER">Tedarikçi</option>
              </select>
            </label>
            <label>
              Cari Türü
              <select
                value={partyKind}
                onChange={(e) => { setPartyKind(e.target.value as 'PARTY' | 'GROUP'); setPartyId('') }}
                disabled={!!id || readOnly}
                title="Cari Bazlı: tek bir müşteri/tedarikçiye özel anlaşma. Cari Grubu Bazlı: bir müşteri/tedarikçi grubuna özel anlaşma - doğrudan anlaşması olmayan cariler grubunun anlaşmasına düşer."
              >
                <option value="PARTY">Cari Bazlı</option>
                <option value="GROUP">Cari Grubu Bazlı</option>
              </select>
            </label>
            <label>
              {partyKind === 'GROUP' ? (partySide === 'CUSTOMER' ? 'Müşteri Grubu' : 'Tedarikçi Grubu') : 'Cari'}{' '}
              <span style={{ color: 'var(--color-danger)' }}>*</span>
              {/* bkz. PROGRESS madde 234 - GROUP modunda cari grubu (kod/VKN/bakiye alanı YOK,
               * farklı bir entity) tek kolonlu kalır; PARTY modunda gerçek Customer/Supplier
               * dizisiyle 4 kolonlu LookupField kullanılır. */}
              {partyKind === 'GROUP' ? (
                <SearchableSelect
                  options={partyOptions}
                  getId={(p: { id?: number }) => p.id!}
                  getLabel={(p: { companyName: string }) => p.companyName}
                  value={partyId}
                  onChange={(v) => setPartyId(v)}
                  placeholder={partySide === 'CUSTOMER' ? 'Müşteri grubu seçin...' : 'Tedarikçi grubu seçin...'}
                  disabled={readOnly}
                />
              ) : (
                <LookupField
                  options={partySide === 'CUSTOMER' ? customers : suppliers}
                  getId={(p) => p.id!}
                  columns={partyLookupColumns<Customer | Supplier>()}
                  getDisplayLabel={partyDisplayLabel}
                  searchText={partySearchText}
                  value={partyId}
                  onChange={(v) => setPartyId(v)}
                  placeholder="Cari ara..."
                  disabled={readOnly}
                />
              )}
            </label>
            <label>
              Öncelik
              <input type="number" value={priority} onChange={(e) => setPriority(e.target.value)} disabled={readOnly} />
            </label>
            <label>
              Geçerlilik Başlangıç
              <DateField value={validFrom} onChange={(e) => setValidFrom(e.target.value)} disabled={readOnly} />
            </label>
            <label>
              Geçerlilik Bitiş
              <DateField value={validTo} onChange={(e) => setValidTo(e.target.value)} disabled={readOnly} />
            </label>
            <label>
              KDV Durumu
              <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
                <button
                  type="button"
                  className={`btn btn-sm ${!vatIncluded ? 'btn-primary' : 'btn-secondary'}`}
                  onClick={() => setVatIncluded(false)}
                  disabled={readOnly}
                >
                  KDV Hariç
                </button>
                <button
                  type="button"
                  className={`btn btn-sm ${vatIncluded ? 'btn-primary' : 'btn-secondary'}`}
                  onClick={() => setVatIncluded(true)}
                  disabled={readOnly}
                >
                  KDV Dahil
                </button>
              </div>
              <span className="form-hint">Yalnızca Sabit Fiyat (FIXED_PRICE) kural değerleri için geçerlidir.</span>
            </label>
            <label className="form-col-span-3">
              Notlar
              <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} disabled={readOnly} />
            </label>
          </div>
          </FormSectionCard>

          <FormSectionCard
            icon={Table2}
            title={`Anlaşma Fiyat/İskonto Listesi (${rows.length})`}
            helpKey="pricing.agreementRules"
          >
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table" style={{ minWidth: '980px', marginTop: 0 }}>
              <thead>
                <tr>
                  <th style={{ minWidth: '150px' }}>Kapsam</th>
                  <th style={{ minWidth: '220px' }}>Kapsam Hedefi</th>
                  <th style={{ minWidth: '140px' }}>Kural Tipi</th>
                  <th className="num" style={{ minWidth: '130px' }}>Değer</th>
                  <th className="num" style={{ minWidth: '70px' }}>Sıra</th>
                  <th className="center" style={{ minWidth: '60px' }}>Aktif</th>
                  <th className="center" style={{ width: '54px' }} title="Miktar kuralı (Min./Maks. + Kademe Bazı) ekle">
                    Miktar
                  </th>
                  <th style={{ width: '48px' }} />
                </tr>
              </thead>
              <tbody>
                {rows.length === 0 && (
                  <tr>
                    <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)', padding: '1.25rem' }}>
                      Henüz kural eklenmedi.
                    </td>
                  </tr>
                )}
                {rows.map((r) => {
                  const expanded =
                    expandedKeys.has(r.key) ||
                    (r.minimumQuantity != null && r.minimumQuantity !== 0) ||
                    r.maximumQuantity != null
                  return (
                    <Fragment key={r.key}>
                      <tr>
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
                            <LookupField
                              options={products}
                              getId={(p) => p.id!}
                              columns={productLookupColumns}
                              getDisplayLabel={productDisplayLabel}
                              searchText={productSearchText}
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
                          {CONSTRAINT_TYPES.includes(r.ruleType) && (
                            <div className="form-hint" title="Hiçbiri seçili değilse tüm kanallarda geçerli" style={{ display: 'flex', flexWrap: 'wrap', gap: '0.4rem', marginTop: '0.25rem' }}>
                              {CHANNELS.map((ch) => {
                                const selected = (r.validChannels ?? '').split(',').filter(Boolean)
                                return (
                                  <label key={ch.v} style={{ whiteSpace: 'nowrap' }}>
                                    <input
                                      type="checkbox"
                                      checked={selected.includes(ch.v)}
                                      disabled={readOnly}
                                      onChange={(e) =>
                                        setRow(r.key, { validChannels: (e.target.checked ? [...selected, ch.v] : selected.filter((x) => x !== ch.v)).join(',') })
                                      }
                                    />{' '}{ch.label}
                                  </label>
                                )
                              })}
                            </div>
                          )}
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
                              disabled={readOnly || r.ruleType === 'PROMOTIONAL_FREE' || r.ruleType === 'CATALOG_VISIBLE' || r.ruleType === 'CATALOG_HIDDEN'}
                              title={valueHint(r.ruleType, currency).title}
                              style={{ width: '92px', textAlign: 'right' }}
                            />
                            <span className="form-hint" style={{ whiteSpace: 'nowrap' }}>{valueHint(r.ruleType, currency).suffix}</span>
                          </span>
                        </td>
                        <td className="num">
                          <input type="number" value={r.calculationOrder ?? 1} onChange={(e) => setRow(r.key, { calculationOrder: Number(e.target.value) })} disabled={readOnly} style={{ width: '55px', textAlign: 'right' }} />
                        </td>
                        <td className="center">
                          <input type="checkbox" checked={r.isActive ?? true} onChange={(e) => setRow(r.key, { isActive: e.target.checked })} disabled={readOnly} />
                        </td>
                        <td className="center">
                          <button
                            type="button"
                            className="icon-btn"
                            title={expanded ? 'Miktar kuralını gizle' : 'Miktar Kuralı Ekle'}
                            onClick={() => toggleExpand(r.key)}
                          >
                            <Layers size={15} />
                          </button>
                        </td>
                        <td>
                          {!readOnly && (
                            <button type="button" className="btn-icon" onClick={() => setRows((prev) => prev.filter((x) => x.key !== r.key))}>
                              <Trash2 size={15} />
                            </button>
                          )}
                        </td>
                      </tr>
                      {expanded && (
                        <tr className="tier-subrow">
                          <td colSpan={8} style={{ paddingTop: 0, paddingBottom: '0.65rem' }}>
                            <div style={{ display: 'flex', gap: '1rem', alignItems: 'flex-end', paddingLeft: '0.5rem', flexWrap: 'wrap' }}>
                              <label style={{ display: 'flex', flexDirection: 'column', fontSize: '0.78rem', color: 'var(--color-text-muted)' }}>
                                Min. Miktar
                                <input
                                  type="number"
                                  step="0.0001"
                                  value={r.minimumQuantity ?? 0}
                                  onChange={(e) => setRow(r.key, { minimumQuantity: Number(e.target.value) })}
                                  disabled={readOnly}
                                  required={r.ruleType === 'QUANTITY_TIER'}
                                  style={{ width: '110px', textAlign: 'right', marginTop: '0.2rem' }}
                                />
                              </label>
                              <label style={{ display: 'flex', flexDirection: 'column', fontSize: '0.78rem', color: 'var(--color-text-muted)' }}>
                                Maks. Miktar
                                <input
                                  type="number"
                                  step="0.0001"
                                  value={r.maximumQuantity ?? ''}
                                  onChange={(e) => setRow(r.key, { maximumQuantity: e.target.value === '' ? null : Number(e.target.value) })}
                                  disabled={readOnly}
                                  required={r.ruleType === 'QUANTITY_TIER'}
                                  placeholder="∞"
                                  style={{ width: '110px', textAlign: 'right', marginTop: '0.2rem' }}
                                />
                              </label>
                              {r.ruleType === 'QUANTITY_TIER' && (
                                <label style={{ display: 'flex', flexDirection: 'column', fontSize: '0.78rem', color: 'var(--color-text-muted)' }}>
                                  Kademe Bazı
                                  <select
                                    value={r.tierEvaluationScope ?? 'LINE_LEVEL'}
                                    onChange={(e) => setRow(r.key, { tierEvaluationScope: e.target.value as AgreementRule['tierEvaluationScope'] })}
                                    disabled={readOnly}
                                    title="Satır: yalnızca bu satırın miktarına bakılır. Belge: belgedeki aynı ürünün toplam miktarına bakılır."
                                    style={{ marginTop: '0.2rem' }}
                                  >
                                    <option value="LINE_LEVEL">Satır Miktarı</option>
                                    <option value="DOCUMENT_LEVEL">Belge Toplam Miktarı</option>
                                  </select>
                                </label>
                              )}
                            </div>
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  )
                })}
              </tbody>
            </table>
          </div>
          {!readOnly && (
            <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: '0.75rem' }} onClick={addRow}>
              <Plus size={14} /> Kural Ekle
            </button>
          )}
          </FormSectionCard>
        </div>
      </form>
    </div>
  )
}
