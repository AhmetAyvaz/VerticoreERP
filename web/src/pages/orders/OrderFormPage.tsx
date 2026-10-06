import { Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { calculatePricingBatch } from '../../api/pricing'
import type { Customer, Order, PricingLineResult, Product, PurchaseRequisition, SalesRepresentative, Supplier, Warehouse } from '../../api/types'
import { BelgeCagirModal } from '../../components/BelgeCagirModal'
import { PurchaseRequisitionCallModal } from '../../components/PurchaseRequisitionCallModal'
import { PurchaseOrderAttachments } from '../../components/PurchaseOrderAttachments'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormCard, HeaderGrid } from '../../components/DocumentFormLayout'
import { LineNotePopover } from '../../components/LineNotePopover'
import { PartySummaryCard } from '../../components/PartySummaryCard'
import { DocumentTotalsCard } from '../../components/DocumentTotalsCard'
import { LookupField } from '../../components/LookupField'
import { partyLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText, salesRepresentativeLookupColumns, salesRepDisplayLabel, salesRepSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'
import { todayLocalDate } from '../../utils/date'
import { type ModuleKind, ORDER_STATUS_LABELS, money, qty, statusBadgeClass } from './orderShared'
import { DateField } from '../../components/DateField'
import { ProgressBadge } from '../../components/ProgressBadge'
import { ChannelShipmentPanel } from './ChannelOrderPanels'

interface Line {
  id?: number
  productId: string
  quantity: string
  unit: string
  unitPrice: string
  vatRate: string
  discountRate: string
  discount2: string
  discount3: string
  discountAmount: string
  lotNo: string
  serialNo: string
  lineNote: string
  dispatchedQuantity?: number
  receivedQuantity?: number
  invoicedQuantity?: number
  // bkz. PROGRESS madde 155 FAZ 9/10 — "Belge Çağır" ile çağrılan satır: kaynak teklif kalemi
  // referansı + rozet etiketi; ürün/fiyat/iskonto/birim KİLİTLİ (miktar ≤ sourceMaxQty).
  sourceOfferItemId?: number
  sourceMaxQty?: number
  sourceDocLabel?: string
  /** bkz. PROGRESS madde 157 - Satın Alma: İç Talep kalemi bağı (sourceOfferItemId ile aynı kilit/birleştirme mekanizması). */
  sourceRequisitionItemId?: number
}

interface AppUserLite { id?: number; fullName?: string; username?: string }

const emptyLine = (): Line => ({ productId: '', quantity: '1', unit: '', unitPrice: '', vatRate: '20', discountRate: '0', discount2: '0', discount3: '0', discountAmount: '0', lotNo: '', serialNo: '', lineNote: '' })

// bkz. PROGRESS madde 131 (test.md GAP-02) - iskonto zinciri: brüt → %d1 → %d2 → TL sabit indirim.
const lineNet = (l: Line) => {
  const gross = (Number(l.quantity) || 0) * (Number(l.unitPrice) || 0)
  const afterPct = gross * (1 - (Number(l.discountRate) || 0) / 100) * (1 - (Number(l.discount2) || 0) / 100) * (1 - (Number(l.discount3) || 0) / 100)
  return Math.max(0, afterPct - (Number(l.discountAmount) || 0))
}
const lineVat = (l: Line) => (lineNet(l) * (Number(l.vatRate) || 0)) / 100

// bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - SalesInvoiceFormPage.computeLineTotals ile AYNI
// formül (ürünün kendi ÖTV alanlarından, salt-okunur gösterim amaçlı).
const lineSpecialTax = (l: Line, product?: Product) => {
  if (!product?.isSpecialTaxLiable) return 0
  const net = lineNet(l)
  const qty = Number(l.quantity) || 0
  return Math.round((net * (product.specialTaxRate || 0) / 100 + qty * (product.specialTaxFixedAmount || 0)) * 100) / 100
}

// bkz. PROGRESS madde 155 FAZ 8 — Fiyat Motoru sonucunu satıra uygular. Anlaşma YÜZDE iskontosu
// birim fiyata GÖMÜLMEZ: Birim Fiyat = liste fiyatı, İSK 1/2/3 % = öncelik sıralı anlaşma iskontosu.
// Motor anlaşma iskontosu çözmediyse kullanıcının elle girdiği iskontolar KORUNUR.
const applyPricingResult = (l: Line, r: PricingLineResult): Line => {
  const hasEngineDiscount =
    r.discountRate1 != null || r.discountRate2 != null || r.discountRate3 != null ||
    (r.discountAmountPerUnit != null && r.discountAmountPerUnit > 0)
  const next: Line = { ...l }
  if (r.baseUnitPrice != null) next.unitPrice = String(r.baseUnitPrice)
  else if (r.netUnitPrice != null) next.unitPrice = String(r.netUnitPrice)
  if (hasEngineDiscount) {
    next.discountRate = String(r.discountRate1 ?? 0)
    next.discount2 = String(r.discountRate2 ?? 0)
    next.discount3 = String(r.discountRate3 ?? 0)
    if (r.discountAmountPerUnit != null && r.discountAmountPerUnit > 0) {
      next.discountAmount = (r.discountAmountPerUnit * (Number(l.quantity) || 0)).toFixed(2)
    }
  }
  return next
}

/** bkz. PROGRESS madde 116 bölüm 30/31 - Satış/Satın Alma Siparişi Formu (ortak bileşen). */
export function OrderFormPage({ kind }: { kind: ModuleKind }) {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const location = useLocation()
  const editMode = location.pathname.endsWith('/edit')
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { showNotification } = useNotification()

  // bkz. PROGRESS madde 123 bölüm 4 - Kritik Stok Alarmı'ndan gelen tek kalemli ön-doldurma
  // parametreleri (`?productId=&quantity=`).
  const prefillProductId = searchParams.get('productId')
  const prefillQuantity = searchParams.get('quantity')
  // bkz. PROGRESS madde 157 - "Siparişe Dönüştür": onaylı İç Talebi forma ön-doldur.
  const fromRequisition = searchParams.get('fromRequisition')

  const base = kind === 'SALES' ? '/api/sales/orders' : '/api/purchases/orders'
  const uiBase = kind === 'SALES' ? '/sales/orders' : '/purchases/orders'
  const partyEndpoint = kind === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const partyLabel = kind === 'SALES' ? 'Müşteri' : 'Tedarikçi'

  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [products, setProducts] = useState<Product[]>([])
  // bkz. aşağıdaki WMS depo-checkbox yorumu - null = filtre yok (Satın Alma / depo seçilmemiş).
  const [inStockProductIds, setInStockProductIds] = useState<Set<number> | null>(null)
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [salesReps, setSalesReps] = useState<SalesRepresentative[]>([])
  const [salesRepId, setSalesRepId] = useState('')
  const [purchasers, setPurchasers] = useState<AppUserLite[]>([])
  const [purchaserId, setPurchaserId] = useState('')
  const [documentDiscount, setDocumentDiscount] = useState('0')
  const [attachments, setAttachments] = useState<{ id: number; fileName: string; sizeBytes?: number }[]>([])
  const [partyId, setPartyId] = useState('')
  const [warehouseId, setWarehouseId] = useState('')
  const [orderDate, setOrderDate] = useState(todayLocalDate())
  const [deliveryDate, setDeliveryDate] = useState('')
  const [refNumber, setRefNumber] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [paymentType, setPaymentType] = useState('')
  const [notes, setNotes] = useState('')
  // bkz. Faz S / S1e - satış siparişi teslimat bilgisi
  const [ship, setShip] = useState({ name: '', phone: '', address: '', city: '', district: '', postalCode: '', method: '', carrier: '' })
  const [channelInfo, setChannelInfo] = useState<{ source?: string; channelOrderNo?: string; paymentStatus?: string; paymentMethod?: string; shippingFee?: number }>({})
  const [lines, setLines] = useState<Line[]>([emptyLine()])
  const [status, setStatus] = useState('DRAFT')
  const [orderNumber, setOrderNumber] = useState('')
  const [loaded, setLoaded] = useState(!id)
  const [saving, setSaving] = useState(false)
  const [belgeCagirOpen, setBelgeCagirOpen] = useState(false)
  const [reqCallOpen, setReqCallOpen] = useState(false)
  // bkz. PROGRESS madde 155 FAZ 8 — canlı fiyatlandırma: satır rozetleri (index → {text, tooltip}).
  const [priceBadges, setPriceBadges] = useState<Record<number, { text: string; color: string; tooltip: string }[]>>({})

  const readOnly = !!id && !editMode

  useEffect(() => {
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => {
      setWarehouses(res.data)
      if (!id) {
        const def = res.data.find((w) => w.isDefault) ?? res.data[0]
        if (def) setWarehouseId(String(def.id))
      }
    })
    if (kind === 'SALES') {
      apiClient.get<SalesRepresentative[]>('/api/sales-representatives/active').then((res) => setSalesReps(res.data)).catch(() => {})
    } else {
      apiClient.get<AppUserLite[]>('/api/users').then((res) => setPurchasers(res.data)).catch(() => {})
    }
  }, [partyEndpoint, id, kind])

  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  // bkz. WMS depo-checkbox test bulgusu - Satış tarafı (Sipariş) yeni satır eklerken yalnızca
  // seçili depoda fiilen stoğu (>0) olan ürünleri önerir ("depoda olmayan ürün satılamaz/sevk
  // edilemez"); Satın Alma tarafı BİLİNÇLİ OLARAK filtrelenmez (yeni ürünü o depoya İLK KEZ
  // getirmek satın almanın amacı olabilir). `products` (tam liste) HİÇ filtrelenmez - zaten
  // eklenmiş bir satırın ürünü stoktan düşse bile o satır görünür/silinebilir kalmalı.
  useEffect(() => {
    if (kind !== 'SALES' || !warehouseId) {
      setInStockProductIds(null)
      return
    }
    apiClient.get<Product[]>('/api/inventory/products', { params: { warehouseId } })
      .then((res) => setInStockProductIds(new Set(res.data.map((p) => p.id!))))
  }, [kind, warehouseId])

  // bkz. PROGRESS madde 157 - ek dosya listesi (yalnız kaydedilmiş Satın Alma Siparişinde).
  useEffect(() => {
    if (kind !== 'PURCHASE' || !id) return
    apiClient.get<{ id: number; fileName: string; sizeBytes?: number }[]>(`/api/purchases/orders/${id}/attachments`)
      .then((r) => setAttachments(r.data)).catch(() => {})
  }, [kind, id])

  useEffect(() => {
    if (!id) return
    apiClient.get<Order>(`${base}/${id}`).then((res) => {
      const o = res.data
      setOrderNumber(o.orderNumber ?? '')
      setPartyId(String(o.customerId ?? o.supplierId ?? ''))
      setWarehouseId(String(o.warehouseId ?? ''))
      setOrderDate(o.orderDate ?? todayLocalDate())
      setDeliveryDate(o.promisedDeliveryDate ?? o.expectedDeliveryDate ?? '')
      setRefNumber(o.customerPoNumber ?? o.supplierReferenceNumber ?? '')
      setSalesRepId(o.salesRepresentativeId ? String(o.salesRepresentativeId) : '')
      setPurchaserId(o.purchaserUserId ? String(o.purchaserUserId) : '')
      setDocumentDiscount(String(o.documentDiscount ?? 0))
      setCurrency(o.currency ?? 'TRY')
      setPaymentType(o.paymentType ?? '')
      setNotes(o.notes ?? '')
      setShip({
        name: o.shipToName ?? '', phone: o.shipToPhone ?? '', address: o.shipToAddress ?? '', city: o.shipToCity ?? '',
        district: o.shipToDistrict ?? '', postalCode: o.shipToPostalCode ?? '', method: o.deliveryMethod ?? '', carrier: o.shippingCarrier ?? '',
      })
      setChannelInfo({ source: o.sourceChannel, channelOrderNo: o.channelOrderNo, paymentStatus: o.paymentStatus, paymentMethod: o.paymentMethod, shippingFee: o.shippingFee })
      setStatus(o.status ?? 'DRAFT')
      setLines(
        (o.items ?? []).map((it) => ({
          id: it.id,
          productId: String(it.productId ?? ''),
          quantity: String(it.quantity ?? ''),
          unit: it.unit ?? '',
          unitPrice: String(it.unitPrice ?? ''),
          vatRate: String(it.vatRate ?? '20'),
          discountRate: String(it.discountRate ?? '0'),
          discount2: String(it.discount2 ?? '0'),
          discount3: String(it.discount3 ?? '0'),
          discountAmount: String(it.discountAmount ?? '0'),
          lotNo: it.lotNo ?? '',
          serialNo: it.serialNo ?? '',
          lineNote: it.lineNote ?? '',
          dispatchedQuantity: it.dispatchedQuantity,
          receivedQuantity: it.receivedQuantity,
          invoicedQuantity: it.invoicedQuantity,
          sourceOfferItemId: it.sourceOfferItemId ?? it.sourceRequisitionItemId,
          sourceRequisitionItemId: it.sourceRequisitionItemId,
          sourceDocLabel: it.sourceDocLabel,
        })),
      )
      setLoaded(true)
    }).catch(() => {
      showNotification({ type: 'error', title: 'Bulunamadı', message: 'Sipariş kaydına ulaşılamadı.' })
      navigate(uiBase)
    })
  }, [id, base, navigate, showNotification, uiBase])

  // bkz. PROGRESS madde 123 bölüm 4 - Kritik Stok Alarmı'ndan gelen tek kalemli ön-doldurma.
  useEffect(() => {
    if (id || !prefillProductId || products.length === 0) return
    const p = products.find((x) => x.id === Number(prefillProductId))
    if (!p) return
    setLines([
      {
        ...emptyLine(),
        productId: String(p.id),
        quantity: prefillQuantity && Number(prefillQuantity) > 0 ? String(prefillQuantity) : '1',
        unit: p.unit ?? '',
        unitPrice: String(p.purchasePrice ?? ''),
        vatRate: String(p.purchaseVatRate ?? 20),
        discountRate: '0',
      },
    ])
  }, [id, prefillProductId, prefillQuantity, products])

  // bkz. PROGRESS madde 157 - "Siparişe Dönüştür": onaylı İç Talep → sipariş kalemleri (fiyat BOŞ).
  useEffect(() => {
    if (id || kind !== 'PURCHASE' || !fromRequisition) return
    apiClient.get<PurchaseRequisition>(`/api/purchases/requisitions/${fromRequisition}`).then((r) => {
      const req = r.data
      if (req.warehouseId) setWarehouseId(String(req.warehouseId))
      setLines(
        (req.items ?? [])
          .filter((it) => Number(it.remainingOrderQuantity ?? it.quantity ?? 0) > 0)
          .map((it) => ({
            ...emptyLine(),
            productId: String(it.productId ?? ''),
            quantity: String(it.remainingOrderQuantity ?? it.quantity ?? 1),
            unit: it.unit ?? '',
            sourceOfferItemId: it.id,
            sourceRequisitionItemId: it.id,
            sourceMaxQty: Number(it.remainingOrderQuantity ?? it.quantity ?? 0),
            sourceDocLabel: req.requisitionNo,
          })),
      )
    }).catch(() => showNotification({ type: 'error', title: 'Yüklenemedi', message: 'Talep bulunamadı' }))
  }, [id, kind, fromRequisition, showNotification])

  const totals = useMemo(() => {
    // bkz. PROGRESS madde 155 FAZ 4D - dip toplam kartı için kademeli iskonto kırılımı.
    let gross = 0, d1 = 0, d2 = 0, d3 = 0, da = 0, net = 0, vat = 0, specialTax = 0
    for (const l of lines) {
      const g = (Number(l.quantity) || 0) * (Number(l.unitPrice) || 0)
      const a1 = g * ((Number(l.discountRate) || 0) / 100)
      const a2 = (g - a1) * ((Number(l.discount2) || 0) / 100)
      const a3 = (g - a1 - a2) * ((Number(l.discount3) || 0) / 100)
      gross += g; d1 += a1; d2 += a2; d3 += a3; da += Number(l.discountAmount) || 0
      net += lineNet(l); vat += lineVat(l)
      specialTax += lineSpecialTax(l, products.find((p) => p.id === Number(l.productId)))
    }
    // bkz. PROGRESS madde 157 - Dip / Genel İndirim (yalnız Satın Alma): KDV'den ÖNCE matrahtan düşülür.
    const docDisc = kind === 'PURCHASE' ? Math.min(Math.max(Number(documentDiscount) || 0, 0), net) : 0
    const factor = net > 0 ? (net - docDisc) / net : 1
    let effVat = vat
    if (docDisc > 0) {
      effVat = 0
      for (const l of lines) effVat += lineNet(l) * factor * ((Number(l.vatRate) || 0) / 100)
    }
    return { gross, d1, d2, d3, da, net, vat: effVat, docDisc, grand: net - docDisc + effVat, specialTax }
  }, [lines, kind, documentDiscount, products])
  // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - kolon yalnızca en az bir kalemde ÖTV varsa gösterilir.
  const hasSpecialTax = totals.specialTax > 0

  const selectedParty = parties.find((p) => p.id === Number(partyId)) as Customer | undefined

  const setLine = (i: number, patch: Partial<Line>) =>
    setLines((prev) => prev.map((l, idx) => (idx === i ? { ...l, ...patch } : l)))

  const onProductChange = (i: number, productId: number) => {
    const p = products.find((x) => x.id === productId)
    setLine(i, {
      productId: String(productId),
      unit: p?.unit ?? '',
      unitPrice: p ? String(kind === 'SALES' ? (p.salesPrice ?? '') : (p.purchasePrice ?? '')) : '',
      vatRate: p ? String(kind === 'SALES' ? (p.salesVatRate ?? 20) : (p.purchaseVatRate ?? 20)) : '20',
      discountRate: p && kind === 'SALES' ? String(p.defaultDiscountRate ?? 0) : '0',
    })
  }

  // bkz. PROGRESS madde 155 FAZ 8 — CANLI otomatik fiyatlandırma. Müşteri / ürün / miktar / birim /
  // tarih değişince arka planda /api/v1/pricing/calculate-batch çağrılır; geçerli bir Cari Anlaşma
  // veya Fiyat Listesi kuralı varsa Birim Fiyat + İSK 1/2/3 % + rozet OTOMATİK dolar. İmza fiyat/
  // iskonto alanlarını içermez → kendini tetiklemez. Yalnızca SATIŞ (anlaşmalar cari bazlı).
  const pricingSignature = JSON.stringify([
    kind, partyId, orderDate, currency,
    lines.map((l) => [l.productId, l.quantity, l.unit, !!l.sourceOfferItemId]),
  ])
  useEffect(() => {
    if (readOnly || kind !== 'SALES' || !partyId) return
    const targets = lines
      .map((l, index) => ({ l, index }))
      // bkz. FAZ 9 — "Belge Çağır" ile gelen kilitli satır fiyatı kaynak belgeden gelir, motora GİTMEZ.
      .filter(({ l }) => l.productId && Number(l.quantity) > 0 && !l.sourceOfferItemId)
    if (targets.length === 0) return
    const handle = setTimeout(async () => {
      try {
        const results = await calculatePricingBatch(
          targets.map(({ l, index }) => ({
            lineRef: String(index),
            productId: Number(l.productId),
            quantity: Number(l.quantity),
            unit: l.unit || null,
            partyType: 'CUSTOMER' as const,
            partyId: Number(partyId),
            priceType: 'SALES' as const,
            documentDate: orderDate || undefined,
            targetCurrency: currency || undefined,
          })),
        )
        const byRef = new Map(results.filter((r) => !r.isPromotionalGift).map((r) => [r.lineRef, r]))
        setLines((prev) => prev.map((l, index) => {
          const r = byRef.get(String(index))
          return r ? applyPricingResult(l, r) : l
        }))
        setPriceBadges(() => {
          const next: Record<number, { text: string; color: string; tooltip: string }[]> = {}
          results.forEach((r) => {
            if (r.badges && r.badges.length > 0 && r.lineRef != null) next[Number(r.lineRef)] = r.badges
          })
          return next
        })
      } catch {
        /* sessiz — fiyatlandırma başarısızsa kullanıcı elle girer */
      }
    }, 500)
    return () => clearTimeout(handle)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pricingSignature])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!partyId) return showNotification({ type: 'error', title: 'Doğrulama Hatası', message: `${partyLabel} zorunludur.` })
    if (!warehouseId) return showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Depo zorunludur.' })
    if (deliveryDate && deliveryDate < orderDate)
      return showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Teslim tarihi sipariş tarihinden önce olamaz.' })
    const valid = lines.filter((l) => l.productId && Number(l.quantity) > 0)
    if (valid.length === 0)
      return showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'En az bir ürün satırı ekleyin (Miktar > 0).' })

    const payload: Record<string, unknown> = {
      [kind === 'SALES' ? 'customerId' : 'supplierId']: Number(partyId),
      warehouseId: Number(warehouseId),
      orderDate,
      currency,
      paymentType: paymentType || undefined,
      notes: notes || undefined,
      items: valid.map((l) => ({
        id: l.id,
        productId: Number(l.productId),
        quantity: Number(l.quantity),
        unit: l.unit || undefined,
        unitPrice: Number(l.unitPrice) || 0,
        vatRate: Number(l.vatRate) || 0,
        discountRate: Number(l.discountRate) || 0,
        discount2: Number(l.discount2) || 0,
        discount3: Number(l.discount3) || 0,
        discountAmount: Number(l.discountAmount) || 0,
        lotNo: l.lotNo || undefined,
        serialNo: l.serialNo || undefined,
        lineNote: l.lineNote || undefined,
        // bkz. madde 155 FAZ 9 (Teklif) / madde 157 (İç Talep) — kayıt anında stat/adet takibi
        // backend link servisinde işlenir.
        sourceOfferItemId: kind === 'SALES' ? l.sourceOfferItemId : undefined,
        sourceRequisitionItemId: kind === 'PURCHASE' ? (l.sourceRequisitionItemId ?? l.sourceOfferItemId) : undefined,
      })),
    }
    if (kind === 'SALES') {
      payload.promisedDeliveryDate = deliveryDate || undefined
      payload.customerPoNumber = refNumber || undefined
      payload.shipToName = ship.name || undefined
      payload.shipToPhone = ship.phone || undefined
      payload.shipToAddress = ship.address || undefined
      payload.shipToCity = ship.city || undefined
      payload.shipToDistrict = ship.district || undefined
      payload.shipToPostalCode = ship.postalCode || undefined
      payload.deliveryMethod = ship.method || undefined
      payload.shippingCarrier = ship.carrier || undefined
      payload.salesRepresentativeId = salesRepId ? Number(salesRepId) : undefined
    } else {
      payload.expectedDeliveryDate = deliveryDate || undefined
      payload.supplierReferenceNumber = refNumber || undefined
      payload.purchaserUserId = purchaserId ? Number(purchaserId) : undefined
      payload.documentDiscount = Number(documentDiscount) || 0
    }

    setSaving(true)
    try {
      const res = id
        ? await apiClient.put<Order>(`${base}/${id}`, payload)
        : await apiClient.post<Order>(base, payload)
      // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Onay Bekliyor'a taşır (hiçbir
      // stok/muhasebe etkisi yok, salt statü geçişi). Başarısız olursa sipariş Taslak olarak
      // GÜVENDE kalır, kullanıcıya bilgilendirici bir uyarı gösterilir.
      if (res.data.status === 'DRAFT' && res.data.id) {
        try {
          await apiClient.post(`${base}/${res.data.id}/submit-for-approval`)
        } catch (submitErr: any) {
          showNotification({
            type: 'warning',
            title: 'Taslak Olarak Kaydedildi',
            message: submitErr.response?.data?.message ?? 'Sipariş kaydedildi ancak onaya gönderilemedi - Taslak durumunda kaldı.',
          })
        }
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${res.data.orderNumber} kaydedildi.` })
      navigate(uiBase)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? err.response?.data?.error ?? 'Sipariş kaydedilemedi.' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) return <p className="form-hint">Yükleniyor...</p>

  const prod = (l: Line) => products.find((p) => p.id === Number(l.productId))
  const available = (p?: Product) => (Number(p?.currentStock ?? 0) - Number(p?.qtyReserved ?? 0))
  // bkz. PROGRESS madde 155 FAZ 9 — bir teklif çağrıldıysa Cari / Para Birimi / Plasiyer kilitlenir
  // (Sipariş Tarihi / Çıkış Deposu / PO No serbest kalır). İç Talep'te tedarikçi/para birimi
  // KİLİTLENMEZ (talepte cari/fiyat yoktur - kullanıcı seçer).
  const hasImported = kind === 'SALES' && lines.some((l) => l.sourceOfferItemId)

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      <form id="order-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute={uiBase}
          title={id ? (readOnly ? `Sipariş: ${orderNumber}` : `Sipariş Düzenle: ${orderNumber}`) : 'Yeni Sipariş Oluştur'}
          formId="order-form"
          saving={saving}
          hideSave={readOnly}
          extraActions={
            <span style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
              {kind === 'SALES' && !readOnly && (
                <button type="button" className="btn btn-secondary" onClick={() => setBelgeCagirOpen(true)}>
                  🔗 Belge Çağır (Onaylı Teklifler)
                </button>
              )}
              {kind === 'PURCHASE' && !readOnly && (
                <button type="button" className="btn btn-secondary" onClick={() => setReqCallOpen(true)}>
                  🔗 Belge Çağır (Onaylı Talepler)
                </button>
              )}
              {id && <span className={statusBadgeClass(status)}>{ORDER_STATUS_LABELS[status] ?? status}</span>}
            </span>
          }
        />
        <div className="form-page-body">
          <FormCard>
            <HeaderGrid
              left={
                <>
                  <label>
                    {partyLabel} <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <LookupField
                      options={parties}
                      getId={(p) => p.id!}
                      columns={partyLookupColumns<Customer | Supplier>()}
                      getDisplayLabel={partyDisplayLabel}
                      searchText={partySearchText}
                      value={partyId ? Number(partyId) : ''}
                      onChange={(v) => setPartyId(String(v))}
                      placeholder={`${partyLabel} ara...`}
                      disabled={readOnly || hasImported}
                    />
                  </label>
                  <label>
                    Ödeme Tipi
                    <select value={paymentType} onChange={(e) => setPaymentType(e.target.value)} disabled={readOnly}>
                      <option value="">- Seçiniz -</option>
                      <option value="CASH">Peşin</option>
                      <option value="CREDIT">Vadeli</option>
                    </select>
                  </label>
                  <label>
                    Para Birimi
                    <input value={currency} onChange={(e) => setCurrency(e.target.value.toUpperCase())} maxLength={3} disabled={readOnly || hasImported} />
                  </label>
                  {kind === 'SALES' && (
                    <label>
                      Plasiyer / Satış Temsilcisi
                      <LookupField
                        options={salesReps}
                        getId={(r) => r.id!}
                        columns={salesRepresentativeLookupColumns}
                        getDisplayLabel={salesRepDisplayLabel}
                        searchText={salesRepSearchText}
                        value={salesRepId ? Number(salesRepId) : ''}
                        onChange={(v) => setSalesRepId(String(v))}
                        placeholder="Plasiyer / Satış Temsilcisi ara..."
                        disabled={readOnly || hasImported}
                      />
                    </label>
                  )}
                  {kind === 'PURCHASE' && (
                    <label>
                      Satın Alma Sorumlusu
                      <select value={purchaserId} onChange={(e) => setPurchaserId(e.target.value)} disabled={readOnly}>
                        <option value="">- Seçiniz -</option>
                        {purchasers.map((u) => (
                          <option key={u.id} value={u.id}>{u.fullName || u.username}</option>
                        ))}
                      </select>
                    </label>
                  )}
                  {kind === 'SALES' && selectedParty && (
                    <PartySummaryCard
                      name={selectedParty.companyName}
                      taxNumber={selectedParty.taxNumber}
                      balance={selectedParty.balance}
                      riskLimit={selectedParty.riskLimit}
                    />
                  )}
                </>
              }
              right={
                <>
                  <label>
                    {kind === 'SALES' ? 'Çıkış Deposu' : 'Giriş Deposu'} <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <LookupField
                      options={warehouses}
                      getId={(w) => w.id!}
                      columns={warehouseLookupColumns}
                      getDisplayLabel={warehouseDisplayLabel}
                      searchText={warehouseSearchText}
                      value={warehouseId ? Number(warehouseId) : ''}
                      onChange={(id) => setWarehouseId(String(id))}
                      disabled={readOnly}
                      required
                      placeholder="Depo ara..."
                    />
                  </label>
                  <label>
                    Sipariş Tarihi <span style={{ color: 'var(--color-danger)' }}> *</span>
                    <DateField value={orderDate} onChange={(e) => setOrderDate(e.target.value)} disabled={readOnly} required />
                  </label>
                  <label>
                    {kind === 'SALES' ? 'Vaat Edilen Teslim Tarihi' : 'Beklenen Teslim Tarihi'}
                    <DateField value={deliveryDate} onChange={(e) => setDeliveryDate(e.target.value)} disabled={readOnly} />
                  </label>
                  <label>
                    {kind === 'SALES' ? 'Müşteri Sipariş / PO No' : 'Tedarikçi Referans No'}
                    <input value={refNumber} onChange={(e) => setRefNumber(e.target.value)} disabled={readOnly} />
                  </label>
                  {kind === 'SALES' && (
                    <>
                      <label>
                        Teslimat Yöntemi
                        <select value={ship.method} onChange={(e) => setShip({ ...ship, method: e.target.value })} disabled={readOnly}>
                          <option value="">—</option>
                          <option value="SHIPMENT">Kargo</option>
                          <option value="PICKUP">Gel-al</option>
                        </select>
                      </label>
                      <label>
                        Teslim Alan
                        <input value={ship.name} maxLength={200} onChange={(e) => setShip({ ...ship, name: e.target.value })} disabled={readOnly} />
                      </label>
                      <label>
                        Teslimat Telefonu
                        <input value={ship.phone} maxLength={30} onChange={(e) => setShip({ ...ship, phone: e.target.value })} disabled={readOnly} />
                      </label>
                      <label className="doc-col-2">
                        Teslimat Adresi
                        <input value={ship.address} maxLength={500} onChange={(e) => setShip({ ...ship, address: e.target.value })} disabled={readOnly} />
                      </label>
                      <label>
                        İl
                        <input value={ship.city} maxLength={100} onChange={(e) => setShip({ ...ship, city: e.target.value })} disabled={readOnly} />
                      </label>
                      <label>
                        İlçe
                        <input value={ship.district} maxLength={100} onChange={(e) => setShip({ ...ship, district: e.target.value })} disabled={readOnly} />
                      </label>
                      <label>
                        Posta Kodu
                        <input value={ship.postalCode} maxLength={20} onChange={(e) => setShip({ ...ship, postalCode: e.target.value })} disabled={readOnly} />
                      </label>
                      {channelInfo.source && channelInfo.source !== 'SALES_ORDER' && (
                        <label className="doc-col-2">
                          Kanal / Ödeme <span className="form-hint">(salt-okunur)</span>
                          <input
                            disabled
                            value={[channelInfo.source, channelInfo.channelOrderNo, channelInfo.paymentMethod, channelInfo.paymentStatus]
                              .filter(Boolean)
                              .join(' · ')}
                          />
                        </label>
                      )}
                    </>
                  )}
                  <label className="doc-col-2">
                    Not / Açıklama
                    <textarea
                      value={notes}
                      onChange={(e) => setNotes(e.target.value)}
                      rows={2}
                      disabled={readOnly}
                      placeholder="Siparişe ilişkin genel açıklama / uyarı…"
                    />
                  </label>
                </>
              }
            />
          </FormCard>

          {readOnly && id && ship.method === 'SHIPMENT' && (channelInfo.source === 'B2B' || channelInfo.source === 'B2C') && <ChannelShipmentPanel salesOrderId={Number(id)} />}

          <FormCard>
            <div style={{ width: '100%', overflowX: 'auto' }}>
              <table className="items-table" style={{ minWidth: '1320px' }}>
                <thead>
                  <tr>
                    <th style={{ width: '24%' }}>ÜRÜN</th>
                    <th>BİRİM</th>
                    <th>FİİLİ STOK</th>
                    <th>TAAHHÜT</th>
                    <th>KULLANILABİLİR</th>
                    {kind === 'PURCHASE' && <th>BEKLENEN TEDARİK</th>}
                    <th>{kind === 'SALES' ? 'SİPARİŞ MİK.' : 'SİPARİŞ MİK.'}</th>
                    {id && <th>{kind === 'SALES' ? 'SEVK' : 'ALINAN'}</th>}
                    <th>BİRİM FİYAT</th>
                    <th>KDV %</th>
                    <th>İSK. 1 %</th>
                    <th>İSK. 2 %</th>
                    <th>İSK. 3 %</th>
                    <th>İSK. TL</th>
                    <th>LOT / SERİ</th>
                    {hasSpecialTax && <th>ÖTV</th>}
                    <th>TUTAR</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {lines.map((l, i) => {
                    const p = prod(l)
                    // bkz. madde 155 FAZ 9 — Teklif'ten gelen satır: ürün/fiyat/iskonto/birim KİLİTLİ.
                    // bkz. madde 157 — İç Talep'ten gelen satırda YALNIZ ürün + birim + miktar-tavanı
                    // kilitli; FİYAT/KDV/İSKONTO kullanıcıdan (talepte fiyat yoktur).
                    const fromReq = kind === 'PURCHASE' && !!l.sourceRequisitionItemId
                    const locked = !!l.sourceOfferItemId && !fromReq
                    const productLocked = locked || fromReq
                    return (
                      <tr key={i} style={productLocked ? { background: 'var(--color-surface-alt, #f8fafc)' } : undefined}>
                        <td>
                          <LookupField
                            options={
                              inStockProductIds == null
                                ? products
                                : products.filter((p) => inStockProductIds.has(p.id!) || p.id === Number(l.productId))
                            }
                            getId={(x) => x.id!}
                            columns={productLookupColumns}
                            getDisplayLabel={productDisplayLabel}
                            searchText={productSearchText}
                            value={l.productId ? Number(l.productId) : ''}
                            onChange={(v) => onProductChange(i, v)}
                            placeholder="Ürün ara..."
                            tableCell
                            disabled={readOnly || productLocked}
                          />
                          {productLocked && (
                            <span className="status-badge status-badge-blue" style={{ marginTop: '0.25rem', display: 'inline-block' }}
                              title={fromReq
                                ? 'Bu satır bir İç Talepten çağrıldı; ürün ve birim kilitli, fiyat/iskontoyu siz girersiniz (miktarı azaltabilir veya satırı silebilirsiniz).'
                                : 'Bu satır bir tekliften çağrıldı; ürün/fiyat/iskonto kilitli.'}>
                              🔗 {l.sourceDocLabel ?? (fromReq ? 'Talep' : 'Teklif')}
                            </span>
                          )}
                          {priceBadges[i]?.map((b, bi) => (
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
                        <td><input value={l.unit} onChange={(e) => setLine(i, { unit: e.target.value })} disabled={readOnly || productLocked} style={{ width: '60px' }} /></td>
                        <td style={{ textAlign: 'right' }}>{p ? qty(p.currentStock) : '-'}</td>
                        <td style={{ textAlign: 'right' }}>{p ? qty(p.qtyReserved) : '-'}</td>
                        <td style={{ textAlign: 'right', fontWeight: 700, color: 'var(--color-primary, #2563eb)' }}>
                          {p ? qty(available(p)) : '-'}
                        </td>
                        {kind === 'PURCHASE' && <td style={{ textAlign: 'right' }}>{p ? qty(p.qtyOnWay) : '-'}</td>}
                        <td>
                          <input
                            type="number" step="0.001" min={0}
                            max={productLocked ? l.sourceMaxQty : undefined}
                            value={l.quantity}
                            onChange={(e) => {
                              const v = e.target.value
                              if (productLocked && l.sourceMaxQty != null && Number(v) > l.sourceMaxQty) {
                                setLine(i, { quantity: String(l.sourceMaxQty) })
                              } else setLine(i, { quantity: v })
                            }}
                            disabled={readOnly}
                            title={productLocked ? `Kaynak belge kalan miktarı: ${l.sourceMaxQty}` : undefined}
                            style={{ width: '90px' }}
                          />
                        </td>
                        {id && (
                          <td style={{ textAlign: 'right' }}>
                            {/* bkz. PROGRESS madde 162 FAZ 9 - liste sayfalarındaki ProgressBadge
                                (madde 130 civarı) ile AYNI bileşen; eskiden burada yalnız ham sayı
                                vardı, oran/yüzde görmek için sipariş miktarıyla zihinde
                                karşılaştırmak gerekiyordu. */}
                            <ProgressBadge
                              done={kind === 'SALES' ? l.dispatchedQuantity : l.receivedQuantity}
                              total={Number(l.quantity) || 0}
                            />
                          </td>
                        )}
                        <td><input type="number" step="0.01" value={l.unitPrice} onChange={(e) => setLine(i, { unitPrice: e.target.value })} disabled={readOnly || locked} style={{ width: '100px' }} /></td>
                        <td><input type="number" step="0.01" value={l.vatRate} onChange={(e) => setLine(i, { vatRate: e.target.value })} disabled={readOnly || locked} style={{ width: '60px' }} /></td>
                        <td><input type="number" step="0.01" value={l.discountRate} onChange={(e) => setLine(i, { discountRate: e.target.value })} disabled={readOnly || locked} style={{ width: '58px' }} /></td>
                        <td><input type="number" step="0.01" value={l.discount2} onChange={(e) => setLine(i, { discount2: e.target.value })} disabled={readOnly || locked} style={{ width: '58px' }} /></td>
                        <td><input type="number" step="0.01" value={l.discount3} onChange={(e) => setLine(i, { discount3: e.target.value })} disabled={readOnly || locked} style={{ width: '58px' }} /></td>
                        <td><input type="number" step="0.01" value={l.discountAmount} onChange={(e) => setLine(i, { discountAmount: e.target.value })} disabled={readOnly || locked} style={{ width: '80px' }} /></td>
                        <td>
                          <input value={l.lotNo} onChange={(e) => setLine(i, { lotNo: e.target.value })} disabled={readOnly} placeholder="Lot" style={{ width: '64px' }} />
                          <input value={l.serialNo} onChange={(e) => setLine(i, { serialNo: e.target.value })} disabled={readOnly} placeholder="Seri" style={{ width: '64px' }} />
                        </td>
                        {hasSpecialTax && (
                          <td style={{ textAlign: 'right' }}>
                            {(() => {
                              const st = lineSpecialTax(l, p)
                              return st > 0 ? money(st) : '-'
                            })()}
                          </td>
                        )}
                        <td style={{ textAlign: 'right' }}>{money(lineNet(l) + lineVat(l))}</td>
                        <td style={{ whiteSpace: 'nowrap' }}>
                          <LineNotePopover value={l.lineNote} onChange={(v) => setLine(i, { lineNote: v })} disabled={readOnly} />
                          {!readOnly && (
                            <button type="button" className="btn-icon" onClick={() => setLines((prev) => prev.filter((_, idx) => idx !== i))}>
                              <Trash2 size={15} />
                            </button>
                          )}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
            {!readOnly && (
              <button type="button" className="btn btn-secondary" style={{ marginTop: '0.5rem' }} onClick={() => setLines((prev) => [...prev, emptyLine()])}>
                + Kalem Ekle
              </button>
            )}
            {kind === 'PURCHASE' && id && (
              <PurchaseOrderAttachments orderId={id} readOnly={readOnly} attachments={attachments} onChange={setAttachments} />
            )}
            {/* bkz. PROGRESS madde 155 FAZ 10 — Genel Toplam AYNI kalem kartı içinde, sağ altta. */}
            <DocumentTotalsCard
              currency={currency}
              gross={totals.gross}
              discount1={totals.d1}
              discount2={totals.d2}
              discount3={totals.d3}
              discountAmount={totals.da}
              net={totals.net}
              vat={totals.vat}
              grand={totals.grand}
              documentDiscountInput={
                kind === 'PURCHASE' ? (
                  <input
                    type="number" step="0.01" min={0}
                    value={documentDiscount}
                    onChange={(e) => setDocumentDiscount(e.target.value)}
                    disabled={readOnly}
                    style={{ width: 110, textAlign: 'right' }}
                  />
                ) : undefined
              }
            />
          </FormCard>
        </div>
      </form>
      {reqCallOpen && (
        <PurchaseRequisitionCallModal
          importedQtyByLineId={lines.reduce<Record<number, number>>((acc, l) => {
            const key = l.sourceRequisitionItemId ?? l.sourceOfferItemId
            if (key) acc[key] = (acc[key] ?? 0) + (Number(l.quantity) || 0)
            return acc
          }, {})}
          onClose={() => setReqCallOpen(false)}
          onImported={(imported) => {
            setReqCallOpen(false)
            setLines((prev) => {
              const base = prev.filter((l) => l.productId || l.sourceRequisitionItemId)
              const merged = base.map((l) => {
                const key = l.sourceRequisitionItemId ?? l.sourceOfferItemId
                const im = key ? imported.find((x) => x.sourceLineId === key) : undefined
                return im ? { ...l, quantity: String((Number(l.quantity) || 0) + im.quantity) } : l
              })
              const inForm = new Set(merged.map((l) => l.sourceRequisitionItemId ?? l.sourceOfferItemId).filter(Boolean))
              const rows: Line[] = imported
                .filter((im) => !inForm.has(im.sourceLineId))
                .map((im) => ({
                  ...emptyLine(),
                  productId: String(im.productId ?? ''),
                  quantity: String(im.quantity),
                  unit: im.unit ?? '',
                  sourceOfferItemId: im.sourceLineId,
                  sourceRequisitionItemId: im.sourceLineId,
                  sourceMaxQty: im.remainingQuantity,
                  sourceDocLabel: im.requisitionNo,
                }))
              return [...merged, ...rows]
            })
            showNotification({ type: 'success', title: 'Eklendi', message: `${imported.length} kalem forma eklendi (kaynak: ${imported[0]?.requisitionNo ?? '-'}).` })
          }}
        />
      )}
      {belgeCagirOpen && (
        <BelgeCagirModal
          targetType="ORDER"
          customerId={partyId ? Number(partyId) : null}
          currency={currency}
          importedQtyByLineId={lines.reduce<Record<number, number>>((acc, l) => {
            if (l.sourceOfferItemId) acc[l.sourceOfferItemId] = (acc[l.sourceOfferItemId] ?? 0) + (Number(l.quantity) || 0)
            return acc
          }, {})}
          onClose={() => setBelgeCagirOpen(false)}
          onImported={(imported) => {
            setBelgeCagirOpen(false)
            setLines((prev) => {
              // boş başlangıç satırını at
              const base = prev.filter((l) => l.productId || l.sourceOfferItemId)
              // bkz. PROGRESS madde 155 FAZ 10 — aynı kaynak kalem zaten formdaysa MİKTARI ARTIR (birleştir).
              const merged = base.map((l) => {
                const im = l.sourceOfferItemId ? imported.find((x) => x.sourceLineId === l.sourceOfferItemId) : undefined
                return im ? { ...l, quantity: String((Number(l.quantity) || 0) + im.quantity) } : l
              })
              const inForm = new Set(merged.map((l) => l.sourceOfferItemId).filter(Boolean))
              const rows: Line[] = imported
                .filter((im) => !inForm.has(im.sourceLineId))
                .map((im) => ({
                  ...emptyLine(),
                  productId: String(im.productId ?? ''),
                  quantity: String(im.quantity),
                  unit: im.unit ?? '',
                  unitPrice: String(im.unitPrice ?? ''),
                  vatRate: String(im.vatRate ?? 20),
                  discountRate: String(im.discountRate ?? 0),
                  discount2: String(im.discount2 ?? 0),
                  discount3: String(im.discount3 ?? 0),
                  discountAmount: String(im.discountAmount ?? 0),
                  lotNo: im.lotNo ?? '',
                  serialNo: im.serialNo ?? '',
                  lineNote: im.lineNote ?? '',
                  sourceOfferItemId: im.sourceLineId,
                  sourceMaxQty: im.remainingQuantity,
                  sourceDocLabel: im.documentNumber,
                }))
              return [...merged, ...rows]
            })
            showNotification({ type: 'success', title: 'Eklendi', message: `${imported.length} kalem forma eklendi (kaynak: ${imported[0]?.documentNumber ?? '-'}).` })
          }}
        />
      )}
    </div>
  )
}
