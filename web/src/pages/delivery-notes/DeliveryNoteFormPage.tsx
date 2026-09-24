import { Printer } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { calculatePricingBatch } from '../../api/pricing'
import { useNotification } from '../../layout/NotificationContext'
import type {
  ComponentSerialSelection,
  Customer,
  DeliveryNote,
  Driver,
  PartyAddress,
  Product,
  ProductKitComponent,
  Supplier,
  Warehouse,
} from '../../api/types'
import { SerialSelectionModal, type SerialSlot, type SerialSelectionResult } from '../../components/SerialSelectionModal'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { todayLocalDate } from '../../utils/date'
import { BelgeCagirModal } from '../../components/BelgeCagirModal'
import { SourceDocBadge } from '../../components/SourceDocBadge'
import { PartySummaryCard } from '../../components/PartySummaryCard'
import { FormCard } from '../../components/DocumentFormLayout'
import { FormPageHeader } from '../../components/FormPageHeader'
import { LookupField } from '../../components/LookupField'
import { partyLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText, driverLookupColumns, driverDisplayLabel, driverSearchText } from '../../components/lookupColumns'
import { DateField } from '../../components/DateField'

interface Line {
  productId: string
  quantity: string
  unitPrice: string
  notes: string
  /** bkz. GÖREV bölüm 4 (madde 46) - Ikincil Birim secilince Ana Birim'e cevirme carpani. */
  unitMultiplier: number
  isSecondaryUnit: boolean
  /** bkz. PROGRESS madde 133 FAZ B - seçilen alternatif birim kodu. */
  unitCode?: string
  /** bkz. PROGRESS madde 133 FAZ B ([TC-DEPO-001] carryover) - lot/seri/SKT. */
  lotNo?: string
  serialNo?: string
  expiryDate?: string
  /** bkz. PROGRESS madde 184 - kit/BOM kalemi bileşen seçimi + kit-dışı SERIAL kalemde miktar>1
   * için seri no listesi. */
  componentSerialSelections?: ComponentSerialSelection[]
  serialNumbers?: string[]
  /** bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı kalemde fiili toplam ağırlık. */
  catchWeight?: string
  /** bkz. PROGRESS madde 155 FAZ 8/9 - Fiyat Motoru / kaynak belge iskontoları (İSK 1/2/3 %). */
  discount1?: string
  discount2?: string
  discount3?: string
  vatRate?: string
  // bkz. PROGRESS madde 155 FAZ 9/10 — "Belge Çağır" ile çağrılan satır: kaynak sipariş kalemi +
  // rozet; ürün/fiyat/iskonto/birim KİLİTLİ, miktar ≤ sourceMaxQty.
  sourceOrderItemId?: number
  sourceMaxQty?: number
  sourceDocId?: number
  sourceDocLabel?: string
}

function emptyLine(): Line {
  return { productId: '', quantity: '1', unitPrice: '0', notes: '', unitMultiplier: 1, isSecondaryUnit: false }
}

// bkz. PROGRESS madde 155 FAZ 9 — İrsaliye kalem net tutarı (İSK 1 → İSK 2 → İSK 3 zinciri).
// Yalnızca ekran özeti; İrsaliye kaydı tutarsız saklanır (Birim Fiyat + iskonto payload'da).
function dnLineNet(l: Line): number {
  const gross = (Number(l.quantity) || 0) * (Number(l.unitPrice) || 0)
  return Math.max(
    0,
    gross *
      (1 - (Number(l.discount1) || 0) / 100) *
      (1 - (Number(l.discount2) || 0) / 100) *
      (1 - (Number(l.discount3) || 0) / 100),
  )
}
function dnLineVat(l: Line): number {
  return (dnLineNet(l) * (Number(l.vatRate ?? 20) || 0)) / 100
}
// bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - SalesInvoiceFormPage.computeLineTotals ile AYNI
// formül (ürünün kendi ÖTV alanlarından, salt-okunur gösterim amaçlı).
function dnLineSpecialTax(l: Line, product?: Product): number {
  if (!product?.isSpecialTaxLiable) return 0
  const net = dnLineNet(l)
  const catchWeightLine = Number(l.catchWeight) > 0
  const multiplier = catchWeightLine ? 1 : l.unitMultiplier || 1
  const effectiveQty = catchWeightLine ? Number(l.catchWeight) || 0 : Number(l.quantity) || 0
  return Math.round((net * (product.specialTaxRate || 0) / 100 + effectiveQty * multiplier * (product.specialTaxFixedAmount || 0)) * 100) / 100
}
const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** bkz. serp-spec.md SS1.7 (Satis) / SS2.6 (Satin Alma) - Irsaliye Olusturma, docs/ui-patterns.md SS5.
 * bkz. PROGRESS.md madde 39 - Fiili Sevk Tarihi/Saati (zorunlu, e-Irsaliye icin), Arac Plakasi,
 * Tasiyici VKN eklendi; kalem satirina Aciklama/Not eklendi. `?editId=` ile ayni form irsaliye
 * DUZENLEME modunda da calisir (bkz. DeliveryNoteListPage "Duzenle" aksiyonu, DeliveryNoteService.
 * update() - stok eski kalemler icin ters kayitla geri alinip yeni kalemlerle tekrar uygulanir). */
export function DeliveryNoteFormPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const screenKey = direction === 'SALES' ? 'sales.delivery_notes.form' : 'purchases.delivery_notes.form'
  const { fields } = useFieldDefinitions(screenKey)
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const editId = searchParams.get('editId')

  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [serviceTypeCodes, setServiceTypeCodes] = useState<Set<string>>(new Set())
  useEffect(() => {
    apiClient
      .get<{ code: string; isService?: boolean }[]>('/api/inventory/product-types')
      .then((res) => setServiceTypeCodes(new Set(res.data.filter((t) => t.isService).map((t) => t.code.toUpperCase()))))
      .catch(() => {})
  }, [])
  // bkz. aşağıdaki WMS depo-checkbox yorumu - null = filtre yok (Satın Alma / depo seçilmemiş).
  const [inStockProductIds, setInStockProductIds] = useState<Set<number> | null>(null)
  const [partyId, setPartyId] = useState('')
  const [shippingAddresses, setShippingAddresses] = useState<PartyAddress[]>([])
  const [shippingAddressId, setShippingAddressId] = useState('')
  const [warehouseId, setWarehouseId] = useState('')
  const [deliveryDate, setDeliveryDate] = useState(() => todayLocalDate())
  const [actualShipDate, setActualShipDate] = useState('')
  const [vehiclePlate, setVehiclePlate] = useState('')
  const [carrierTaxNumber, setCarrierTaxNumber] = useState('')
  // bkz. PROGRESS.md madde 73 - GÖREV bölüm 6.C "Şoför Seç" oto-doldurma modülü. `driverId`
  // yalnizca HANGİ şoförün seçildiğini hatırlar (raporlama); yasal/e-İrsaliye kaydı her zaman
  // aşağıdaki snapshot alanlarındandır (Driver kaydı sonradan değişse bile bu irsaliye etkilenmez).
  const [driverId, setDriverId] = useState('')
  const [driverName, setDriverName] = useState('')
  const [carrierTitle, setCarrierTitle] = useState('')
  const [drivers, setDrivers] = useState<Driver[]>([])
  // bkz. PROGRESS madde 135 ([TC-SEVK-001] / [TC-SAT-010]) - e-İrsaliye eksik alanları + konsinye.
  const [sevk, setSevk] = useState({ driver2Name: '', driver2Tckn: '', trailerPlate: '', packageCount: '', packageType: '', transportMode: '', receiverName: '', receiverTckn: '' })
  const [isConsignment, setIsConsignment] = useState(false)
  // bkz. PROGRESS madde 155 FAZ 9 — "2. Şoför" alanları varsayılan gizli, toggle ile açılır.
  const [show2ndDriver, setShow2ndDriver] = useState(false)
  const [lines, setLines] = useState<Line[]>([emptyLine()])
  // bkz. PROGRESS madde 155 FAZ 8 - canlı fiyatlandırma satır rozetleri.
  const [priceBadges, setPriceBadges] = useState<Record<number, { text: string; color: string; tooltip: string }[]>>({})
  // bkz. PROGRESS madde 155 FAZ 9 — "Sipariş Seçimi" çoklu dropdown KALDIRILDI; kaynak sipariş
  // kalemleri artık "Belge Çağır" modalından (istemci-taraflı) forma eklenir.
  const [belgeCagirOpen, setBelgeCagirOpen] = useState(false)
  const selectedParty = parties.find((p) => p.id === Number(partyId)) as Customer | undefined
  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
  // Durum Bazlı Yetkilendirme Kontrolü (State Guard): TASLAK olmayan bir kayıt bu forma
  // `?editId=` ile geldiğinde SALT OKUNUR render edilir (JournalEntryDetailPage.tsx'teki
  // `editable` mantığıyla AYNI ilke - ayrı bir Modal/sayfa DEĞİL, AYNI form disabled olur).
  const [noteState, setNoteState] = useState<string | undefined>(undefined)
  const [deliveryNoteNumber, setDeliveryNoteNumber] = useState('')
  const { showNotification } = useNotification()

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const partyType = direction === 'SALES' ? 'CUSTOMER' : 'SUPPLIER'
  const title = direction === 'SALES' ? 'İrsaliye Oluştur (Satış)' : 'Gelen İrsaliye Kaydı (Satın Alma)'
  const partyLabel = direction === 'SALES' ? 'Müşteri' : 'Tedarikçi'
  const listRoute = direction === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes'
  // bkz. sınıf yorumu - TASLAK dışındaki her `state` Salt Okunur'dur (yükleniyorken - henüz
  // `noteState` gelmediyse - varsayılan olarak DÜZENLENEBİLİR gösterilir, kısa an sonra
  // TASLAK değilse disabled hale geçer; DeliveryNoteListPage'in `table-link` tıklama
  // kuralıyla AYNI TASLAK tanımı).
  const isReadOnly = !!editId && noteState !== undefined && noteState !== 'TASLAK'

  const partyIdActive = isFieldActive(fields, 'party_id')
  const partyIdRequired = isFieldRequired(fields, 'party_id')
  const warehouseIdActive = isFieldActive(fields, 'warehouse_id')
  const warehouseIdRequired = isFieldRequired(fields, 'warehouse_id')
  const deliveryDateActive = isFieldActive(fields, 'delivery_date')
  const deliveryDateRequired = isFieldRequired(fields, 'delivery_date')
  const actualShipDateActive = isFieldActive(fields, 'actual_ship_date')
  const actualShipDateRequired = isFieldRequired(fields, 'actual_ship_date')
  const vehiclePlateActive = isFieldActive(fields, 'vehicle_plate')
  const carrierTaxNumberActive = isFieldActive(fields, 'carrier_tax_number')
  const productIdActive = isFieldActive(fields, 'product_id')
  const productIdRequired = isFieldRequired(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const quantityRequired = isFieldRequired(fields, 'quantity')
  const itemNotesActive = isFieldActive(fields, 'item_notes')
  const shippingAddressIdActive = direction === 'SALES' && isFieldActive(fields, 'shipping_address_id')

  useEffect(() => {
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Driver[]>('/api/inventory/drivers').then((res) => setDrivers(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [direction])

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } })
      .then((res) => setProducts(res.data))
  }, [])

  // bkz. WMS depo-checkbox test bulgusu - Satış İrsaliyesi yeni satır eklerken yalnızca seçili
  // depoda fiilen stoğu (>0) olan ürünleri önerir ("depoda olmayan ürün sevk edilemez"); Satın
  // Alma yönü BİLİNÇLİ OLARAK filtrelenmez (mal o depoya İLK KEZ giriyor olabilir). `products`
  // (tam liste) HİÇ filtrelenmez - zaten eklenmiş bir satırın ürünü stoktan düşse bile o satır
  // görünür/silinebilir kalmalı.
  useEffect(() => {
    if (direction !== 'SALES' || !warehouseId) {
      setInStockProductIds(null)
      return
    }
    apiClient.get<Product[]>('/api/inventory/products', { params: { warehouseId } })
      .then((res) => setInStockProductIds(new Set(res.data.map((p) => p.id!))))
  }, [direction, warehouseId])

  // bkz. PROGRESS madde 161 FAZ 6 - HİZMET kalemlerin fiziksel irsaliyesi OLMAZ (deposu yok);
  // yeni satır eklerken ürün seçiminde gizlenir (SourceDocumentService.isService ile AYNI ilke -
  // zaten formda olan bir satırın ürün çözümlemesi etkilenmesin diye `products` DEĞİL, yalnızca
  // bu türetilmiş liste filtrelenir).
  // Hizmet (stoksuz) tipli ürünler irsaliyeye eklenemez - "Hizmet Ürünü" işareti Ürün Tip Listesi'nden gelir.
  const deliverableProducts = products.filter((p) => !serviceTypeCodes.has((p.productType ?? '').toUpperCase()))

  useEffect(() => {
    if (!editId) return
    apiClient.get<DeliveryNote>(`/api/delivery-notes/${editId}`).then((res) => {
      const dn = res.data
      setPartyId(String(dn.partyId ?? ''))
      setShippingAddressId(dn.shippingAddressId ? String(dn.shippingAddressId) : '')
      setWarehouseId(dn.warehouseId ? String(dn.warehouseId) : '')
      setDeliveryDate(dn.deliveryDate)
      setActualShipDate(dn.actualShipDate ? dn.actualShipDate.slice(0, 16) : '')
      setVehiclePlate(dn.vehiclePlate ?? '')
      setCarrierTaxNumber(dn.carrierTaxNumber ?? '')
      setDriverId(dn.driverId ? String(dn.driverId) : '')
      setDriverName(dn.driverName ?? '')
      setCarrierTitle(dn.carrierTitle ?? '')
      setSevk({
        driver2Name: dn.driver2Name ?? '', driver2Tckn: dn.driver2Tckn ?? '', trailerPlate: dn.trailerPlate ?? '',
        packageCount: dn.packageCount != null ? String(dn.packageCount) : '', packageType: dn.packageType ?? '',
        transportMode: dn.transportMode ?? '', receiverName: dn.receiverName ?? '', receiverTckn: dn.receiverTckn ?? '',
      })
      setIsConsignment(dn.isConsignment ?? false)
      setNoteState(dn.state)
      setDeliveryNoteNumber(dn.deliveryNoteNumber ?? '')
      setLines(
        dn.items.map((it) => ({
          productId: String(it.productId),
          quantity: String(it.quantity),
          unitPrice: String(it.unitPrice ?? 0),
          notes: it.notes ?? '',
          unitMultiplier: it.unitMultiplier ?? 1,
          isSecondaryUnit: it.isSecondaryUnit ?? false,
          unitCode: it.unitCode,
          lotNo: it.lotNo,
          serialNo: it.serialNo,
          expiryDate: it.expiryDate,
          componentSerialSelections: it.componentSerialSelections,
          serialNumbers: it.serialNumbers,
          catchWeight: it.catchWeight != null ? String(it.catchWeight) : undefined,
          // bkz. PROGRESS madde 162 FAZ 3 - eskiden düzenleme modunda kaynak sipariş bilgisi hiç
          // geri yüklenmiyordu ("Bağlı Belgeler" rozeti ve satır kilidi kayboluyordu); artık
          // backend'in enrich()'te çözdüğü etiketle birlikte geri yükleniyor.
          sourceOrderItemId: it.sourceOrderItemId,
          sourceDocLabel: it.sourceDocLabel,
        })),
      )
    })
  }, [editId])

  // bkz. PROGRESS.md madde 34 - musteri secildiginde sevkiyat adresi serbest metin degil,
  // o carinin tanimli SHIPPING/BOTH adreslerinden dropdown ile secilir (yalnizca SALES yonu).
  // bkz. PROGRESS madde 155 FAZ 9 — müşteri değişince "Belge Çağır" ile gelen kilitli kalemler
  // temizlenir (kaynak belge o cariye ait değil artık).
  useEffect(() => {
    setLines((prev) => {
      const kept = prev.filter((l) => l.productId && !l.sourceOrderItemId)
      return kept.length ? kept : [emptyLine()]
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [partyId])

  useEffect(() => {
    setShippingAddressId('')
    if (!shippingAddressIdActive || !partyId) {
      setShippingAddresses([])
      return
    }
    apiClient
      .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'CUSTOMER', partyId, addressType: 'SHIPPING' } })
      .then((res) => setShippingAddresses(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [partyId, shippingAddressIdActive])

  // bkz. GÖREV bölüm 6.C - "Şoför Seç" oto-doldurması: Senaryo A (Taşıyıcı Tipi = Şirket)
  // taşıyıcı alanları şoförün KENDİ taşıyıcı bilgilerinden gelir; Senaryo B (Şahıs) taşıyıcı
  // ünvanı/VKN'si şoförün adı-soyadı/TCKN'sinden KOPYALANIR. Oto-doldurma sonrası tüm alanlar
  // yine de manuel olarak değiştirilebilir (bkz. GÖREV bölüm 6.D "Manuel Müdahale").
  const onDriverSelect = (id: string) => {
    setDriverId(id)
    const d = drivers.find((x) => String(x.id) === id)
    if (!d) return
    setDriverName(d.driverFullName)
    setVehiclePlate(d.defaultPlate)
    if (d.carrierType === 'SAHIS') {
      setCarrierTitle(d.driverFullName)
      setCarrierTaxNumber(d.driverNationalId)
    } else {
      setCarrierTitle(d.carrierTitle)
      setCarrierTaxNumber(d.carrierTaxOrNationalId)
    }
  }

  const selectedDriver = drivers.find((d) => String(d.id) === driverId)
  // bkz. GÖREV bölüm 6.D - "VKN Validation Guard": seçili şoförün taşıyıcı tipi Şirket ise ve
  // kullanıcı Taşıyıcı VKN/TCKN alanına 11 haneli bir değer girerse uyarı gösterilir.
  const vknGuardWarning =
    selectedDriver?.carrierType === 'SIRKET' && carrierTaxNumber.trim().length === 11
      ? '⚠️ Şirketler için 10 haneli VKN girmelisiniz!'
      : null

  const updateLine = (index: number, patch: Partial<Line>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, emptyLine()])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  // bkz. PROGRESS madde 184 - kit satırında bileşenlerin lot/seri seçimi + kit-dışı SERIAL
  // kalemde miktar>1 için çoklu seri no modalı (bkz. SalesInvoiceFormPage'deki AYNI desen).
  const [serialModalIndex, setSerialModalIndex] = useState<number | null>(null)
  const [serialModalSlots, setSerialModalSlots] = useState<SerialSlot[]>([])

  const openSerialModal = async (index: number) => {
    const line = lines[index]
    const product = products.find((p) => p.id === Number(line.productId))
    if (!product) return
    if (product.isKit) {
      const res = await apiClient.get<ProductKitComponent[]>(`/api/inventory/products/${product.id}/components`)
      const qty = Number(line.quantity) || 0
      const slots: SerialSlot[] = res.data
        .map((c) => {
          const compProduct = products.find((p) => p.id === c.componentProductId)
          if (!compProduct?.trackingType || compProduct.trackingType === 'NONE') return null
          const existing = line.componentSerialSelections?.find((s) => s.componentProductId === c.componentProductId)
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
      setSerialModalIndex(index)
    } else if (product.trackingType === 'SERIAL' && (Number(line.quantity) || 0) > 1) {
      setSerialModalSlots([
        {
          key: 'self',
          label: product.productName ?? 'Ürün',
          requiredQty: Number(line.quantity) || 0,
          trackingType: 'SERIAL',
          initialSerialNumbers: line.serialNumbers,
        },
      ])
      setSerialModalIndex(index)
    }
  }

  const handleSerialModalSave = (results: SerialSelectionResult[]) => {
    if (serialModalIndex === null) return
    const line = lines[serialModalIndex]
    const product = products.find((p) => p.id === Number(line.productId))
    if (product?.isKit) {
      const selections: ComponentSerialSelection[] = results.map((r) => ({
        componentProductId: Number(r.key),
        lotNo: r.lotNo ?? undefined,
        serialNumbers: r.serialNumbers ?? undefined,
      }))
      updateLine(serialModalIndex, { componentSerialSelections: selections })
    } else {
      updateLine(serialModalIndex, { serialNumbers: results[0]?.serialNumbers ?? undefined })
    }
    setSerialModalIndex(null)
    setSerialModalSlots([])
  }

  // bkz. PROGRESS madde 162 FAZ 3 - "Bağlı Belgeler" rozet barı: her farklı kaynak sipariş için
  // (etiketine göre gruplu) tek bir rozet. TASLAK'ta (isReadOnly=false) ✕ ile kaldırılabilir;
  // kaldırma o siparişe ait TÜM satırları tablodan düşürür (toplamlar otomatik yeniden hesaplanır).
  const linkedSourceDocs = useMemo(() => {
    const labels = new Set<string>()
    for (const l of lines) {
      if (l.sourceOrderItemId && l.sourceDocLabel) labels.add(l.sourceDocLabel)
    }
    return Array.from(labels)
  }, [lines])
  const removeSourceDoc = (label: string) => {
    setLines((prev) => {
      const kept = prev.filter((l) => l.sourceDocLabel !== label)
      return kept.length ? kept : [emptyLine()]
    })
  }
  const onLineProductChange = (index: number, productId: number) => {
    // bkz. GÖREV bölüm 4 (madde 46) - urun degisince birim secimi Ana Birim'e sifirlanir.
    const p = products.find((x) => x.id === productId)
    updateLine(index, {
      productId: String(productId),
      unitMultiplier: 1,
      isSecondaryUnit: false,
      unitPrice: p ? String(p.salesPrice ?? '0') : '0',
    })
  }

  // bkz. PROGRESS madde 155 FAZ 8 — CANLI otomatik fiyatlandırma (Teklif/Sipariş/Fatura ile
  // simetrik). Müşteri + ürün + miktar değişince Fiyat Motoru arka planda çağrılır; anlaşma/liste
  // kuralı varsa satırın birim fiyatı ve İSK 1/2/3 % değerleri (UI'da gizli, payload'da taşınır)
  // çözülür + rozet gösterilir. Yalnızca SATIŞ (anlaşmalar cari bazlı).
  const dnPricingSignature = JSON.stringify([
    direction, partyId, deliveryDate,
    lines.map((l) => [l.productId, l.quantity, l.isSecondaryUnit, l.unitCode]),
  ])
  useEffect(() => {
    if (isReadOnly || direction !== 'SALES' || !partyId) return
    const targets = lines
      .map((l, index) => ({ l, index }))
      .filter(({ l }) => l.productId && Number(l.quantity) > 0)
    if (targets.length === 0) return
    const handle = setTimeout(async () => {
      try {
        const results = await calculatePricingBatch(
          targets.map(({ l, index }) => {
            const product = products.find((p) => p.id === Number(l.productId))
            return {
              lineRef: String(index),
              productId: Number(l.productId),
              quantity: Number(l.quantity),
              unit: l.isSecondaryUnit ? product?.secondaryUnit ?? null : null,
              partyType: 'CUSTOMER' as const,
              partyId: Number(partyId),
              priceType: 'SALES' as const,
              documentDate: deliveryDate || undefined,
            }
          }),
        )
        const byRef = new Map(results.filter((r) => !r.isPromotionalGift).map((r) => [r.lineRef, r]))
        setLines((prev) => prev.map((l, index) => {
          const r = byRef.get(String(index))
          if (!r) return l
          const hasEngineDiscount =
            r.discountRate1 != null || r.discountRate2 != null || r.discountRate3 != null
          const next: Line = { ...l }
          if (r.baseUnitPrice != null) next.unitPrice = String(r.baseUnitPrice)
          if (hasEngineDiscount) {
            next.discount1 = String(r.discountRate1 ?? 0)
            next.discount2 = String(r.discountRate2 ?? 0)
            next.discount3 = String(r.discountRate3 ?? 0)
          }
          return next
        }))
        setPriceBadges(() => {
          const next: Record<number, { text: string; color: string; tooltip: string }[]> = {}
          results.forEach((r) => {
            if (r.badges && r.badges.length > 0 && r.lineRef != null) next[Number(r.lineRef)] = r.badges
          })
          return next
        })
      } catch {
        /* sessiz */
      }
    }, 500)
    return () => clearTimeout(handle)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dnPricingSignature])
  const onLineUnitModeChange = (index: number, product: Product | undefined, useSecondary: boolean) => {
    updateLine(index, {
      isSecondaryUnit: useSecondary,
      unitMultiplier: useSecondary ? Number(product?.secondaryUnitMultiplier ?? 1) : 1,
    })
  }
  /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - çok seviyeli birim. */
  const onLineUnitCodeChange = (index: number, product: Product | undefined, unitCode: string) => {
    const u = (product?.units ?? []).find((x) => x.unitCode === unitCode)
    const isBase = !u || u.unitCode.toUpperCase() === (product?.unit ?? '').toUpperCase()
    updateLine(index, { unitCode, unitMultiplier: isBase ? 1 : Number(u?.baseMultiplier ?? 1), isSecondaryUnit: !isBase })
  }

  // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Kaydedildi'ye taşır (stoğa DOKUNMAZ,
  // bkz. DeliveryNoteController#submitForApproval). Başarısız olursa irsaliye Taslak olarak
  // GÜVENDE kalır, kullanıcıya bilgilendirici bir uyarı gösterilir.
  const submitForApprovalIfDraft = async (id: number | undefined) => {
    if (!id) return
    try {
      await apiClient.post(`/api/delivery-notes/${id}/submit-for-approval`)
    } catch (err: any) {
      showNotification({
        type: 'warning',
        title: 'Taslak Olarak Kaydedildi',
        message: err.response?.data?.message ?? 'İrsaliye kaydedildi ancak onaya gönderilemedi - Taslak durumunda kaldı.',
      })
    }
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (isReadOnly) return
    if (vknGuardWarning) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: vknGuardWarning })
      return
    }
    try {
      const payload = {
        direction,
        partyType,
        partyId: partyIdActive ? Number(partyId) : undefined,
        shippingAddressId: shippingAddressIdActive && shippingAddressId ? Number(shippingAddressId) : undefined,
        warehouseId: warehouseIdActive && warehouseId ? Number(warehouseId) : undefined,
        deliveryDate: deliveryDateActive ? deliveryDate : undefined,
        actualShipDate: actualShipDateActive && actualShipDate ? actualShipDate : undefined,
        vehiclePlate: vehiclePlateActive ? vehiclePlate || undefined : undefined,
        carrierTaxNumber: carrierTaxNumberActive ? carrierTaxNumber || undefined : undefined,
        driverId: driverId ? Number(driverId) : undefined,
        driverName: driverName || undefined,
        carrierTitle: carrierTitle || undefined,
        driver2Name: sevk.driver2Name || undefined,
        driver2Tckn: sevk.driver2Tckn || undefined,
        trailerPlate: sevk.trailerPlate || undefined,
        packageCount: sevk.packageCount ? Number(sevk.packageCount) : undefined,
        packageType: sevk.packageType || undefined,
        transportMode: sevk.transportMode || undefined,
        receiverName: sevk.receiverName || undefined,
        receiverTckn: sevk.receiverTckn || undefined,
        isConsignment: isConsignment || undefined,
        items: lines
          .filter((l) => l.productId)
          .map((l) => ({
            productId: productIdActive ? Number(l.productId) : undefined,
            quantity: quantityActive ? Number(l.quantity) : undefined,
            unitPrice: l.unitPrice ? Number(l.unitPrice) : undefined,
            notes: itemNotesActive ? l.notes || undefined : undefined,
            unitMultiplier: l.unitMultiplier,
            isSecondaryUnit: l.isSecondaryUnit,
            unitCode: l.unitCode,
            lotNo: l.lotNo,
            serialNo: l.serialNo,
            expiryDate: l.expiryDate,
            componentSerialSelections: l.componentSerialSelections,
            serialNumbers: l.serialNumbers,
            catchWeight: l.catchWeight ? Number(l.catchWeight) : undefined,
            // bkz. PROGRESS madde 155 FAZ 8 - Fiyat Motoru'nun çözdüğü anlaşma iskontoları
            // (UI'da gizli; fatura dönüşümünde matraha yansır).
            discount1: l.discount1 ? Number(l.discount1) : undefined,
            discount2: l.discount2 ? Number(l.discount2) : undefined,
            discount3: l.discount3 ? Number(l.discount3) : undefined,
            vatRate: l.vatRate ? Number(l.vatRate) : undefined,
            // bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" kaynak sipariş kalemi.
            sourceOrderItemId: l.sourceOrderItemId,
          })),
        // bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" ile çağrılan siparişlerin id'leri; backend
        // sales_order_delivery_notes join satırlarını kurar (belge zinciri).
        // bkz. PROGRESS madde 161 FAZ 2 - satın alma tarafı "Belge Çağır" paritesi: artık her iki
        // yönde de (SALES/PURCHASE) sipariş id'leri gönderilir (backend ilgili join tablosuna yazar).
        sourceOrderIds: (() => {
          const ids = Array.from(new Set(lines.map((l) => l.sourceDocId).filter((x): x is number => x != null)))
          return ids.length ? ids : undefined
        })(),
      }
      const listRoute = direction === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes'
      if (editId) {
        await apiClient.put(`/api/delivery-notes/${editId}`, payload)
        await submitForApprovalIfDraft(Number(editId))
        showNotification({ type: 'success', title: 'İrsaliye Kaydedildi', message: 'İrsaliye başarıyla güncellendi.' })
        navigate(listRoute)
        return
      }
      const created = await apiClient.post<{ id?: number }>('/api/delivery-notes', payload)
      // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Kaydedildi'ye taşır (stoğa
      // HÂLÂ dokunmaz, bkz. DeliveryNoteService#create/#submitForApproval - stok yalnızca
      // Onayla'da uygulanır) + listeye döner (eskiden formu sıfırlayıp sayfada kalıyordu, ve
      // "stok güncellendi" diyen toast METNİ de YANLIŞTI - stok bu aşamada hiç uygulanmaz).
      await submitForApprovalIfDraft(created.data?.id)
      showNotification({ type: 'success', title: 'İrsaliye Kaydedildi', message: 'İrsaliye kaydedildi.' })
      navigate(listRoute)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İrsaliye Kaydedilemedi', message: err.response?.data?.message ?? 'İrsaliye kaydedilemedi' })
    }
  }

  // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - kolon yalnızca en az bir kalemde ÖTV varsa gösterilir.
  const hasSpecialTax = lines.some((l) => dnLineSpecialTax(l, products.find((p) => p.id === Number(l.productId))) > 0)

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      {/* bkz. PROGRESS madde 155 FAZ 9 — üst aksiyon barı (Sipariş/Teklif formlarıyla simetrik):
          Kaydet + Belge Çağır burada. */}
      <FormPageHeader
        backRoute={direction === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes'}
        title={editId ? `${title} — ${isReadOnly ? 'İncele (Salt Okunur)' : 'Düzenle'}` : title}
        formId="dn-form"
        hideSave={isReadOnly}
        savingLabel={editId ? 'Değişiklikleri Kaydet' : 'İrsaliyeyi Kaydet'}
        extraActions={
          <>
            {/* bkz. PROGRESS madde 161 FAZ 2 - satın alma tarafı "Belge Çağır" paritesi: eskiden
                yalnızca SALES'te görünürdü, artık her iki yönde de aktif. */}
            {!isReadOnly && (
              <button type="button" className="btn btn-secondary" onClick={() => setBelgeCagirOpen(true)}>
                🔗 Belge Çağır
              </button>
            )}
            {/* bkz. kullanıcı talebi - bu buton (ve açtığı e-Belge) yalnızca GİB_ONAYLANDI'da
                gösterilir: e-İrsaliye GERÇEKTEN GİB/Uyumsoft'tan onaylanmadan "resmi belge"
                diye bir şey YOKTUR - eskiden Taslak DIŞINDAKİ her salt-okunur durumda
                (Kaydedildi/Onaylandı dahil) görünüyordu ve yerel/sahte bir şablon açıyordu. */}
            {isReadOnly && noteState === 'GIB_ONAYLANDI' && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => navigate(`${listRoute}?despatch_no=${encodeURIComponent(deliveryNoteNumber)}&open_ebelge=1`)}
              >
                <Printer size={14} /> e-Belge
              </button>
            )}
          </>
        }
      />
      {serialModalIndex !== null && (
        <SerialSelectionModal
          title="Lot / Seri No Seçimi"
          slots={serialModalSlots}
          onClose={() => {
            setSerialModalIndex(null)
            setSerialModalSlots([])
          }}
          onSave={handleSerialModalSave}
        />
      )}
      {belgeCagirOpen && (
        <BelgeCagirModal
          targetType="DELIVERY_NOTE"
          customerId={partyId ? Number(partyId) : null}
          currency="TRY"
          direction={direction}
          importedQtyByLineId={lines.reduce<Record<number, number>>((acc, l) => {
            if (l.sourceOrderItemId) acc[l.sourceOrderItemId] = (acc[l.sourceOrderItemId] ?? 0) + (Number(l.quantity) || 0)
            return acc
          }, {})}
          onClose={() => setBelgeCagirOpen(false)}
          onImported={(imported) => {
            setBelgeCagirOpen(false)
            setLines((prev) => {
              const base = prev.filter((l) => l.productId || l.sourceOrderItemId)
              // bkz. PROGRESS madde 155 FAZ 10 — aynı kaynak kalem formdaysa MİKTARI ARTIR (birleştir).
              const merged = base.map((l) => {
                const im = l.sourceOrderItemId ? imported.find((x) => x.sourceLineId === l.sourceOrderItemId) : undefined
                return im ? { ...l, quantity: String((Number(l.quantity) || 0) + im.quantity) } : l
              })
              const inForm = new Set(merged.map((l) => l.sourceOrderItemId).filter(Boolean))
              const rows: Line[] = imported
                .filter((im) => !inForm.has(im.sourceLineId))
                .map((im) => ({
                  ...emptyLine(),
                  productId: String(im.productId ?? ''),
                  quantity: String(im.quantity),
                  unitPrice: String(im.unitPrice ?? '0'),
                  notes: im.lineNote ?? '',
                  discount1: String(im.discountRate ?? 0),
                  discount2: String(im.discount2 ?? 0),
                  discount3: String(im.discount3 ?? 0),
                  vatRate: String(im.vatRate ?? 20),
                  lotNo: im.lotNo ?? undefined,
                  serialNo: im.serialNo ?? undefined,
                  expiryDate: im.expiryDate ?? undefined,
                  sourceOrderItemId: im.sourceLineId,
                  sourceMaxQty: im.remainingQuantity,
                  sourceDocId: im.documentId,
                  sourceDocLabel: im.documentNumber,
                }))
              return [...merged, ...rows]
            })
            showNotification({ type: 'success', title: 'Eklendi', message: `${imported.length} kalem forma eklendi.` })
          }}
        />
      )}
      {direction === 'SALES' && selectedParty && (
        <div style={{ marginBottom: '0.5rem' }}>
          <PartySummaryCard
            name={selectedParty.companyName}
            taxNumber={selectedParty.taxNumber}
            balance={selectedParty.balance}
            riskLimit={selectedParty.riskLimit}
          />
        </div>
      )}
      {/* bkz. PROGRESS madde 162 FAZ 3 - "Bağlı Belgeler" rozet barı: cari seçildikten sonra,
          kalem tablosundan önce. */}
      {linkedSourceDocs.length > 0 && (
        <div className="source-doc-bar">
          <span className="form-hint" style={{ marginRight: '0.25rem' }}>Bağlı Belgeler:</span>
          {linkedSourceDocs.map((label) => (
            <SourceDocBadge
              key={label}
              label={label}
              disabled={isReadOnly}
              title="Bu siparişten aktarılmış kalemler var; kaldırırsan tüm kalemleri tablodan düşer."
              onRemove={() => removeSourceDoc(label)}
            />
          ))}
        </div>
      )}
      <form id="dn-form" onSubmit={onSubmit} className="form-page-body">
        <FormCard>
          <div className="field-grid-4">
            {partyIdActive && (
              <label>
                {partyLabel}
                {partyIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <LookupField
                  options={parties}
                  getId={(p) => p.id!}
                  columns={partyLookupColumns<Customer | Supplier>()}
                  getDisplayLabel={partyDisplayLabel}
                  searchText={partySearchText}
                  value={partyId ? Number(partyId) : ''}
                  onChange={(id) => setPartyId(String(id))}
                  required={partyIdRequired}
                  disabled={isReadOnly}
                  placeholder={`${partyLabel} ara...`}
                />
              </label>
            )}
            {shippingAddressIdActive && partyId && (
              <label>
                Sevkiyat Adresi
                <select value={shippingAddressId} onChange={(e) => setShippingAddressId(e.target.value)} disabled={isReadOnly}>
                  <option value="">Seçiniz</option>
                  {shippingAddresses.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.title || a.fullAddress} ({a.city ?? '-'})
                    </option>
                  ))}
                </select>
              </label>
            )}
            {warehouseIdActive && (
              <label>
                Cikis Deposu{warehouseIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <LookupField
                  options={warehouses}
                  getId={(w) => w.id!}
                  columns={warehouseLookupColumns}
                  getDisplayLabel={warehouseDisplayLabel}
                  searchText={warehouseSearchText}
                  value={warehouseId ? Number(warehouseId) : ''}
                  onChange={(id) => setWarehouseId(String(id))}
                  required={warehouseIdRequired}
                  disabled={isReadOnly}
                  placeholder="Depo ara..."
                />
              </label>
            )}
            {deliveryDateActive && (
              <label>
                Duzenleme Tarihi{deliveryDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <DateField value={deliveryDate}
                  onChange={(e) => setDeliveryDate(e.target.value)}
                  required={deliveryDateRequired}
                  disabled={isReadOnly} />
              </label>
            )}
            {actualShipDateActive && (
              <label>
                Fiili Sevk Tarihi/Saati{actualShipDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <input
                  type="datetime-local"
                  value={actualShipDate}
                  onChange={(e) => setActualShipDate(e.target.value)}
                  required={actualShipDateRequired}
                  disabled={isReadOnly}
                />
              </label>
            )}
          </div>
          {/* bkz. PROGRESS madde 155 FAZ 9 — Lojistik bloğu artık akordiyonsuz inline; ikincil/e-Belge
              alanları toggle + "Gelişmiş" akordiyonuna alındı. */}
          <div style={{ marginTop: 'var(--space-3)', fontWeight: 600, marginBottom: 'var(--space-2)' }}>
            🚚 Lojistik, Araç ve Sürücü Bilgileri
          </div>
          <div className="field-grid-4">
            {(vehiclePlateActive || carrierTaxNumberActive) && (
              <label>
                Şoför Seç
                <div style={{ display: 'flex', gap: '0.4rem' }}>
                  <div style={{ flex: 1 }}>
                    <LookupField
                      options={drivers}
                      getId={(d) => d.id!}
                      columns={driverLookupColumns}
                      getDisplayLabel={driverDisplayLabel}
                      searchText={driverSearchText}
                      value={driverId ? Number(driverId) : ''}
                      onChange={(v) => onDriverSelect(String(v))}
                      placeholder="Şoför seçin (boş bırakılırsa manuel giriş)..."
                      disabled={isReadOnly}
                    />
                  </div>
                  {driverId && !isReadOnly && (
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => onDriverSelect('')}>
                      Temizle
                    </button>
                  )}
                </div>
                <span className="form-hint">Şoför seçilince aşağıdaki alanlar otomatik dolar; elle değiştirilebilir.</span>
              </label>
            )}
            {(vehiclePlateActive || carrierTaxNumberActive) && (
              <label>
                Şoför Adı Soyadı
                <input value={driverName} onChange={(e) => setDriverName(e.target.value)} disabled={isReadOnly} />
              </label>
            )}
            {vehiclePlateActive && (
              <label>
                Araç Plakası
                <input value={vehiclePlate} onChange={(e) => setVehiclePlate(e.target.value)} placeholder="34 ABC 123" disabled={isReadOnly} />
              </label>
            )}
            {(vehiclePlateActive || carrierTaxNumberActive) && (
              <label>
                Taşıyıcı Firma İsmi
                <input value={carrierTitle} onChange={(e) => setCarrierTitle(e.target.value)} disabled={isReadOnly} />
              </label>
            )}
            {carrierTaxNumberActive && (
              <label>
                Taşıyıcı VKN/TCKN
                <input
                  value={carrierTaxNumber}
                  onChange={(e) => setCarrierTaxNumber(e.target.value.replace(/\D/g, ''))}
                  maxLength={11}
                  disabled={isReadOnly}
                />
                {vknGuardWarning && <span className="form-hint" style={{ color: 'var(--color-danger)' }}>{vknGuardWarning}</span>}
              </label>
            )}
            <label className="field-checkbox">
              <input type="checkbox" checked={isConsignment} onChange={(e) => setIsConsignment(e.target.checked)} disabled={isReadOnly} /> Konsinye Sevkiyat
            </label>
            {show2ndDriver && (
              <>
                <label>2. Şoför Ad Soyad<input value={sevk.driver2Name} onChange={(e) => setSevk({ ...sevk, driver2Name: e.target.value })} disabled={isReadOnly} /></label>
                <label>2. Şoför TCKN<input value={sevk.driver2Tckn} onChange={(e) => setSevk({ ...sevk, driver2Tckn: e.target.value.replace(/\D/g, '') })} maxLength={11} disabled={isReadOnly} /></label>
              </>
            )}
          </div>
          {!isReadOnly && !show2ndDriver && (
            <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 'var(--space-2)' }} onClick={() => setShow2ndDriver(true)}>
              + 2. Şoför Ekle
            </button>
          )}

          {/* bkz. PROGRESS madde 155 FAZ 9 (kullanıcı direktifi) — e-İrsaliye XML'ini besleyen
              alanlar ana formdan çıkarılıp buraya alındı (entity/payload/e-dönüşüm aynen çalışır). */}
          <details className="form-accordion" style={{ marginTop: 'var(--space-3)' }}>
            <summary style={{ cursor: 'pointer', fontWeight: 600, padding: '0.5rem 0' }}>
              ⚙️ e-Belge / Gelişmiş Bilgiler (Kap, Taşıma, Teslim Alan)
            </summary>
            <div className="field-grid-4" style={{ marginTop: 'var(--space-2)' }}>
              <label>Dorse Plakası<input value={sevk.trailerPlate} onChange={(e) => setSevk({ ...sevk, trailerPlate: e.target.value })} disabled={isReadOnly} /></label>
              <label>Kap Adedi<input type="number" value={sevk.packageCount} onChange={(e) => setSevk({ ...sevk, packageCount: e.target.value })} disabled={isReadOnly} /></label>
              <label>Kap Cinsi<select value={sevk.packageType} onChange={(e) => setSevk({ ...sevk, packageType: e.target.value })} disabled={isReadOnly}><option value="">—</option><option>KOLI</option><option>PALET</option><option>CUVAL</option><option>KAFES</option><option>VARIL</option></select></label>
              <label>Taşıma Şekli<select value={sevk.transportMode} onChange={(e) => setSevk({ ...sevk, transportMode: e.target.value })} disabled={isReadOnly}><option value="">—</option><option value="KENDI_ARACI">Kendi Aracı</option><option value="NAKLIYECI">Nakliyeci</option><option value="KARGO">Kargo</option></select></label>
              <label>Teslim Alan Ad Soyad<input value={sevk.receiverName} onChange={(e) => setSevk({ ...sevk, receiverName: e.target.value })} disabled={isReadOnly} /></label>
              <label>Teslim Alan TCKN<input value={sevk.receiverTckn} onChange={(e) => setSevk({ ...sevk, receiverTckn: e.target.value.replace(/\D/g, '') })} maxLength={11} disabled={isReadOnly} /></label>
            </div>
          </details>
        </FormCard>

        <FormCard>
          <div style={{ width: '100%', overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                {productIdActive && <th>Ürün{productIdRequired && ' *'}</th>}
                <th>Birim</th>
                {quantityActive && <th>Miktar{quantityRequired && ' *'}</th>}
                <th>Lot / Seri / SKT</th>
                <th>Birim Fiyat</th>
                <th>İSK 1 %</th>
                <th>İSK 2 %</th>
                <th>KDV %</th>
                {hasSpecialTax && <th style={{ textAlign: 'right' }}>ÖTV</th>}
                <th style={{ textAlign: 'right' }}>Net Tutar</th>
                {itemNotesActive && <th>Açıklama / Not</th>}
                <th></th>
              </tr>
            </thead>
            <tbody>
              {lines.map((line, index) => {
                const lineProduct = products.find((p) => p.id === Number(line.productId))
                // bkz. PROGRESS madde 155 FAZ 9 — "Belge Çağır" ile gelen satır: ürün/fiyat/iskonto kilitli.
                const locked = !!line.sourceOrderItemId
                return (
                <tr key={index} style={locked ? { background: 'var(--color-surface-alt, #f8fafc)' } : undefined}>
                  {productIdActive && (
                    <td>
                      <LookupField
                        options={
                          inStockProductIds == null
                            ? deliverableProducts
                            : deliverableProducts.filter(
                                (p) => inStockProductIds.has(p.id!) || p.id === Number(line.productId),
                              )
                        }
                        getId={(p) => p.id!}
                        columns={productLookupColumns}
                        getDisplayLabel={productDisplayLabel}
                        searchText={productSearchText}
                        value={line.productId ? Number(line.productId) : ''}
                        onChange={(id) => onLineProductChange(index, id)}
                        required={productIdRequired}
                        placeholder="Ürün ara..."
                        tableCell
                        disabled={isReadOnly || locked}
                      />
                      {locked && (
                        <span className="status-badge status-badge-blue" style={{ marginTop: '0.25rem', display: 'inline-block' }}
                          title="Bu satır bir siparişten çağrıldı; ürün/fiyat/iskonto kilitli.">
                          🔗 {line.sourceDocLabel ?? 'Sipariş'}
                        </span>
                      )}
                      {priceBadges[index]?.map((b, bi) => (
                        <span
                          key={bi}
                          className={`status-badge status-badge-${b.color}`}
                          title={b.tooltip}
                          style={{ marginTop: '0.25rem', marginLeft: bi ? '0.25rem' : 0, display: 'inline-block' }}
                        >
                          {b.text}
                        </span>
                      ))}
                    </td>
                  )}
                  <td>
                    {/* bkz. GÖREV bölüm 4 (madde 46) - stok, Ikincil Birim secildiginde Miktar ×
                        Çarpan kadar Ana Birim olarak hareket eder (bkz. DeliveryNoteService). */}
                    {lineProduct?.units && lineProduct.units.length > 1 ? (
                      <select
                        value={line.unitCode ?? lineProduct.unit ?? ''}
                        onChange={(e) => onLineUnitCodeChange(index, lineProduct, e.target.value)}
                        disabled={isReadOnly || locked}
                      >
                        {lineProduct.units.map((u) => (
                          <option key={u.unitCode} value={u.unitCode}>
                            {u.unitSymbol || u.unitName || u.unitCode}
                            {u.unitCode.toUpperCase() !== (lineProduct.unit ?? '').toUpperCase() ? ` (×${u.baseMultiplier})` : ''}
                          </option>
                        ))}
                      </select>
                    ) : lineProduct?.secondaryUnit && lineProduct?.secondaryUnitMultiplier ? (
                      <select
                        value={line.isSecondaryUnit ? 'secondary' : 'primary'}
                        onChange={(e) => onLineUnitModeChange(index, lineProduct, e.target.value === 'secondary')}
                        disabled={isReadOnly || locked}
                      >
                        <option value="primary">{lineProduct.unitSymbol || lineProduct.unit}</option>
                        <option value="secondary">
                          {lineProduct.secondaryUnit} (×{lineProduct.secondaryUnitMultiplier})
                        </option>
                      </select>
                    ) : (
                      lineProduct?.unitSymbol ?? lineProduct?.unit ?? "-"
                    )}
                  </td>
                  {quantityActive && (
                    <td>
                      <input
                        type="number" min={0}
                        max={locked ? line.sourceMaxQty : undefined}
                        required={quantityRequired}
                        value={line.quantity}
                        onChange={(e) => {
                          const v = e.target.value
                          if (locked && line.sourceMaxQty != null && Number(v) > line.sourceMaxQty) {
                            updateLine(index, { quantity: String(line.sourceMaxQty) })
                          } else updateLine(index, { quantity: v })
                        }}
                        disabled={isReadOnly}
                        title={locked ? `Kaynak belge kalan miktarı: ${line.sourceMaxQty}` : undefined}
                        style={{ width: '90px' }}
                      />
                    </td>
                  )}
                  <td>
                    {/* bkz. PROGRESS madde 184 - kit satırı (yalnızca SALES yönünde - bkz. plan
                        "Kapsam Dışı") bileşen lot/seri seçimi modal üzerinden yapılır. */}
                    {lineProduct?.isKit && direction === 'SALES' ? (
                      <>
                        <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                          onClick={() => openSerialModal(index)} disabled={isReadOnly}>
                          Bileşen Seri/Lot Seç
                        </button>
                        {(line.componentSerialSelections?.length ?? 0) > 0 && (
                          <div className="form-hint">{line.componentSerialSelections!.length} bileşen seçildi</div>
                        )}
                      </>
                    ) : lineProduct?.trackingType === 'SERIAL' && direction === 'SALES' && (Number(line.quantity) || 0) > 1 ? (
                      <>
                        <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                          onClick={() => openSerialModal(index)} disabled={isReadOnly}>
                          Seri No(lar)ı Seç ({line.quantity} adet)
                        </button>
                        {(line.serialNumbers?.length ?? 0) > 0 && (
                          <div className="form-hint">{line.serialNumbers!.length} seri seçildi</div>
                        )}
                      </>
                    ) : lineProduct?.trackingType && lineProduct.trackingType !== 'NONE' ? (
                      <div style={{ display: 'flex', flexDirection: 'column', gap: '2px', minWidth: '140px' }}>
                        {lineProduct.trackingType !== 'SERIAL' && (
                          <input
                            placeholder={direction === 'SALES' ? 'Lot No (boş = FEFO)' : 'Lot / Parti No'}
                            value={line.lotNo ?? ''}
                            onChange={(e) => updateLine(index, { lotNo: e.target.value })}
                            disabled={isReadOnly}
                          />
                        )}
                        {lineProduct.trackingType === 'SERIAL' && (
                          <input
                            placeholder="Seri No"
                            value={line.serialNo ?? ''}
                            onChange={(e) => updateLine(index, { serialNo: e.target.value })}
                            disabled={isReadOnly}
                          />
                        )}
                        {lineProduct.trackingType === 'LOT_EXPIRY' && direction !== 'SALES' && (
                          <DateField title="Son Kullanma Tarihi"
                            value={line.expiryDate ?? ''}
                            onChange={(e) => updateLine(index, { expiryDate: e.target.value })}
                            disabled={isReadOnly} />
                        )}
                      </div>
                    ) : !lineProduct?.isCatchWeight ? (
                      <span style={{ color: 'var(--color-text-muted)' }}>-</span>
                    ) : null}
                    {lineProduct?.isCatchWeight && (
                      <input
                        type="number"
                        step="0.001"
                        placeholder={`Fiili ağırlık (${lineProduct.unitSymbol ?? lineProduct.unit})`}
                        value={line.catchWeight ?? ''}
                        onChange={(e) => updateLine(index, { catchWeight: e.target.value || undefined })}
                        title="Değişken tartılı ürün: stok hareketi bu fiili ağırlıktan hesaplanır"
                        disabled={isReadOnly}
                        style={{ minWidth: '130px', marginTop: lineProduct?.trackingType && lineProduct.trackingType !== 'NONE' ? '2px' : 0 }}
                      />
                    )}
                  </td>
                  <td>
                    <input
                      type="number" step="0.01"
                      value={line.unitPrice}
                      onChange={(e) => updateLine(index, { unitPrice: e.target.value })}
                      disabled={isReadOnly || locked}
                      style={{ width: '100px' }}
                    />
                  </td>
                  <td>
                    <input type="number" step="0.01" value={line.discount1 ?? '0'}
                      onChange={(e) => updateLine(index, { discount1: e.target.value })}
                      disabled={isReadOnly || locked} style={{ width: '58px' }} />
                  </td>
                  <td>
                    <input type="number" step="0.01" value={line.discount2 ?? '0'}
                      onChange={(e) => updateLine(index, { discount2: e.target.value })}
                      disabled={isReadOnly || locked} style={{ width: '58px' }} />
                  </td>
                  <td>
                    <input type="number" step="0.01" value={line.vatRate ?? '20'}
                      onChange={(e) => updateLine(index, { vatRate: e.target.value })}
                      disabled={isReadOnly || locked} style={{ width: '58px' }} />
                  </td>
                  {hasSpecialTax && (
                    <td style={{ textAlign: 'right', whiteSpace: 'nowrap' }}>
                      {dnLineSpecialTax(line, lineProduct) > 0 ? money(dnLineSpecialTax(line, lineProduct)) : '-'}
                    </td>
                  )}
                  <td style={{ textAlign: 'right', whiteSpace: 'nowrap' }}>{money(dnLineNet(line))}</td>
                  {itemNotesActive && (
                    <td>
                      <input value={line.notes} onChange={(e) => updateLine(index, { notes: e.target.value })} disabled={isReadOnly} />
                    </td>
                  )}
                  {!isReadOnly && (
                    <td>
                      <button type="button" className="btn btn-danger btn-sm" onClick={() => removeLine(index)}>
                        Sil
                      </button>
                    </td>
                  )}
                </tr>
                )
              })}
            </tbody>
          </table>
          </div>
          {/* bkz. sınıf yorumu - master prompt bölüm 1: Salt Okunur modda satır ekleme/silme
           * aksiyonları TAMAMEN gizlenir, [Değişiklikleri Kaydet] yerine yalnızca
           * [Yazdır / e-Belge] ve [Kapat / Geri Dön] gösterilir. */}
          {!isReadOnly && (
            <div className="card-actions">
              <button type="button" className="btn btn-secondary" onClick={addLine}>
                + Kalem Ekle
              </button>
            </div>
          )}
          {/* bkz. PROGRESS madde 155 FAZ 9 — Genel Toplam kartı (sağ alt, tek başına). İrsaliye
              kaydı tutarsız saklanır; bu yalnızca ekran özeti. */}
          <div className="doc-footer" style={{ marginTop: '1rem' }}>
            <div className="doc-footer-card">
              <div className="doc-footer-row muted"><span>Ara Toplam (Matrah)</span><span>{money(lines.reduce((s, l) => s + dnLineNet(l), 0))} TRY</span></div>
              <div className="doc-footer-row muted"><span>Hesaplanan KDV</span><span>{money(lines.reduce((s, l) => s + dnLineVat(l), 0))} TRY</span></div>
              <div className="doc-footer-row grand"><span>GENEL TOPLAM</span><span>{money(lines.reduce((s, l) => s + dnLineNet(l) + dnLineVat(l), 0))} TRY</span></div>
            </div>
          </div>
        </FormCard>

      </form>
    </div>
  )
}
