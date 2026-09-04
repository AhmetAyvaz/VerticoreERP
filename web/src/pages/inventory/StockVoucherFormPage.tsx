import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type {
  Customer,
  Product,
  StockVoucher,
  StockVoucherType,
  Supplier,
  Warehouse,
  WarehouseLocation,
} from '../../api/types'
import { FormSectionCard } from '../../components/FormSectionCard'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { todayLocalDate } from '../../utils/date'

/**
 * bkz. PROGRESS madde 138 - Merkezi Stok Fişi girişi artık MODAL DEĞİL, Yevmiye Fişi ekranı
 * standardında tam-sayfa form (`/inventory/vouchers/new` + `/inventory/vouchers/edit/:id`).
 * Fiş türüne göre üst alanlar VE kalem tablosu kolonları dinamik değişir. İkon/emoji YOKTUR.
 *
 * <p>Aksiyonlar: [Taslak Olarak Kaydet] (DRAFT bırakır) ve [Onayla & İşle] (kaydeder + hemen
 * `/approve` çağırır → stok + yevmiye + irsaliye tek atomik işlemde). ONAYLANDI/İPTAL fiş
 * yalnızca salt-okunur açılır.
 */

type CreatableType = Exclude<StockVoucherType, 'COUNT_DIFF'>

const TYPE_OPTIONS: { value: CreatableType; label: string; hint: string }[] = [
  { value: 'SCRAP', label: 'Fire / Zayi / İmha', hint: 'Stok çıkışı + maliyet üzerinden zarar/gider yevmiyesi (KDV 30/c opsiyonel).' },
  { value: 'CONSIGNMENT', label: 'Konsinye', hint: 'Cari ile konsinye giriş/çıkış - onayda resmi Konsinye İrsaliyesi kesilir.' },
  { value: 'TRANSFER', label: 'Depolar Arası Transfer', hint: 'Çıkış deposundan hedef depoya - muhasebe etkisi yok.' },
  { value: 'LOCATION_TRANSFER', label: 'Depo İçi Lokasyon Transferi', hint: 'Genel depo stoğu DEĞİŞMEZ; yalnızca depo içi lokasyon bakiyeleri güncellenir.' },
  { value: 'OPENING', label: 'Stok Açılış / Manuel Düzeltme', hint: 'Dönem açılışı veya elle stok düzeltmesi (yön: giriş/çıkış).' },
]

const ALL_TYPE_LABELS: Record<StockVoucherType, string> = {
  SCRAP: 'Fire / Zayi / İmha',
  CONSIGNMENT: 'Konsinye',
  TRANSFER: 'Depolar Arası Transfer',
  LOCATION_TRANSFER: 'Depo İçi Lokasyon Transferi',
  OPENING: 'Stok Açılış / Manuel Düzeltme',
  COUNT_DIFF: 'Sayım Farkı',
}

const SCRAP_REASONS = [
  { v: 'FIRE', l: 'Fire' },
  { v: 'BOZULMA', l: 'Bozulma' },
  { v: 'SKT_GECTI', l: 'SKT Geçti' },
  { v: 'CALINTI_KAYIP', l: 'Çalıntı / Kayıp' },
  { v: 'RESMI_IMHA', l: 'Resmi İmha' },
]

interface Row {
  productId: number | ''
  quantity: string
  unitCost: string
  vatRate: string
  sourceLocationId: number | ''
  targetLocationId: number | ''
  lineNote: string
}

const emptyRow: Row = { productId: '', quantity: '', unitCost: '', vatRate: '', sourceLocationId: '', targetLocationId: '', lineNote: '' }

export function StockVoucherFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { showNotification } = useNotification()

  const [loaded, setLoaded] = useState(!id)
  const [status, setStatus] = useState<string>('DRAFT')
  const [voucherNo, setVoucherNo] = useState<string | undefined>()
  const [saving, setSaving] = useState<'' | 'draft' | 'approve'>('')

  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [locations, setLocations] = useState<WarehouseLocation[]>([])

  const [voucherType, setVoucherType] = useState<CreatableType>('SCRAP')
  const [voucherDate, setVoucherDate] = useState(todayLocalDate())
  const [direction, setDirection] = useState<'IN' | 'OUT'>('OUT')
  const [warehouseId, setWarehouseId] = useState<number | ''>(
    searchParams.get('warehouseId') ? Number(searchParams.get('warehouseId')) : '',
  )
  const [sourceWarehouseId, setSourceWarehouseId] = useState<number | ''>('')
  const [targetWarehouseId, setTargetWarehouseId] = useState<number | ''>('')
  const [partyType, setPartyType] = useState<'CUSTOMER' | 'SUPPLIER'>('CUSTOMER')
  const [partyId, setPartyId] = useState<number | ''>('')
  const [reasonCode, setReasonCode] = useState('FIRE')
  const [referenceNo, setReferenceNo] = useState('')
  const [vatAdjustment, setVatAdjustment] = useState(true)
  const [inventoryCountId, setInventoryCountId] = useState<number | undefined>()
  const [notes, setNotes] = useState('')
  const [rows, setRows] = useState<Row[]>([{ ...emptyRow }])

  const readOnly = status !== 'DRAFT'

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data.filter((w) => w.isActive !== false)))
    apiClient.get<Customer[]>('/api/sales/customers').then((r) => setCustomers(r.data)).catch(() => {})
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!id) return
    apiClient.get<StockVoucher>(`/api/inventory/vouchers/${id}`).then((r) => {
      const v = r.data
      setStatus(v.status ?? 'DRAFT')
      setVoucherNo(v.voucherNo)
      setVoucherType((v.voucherType as CreatableType) ?? 'SCRAP')
      setVoucherDate(v.voucherDate ?? todayLocalDate())
      setDirection((v.direction as 'IN' | 'OUT') ?? 'OUT')
      setWarehouseId(v.warehouseId ?? '')
      setSourceWarehouseId(v.sourceWarehouseId ?? '')
      setTargetWarehouseId(v.targetWarehouseId ?? '')
      setPartyType((v.partyType as 'CUSTOMER' | 'SUPPLIER') ?? 'CUSTOMER')
      setPartyId(v.partyId ?? '')
      setReasonCode(v.reasonCode ?? 'FIRE')
      setReferenceNo(v.referenceNo ?? '')
      setVatAdjustment(v.vatAdjustment ?? true)
      setInventoryCountId(v.inventoryCountId)
      setNotes(v.notes ?? '')
      setRows(
        v.items?.length
          ? v.items.map((it) => ({
              productId: it.productId,
              quantity: String(it.quantity ?? ''),
              unitCost: it.unitCost ? String(it.unitCost) : '',
              vatRate: it.vatRate ? String(it.vatRate) : '',
              sourceLocationId: it.sourceLocationId ?? '',
              targetLocationId: it.targetLocationId ?? '',
              lineNote: it.lineNote ?? '',
            }))
          : [{ ...emptyRow }],
      )
      setLoaded(true)
    })
  }, [id])

  // Konsinye yön → cari tipi.
  useEffect(() => {
    if (voucherType === 'CONSIGNMENT') setPartyType(direction === 'OUT' ? 'CUSTOMER' : 'SUPPLIER')
  }, [voucherType, direction])
  useEffect(() => {
    if (voucherType === 'SCRAP') setDirection('OUT')
  }, [voucherType])

  // LOCATION_TRANSFER: seçili depo lokasyonlarını çek.
  useEffect(() => {
    if (voucherType !== 'LOCATION_TRANSFER' || !warehouseId) {
      setLocations([])
      return
    }
    apiClient
      .get<WarehouseLocation[]>('/api/inventory/warehouse-locations', { params: { warehouseId } })
      .then((r) => setLocations(r.data.filter((l) => l.isActive !== false)))
      .catch(() => setLocations([]))
  }, [voucherType, warehouseId])

  const isLocationTransfer = voucherType === 'LOCATION_TRANSFER'
  const isWarehouseTransfer = voucherType === 'TRANSFER'
  const costRelevant = voucherType === 'SCRAP' || voucherType === 'CONSIGNMENT' || voucherType === 'OPENING'
  const unitCostEditable = voucherType === 'OPENING'
  const showVat = voucherType === 'SCRAP' && vatAdjustment

  const updateRow = (i: number, patch: Partial<Row>) => setRows((prev) => prev.map((r, idx) => (idx === i ? { ...r, ...patch } : r)))
  const addRow = () => setRows((prev) => [...prev, { ...emptyRow }])
  const removeRow = (i: number) => setRows((prev) => (prev.length === 1 ? prev : prev.filter((_, idx) => idx !== i)))

  const onProductChange = (i: number, productId: number) => {
    const p = products.find((x) => x.id === productId)
    updateRow(i, {
      productId,
      unitCost:
        voucherType === 'OPENING'
          ? String(p?.purchasePrice ?? '')
          : String(p?.movingAvgCost ?? p?.purchasePrice ?? ''),
    })
  }

  const parties = partyType === 'CUSTOMER' ? customers : suppliers
  const partyLabel = (p: Customer | Supplier) => {
    const code = partyType === 'CUSTOMER' ? (p as Customer).customerCode : (p as Supplier).supplierCode
    return code ? `${p.companyName} (${code})` : p.companyName
  }

  const validRows = rows.filter((r) => r.productId !== '' && Number(r.quantity) > 0)

  const canSave = useMemo(() => {
    if (readOnly || validRows.length === 0) return false
    if (isWarehouseTransfer) {
      return sourceWarehouseId !== '' && targetWarehouseId !== '' && sourceWarehouseId !== targetWarehouseId
    }
    if (voucherType === 'CONSIGNMENT') return partyId !== '' && warehouseId !== ''
    if (isLocationTransfer) {
      return (
        warehouseId !== '' &&
        validRows.every(
          (r) => r.sourceLocationId !== '' && r.targetLocationId !== '' && r.sourceLocationId !== r.targetLocationId,
        )
      )
    }
    return warehouseId !== ''
  }, [readOnly, validRows, isWarehouseTransfer, sourceWarehouseId, targetWarehouseId, voucherType, partyId, warehouseId, isLocationTransfer])

  const buildPayload = () => {
    const header: StockVoucher = {
      voucherType,
      voucherDate,
      direction: isWarehouseTransfer ? 'OUT' : direction,
      warehouseId: isWarehouseTransfer ? undefined : Number(warehouseId),
      sourceWarehouseId: isWarehouseTransfer ? Number(sourceWarehouseId) : undefined,
      targetWarehouseId: isWarehouseTransfer ? Number(targetWarehouseId) : undefined,
      partyType: voucherType === 'CONSIGNMENT' ? partyType : undefined,
      partyId: voucherType === 'CONSIGNMENT' ? Number(partyId) : undefined,
      reasonCode: voucherType === 'SCRAP' ? reasonCode : undefined,
      referenceNo: voucherType === 'SCRAP' ? referenceNo || undefined : undefined,
      vatAdjustment: voucherType === 'SCRAP' ? vatAdjustment : false,
      notes: notes || undefined,
      items: [],
    }
    const items = validRows.map((r) => ({
      productId: Number(r.productId),
      quantity: Number(r.quantity),
      unitCost: costRelevant && r.unitCost ? Number(r.unitCost) : undefined,
      vatRate: showVat && r.vatRate ? Number(r.vatRate) : undefined,
      sourceLocationId: isLocationTransfer && r.sourceLocationId !== '' ? Number(r.sourceLocationId) : undefined,
      targetLocationId: isLocationTransfer && r.targetLocationId !== '' ? Number(r.targetLocationId) : undefined,
      lineNote: r.lineNote || undefined,
    }))
    return { header, items }
  }

  const persist = async () => {
    const body = buildPayload()
    if (id) {
      await apiClient.put(`/api/inventory/vouchers/${id}`, body)
      return id
    }
    const res = await apiClient.post<StockVoucher>('/api/inventory/vouchers', body)
    return res.data.id!
  }

  const saveDraft = async () => {
    if (!canSave) return
    setSaving('draft')
    try {
      await persist()
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Stok fişi TASLAK olarak kaydedildi.' })
      navigate('/inventory/vouchers')
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Fiş kaydedilemedi' })
    } finally {
      setSaving('')
    }
  }

  const saveAndApprove = async () => {
    if (!canSave) return
    setSaving('approve')
    try {
      const voucherId = await persist()
      await apiClient.post(`/api/inventory/vouchers/${voucherId}/approve`)
      showNotification({ type: 'success', title: 'Onaylandı', message: 'Fiş onaylandı: stok + muhasebe kayıtları işlendi.' })
      navigate('/inventory/vouchers')
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({
        type: 'error',
        title: 'Onaylanamadı',
        message: e.response?.data?.message ?? 'Fiş kaydedildi ancak onay başarısız oldu. Listeden düzeltip tekrar deneyin.',
      })
      navigate('/inventory/vouchers')
    } finally {
      setSaving('')
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor...</p>

  const title = id ? `Stok Fişi ${readOnly ? 'Görüntüle' : 'Düzenle'}${voucherNo ? ` · ${voucherNo}` : ''}` : 'Yeni Stok Fişi'

  return (
    <div className="form-page">
      <div className="form-page-header">
        <div className="form-page-header-left">
          <button type="button" className="form-page-back" onClick={() => navigate('/inventory/vouchers')}>
            ← Stok Fiş Listesine Dön
          </button>
          <h2 className="form-page-title">{title}</h2>
        </div>
        <div className="form-page-actions">
          <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/vouchers')}>
            {readOnly ? 'Kapat' : 'Vazgeç'}
          </button>
          {!readOnly && (
            <>
              <button type="button" className="btn btn-secondary" onClick={saveDraft} disabled={!canSave || saving !== ''}>
                {saving === 'draft' ? 'Kaydediliyor...' : 'Taslak Olarak Kaydet'}
              </button>
              <button type="button" className="btn btn-primary" onClick={saveAndApprove} disabled={!canSave || saving !== ''}>
                {saving === 'approve' ? 'İşleniyor...' : 'Onayla & İşle'}
              </button>
            </>
          )}
        </div>
      </div>

      <div className="form-page-body">
        <fieldset disabled={readOnly} style={{ border: 0, padding: 0, margin: 0 }}>
          <FormSectionCard title="Fiş Bilgileri">
            <div className="form-grid-3">
              <label>
                Fiş Türü
                {id ? (
                  <input value={ALL_TYPE_LABELS[voucherType as StockVoucherType] ?? voucherType} disabled />
                ) : (
                  <select value={voucherType} onChange={(e) => setVoucherType(e.target.value as CreatableType)}>
                    {TYPE_OPTIONS.map((t) => (
                      <option key={t.value} value={t.value}>
                        {t.label}
                      </option>
                    ))}
                  </select>
                )}
              </label>
              <label>
                Fiş Tarihi
                <input type="date" value={voucherDate} onChange={(e) => setVoucherDate(e.target.value)} />
              </label>
              <p className="form-hint" style={{ alignSelf: 'end', margin: 0 }}>
                {TYPE_OPTIONS.find((t) => t.value === voucherType)?.hint}
              </p>
            </div>

            {voucherType === 'CONSIGNMENT' && (
              <div className="form-grid-3">
                <label>
                  İşlem Yönü
                  <select value={direction} onChange={(e) => setDirection(e.target.value as 'IN' | 'OUT')}>
                    <option value="OUT">Çıkış — Bizim malımız cariye</option>
                    <option value="IN">Giriş — Cari malı bize</option>
                  </select>
                </label>
                <label>
                  İlişkili Cari ({partyType === 'CUSTOMER' ? 'Müşteri' : 'Tedarikçi'})
                  <SearchableSelect
                    value={partyId}
                    onChange={(v) => setPartyId(v)}
                    options={parties}
                    getId={(p) => p.id ?? 0}
                    getLabel={partyLabel}
                    placeholder="Cari seç..."
                  />
                </label>
                <label>
                  Depo
                  <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
                    <option value="">Seçiniz...</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
            )}

            {voucherType === 'SCRAP' && (
              <div className="form-grid-3">
                <label>
                  Hareket Nedeni
                  <select value={reasonCode} onChange={(e) => setReasonCode(e.target.value)}>
                    {SCRAP_REASONS.map((r) => (
                      <option key={r.v} value={r.v}>
                        {r.l}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Referans Belge No
                  <input value={referenceNo} onChange={(e) => setReferenceNo(e.target.value)} placeholder="Takdir / imha tutanağı no (opsiyonel)" />
                </label>
                <label>
                  Depo
                  <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
                    <option value="">Seçiniz...</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="field-checkbox" style={{ gridColumn: '1 / -1' }}>
                  <input type="checkbox" checked={vatAdjustment} onChange={(e) => setVatAdjustment(e.target.checked)} />
                  KDV Düzeltmesi (KDVK 30/c) — belgeli zayi ise işareti kaldırın. İşaretliyse onayda 391 Hesaplanan KDV satırı
                  ürün kartının varsayılan alış KDV oranıyla eklenir.
                </label>
              </div>
            )}

            {isWarehouseTransfer && (
              <div className="form-grid-3">
                <label>
                  Çıkış Deposu (Kaynak)
                  <select value={sourceWarehouseId} onChange={(e) => setSourceWarehouseId(e.target.value ? Number(e.target.value) : '')}>
                    <option value="">Seçiniz...</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Hedef Depo
                  <select value={targetWarehouseId} onChange={(e) => setTargetWarehouseId(e.target.value ? Number(e.target.value) : '')}>
                    <option value="">Seçiniz...</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </label>
                {sourceWarehouseId !== '' && sourceWarehouseId === targetWarehouseId && (
                  <div className="form-error" style={{ alignSelf: 'end' }}>Kaynak ve hedef depo aynı olamaz.</div>
                )}
              </div>
            )}

            {isLocationTransfer && (
              <div className="form-grid-3">
                <label>
                  Depo
                  <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
                    <option value="">Seçiniz...</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </label>
                <p className="form-hint" style={{ alignSelf: 'end', margin: 0 }}>
                  {warehouseId === ''
                    ? 'Depo seçince satırlarda Kaynak/Hedef Lokasyon kolonları açılır.'
                    : `${locations.length} lokasyon tanımlı. Genel depo stoğu değişmez.`}
                </p>
              </div>
            )}

            {voucherType === 'OPENING' && (
              <div className="form-grid-3">
                <label>
                  İşlem Yönü
                  <select value={direction} onChange={(e) => setDirection(e.target.value as 'IN' | 'OUT')}>
                    <option value="IN">Giriş — Stok arttır</option>
                    <option value="OUT">Çıkış — Stok azalt</option>
                  </select>
                </label>
                <label>
                  Depo
                  <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value ? Number(e.target.value) : '')}>
                    <option value="">Seçiniz...</option>
                    {warehouses.map((w) => (
                      <option key={w.id} value={w.id}>
                        {w.warehouseName}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
            )}

            {id && inventoryCountId && (
              <p className="form-hint">İlişkili Sayım Fiş No: #{inventoryCountId} (Stok Sayım Panelinden otomatik oluşturuldu)</p>
            )}
          </FormSectionCard>

          <FormSectionCard title="Kalemler">
            <div style={{ width: '100%', overflowX: 'auto' }}>
              <table className="items-table" style={{ tableLayout: 'fixed', minWidth: isLocationTransfer ? '1000px' : '820px' }}>
                <thead>
                  <tr>
                    <th style={{ width: isLocationTransfer ? '24%' : '30%' }}>Stok Kodu / Adı</th>
                    <th style={{ width: '10%' }}>Miktar</th>
                    <th style={{ width: '8%' }}>Birim</th>
                    {costRelevant && <th style={{ width: '12%' }}>Birim Fiyat</th>}
                    {costRelevant && <th style={{ width: '12%' }}>Toplam Tutar</th>}
                    {showVat && <th style={{ width: '8%' }}>KDV %</th>}
                    {isLocationTransfer && <th style={{ width: '17%' }}>Kaynak Lokasyon</th>}
                    {isLocationTransfer && <th style={{ width: '17%' }}>Hedef Lokasyon</th>}
                    <th>Açıklama</th>
                    <th style={{ width: '36px' }} />
                  </tr>
                </thead>
                <tbody>
                  {rows.map((row, i) => {
                    const product = products.find((p) => p.id === row.productId)
                    const lineTotal = (Number(row.quantity) || 0) * (Number(row.unitCost) || 0)
                    return (
                      <tr key={i}>
                        <td>
                          <SearchableSelect
                            value={row.productId}
                            onChange={(pid) => onProductChange(i, pid)}
                            options={products}
                            getId={(p) => p.id ?? 0}
                            getLabel={(p) => `${p.stockCode ?? ''} — ${p.productName ?? ''}`}
                            placeholder="Ürün ara..."
                            tableCell
                          />
                        </td>
                        <td>
                          <input
                            type="number"
                            min="0"
                            step="0.001"
                            value={row.quantity}
                            onChange={(e) => updateRow(i, { quantity: e.target.value })}
                          />
                        </td>
                        <td>{product?.unit ?? '-'}</td>
                        {costRelevant && (
                          <td>
                            <input
                              type="number"
                              min="0"
                              step="0.01"
                              value={row.unitCost}
                              disabled={!unitCostEditable}
                              title={unitCostEditable ? undefined : 'Onayda güncel WACC birim maliyeti ile mühürlenir'}
                              onChange={(e) => updateRow(i, { unitCost: e.target.value })}
                            />
                          </td>
                        )}
                        {costRelevant && <td style={{ textAlign: 'right' }}>{formatMoney(lineTotal)}</td>}
                        {showVat && (
                          <td>
                            <input
                              type="number"
                              step="1"
                              value={row.vatRate}
                              placeholder={product?.purchaseVatRate ? String(product.purchaseVatRate) : '20'}
                              onChange={(e) => updateRow(i, { vatRate: e.target.value })}
                            />
                          </td>
                        )}
                        {isLocationTransfer && (
                          <td>
                            <select
                              value={row.sourceLocationId}
                              onChange={(e) => updateRow(i, { sourceLocationId: e.target.value ? Number(e.target.value) : '' })}
                            >
                              <option value="">Seçiniz...</option>
                              {locations.map((l) => (
                                <option key={l.id} value={l.id}>
                                  {l.code}
                                </option>
                              ))}
                            </select>
                          </td>
                        )}
                        {isLocationTransfer && (
                          <td>
                            <select
                              value={row.targetLocationId}
                              onChange={(e) => updateRow(i, { targetLocationId: e.target.value ? Number(e.target.value) : '' })}
                            >
                              <option value="">Seçiniz...</option>
                              {locations.map((l) => (
                                <option key={l.id} value={l.id}>
                                  {l.code}
                                </option>
                              ))}
                            </select>
                          </td>
                        )}
                        <td>
                          <input value={row.lineNote} onChange={(e) => updateRow(i, { lineNote: e.target.value })} />
                        </td>
                        <td>
                          <button
                            type="button"
                            className="btn btn-danger btn-sm"
                            onClick={() => removeRow(i)}
                            disabled={rows.length === 1}
                            style={{ padding: '0.35rem 0.5rem' }}
                          >
                            ✕
                          </button>
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
            {!readOnly && (
              <div className="card-actions">
                <button type="button" className="btn btn-secondary" onClick={addRow}>
                  + Satır Ekle
                </button>
              </div>
            )}
          </FormSectionCard>

          <FormSectionCard title="Açıklama / Not">
            <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} placeholder="Opsiyonel..." style={{ width: '100%' }} />
          </FormSectionCard>
        </fieldset>
      </div>
    </div>
  )
}
