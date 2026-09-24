import { HelpButton } from '../../help/HelpButton'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type {
  ComponentSerialSelection,
  Customer,
  Product,
  ProductKitComponent,
  StockVoucher,
  StockVoucherType,
  Supplier,
  Warehouse,
  WarehouseLocation,
} from '../../api/types'
import { LookupField } from '../../components/LookupField'
import { partyLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { SerialSelectionModal, type SerialSlot, type SerialSelectionResult } from '../../components/SerialSelectionModal'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'
import { UnitText } from '../../hooks/useUnitLabel'

/**
 * bkz. PROGRESS madde 138/139 - Merkezi Stok Fişi girişi MODAL DEĞİL, Yevmiye Fişi ekranıyla
 * (bkz. JournalEntryCreatePage.tsx + JournalEntryForm.tsx) BİREBİR AYNI mimaride tam-sayfa form:
 * sade "← Listeye Dön" + başlık üst satırı (sticky aksiyon barı YOK), TEK düz `.card` içinde
 * `.card-field-grid` üst alanlar + `table-layout:fixed` kalem tablosu + alt `.card-actions`
 * kaydet satırı. Fiş türüne göre üst alanlar VE kalem tablosu kolonları dinamik değişir.
 * İkon/emoji YOKTUR.
 *
 * <p>Aksiyonlar (Yevmiye'deki gibi TEK card'ın altında, sağ üstte DEĞİL): [Taslak Olarak Kaydet]
 * (DRAFT bırakır) ve [Onayla & İşle] (kaydeder + hemen `/approve` çağırır → stok + yevmiye +
 * irsaliye tek atomik işlemde). ONAYLANDI/İPTAL fiş yalnızca salt-okunur açılır.
 */

type CreatableType = Exclude<StockVoucherType, 'COUNT_DIFF'>

const TYPE_OPTIONS: { value: CreatableType; label: string; hint: string }[] = [
  { value: 'SCRAP', label: 'Fire / Zayi / İmha', hint: 'Stok çıkışı + maliyet üzerinden zarar/gider yevmiyesi (KDV 30/c opsiyonel).' },
  { value: 'CONSIGNMENT', label: 'Konsinye', hint: 'Cari ile konsinye giriş/çıkış - onayda resmi Konsinye İrsaliyesi kesilir, maliyet nazım hesaplara yazılır.' },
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
  // bkz. PROGRESS madde 176 - canlı bulgu (bug-hunting fork'u): bu form lot/parti/SKT alanlarını
  // hiç toplamıyordu - madde 169'dan beri StockVoucherService lot takipli üründe bunu GERÇEKTEN
  // zorunlu kıldığından (StockLotService), lot takipli üründe HER fiş 409 ile reddediliyordu.
  lotNo: string
  expiryDate: string
  lineNote: string
  /** bkz. PROGRESS madde 184 - kit/BOM kalemi için bileşen başına lot/seri seçimi (yalnız OUT
   * yönlü fiş tiplerinde anlamlı - bkz. plan "Kapsam Dışı"). */
  componentSerialSelections?: ComponentSerialSelection[]
}

const emptyRow: Row = {
  productId: '',
  quantity: '',
  unitCost: '',
  vatRate: '',
  sourceLocationId: '',
  targetLocationId: '',
  lotNo: '',
  expiryDate: '',
  lineNote: '',
}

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
  // bkz. aşağıdaki WMS depo-filtresi yorumu - null = filtre yok (stok ARTIRAN yön/depo).
  const [inStockProductIds, setInStockProductIds] = useState<Set<number> | null>(null)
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

  // bkz. canlı bulgu (kullanıcı) - fiş türüne göre stoğu AZALTAN depo neresiyse (SCRAP her zaman
  // çıkış; COUNT_DIFF/OPENING/CONSIGNMENT yalnızca yön=OUT iken; TRANSFER'in kaynak deposu;
  // LOCATION_TRANSFER'in tek deposu - zaten oradaki mevcut stok taşınıyor), yalnızca o depoda
  // fiilen stoğu (>0) olan ürünler önerilir. Stok ARTIRAN yön/depo (OPENING/COUNT_DIFF/CONSIGNMENT
  // yön=IN, TRANSFER'in hedef deposu) BİLİNÇLİ OLARAK filtrelenmez - yeni ürün/stok o depoya İLK
  // KEZ giriyor olabilir.
  const outWarehouseId =
    voucherType === 'SCRAP' || voucherType === 'LOCATION_TRANSFER'
      ? warehouseId
      : voucherType === 'TRANSFER'
        ? sourceWarehouseId
        : direction === 'OUT'
          ? warehouseId
          : ''
  useEffect(() => {
    if (!outWarehouseId) {
      setInStockProductIds(null)
      return
    }
    apiClient.get<Product[]>('/api/inventory/products', { params: { warehouseId: outWarehouseId } })
      .then((r) => setInStockProductIds(new Set(r.data.map((p) => p.id!))))
  }, [outWarehouseId])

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
              lotNo: it.lotNo ?? '',
              expiryDate: it.expiryDate ?? '',
              lineNote: it.lineNote ?? '',
              componentSerialSelections: it.componentSerialSelections,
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
  // bkz. PROGRESS madde 176 - LOCATION_TRANSFER hariç TÜM fiş türleri StockVoucherService'te
  // applyOut/applyIn üzerinden gerçek stok hareketi üretir (madde 169) - lot takipli üründe bu
  // yüzden lot/SKT hepsinde geçerli (LOCATION_TRANSFER genel depo stoğunu hiç etkilemiyor).
  const lotRelevant = !isLocationTransfer
  const unitCostEditable = voucherType === 'OPENING'
  const showVat = voucherType === 'SCRAP' && vatAdjustment

  const updateRow = (i: number, patch: Partial<Row>) => setRows((prev) => prev.map((r, idx) => (idx === i ? { ...r, ...patch } : r)))
  const addRow = () => setRows((prev) => [...prev, { ...emptyRow }])
  const removeRow = (i: number) => setRows((prev) => (prev.length === 1 ? prev : prev.filter((_, idx) => idx !== i)))

  // bkz. PROGRESS madde 184 - kit satırında (yalnız OUT yönlü fiş tiplerinde - bkz. plan "Kapsam
  // Dışı") bileşenlerin lot/seri seçimi. Kit-dışı SERIAL kalem burada madde 176 kararı gereği hâlâ
  // desteklenmiyor - bu yüzden yalnızca kit slot'u açılır.
  const [serialModalIndex, setSerialModalIndex] = useState<number | null>(null)
  const [serialModalSlots, setSerialModalSlots] = useState<SerialSlot[]>([])

  const openSerialModal = async (i: number) => {
    const row = rows[i]
    const product = products.find((p) => p.id === row.productId)
    if (!product?.isKit) return
    const res = await apiClient.get<ProductKitComponent[]>(`/api/inventory/products/${product.id}/components`)
    const qty = Number(row.quantity) || 0
    const slots: SerialSlot[] = res.data
      .map((c) => {
        const compProduct = products.find((p) => p.id === c.componentProductId)
        if (!compProduct?.trackingType || compProduct.trackingType === 'NONE') return null
        const existing = row.componentSerialSelections?.find((s) => s.componentProductId === c.componentProductId)
        return {
          key: String(c.componentProductId),
          label: compProduct.productName ?? `Ürün #${c.componentProductId}`,
          requiredQty: c.quantity * qty,
          trackingType: compProduct.trackingType as SerialSlot['trackingType'],
          initialLotNo: existing?.lotNo,
          initialSerialNumbers: existing?.serialNumbers,
        } satisfies SerialSlot
      })
      .filter((s): s is NonNullable<typeof s> => s !== null)
    if (slots.length === 0) {
      showNotification({ type: 'info', title: 'Bileşen Seçimi Gerekmiyor', message: 'Bu kit içinde lot/seri takipli bileşen yok.' })
      return
    }
    setSerialModalSlots(slots)
    setSerialModalIndex(i)
  }

  const handleSerialModalSave = (results: SerialSelectionResult[]) => {
    if (serialModalIndex === null) return
    const selections: ComponentSerialSelection[] = results.map((r) => ({
      componentProductId: Number(r.key),
      lotNo: r.lotNo ?? undefined,
      serialNumbers: r.serialNumbers ?? undefined,
    }))
    updateRow(serialModalIndex, { componentSerialSelections: selections })
    setSerialModalIndex(null)
    setSerialModalSlots([])
  }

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

  const validRows = rows.filter((r) => r.productId !== '' && Number(r.quantity) > 0)
  const totalCost = validRows.reduce((sum, r) => sum + (Number(r.quantity) || 0) * (Number(r.unitCost) || 0), 0)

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
      lotNo: lotRelevant && r.lotNo ? r.lotNo : undefined,
      expiryDate: lotRelevant && r.expiryDate ? r.expiryDate : undefined,
      lineNote: r.lineNote || undefined,
      componentSerialSelections: r.componentSerialSelections,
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
    <div>
      {/* bkz. JournalEntryCreatePage.tsx ile BİREBİR AYNI üst satır - sticky aksiyon barı YOK,
          yalnızca geri linki + başlık. */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 'var(--space-3)', marginBottom: '0.35rem' }}>
        <button type="button" className="form-page-back" onClick={() => navigate('/inventory/vouchers')}>
          ← Stok Fiş Listesine Dön
        </button>
        <h2 style={{ margin: 0 }}>{title}</h2><HelpButton />
      </div>
      <p className="form-hint" style={{ marginTop: 0, marginBottom: 'var(--space-3)' }}>
        {TYPE_OPTIONS.find((t) => t.value === voucherType)?.hint}
      </p>

      <div className="card">
        <fieldset disabled={readOnly} style={{ border: 0, padding: 0, margin: 0 }}>
          {/* bkz. JournalEntryForm.tsx `.card-field-grid` ile BİREBİR AYNI - üst alanlar TEK satır
              akışında, ayrı kutulu bölümler YOK. */}
          <div className="card-field-grid">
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
              <DateField value={voucherDate} onChange={(e) => setVoucherDate(e.target.value)} />
            </label>

            {voucherType === 'CONSIGNMENT' && (
              <>
                <label>
                  İşlem Yönü
                  <select value={direction} onChange={(e) => setDirection(e.target.value as 'IN' | 'OUT')}>
                    <option value="OUT">Çıkış — Bizim malımız cariye</option>
                    <option value="IN">Giriş — Cari malı bize</option>
                  </select>
                </label>
                <label style={{ minWidth: '15rem' }}>
                  İlişkili Cari ({partyType === 'CUSTOMER' ? 'Müşteri' : 'Tedarikçi'})
                  <LookupField
                    value={partyId}
                    onChange={(v) => setPartyId(v)}
                    options={parties}
                    getId={(p) => p.id ?? 0}
                    columns={partyLookupColumns<Customer | Supplier>()}
                    getDisplayLabel={partyDisplayLabel}
                    searchText={partySearchText}
                    placeholder="Cari seç..."
                  />
                </label>
                <label>
                  Depo
                  <LookupField
                    options={warehouses}
                    getId={(w) => w.id!}
                    columns={warehouseLookupColumns}
                    getDisplayLabel={warehouseDisplayLabel}
                    searchText={warehouseSearchText}
                    value={warehouseId}
                    onChange={(id) => setWarehouseId(id)}
                    placeholder="Depo ara..."
                  />
                </label>
              </>
            )}

            {voucherType === 'SCRAP' && (
              <>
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
                  <LookupField
                    options={warehouses}
                    getId={(w) => w.id!}
                    columns={warehouseLookupColumns}
                    getDisplayLabel={warehouseDisplayLabel}
                    searchText={warehouseSearchText}
                    value={warehouseId}
                    onChange={(id) => setWarehouseId(id)}
                    placeholder="Depo ara..."
                  />
                </label>
                <label className="field-checkbox" style={{ flex: '1 1 100%' }}>
                  <input type="checkbox" checked={vatAdjustment} onChange={(e) => setVatAdjustment(e.target.checked)} />
                  KDV Düzeltmesi (KDVK 30/c) — belgeli zayi ise işareti kaldırın. İşaretliyse onayda 391 Hesaplanan KDV satırı
                  ürün kartının varsayılan alış KDV oranıyla eklenir.
                </label>
              </>
            )}

            {isWarehouseTransfer && (
              <>
                <label>
                  Çıkış Deposu (Kaynak)
                  <LookupField
                    options={warehouses}
                    getId={(w) => w.id!}
                    columns={warehouseLookupColumns}
                    getDisplayLabel={warehouseDisplayLabel}
                    searchText={warehouseSearchText}
                    value={sourceWarehouseId}
                    onChange={(id) => setSourceWarehouseId(id)}
                    placeholder="Depo ara..."
                  />
                </label>
                <label>
                  Hedef Depo
                  <LookupField
                    options={warehouses}
                    getId={(w) => w.id!}
                    columns={warehouseLookupColumns}
                    getDisplayLabel={warehouseDisplayLabel}
                    searchText={warehouseSearchText}
                    value={targetWarehouseId}
                    onChange={(id) => setTargetWarehouseId(id)}
                    placeholder="Depo ara..."
                  />
                </label>
                {sourceWarehouseId !== '' && sourceWarehouseId === targetWarehouseId && (
                  <div className="form-error" style={{ alignSelf: 'center' }}>Kaynak ve hedef depo aynı olamaz.</div>
                )}
              </>
            )}

            {isLocationTransfer && (
              <label>
                Depo
                <LookupField
                  options={warehouses}
                  getId={(w) => w.id!}
                  columns={warehouseLookupColumns}
                  getDisplayLabel={warehouseDisplayLabel}
                  searchText={warehouseSearchText}
                  value={warehouseId}
                  onChange={(id) => setWarehouseId(id)}
                  placeholder="Depo ara..."
                />
              </label>
            )}

            {voucherType === 'OPENING' && (
              <>
                <label>
                  İşlem Yönü
                  <select value={direction} onChange={(e) => setDirection(e.target.value as 'IN' | 'OUT')}>
                    <option value="IN">Giriş — Stok arttır</option>
                    <option value="OUT">Çıkış — Stok azalt</option>
                  </select>
                </label>
                <label>
                  Depo
                  <LookupField
                    options={warehouses}
                    getId={(w) => w.id!}
                    columns={warehouseLookupColumns}
                    getDisplayLabel={warehouseDisplayLabel}
                    searchText={warehouseSearchText}
                    value={warehouseId}
                    onChange={(id) => setWarehouseId(id)}
                    placeholder="Depo ara..."
                  />
                </label>
              </>
            )}

            {id && inventoryCountId && (
              <label>
                İlişkili Sayım Fiş No
                <input value={`#${inventoryCountId}`} disabled title="Stok Sayım Panelinden otomatik oluşturuldu" />
              </label>
            )}
          </div>

          {/* bkz. JournalEntryForm.tsx kalem tablosu ile AYNI standart: table-layout:fixed, tek
              `✕` sil butonu, "+ Satır Ekle" metin butonu. */}
          <div style={{ width: '100%', overflowX: 'auto' }}>
            <table className="items-table" style={{ tableLayout: 'fixed', minWidth: isLocationTransfer ? '1000px' : lotRelevant ? '980px' : '820px' }}>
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
                  {lotRelevant && <th style={{ width: '16%' }}>Lot/Parti No / SKT</th>}
                  <th>Açıklama</th>
                  <th style={{ width: '3%' }} />
                </tr>
              </thead>
              <tbody>
                {rows.map((row, i) => {
                  const product = products.find((p) => p.id === row.productId)
                  const lineTotal = (Number(row.quantity) || 0) * (Number(row.unitCost) || 0)
                  return (
                    <tr key={i}>
                      <td>
                        <LookupField
                          value={row.productId}
                          onChange={(pid) => onProductChange(i, pid)}
                          options={
                            inStockProductIds == null
                              ? products
                              : products.filter((p) => inStockProductIds.has(p.id!) || p.id === row.productId)
                          }
                          getId={(p) => p.id ?? 0}
                          columns={productLookupColumns}
                          getDisplayLabel={productDisplayLabel}
                          searchText={productSearchText}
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
                      <td><UnitText code={product?.unit} fallback="-" /></td>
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
                      {lotRelevant && (
                        <td>
                          {product?.isKit && direction === 'OUT' ? (
                            <>
                              <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                                onClick={() => openSerialModal(i)}>
                                Bileşen Seri/Lot Seç
                              </button>
                              {(row.componentSerialSelections?.length ?? 0) > 0 && (
                                <div className="form-hint">{row.componentSerialSelections!.length} bileşen seçildi</div>
                              )}
                            </>
                          ) : !product || !product.trackingType || product.trackingType === 'NONE' ? (
                            <span className="form-hint">-</span>
                          ) : product.trackingType === 'SERIAL' ? (
                            <span className="form-hint" title="Seri No takipli ürünler bu ekrandan işlenemez - WMS Mal Kabul/Sevkiyat ekranını kullanın.">
                              Seri No takipli - desteklenmiyor
                            </span>
                          ) : (
                            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem' }}>
                              <input
                                type="text"
                                placeholder="Lot/Parti No *"
                                value={row.lotNo}
                                onChange={(e) => updateRow(i, { lotNo: e.target.value })}
                              />
                              {product.trackingType === 'LOT_EXPIRY' && (
                                <input
                                  type="date"
                                  title="Son Kullanma Tarihi *"
                                  value={row.expiryDate}
                                  onChange={(e) => updateRow(i, { expiryDate: e.target.value })}
                                />
                              )}
                            </div>
                          )}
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

          <label style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-1)', fontSize: '0.85rem', fontWeight: 600, color: 'var(--color-text-muted)', marginTop: 'var(--space-4)' }}>
            Açıklama / Not
            <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} placeholder="Opsiyonel..." />
          </label>

          {/* bkz. JournalEntryForm.tsx alt bölümü ile AYNI yerleşim - toplam rozeti + Kaydet
              butonları + durum ipucu, sağ üst değil kartın altında. */}
          {costRelevant && (
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem', flexWrap: 'wrap' }}>
              <span className="status-badge status-default">Toplam Tutar: {formatMoney(totalCost)}</span>
              {/* test.md STK-05 - konsinye tutarı artık nazım hesaplara yevmiye olarak gider. */}
              {voucherType === 'CONSIGNMENT' && (
                <span className="status-badge status-default" title="Muhasebe > Kurulum > Muhasebe Hesap Tanımları > Konsinye">
                  {direction === 'OUT'
                    ? 'Onayda: Konsinye Verilen Mallar (B) / Konsinye Verilen Mallar Alacaklısı (A)'
                    : 'Onayda: Konsinye Emanet Mallar (B) / Konsinye Emanet Mallar Alacaklısı (A)'}
                </span>
              )}
            </div>
          )}

          <div className="card-actions">
            {readOnly ? (
              <span className="form-hint">
                Bu fiş {status === 'APPROVED' ? 'ONAYLANDI' : 'İPTAL'} durumundadır; salt-okunur görüntüleniyor.
              </span>
            ) : (
              <>
                <button type="button" className="btn btn-secondary" onClick={saveDraft} disabled={!canSave || saving !== ''}>
                  {saving === 'draft' ? 'Kaydediliyor...' : 'Taslak Olarak Kaydet'}
                </button>
                <button type="button" className="btn btn-primary" onClick={saveAndApprove} disabled={!canSave || saving !== ''}>
                  {saving === 'approve' ? 'İşleniyor...' : 'Onayla & İşle'}
                </button>
                {!canSave && <span className="form-hint">Kaydetmek için fiş türüne göre zorunlu alanlar ve en az 1 geçerli kalem gereklidir.</span>}
              </>
            )}
          </div>
        </fieldset>
      </div>
      {serialModalIndex !== null && (
        <SerialSelectionModal
          title="Kit Bileşen Lot / Seri No Seçimi"
          slots={serialModalSlots}
          onClose={() => {
            setSerialModalIndex(null)
            setSerialModalSlots([])
          }}
          onSave={handleSerialModalSave}
        />
      )}
    </div>
  )
}
