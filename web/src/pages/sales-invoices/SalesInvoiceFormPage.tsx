import { ArrowLeft, Printer } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, DeliveryNote, Invoice, InvoiceItem, Order, PartyAddress, Product } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { todayLocalDate } from '../../utils/date'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

const SCREEN_KEY = 'sales.invoices.form'

interface FormItem extends InvoiceItem {
  /** Yalnizca UI - '%' modundaysa discount1/discount2, 'TL' modundaysa discountAmount gonderilir. */
  discountMode: 'percent' | 'amount'
  /** bkz. PROGRESS madde 122 bölüm 3 - açık siparişten aktarılan satırların kaynak sipariş id'si
   * (yalnızca UI; sipariş seçimi kaldırılınca ilgili satırlar geri çekilir). Payload'a gönderilmez. */
  sourceOrderId?: number
}

const emptyItem: FormItem = {
  productId: 0,
  quantity: 1,
  unitPrice: 0,
  vatRate: 20,
  discountMode: 'percent',
  unitMultiplier: 1,
  isSecondaryUnit: false,
}

function daysAgoIso(days: number): string {
  const d = new Date()
  d.setDate(d.getDate() - days)
  return d.toISOString().slice(0, 10)
}

/** Backend PricingCalculator.computeLine ile birebir ayni hesap - dip toplamlarin
 * kaydetmeden ONCE anlik gosterilebilmesi icin (bkz. PROGRESS.md madde 39).
 * bkz. GÖREV bölüm 4 (madde 46) - unitPrice DAİMA Ana Birim fiyatıdır; İkincil Birim
 * seçilince (unitMultiplier>1) brüt tutar da bu çarpanla büyür ("Miktar × Birim Fiyat × Çarpan"). */
function computeLineTotals(item: FormItem) {
  const multiplier = item.unitMultiplier || 1
  // bkz. PROGRESS madde 115 QA bulgusu (FINDING-25) - negatif miktar/fiyat geçersiz bir
  // satırdır; brüt tutar 0'a sabitlenir ki "Toplam İskonto" negatif görünmesin (submit ayrıca
  // onSubmit'te engellenir).
  const gross = Math.max(0, (item.quantity || 0) * (item.unitPrice || 0) * multiplier)
  const afterD1 = gross * (100 - (item.discount1 || 0)) / 100
  const afterD2 = afterD1 * (100 - (item.discount2 || 0)) / 100
  let net = afterD2 - (item.discountAmount || 0)
  if (net < 0) net = 0
  net = Math.round(net * 100) / 100
  const vat = Math.round((net * (item.vatRate || 0)) / 100 * 100) / 100
  return { gross, net, vat, grand: net + vat }
}

/** bkz. serp-spec.md SS1.3 (Satis Faturasi Olusturma), docs/ui-patterns.md SS5.
 * bkz. PROGRESS.md madde 39 - Tasiyici Firma/Surucu Adi/Arac Plakasi/Sozlesme No
 * alanlari (Irsaliyenin konusu) formdan TAMAMEN kaldirildi. Para Birimi, Not/Aciklama,
 * Iskonto %/TL toggle'i, urun secildiginde Birim Fiyat/KDV/Birim otomatik doldurma,
 * dip toplamlar (anlik hesaplanan) ve Fatura Senaryosu otomasyonu (e-Fatura mukellef
 * degilse EARSIV kilitli, mukellefse TICARI varsayilan ama degistirilebilir) eklendi.
 * `?editId=` query param'i ile ayni form Taslak fatura DUZENLEME modunda da calisir
 * (bkz. InvoiceListPage "Duzenle" aksiyonu) - o durumda PUT, aksi halde POST kullanilir. */
export function SalesInvoiceFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const navigate = useNavigate()
  const location = useLocation()
  const [searchParams] = useSearchParams()
  const editId = searchParams.get('editId')
  // bkz. GÖREV bölüm 3 (madde 48) - "📄 Faturalaştır": İrsaliye Listesi'nden kullanıcı bu forma
  // ÖNCEDEN DOLDURULMUŞ ama HENÜZ KAYDEDİLMEMİŞ bir taslak ile yönlendirilir (bkz.
  // DeliveryNoteListPage.tsx `navigate(..., { state: { prefillInvoice } })`); kullanıcı formu
  // gözden geçirip/değiştirip normal "Fatura Oluştur" akışıyla kaydeder - hiçbir sunucu
  // çağrısı burada YAPILMAZ, yalnızca React state önceden doldurulur.
  const prefill = (location.state as { prefillInvoice?: Invoice } | null)?.prefillInvoice

  const { items: vatRateItems } = useMasterData('VAT_RATE')
  const { items: invoiceProfileItems } = useMasterData('INVOICE_PROFILE')
  const { items: invoiceTypeItems } = useMasterData('INVOICE_TYPE')
  const { items: currencyItems } = useMasterData('CURRENCY')
  const [customers, setCustomers] = useState<Customer[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const [customerId, setCustomerId] = useState<number | ''>('')
  const [billingAddresses, setBillingAddresses] = useState<PartyAddress[]>([])
  const [billingAddressId, setBillingAddressId] = useState<number | ''>('')
  const [paymentType, setPaymentType] = useState<'CASH' | 'CREDIT'>('CREDIT')
  const [invoiceDate, setInvoiceDate] = useState(() => todayLocalDate())
  const [dueDate, setDueDate] = useState('')
  const [invoiceProfile, setInvoiceProfile] = useState('')
  const [invoiceType, setInvoiceType] = useState('')
  const [waybillNumber, setWaybillNumber] = useState('')
  const [waybillDate, setWaybillDate] = useState('')
  const [orderNumber, setOrderNumber] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [notes, setNotes] = useState('')
  const [items, setItems] = useState<FormItem[]>([{ ...emptyItem }])
  const { showNotification } = useNotification()
  // bkz. GÖREV bölüm 4 (madde 48) - "[ ] İrsaliye Bilgisi Ekle" toggle'ı: kapalıyken Irsaliye
  // No/Tarihi alanları gizlenir. Faturalaştır akışından geldiyse (bkz. sourceDeliveryNoteIds)
  // OTOMATİK açılır ve alanlar salt-okunur/geri-linkli gösterilir (bkz. render altında).
  const [showWaybillInfo, setShowWaybillInfo] = useState(false)
  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
  // Durum Bazlı Yetkilendirme Kontrolü: `status!=='DRAFT'` olan bir kayıt bu forma `?editId=`
  // ile geldiğinde SALT OKUNUR render edilir (DeliveryNoteFormPage.tsx'teki `isReadOnly`
  // ilkesiyle AYNI).
  const [invoiceStatus, setInvoiceStatus] = useState<string | undefined>(undefined)
  const [invoiceNumber, setInvoiceNumber] = useState('')
  const [sourceDeliveryNoteIds, setSourceDeliveryNoteIds] = useState<number[] | undefined>(undefined)
  // bkz. PROGRESS.md madde 73 - GÖREV bölüm 4.A: "İrsaliye No" artık serbest metin değil,
  // seçili müşterinin AÇIK (status=OPEN) irsaliyelerinden seçilen bir dropdown'dır.
  const [openDeliveryNotes, setOpenDeliveryNotes] = useState<DeliveryNote[]>([])
  // bkz. PROGRESS madde 122 bölüm 3 - "Sipariş Bilgisi Ekle": seçili müşterinin AÇIK/ONAYLI
  // siparişlerinden bir veya birden fazlasını seçip kalemlerini faturaya aktarır (İrsaliye
  // Bilgisi Ekle deseninin simetriği).
  const [showOrderInfo, setShowOrderInfo] = useState(false)
  const [customerOrders, setCustomerOrders] = useState<Order[]>([])
  const [selectedOrderIds, setSelectedOrderIds] = useState<number[]>([])

  useEffect(() => {
    if (!prefill) return
    setCustomerId(prefill.customerId ?? '')
    setPaymentType(prefill.paymentType ?? 'CREDIT')
    setInvoiceDate(prefill.invoiceDate || todayLocalDate())
    setInvoiceProfile(prefill.invoiceProfile ?? '')
    setInvoiceType(prefill.invoiceType ?? '')
    setWaybillNumber(prefill.waybillNumber ?? '')
    setWaybillDate(prefill.waybillDate ?? '')
    setCurrency(prefill.currency ?? 'TRY')
    setShowWaybillInfo(true)
    setSourceDeliveryNoteIds(prefill.sourceDeliveryNoteIds)
    setItems(
      prefill.items.length
        ? prefill.items.map((it) => ({ ...emptyItem, ...it, discountMode: 'percent' as const }))
        : [{ ...emptyItem }],
    )
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    // bkz. GÖREV bölüm 3.C.2 - pasif kategorideki urunler YENI fatura olusturma
    // ekranindaki secimden gizlenir (gecmis kayitlar etkilenmez, ProductListPage
    // bu parametreyi hic gondermez).
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } }).then((res) => setProducts(res.data))
    apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction: 'SALES' } }).then((res) => setOpenDeliveryNotes(res.data))
    apiClient.get<Order[]>('/api/sales/orders').then((res) => setCustomerOrders(res.data)).catch(() => {})
  }, [])

  // bkz. PROGRESS madde 122 bölüm 3 - seçili müşterinin, kalemleri faturalanabilir (Onaylı /
  // Kısmen Sevk) siparişleri. Manuel eklenmiş satırlarla karışmasın diye kaynak-id ile işaretlenir.
  const customerOpenOrders = customerOrders.filter(
    (o) => customerId !== '' && o.customerId === customerId &&
      ['APPROVED', 'PARTIALLY_FULFILLED', 'PARTIALLY_RECEIVED'].includes(o.status ?? ''),
  )

  const toggleOrder = (order: Order, checked: boolean) => {
    if (checked) {
      const lines: FormItem[] = (order.items ?? []).map((it) => ({
        ...emptyItem,
        productId: it.productId ?? 0,
        quantity: it.quantity ?? 1,
        unitPrice: it.unitPrice ?? 0,
        vatRate: it.vatRate ?? 20,
        discountMode: 'percent' as const,
        discount1: it.discountRate ?? 0,
        sourceOrderId: order.id,
      }))
      setSelectedOrderIds((prev) => [...prev, order.id!])
      setItems((prev) => [...prev.filter((it) => it.productId || it.sourceOrderId), ...lines])
      setOrderNumber((prev) => (prev ? `${prev}, ${order.orderNumber ?? ''}` : order.orderNumber ?? ''))
    } else {
      setSelectedOrderIds((prev) => prev.filter((id) => id !== order.id))
      setItems((prev) => {
        const kept = prev.filter((it) => it.sourceOrderId !== order.id)
        return kept.length ? kept : [{ ...emptyItem }]
      })
      setOrderNumber((prev) =>
        prev
          .split(',')
          .map((s) => s.trim())
          .filter((s) => s && s !== order.orderNumber)
          .join(', '),
      )
    }
  }

  // bkz. GÖREV bölüm 4.A - seçili müşterinin AÇIK irsaliyeleri (state.linkedInvoiceId'si olmayan,
  // status='OPEN' olanlar). `sourceDeliveryNoteIds` zaten doluysa (Faturalaştır akışı) bu listeye
  // ihtiyaç yoktur - o durumda alan zaten salt-okunur/geri-linkli gösterilir.
  const customerOpenDeliveryNotes = openDeliveryNotes.filter(
    (n) => n.status === 'OPEN' && customerId !== '' && n.partyId === customerId,
  )

  useEffect(() => {
    if (!editId) return
    apiClient.get<Invoice>(`/api/sales/invoices/${editId}`).then((res) => {
      const inv = res.data
      setCustomerId(inv.customerId ?? '')
      setBillingAddressId(inv.billingAddressId ?? '')
      setPaymentType(inv.paymentType ?? 'CREDIT')
      setInvoiceDate(inv.invoiceDate)
      setDueDate(inv.dueDate ?? '')
      setInvoiceProfile(inv.invoiceProfile ?? '')
      setInvoiceType(inv.invoiceType ?? '')
      setWaybillNumber(inv.waybillNumber ?? '')
      setWaybillDate(inv.waybillDate ?? '')
      setShowWaybillInfo(!!inv.waybillNumber || !!inv.linkedDeliveryNoteId)
      if (inv.linkedDeliveryNoteId) setSourceDeliveryNoteIds([inv.linkedDeliveryNoteId])
      setOrderNumber(inv.orderNumber ?? '')
      setCurrency(inv.currency ?? 'TRY')
      setNotes(inv.notes ?? '')
      setInvoiceStatus(inv.status)
      setInvoiceNumber(inv.invoiceNumber ?? '')
      setItems(
        inv.items.map((it) => ({
          ...it,
          discountMode: it.discountAmount && it.discountAmount > 0 ? 'amount' : 'percent',
        })),
      )
    })
  }, [editId])

  // bkz. PROGRESS.md madde 34 - musteri secildiginde adres serbest metin degil, o
  // carinin tanimli BILLING/BOTH adreslerinden dropdown ile secilir.
  useEffect(() => {
    setBillingAddressId('')
    if (!customerId) {
      setBillingAddresses([])
      return
    }
    apiClient
      .get<PartyAddress[]>('/api/party-addresses', { params: { partyType: 'CUSTOMER', partyId: customerId, addressType: 'BILLING' } })
      .then((res) => setBillingAddresses(res.data))
  }, [customerId])

  // bkz. PROGRESS.md madde 39 - Musteri-Senaryo Otomasyonu: e-Fatura mukellefi degilse
  // fatura profili otomatik EARSIV atanir ve kilitlenir; mukellefse varsayilan
  // TICARI_FATURA gelir ama TEMEL_FATURA'ya serbestce degistirilebilir (manuel secim
  // tamamen kapatilmaz). bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM
  // REFACTORING" bölüm 1 - eski "Nihai Tüketici" checkbox'ı KALDIRILDI; aynı senaryo artık
  // müşteri listesindeki dedike "Nihai Tüketici" kaydının (bkz. PosReceiptsPage.tsx
  // RETAIL_CUSTOMER_TAX_NUMBER, isEfaturaUser=false) normal şekilde SEÇİLMESİYLE elde edilir.
  const selectedCustomer = customers.find((c) => c.id === customerId)
  const isMukellef = !!selectedCustomer?.isEfaturaUser
  const profileLocked = !isMukellef
  useEffect(() => {
    if (profileLocked) {
      setInvoiceProfile('EARSIV')
    } else {
      setInvoiceProfile((prev) => (prev === '' || prev === 'EARSIV' ? 'TICARI_FATURA' : prev))
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [profileLocked])

  const customerIdActive = isFieldActive(fields, 'customer_id')
  const customerIdRequired = isFieldRequired(fields, 'customer_id')
  const paymentTypeActive = isFieldActive(fields, 'payment_type')
  const productIdActive = isFieldActive(fields, 'product_id')
  const productIdRequired = isFieldRequired(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const quantityRequired = isFieldRequired(fields, 'quantity')
  const unitPriceActive = isFieldActive(fields, 'unit_price')
  const unitPriceRequired = isFieldRequired(fields, 'unit_price')
  const vatRateActive = isFieldActive(fields, 'vat_rate')
  const billingAddressIdActive = isFieldActive(fields, 'billing_address_id')
  const discount1Active = isFieldActive(fields, 'iskonto_1')
  const discount1Required = isFieldRequired(fields, 'iskonto_1')
  const discount1Constraints = getFieldConstraints(fields, 'iskonto_1')
  const discount2Active = isFieldActive(fields, 'iskonto_2')
  const withholdingActive = isFieldActive(fields, 'tevkifat')
  const invoiceProfileActive = isFieldActive(fields, 'invoice_profile')
  const invoiceProfileRequired = isFieldRequired(fields, 'invoice_profile')
  const invoiceTypeActive = isFieldActive(fields, 'invoice_type')
  const invoiceTypeRequired = isFieldRequired(fields, 'invoice_type')
  const waybillActive = isFieldActive(fields, 'waybill_number')
  const orderNumberActive = isFieldActive(fields, 'order_number')
  const currencyActive = isFieldActive(fields, 'currency')
  const notesActive = isFieldActive(fields, 'notes')

  // bkz. GÖREV bölüm 4.A/4.C - İrsaliye dropdown'undan seçim yapılınca İrsaliye No/Tarihi VE
  // Fatura Tarihi irsaliyenin sevkiyat tarihinden otomatik doldurulur; "tarih seçimi kullanıcı
  // inisiyatifine bırakılmaz" (bkz. render altında ilgili alanların readOnly hale gelmesi).
  const onWaybillSelect = (id: string) => {
    if (!id) {
      setSourceDeliveryNoteIds(undefined)
      setWaybillNumber('')
      setWaybillDate('')
      return
    }
    const note = customerOpenDeliveryNotes.find((n) => String(n.id) === id)
    if (!note) return
    setSourceDeliveryNoteIds([note.id!])
    setWaybillNumber(note.deliveryNoteNumber ?? '')
    setWaybillDate(note.deliveryDate)
    setInvoiceDate(note.deliveryDate)
  }

  const updateItem = (index: number, patch: Partial<FormItem>) => {
    setItems((prev) => prev.map((it, i) => (i === index ? { ...it, ...patch } : it)))
  }

  const onProductChange = (index: number, productId: number) => {
    const product = products.find((p) => p.id === productId)
    // bkz. GÖREV bölüm 4 (madde 46) - urun degisince birim secimi DAIMA Ana Birim'e sifirlanir
    // (bir onceki urunun Ikincil Birim carpani yeni urune tasinirsa hesap sessizce yanlis cikar).
    // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA..."
    // master prompt bölüm 2 - ürünün varsayılan iskonto oranı satırın (yüzde modundaki)
    // `discount1` alanına otomatik yazılır; kullanıcı sonradan manuel değiştirebilir.
    updateItem(index, {
      productId,
      unitPrice: product?.salesPrice ?? 0,
      vatRate: product?.salesVatRate ?? 20,
      unitMultiplier: 1,
      isSecondaryUnit: false,
      discountMode: 'percent',
      discount1: product?.defaultDiscountRate ?? 0,
      discount2: 0,
      discountAmount: 0,
    })
  }

  /** bkz. GÖREV bölüm 4 (madde 46) - Ana/Ikincil Birim secimi degisince ilgili carpan uygulanir. */
  const onUnitModeChange = (index: number, product: Product | undefined, useSecondary: boolean) => {
    updateItem(index, {
      isSecondaryUnit: useSecondary,
      unitMultiplier: useSecondary ? Number(product?.secondaryUnitMultiplier ?? 1) : 1,
    })
  }

  const toggleDiscountMode = (index: number, mode: 'percent' | 'amount') => {
    if (mode === 'percent') {
      updateItem(index, { discountMode: 'percent', discountAmount: 0 })
    } else {
      updateItem(index, { discountMode: 'amount', discount1: 0, discount2: 0 })
    }
  }

  const addItemRow = () => setItems((prev) => [...prev, { ...emptyItem }])
  const removeItemRow = (index: number) => setItems((prev) => prev.filter((_, i) => i !== index))

  const minInvoiceDate = daysAgoIso(7)
  const listRoute = '/sales/invoices'
  // bkz. sınıf yorumu - InvoiceListPage.tsx'in `table-link` tıklama kuralıyla AYNI TASLAK
  // (status==='DRAFT') tanımı.
  const isReadOnly = !!editId && invoiceStatus !== undefined && invoiceStatus !== 'DRAFT'

  const totals = items.reduce(
    (acc, item) => {
      const t = computeLineTotals(item)
      return { gross: acc.gross + t.gross, net: acc.net + t.net, vat: acc.vat + t.vat, grand: acc.grand + t.grand }
    },
    { gross: 0, net: 0, vat: 0, grand: 0 },
  )
  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (isReadOnly) return
    if (invoiceProfileActive && invoiceProfileRequired && !invoiceProfile) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Fatura Senaryosu alani zorunludur' })
      return
    }
    if (invoiceTypeActive && invoiceTypeRequired && !invoiceType) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Fatura Tipi alani zorunludur' })
      return
    }
    if (invoiceDate < minInvoiceDate) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Fatura Tarihi yasal olarak bugunden en fazla 7 gun geriye secilebilir' })
      return
    }
    // bkz. PROGRESS madde 115 QA bulgusu (FINDING-25) - en az bir ürün satırı + pozitif
    // miktar/fiyat zorunlu. Aksi halde negatif miktar "Toplam İskonto"yu bozuyor ve satırsız
    // 0,00 TL taslak fatura oluşuyordu.
    const lineItems = items.filter((it) => it.productId)
    if (lineItems.length === 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'En az bir ürün satırı eklemelisiniz.' })
      return
    }
    if (lineItems.some((it) => !(Number(it.quantity) > 0))) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Her satırda Miktar 0’dan büyük olmalıdır.' })
      return
    }
    if (lineItems.some((it) => Number(it.unitPrice) < 0)) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Birim Fiyat negatif olamaz.' })
      return
    }
    try {
      const payload = {
        customerId: customerIdActive ? customerId || undefined : undefined,
        billingAddressId: billingAddressIdActive ? billingAddressId || undefined : undefined,
        invoiceDate,
        dueDate: dueDate || undefined,
        paymentType: paymentTypeActive ? paymentType : undefined,
        source: 'STANDARD',
        invoiceProfile: invoiceProfileActive ? invoiceProfile || undefined : undefined,
        invoiceType: invoiceTypeActive ? invoiceType || undefined : undefined,
        waybillNumber: showWaybillInfo ? waybillNumber || undefined : undefined,
        waybillDate: showWaybillInfo ? waybillDate || undefined : undefined,
        orderNumber: orderNumberActive ? orderNumber || undefined : undefined,
        currency: currencyActive ? currency || undefined : undefined,
        notes: notesActive ? notes || undefined : undefined,
        sourceDeliveryNoteIds,
        items: items
          .filter((it) => it.productId)
          .map(({ discountMode: _discountMode, sourceOrderId: _sourceOrderId, ...rest }) => rest),
      }
      if (editId) {
        await apiClient.put(`/api/sales/invoices/${editId}`, payload)
        showNotification({ type: 'success', title: 'Fatura Güncellendi', message: 'Satış faturası başarıyla güncellendi.' })
        navigate('/sales/invoices')
        return
      }
      await apiClient.post('/api/sales/invoices', payload)
      showNotification({ type: 'success', title: 'Fatura Oluşturuldu', message: 'Satış faturası başarıyla oluşturuldu.' })
      setItems([{ ...emptyItem }])
      setWaybillNumber('')
      setWaybillDate('')
      setOrderNumber('')
      setNotes('')
      // bkz. GÖREV bölüm 3 (madde 48) - bulunan gerçek hata (canlı Chrome testinde): bu iki state
      // resetlenmezse, "Faturalaştır" akışından gelinip başarıyla kaydedildikten SONRA formda
      // KALINIP ikinci bir fatura daha oluşturulursa, `sourceDeliveryNoteIds` sessizce TAŞINIR ve
      // backend zaten INVOICED olan AYNI İrsaliye'yi tekrar bağlamaya çalışır (409/410 hatası verir
      // ya da - daha kötüsü - yanlış bir İrsaliye'ye referans kalırsa sessizce yanlış davranır).
      setShowWaybillInfo(false)
      setSourceDeliveryNoteIds(undefined)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Fatura Oluşturulamadı', message: err.response?.data?.message ?? 'Fatura olusturulamadi' })
    }
  }

  return (
    <div>
      {/* bkz. GÖREV bölüm 3 (madde 46) - belirgin "Listeye Dön" yönlendirmesi. */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 'var(--space-3)', marginBottom: 'var(--space-3)' }}>
        <button type="button" className="form-page-back" onClick={() => navigate('/sales/invoices')}>
          <ArrowLeft size={16} /> Listeye Don
        </button>
        <h2 style={{ margin: 0 }}>{editId ? `Satis Faturasi ${isReadOnly ? 'Incele (Salt Okunur)' : 'Duzenle'}` : 'Satis Faturasi'}</h2>
      </div>
      <div className="card">
        <form onSubmit={onSubmit}>
          {/* bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1
           * - Salt Okunur modda TÜM form kontrollerini (nested SearchableSelect dahil) TEK
           * bir noktadan devre dışı bırakmak için native `<fieldset disabled>` kullanılır
           * (DeliveryNoteFormPage.tsx'te alan-alan `disabled={isReadOnly}` uygulanmıştı - bu
           * formda kalem satırı başına daha fazla alan olduğundan fieldset daha az riskli). */}
          <fieldset disabled={isReadOnly} style={{ border: 'none', margin: 0, padding: 0 }}>
          <div className="card-field-grid">
            {customerIdActive && (
              <label>
                Musteri{customerIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select
                  value={customerId}
                  onChange={(e) => setCustomerId(e.target.value ? Number(e.target.value) : '')}
                  required={customerIdRequired}
                >
                  <option value="">Seciniz</option>
                  {customers.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.companyName}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {billingAddressIdActive && customerIdActive && customerId && (
              <label>
                Fatura Adresi
                <select value={billingAddressId} onChange={(e) => setBillingAddressId(e.target.value ? Number(e.target.value) : '')}>
                  <option value="">Seciniz</option>
                  {billingAddresses.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.title || a.fullAddress} ({a.city ?? '-'})
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label>
              Fatura Tarihi
              <input
                type="date"
                value={invoiceDate}
                min={minInvoiceDate}
                onChange={(e) => setInvoiceDate(e.target.value)}
                readOnly={!!sourceDeliveryNoteIds?.length}
                required
              />
              {!!sourceDeliveryNoteIds?.length && (
                <span className="form-hint">İrsaliye bağlandığı için tarih irsaliyeden otomatik alınır</span>
              )}
            </label>
            <label>
              Vade Tarihi
              <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
            </label>
            {invoiceProfileActive && (
              <label>
                Fatura Senaryosu{invoiceProfileRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select
                  value={invoiceProfile}
                  onChange={(e) => setInvoiceProfile(e.target.value)}
                  required={invoiceProfileRequired}
                  disabled={profileLocked}
                  title={profileLocked ? 'Musteri e-Fatura mukellefi degil - E-Arsiv Fatura zorunlu' : undefined}
                >
                  <option value="">Seciniz</option>
                  {withPreservedValue(invoiceProfileItems, invoiceProfile).map((it) => (
                    <option key={masterDataValue(it)} value={masterDataValue(it)}>
                      {it.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {invoiceTypeActive && (
              <label>
                Fatura Tipi{invoiceTypeRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={invoiceType} onChange={(e) => setInvoiceType(e.target.value)} required={invoiceTypeRequired}>
                  <option value="">Seciniz</option>
                  {withPreservedValue(invoiceTypeItems, invoiceType).map((it) => (
                    <option key={masterDataValue(it)} value={masterDataValue(it)}>
                      {it.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {currencyActive && (
              <label>
                Para Birimi
                <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
                  {withPreservedValue(currencyItems, currency).map((it) => (
                    <option key={masterDataValue(it)} value={masterDataValue(it)}>
                      {masterDataValue(it)} - {it.name}
                    </option>
                  ))}
                </select>
              </label>
            )}
            {waybillActive && (
              <label className="field-checkbox" style={{ gridColumn: '1 / -1' }}>
                <input
                  type="checkbox"
                  checked={showWaybillInfo}
                  disabled={!!sourceDeliveryNoteIds?.length}
                  onChange={(e) => setShowWaybillInfo(e.target.checked)}
                />
                İrsaliye Bilgisi Ekle
                {!!sourceDeliveryNoteIds?.length && (
                  <span style={{ marginLeft: '0.5rem', fontSize: '0.85rem' }}>
                    (Bu fatura bir İrsaliye'den Faturalaştırıldı -{' '}
                    <a href="/sales/delivery-notes" onClick={(e) => { e.preventDefault(); navigate('/sales/delivery-notes') }}>
                      İrsaliye Listesine Git
                    </a>
                    )
                  </span>
                )}
              </label>
            )}
            {waybillActive && showWaybillInfo && (
              <label>
                İrsaliye No
                {/* bkz. GÖREV bölüm 4.A - Faturalaştır akışından (prefill) gelindiyse alan zaten
                    doldurulmuş/salt-okunurdur; aksi halde müşterinin AÇIK irsaliyelerinden bir
                    dropdown ile seçim yapılır (serbest metin girişi KALDIRILDI). */}
                {sourceDeliveryNoteIds?.length ? (
                  <input value={waybillNumber} readOnly />
                ) : (
                  <select value="" onChange={(e) => onWaybillSelect(e.target.value)} disabled={!customerId}>
                    <option value="" disabled={customerOpenDeliveryNotes.length > 0}>
                      {customerId
                        ? customerOpenDeliveryNotes.length
                          ? 'Seciniz'
                          : 'Bağlanacak irsaliye yok'
                        : 'Önce müşteri seçiniz'}
                    </option>
                    {customerOpenDeliveryNotes.map((n) => (
                      <option key={n.id} value={n.id}>
                        {n.deliveryNoteNumber} ({n.deliveryDate})
                      </option>
                    ))}
                  </select>
                )}
              </label>
            )}
            {waybillActive && showWaybillInfo && (
              <label>
                İrsaliye Tarihi
                <input type="date" value={waybillDate} readOnly />
                {!!sourceDeliveryNoteIds?.length && (
                  <span className="form-hint">
                    İrsaliye bağlantısını kaldırmak için{' '}
                    <a href="#" onClick={(e) => { e.preventDefault(); onWaybillSelect('') }}>
                      buraya tıklayın
                    </a>
                  </span>
                )}
              </label>
            )}
            {/* bkz. PROGRESS madde 122 bölüm 3 - "Sipariş Bilgisi Ekle": seçili müşterinin açık
                siparişlerini süzüp seçilenlerin kalemlerini faturaya aktarır. */}
            <label className="field-checkbox" style={{ gridColumn: '1 / -1' }}>
              <input
                type="checkbox"
                checked={showOrderInfo}
                onChange={(e) => {
                  setShowOrderInfo(e.target.checked)
                  if (!e.target.checked) {
                    // kapatınca sipariş kaynaklı satırlar geri çekilir
                    setSelectedOrderIds([])
                    setItems((prev) => {
                      const kept = prev.filter((it) => !it.sourceOrderId)
                      return kept.length ? kept : [{ ...emptyItem }]
                    })
                  }
                }}
              />
              Sipariş Bilgisi Ekle
            </label>
            {showOrderInfo && (
              <div style={{ gridColumn: '1 / -1' }}>
                {!customerId ? (
                  <p className="form-hint">Önce müşteri seçiniz.</p>
                ) : customerOpenOrders.length === 0 ? (
                  <p className="form-hint">Bu müşteriye ait açık/onaylı sipariş bulunamadı.</p>
                ) : (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '0.35rem', border: '1px solid var(--color-border)', borderRadius: 'var(--radius-sm)', padding: '0.6rem' }}>
                    <span className="form-hint" style={{ marginBottom: '0.15rem' }}>
                      Faturaya aktarılacak siparişleri seçin — kalemler otomatik eklenir:
                    </span>
                    {customerOpenOrders.map((o) => (
                      <label key={o.id} className="field-checkbox" style={{ margin: 0 }}>
                        <input
                          type="checkbox"
                          checked={selectedOrderIds.includes(o.id!)}
                          onChange={(e) => toggleOrder(o, e.target.checked)}
                        />
                        <span className="doc-number-badge" style={{ cursor: 'default' }}>{o.orderNumber}</span>
                        <span className="form-hint">
                          {o.orderDate} · {(o.grandTotal ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2 })} {o.currency ?? 'TRY'} · {(o.items ?? []).length} kalem
                        </span>
                      </label>
                    ))}
                  </div>
                )}
              </div>
            )}
            {orderNumberActive && (
              <label>
                Siparis No
                <input value={orderNumber} onChange={(e) => setOrderNumber(e.target.value)} readOnly={selectedOrderIds.length > 0} />
              </label>
            )}
            {paymentTypeActive && (
              <label>
                Odeme Tipi
                <select value={paymentType} onChange={(e) => setPaymentType(e.target.value as 'CASH' | 'CREDIT')}>
                  <option value="CREDIT">Vadeli</option>
                  <option value="CASH">Pesin</option>
                </select>
              </label>
            )}
          </div>

          <table className="items-table">
            <thead>
              <tr>
                {productIdActive && <th>Urun{productIdRequired && ' *'}</th>}
                <th>Birim</th>
                {quantityActive && <th>Miktar{quantityRequired && ' *'}</th>}
                {unitPriceActive && <th>Birim Fiyat{unitPriceRequired && ' *'}</th>}
                {vatRateActive && <th>KDV %</th>}
                {(discount1Active || discount2Active) && <th>Iskonto</th>}
                {withholdingActive && <th>Tevkifat %</th>}
                <th>Tutar</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => {
                const product = products.find((p) => p.id === item.productId)
                const lineTotals = computeLineTotals(item)
                return (
                  <tr key={index}>
                    {productIdActive && (
                      <td>
                        <SearchableSelect
                          options={products}
                          getId={(p) => p.id!}
                          getLabel={(p) => (p.categoryPathLabel ? `${p.productName} (${p.categoryPathLabel})` : p.productName)}
                          value={item.productId || ''}
                          onChange={(productId) => onProductChange(index, productId)}
                          required={productIdRequired}
                          placeholder="Urun ara..."
                          tableCell
                        />
                      </td>
                    )}
                    <td>
                      {/* bkz. GÖREV bölüm 4 (madde 46) - urun bir Ikincil Birim/Carpan tanimliyorsa
                          gercek bir secim sunulur; yoksa eskisi gibi salt-okunur Ana Birim gosterilir. */}
                      {product?.secondaryUnit && product?.secondaryUnitMultiplier ? (
                        <select
                          value={item.isSecondaryUnit ? 'secondary' : 'primary'}
                          onChange={(e) => onUnitModeChange(index, product, e.target.value === 'secondary')}
                        >
                          <option value="primary">{product.unit}</option>
                          <option value="secondary">
                            {product.secondaryUnit} (×{product.secondaryUnitMultiplier})
                          </option>
                        </select>
                      ) : (
                        product?.unit ?? '-'
                      )}
                    </td>
                    {quantityActive && (
                      <td>
                        <input
                          type="number"
                          step="0.001"
                          required={quantityRequired}
                          value={item.quantity}
                          onChange={(e) => updateItem(index, { quantity: Number(e.target.value) })}
                        />
                      </td>
                    )}
                    {unitPriceActive && (
                      <td>
                        <input
                          type="number"
                          step="0.01"
                          required={unitPriceRequired}
                          value={item.unitPrice}
                          onChange={(e) => updateItem(index, { unitPrice: Number(e.target.value) })}
                        />
                      </td>
                    )}
                    {vatRateActive && (
                      <td>
                        <select value={item.vatRate} onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })}>
                          {withPreservedValue(vatRateItems, String(item.vatRate)).map((it) => (
                            <option key={masterDataValue(it)} value={masterDataValue(it)}>
                              {it.name}
                            </option>
                          ))}
                        </select>
                      </td>
                    )}
                    {(discount1Active || discount2Active) && (
                      <td>
                        <div style={{ display: 'flex', gap: '0.3rem', alignItems: 'center' }}>
                          <select value={item.discountMode} onChange={(e) => toggleDiscountMode(index, e.target.value as 'percent' | 'amount')}>
                            <option value="percent">%</option>
                            <option value="amount">TL</option>
                          </select>
                          {item.discountMode === 'percent' ? (
                            <input
                              type="number"
                              step="0.01"
                              min={discount1Constraints.min}
                              max={discount1Constraints.max}
                              required={discount1Required}
                              value={item.discount1 ?? 0}
                              onChange={(e) => updateItem(index, { discount1: Number(e.target.value) })}
                              style={{ width: '80px' }}
                            />
                          ) : (
                            <input
                              type="number"
                              step="0.01"
                              min={0}
                              value={item.discountAmount ?? 0}
                              onChange={(e) => updateItem(index, { discountAmount: Number(e.target.value) })}
                              style={{ width: '90px' }}
                            />
                          )}
                        </div>
                      </td>
                    )}
                    {withholdingActive && (
                      <td>
                        <input
                          type="number"
                          step="0.01"
                          value={item.withholdingRate ?? 0}
                          onChange={(e) => updateItem(index, { withholdingRate: Number(e.target.value) })}
                        />
                      </td>
                    )}
                    <td>{money(lineTotals.grand)}</td>
                    <td>
                      <button type="button" className="btn btn-danger btn-sm" onClick={() => removeItemRow(index)}>
                        Sil
                      </button>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={addItemRow}>
              + Kalem Ekle
            </button>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '1rem' }}>
            <div style={{ minWidth: '260px' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span>Ara Toplam (Matrah)</span>
                <span>{money(totals.net)}</span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span>Toplam Iskonto</span>
                <span>{money(totals.gross - totals.net)}</span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span>Hesaplanan KDV</span>
                <span>{money(totals.vat)}</span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, fontSize: '1.05rem' }}>
                <span>Genel Toplam</span>
                <span>
                  {money(totals.grand)} {currency}
                </span>
              </div>
            </div>
          </div>

          {notesActive && (
            <label style={{ display: 'block', marginTop: '1rem' }}>
              Not / Aciklama
              <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} style={{ width: '100%' }} />
            </label>
          )}
          </fieldset>

          <div className="card-actions">
            {isReadOnly ? (
              <>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={() => navigate(`${listRoute}?invoice_no=${encodeURIComponent(invoiceNumber)}&open_print=1`)}
                >
                  <Printer size={14} /> Yazdır / e-Belge
                </button>
                <button type="button" className="btn btn-secondary" onClick={() => navigate(listRoute)}>
                  Kapat / Geri Dön
                </button>
              </>
            ) : (
              <button type="submit" className="btn btn-primary">
                {editId ? 'Degisiklikleri Kaydet' : 'Fatura Olustur (DRAFT)'}
              </button>
            )}
          </div>
        </form>
      </div>
    </div>
  )
}
