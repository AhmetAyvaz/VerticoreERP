import { FormPageHeader } from '../../components/FormPageHeader'
import { Printer } from 'lucide-react'
import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Category, Product, PurchaseInvoice, PurchaseInvoiceItem, Supplier, Warehouse } from '../../api/types'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { addDaysIso, todayLocalDate } from '../../utils/date'
import { LookupField } from '../../components/LookupField'
import { supplierLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { FxRateInfo } from '../../components/FxRateInfo'
import { useNotification } from '../../layout/NotificationContext'
import { DateField } from '../../components/DateField'
import { BelgeCagirModal } from '../../components/BelgeCagirModal'
import { SourceDocBadge } from '../../components/SourceDocBadge'
import { mutateWithConfirm } from '../../components/DataTable'

const SCREEN_KEY = 'purchases.invoices.form'

const emptyItem: PurchaseInvoiceItem = { productId: 0, quantity: 1, unitPrice: 0, vatRate: 20, discount1: 0, discount2: 0, discount3: 0, discountAmount: 0, unitMultiplier: 1, isSecondaryUnit: false }

interface WithholdingCode { code: string; name: string; numerator: number; denominator: number }

/** bkz. GÖREV bölüm 4 (madde 46) - unitPrice DAİMA Ana Birim fiyatıdır; İkincil Birim
 * seçilince (unitMultiplier>1) brüt tutar da bu çarpanla büyür. */
function computeLineTotals(item: PurchaseInvoiceItem, product?: Product, whCodes: WithholdingCode[] = []) {
  // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı kalemde brüt = fiili ağırlık × birim fiyat.
  const catchWeightLine = (item.catchWeight || 0) > 0
  const multiplier = catchWeightLine ? 1 : item.unitMultiplier || 1
  const effectiveQty = catchWeightLine ? item.catchWeight || 0 : item.quantity || 0
  // bkz. PROGRESS madde 115 QA bulgusu (FINDING-25) - negatif miktar/fiyat geçersiz satır.
  const gross = Math.max(0, effectiveQty * (item.unitPrice || 0) * multiplier)
  // bkz. test.md ALS-01 (madde 242 FAZ 4) - SalesInvoiceFormPage.computeLineTotals ile AYNI
  // 3 kademeli + sabit tutar iskonto formülü (backend PricingCalculator#computeLine ile birebir).
  const afterD1 = gross * (100 - (item.discount1 || 0)) / 100
  const afterD2 = afterD1 * (100 - (item.discount2 || 0)) / 100
  const afterD3 = afterD2 * (100 - (item.discount3 || 0)) / 100
  let net = afterD3 - (item.discountAmount || 0)
  if (net < 0) net = 0
  net = Math.round(net * 100) / 100
  // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - SalesInvoiceFormPage.computeLineTotals ile AYNI
  // formül (ürünün kendi ÖTV alanlarından, salt-okunur gösterim amaçlı).
  let specialTax = 0
  if (product?.isSpecialTaxLiable) {
    specialTax = Math.round((net * (product.specialTaxRate || 0) / 100 + effectiveQty * multiplier * (product.specialTaxFixedAmount || 0)) * 100) / 100
  }
  const vat = Math.round(((net + specialTax) * (item.vatRate || 0)) / 100 * 100) / 100
  // bkz. test.md ALS-02 (madde 242 FAZ 4) - SalesInvoiceFormPage.computeLineTotals ile AYNI
  // formül; sunucudaki nihai tutar (VERGI_TEVKIFAT_ALT_SINIR dahil) onay sırasında hesaplanır,
  // burası salt-gösterim amaçlı anlık tahmindir.
  let withheld = 0
  const wc = item.withholdingCode ? whCodes.find((w) => w.code === item.withholdingCode) : undefined
  if (wc && vat > 0) withheld = Math.round((vat * wc.numerator) / wc.denominator * 100) / 100
  return { net: net + specialTax, specialTax, vat, grand: net + specialTax + vat, withheld }
}

/** bkz. serp-spec.md SS2.3 (Satin Alma Faturasi Giris), docs/ui-patterns.md SS5, SS0.1/SS1/SS4/SS13.
 * bkz. PROGRESS.md madde 39 - Para Birimi, urun secildiginde Birim/Fiyat/KDV otomatik doldurma,
 * dip toplamlar (anlik) ve `?editId=` ile Duzenle destegi eklendi (bkz. SalesInvoiceFormPage,
 * ayni desen - GiB/e-Fatura otomasyonu burada YOK). bkz. test.md ALS-01 (madde 242 FAZ 4) -
 * 3 kademeli iskonto artik OrderFormPage (Satin Alma Siparisi) ile SIMETRIK burada da var. */
export function PurchaseInvoiceFormPage() {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const navigate = useNavigate()
  const location = useLocation()
  const [searchParams] = useSearchParams()
  const editId = searchParams.get('editId')
  // bkz. SalesInvoiceFormPage.tsx ile AYNI (bkz. GÖREV bölüm 3, madde 48).
  const prefill = (location.state as { prefillInvoice?: PurchaseInvoice } | null)?.prefillInvoice

  // bkz. PROGRESS madde 130 (test.md BUG-L-001) - yalnızca sayısal kodlu KDV oranları.
  const { items: vatRateItemsRaw } = useMasterData('VAT_RATE')
  const vatRateItems = vatRateItemsRaw.filter((it) => it.code != null && it.code.trim() !== '' && !Number.isNaN(Number(it.code)))
  const { items: invoiceProfileItems } = useMasterData('INVOICE_PROFILE')
  const { items: invoiceTypeItems } = useMasterData('INVOICE_TYPE')
  const { items: currencyItems } = useMasterData('CURRENCY')
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [whCodes, setWhCodes] = useState<WithholdingCode[]>([])
  // bkz. ISLETME_KURULUM_BULGULARI.md madde 42 - saf hizmet şirketinde "serbest kalem"; satır
  // bazında ürün arama yerine kategori + açıklama girilip arka planda stoksuz ürün bulunur/açılır.
  const [categories, setCategories] = useState<Category[]>([])
  const [expenseMode, setExpenseMode] = useState<Record<number, boolean>>({})
  const [expenseDraft, setExpenseDraft] = useState<Record<number, { categoryId: number | ''; name: string }>>({})
  const [expenseBusy, setExpenseBusy] = useState<Record<number, boolean>>({})

  const [supplierId, setSupplierId] = useState<number | ''>('')
  // bkz. PROGRESS madde 175 - canlı bulgu (bug-hunting fork'u, madde 174'ün Satın Alma
  // karşılığı): bu formda depo seçimi hiç yoktu - warehouse_id=NULL kaydedilen doğrudan
  // faturalar GİB onayında `confirmEfatura`'nın "Bu fatura henüz bir depoya bağlı değil"
  // 409'una TAKILIP KALIYORDU (çözecek hiçbir alan/ekran yoktu - Satış tarafındaki sessiz veri
  // bozulmasının aksine burada TAM BİR TIKANIKLIK).
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [warehouseId, setWarehouseId] = useState<number | ''>('')
  const [invoiceDate, setInvoiceDate] = useState(() => todayLocalDate())
  const [dueDate, setDueDate] = useState('')
  // bkz. SalesInvoiceFormPage.tsx ile AYNI "cari kartındaki vade bilgisi" otomatik doldurma.
  const formReadyRef = useRef(false)
  const dueDateAutoRef = useRef<string | null>(null)
  const dueDateTouchedRef = useRef(false)
  const [invoiceProfile, setInvoiceProfile] = useState('')
  const [invoiceType, setInvoiceType] = useState('')
  const [waybillNumber, setWaybillNumber] = useState('')
  const [waybillDate, setWaybillDate] = useState('')
  const [orderNumber, setOrderNumber] = useState('')
  const [contractNumber, setContractNumber] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [notes, setNotes] = useState('')
  const [items, setItems] = useState<PurchaseInvoiceItem[]>([{ ...emptyItem }])
  const { showNotification } = useNotification()
  const [belgeCagirOpen, setBelgeCagirOpen] = useState(false)
  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
  // SalesInvoiceFormPage.tsx ile AYNI Salt Okunur ilkesi.
  const [invoiceStatus, setInvoiceStatus] = useState<string | undefined>(undefined)
  const [invoiceNumber, setInvoiceNumber] = useState('')

  useEffect(() => {
    if (!prefill) {
      // Ne prefill ne editId varsa (bomboş yeni fatura) vade tarihi otomatik doldurma efekti
      // başlangıçtan itibaren aktif olabilir.
      if (!editId) formReadyRef.current = true
      return
    }
    setSupplierId(prefill.supplierId ?? '')
    setWarehouseId(prefill.warehouseId ?? '')
    setInvoiceDate(prefill.invoiceDate || todayLocalDate())
    setInvoiceProfile(prefill.invoiceProfile ?? '')
    setInvoiceType(prefill.invoiceType ?? '')
    setWaybillNumber(prefill.waybillNumber ?? '')
    setWaybillDate(prefill.waybillDate ?? '')
    setCurrency(prefill.currency ?? 'TRY')
    setItems(prefill.items.length ? prefill.items.map((it) => ({ ...emptyItem, ...it })) : [{ ...emptyItem }])
    if (!editId) formReadyRef.current = true
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const supplierIdActive = isFieldActive(fields, 'supplier_id')
  const supplierIdRequired = isFieldRequired(fields, 'supplier_id')
  const productIdActive = isFieldActive(fields, 'product_id')
  const productIdRequired = isFieldRequired(fields, 'product_id')
  const quantityActive = isFieldActive(fields, 'quantity')
  const quantityRequired = isFieldRequired(fields, 'quantity')
  const unitPriceActive = isFieldActive(fields, 'unit_price')
  const unitPriceRequired = isFieldRequired(fields, 'unit_price')
  const vatRateActive = isFieldActive(fields, 'vat_rate')
  // bkz. test.md ALS-02 (madde 242 FAZ 4) - SalesInvoiceFormPage ile AYNI Kurulum-toggle deseni.
  const withholdingActive = isFieldActive(fields, 'tevkifat')
  const invoiceProfileActive = isFieldActive(fields, 'invoice_profile')
  const invoiceProfileRequired = isFieldRequired(fields, 'invoice_profile')
  const invoiceTypeActive = isFieldActive(fields, 'invoice_type')
  const invoiceTypeRequired = isFieldRequired(fields, 'invoice_type')
  const waybillActive = isFieldActive(fields, 'waybill_number')
  const orderNumberActive = isFieldActive(fields, 'order_number')
  const contractNumberActive = isFieldActive(fields, 'contract_number')
  const currencyActive = isFieldActive(fields, 'currency')
  const notesActive = isFieldActive(fields, 'notes')

  useEffect(() => {
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } }).then((res) => setProducts(res.data))
    apiClient.get<WithholdingCode[]>('/api/accounting/tax-reference/withholding-codes').then((r) => setWhCodes(r.data)).catch(() => {})
    apiClient.get<Category[]>('/api/inventory/categories').then((res) => setCategories(res.data)).catch(() => {})
  }, [])

  useEffect(() => {
    if (!editId) return
    apiClient.get<PurchaseInvoice>(`/api/purchases/invoices/${editId}`).then((res) => {
      const inv = res.data
      setSupplierId(inv.supplierId ?? '')
      setWarehouseId(inv.warehouseId ?? '')
      setInvoiceDate(inv.invoiceDate)
      setDueDate(inv.dueDate ?? '')
      setInvoiceProfile(inv.invoiceProfile ?? '')
      setInvoiceType(inv.invoiceType ?? '')
      setWaybillNumber(inv.waybillNumber ?? '')
      setWaybillDate(inv.waybillDate ?? '')
      setOrderNumber(inv.orderNumber ?? '')
      setContractNumber(inv.contractNumber ?? '')
      setCurrency(inv.currency ?? 'TRY')
      setNotes(inv.notes ?? '')
      setInvoiceStatus(inv.status)
      setInvoiceNumber(inv.invoiceNumber ?? '')
      setItems(inv.items)
      formReadyRef.current = true
    })
  }, [editId])

  /** bkz. SalesInvoiceFormPage.tsx ile AYNI "cari kartındaki vade bilgisi" otomatik doldurma -
   * tedarikçi kartında vade bilgisi TANIMLI DEĞİLSE zorla üretilmez, kullanıcı elle değiştirirse
   * kilitlenmez (yalnızca uyarı verilir - bkz. dueDate DateField). */
  const selectedSupplier = suppliers.find((s) => s.id === supplierId)
  useEffect(() => {
    if (!formReadyRef.current || !invoiceDate) return
    const termDays = selectedSupplier?.paymentTermDays
    if (termDays == null) return
    const suggested = addDaysIso(invoiceDate, termDays)
    if (!dueDateTouchedRef.current) {
      setDueDate(suggested)
      dueDateAutoRef.current = suggested
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [supplierId, invoiceDate])

  const updateItem = (index: number, patch: Partial<PurchaseInvoiceItem>) => {
    setItems((prev) => prev.map((it, i) => (i === index ? { ...it, ...patch } : it)))
  }
  // bkz. test.md ALS-01 (madde 242 FAZ 4) - `Product.defaultDiscountRate` yalnızca SATIŞ tarafı
  // için tanımlı bir alan (alışta karşılığı yok) - ürün değişince iskonto otomatik doldurulmaz,
  // önceki ürünün iskontosunun yeni ürüne sessizce taşınmaması için sıfırlanır (kullanıcı manuel
  // girer - PO/"Belge Çağır" ile gelen satırlar zaten kilitli, bu yol yalnızca manuel satırlarda çalışır).
  const onProductChange = (index: number, productId: number) => {
    const product = products.find((p) => p.id === productId)
    updateItem(index, {
      productId,
      unitPrice: product?.purchasePrice ?? 0,
      vatRate: product?.purchaseVatRate ?? 20,
      unitMultiplier: 1,
      isSecondaryUnit: false,
      discount1: 0,
      discount2: 0,
      discount3: 0,
      discountAmount: 0,
    })
  }
  /** bkz. GÖREV bölüm 4 (madde 46) - bkz. SalesInvoiceFormPage'teki AYNI mantık. */
  const onUnitModeChange = (index: number, product: Product | undefined, useSecondary: boolean) => {
    updateItem(index, {
      isSecondaryUnit: useSecondary,
      unitMultiplier: useSecondary ? Number(product?.secondaryUnitMultiplier ?? 1) : 1,
    })
  }
  /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - çok seviyeli birim. */
  const onUnitCodeChange = (index: number, product: Product | undefined, unitCode: string) => {
    const u = (product?.units ?? []).find((x) => x.unitCode === unitCode)
    const isBase = !u || u.unitCode.toUpperCase() === (product?.unit ?? '').toUpperCase()
    updateItem(index, { unitCode, unitMultiplier: isBase ? 1 : Number(u?.baseMultiplier ?? 1), isSecondaryUnit: !isBase })
  }
  const addItemRow = () => setItems((prev) => [...prev, { ...emptyItem }])
  const removeItemRow = (index: number) => {
    setItems((prev) => prev.filter((_, i) => i !== index))
    const reindex = <T,>(map: Record<number, T>) => {
      const next: Record<number, T> = {}
      Object.entries(map).forEach(([k, v]) => {
        const i = Number(k)
        if (i < index) next[i] = v
        else if (i > index) next[i - 1] = v
      })
      return next
    }
    setExpenseMode(reindex)
    setExpenseDraft(reindex)
    setExpenseBusy(reindex)
  }

  /** bkz. ISLETME_KURULUM_BULGULARI.md madde 42 - "Gider (ürün değil)" satırı: kategori + açıklama
   * girilince arka planda stoksuz ürün bulunur/oluşturulur, sonra AYNI normal ürün akışı devam eder. */
  const resolveExpenseLine = async (index: number) => {
    const draft = expenseDraft[index]
    if (!draft || !draft.categoryId || !draft.name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Gider kategorisi ve açıklama girilmelidir.' })
      return
    }
    setExpenseBusy((prev) => ({ ...prev, [index]: true }))
    try {
      const res = await apiClient.post<Product>('/api/inventory/products/quick-expense', {
        categoryId: draft.categoryId,
        name: draft.name.trim(),
      })
      setProducts((prev) => (prev.some((p) => p.id === res.data.id) ? prev : [...prev, res.data]))
      onProductChange(index, res.data.id!)
      setExpenseMode((prev) => ({ ...prev, [index]: false }))
    } catch {
      showNotification({ type: 'error', title: 'Hata', message: 'Gider kalemi oluşturulamadı.' })
    } finally {
      setExpenseBusy((prev) => ({ ...prev, [index]: false }))
    }
  }

  // bkz. PROGRESS madde 162 FAZ 4 - kaynak belgeden gelen kalem (İSTEK'te "herhangi bir kaynak
  // belge bağlandığında" kuralı): ürün/fiyat/miktar kilitli (SalesInvoiceFormPage.isLockedLine ile
  // AYNI) VE — Satış'tan FARKLI, kullanıcının kendi tercihi — bu taslağa artık yeni SERBEST/manuel
  // kalem eklenemez (Satın Alma faturası ya tamamen kaynak-belge-kilitli ya tamamen manueldir).
  const isLockedLine = (it: PurchaseInvoiceItem) =>
    !!(it.sourceDespatchId || it.sourceOrderItemId || it.sourceDeliveryNoteItemId)
  const sourceLocked = items.some(isLockedLine)

  // bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barı: her farklı kaynak belge için
  // (etiketine göre gruplu) tek bir rozet. ✕ o belgeye ait TÜM kalemleri tablodan düşürür.
  const linkedSourceDocs = useMemo(() => {
    const labels = new Set<string>()
    for (const it of items) {
      if (isLockedLine(it) && it.sourceDocLabel) labels.add(it.sourceDocLabel)
    }
    return Array.from(labels)
  }, [items])
  const removeSourceDoc = (label: string) => {
    setItems((prev) => {
      const kept = prev.filter((it) => it.sourceDocLabel !== label)
      return kept.length ? kept : [{ ...emptyItem }]
    })
  }

  const totals = items.reduce(
    (acc, item) => {
      const t = computeLineTotals(item, products.find((p) => p.id === item.productId), whCodes)
      return { net: acc.net + t.net, vat: acc.vat + t.vat, grand: acc.grand + t.grand, specialTax: acc.specialTax + t.specialTax }
    },
    { net: 0, vat: 0, grand: 0, specialTax: 0 },
  )
  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - kolon yalnızca en az bir kalemde ÖTV varsa gösterilir.
  const hasSpecialTax = totals.specialTax > 0
  const listRoute = '/purchases/invoices'
  const isReadOnly = !!editId && invoiceStatus !== undefined && invoiceStatus !== 'DRAFT'

  // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Onay Bekliyor'a taşır (hiçbir
  // stok/muhasebe etkisi yok, salt statü geçişi). Başarısız olsa bile fatura Taslak olarak
  // GÜVENDE kalır - kullanıcıya sadece bilgilendirici bir uyarı gösterilir, kayıt kaybolmaz.
  const submitForApprovalIfDraft = async (id: number | undefined) => {
    if (!id) return
    try {
      await apiClient.post(`/api/purchases/invoices/${id}/submit-for-approval`)
    } catch (err: any) {
      showNotification({
        type: 'warning',
        title: 'Taslak Olarak Kaydedildi',
        message: err.response?.data?.message ?? 'Fatura kaydedildi ancak onaya gönderilemedi - Taslak durumunda kaldı.',
      })
    }
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (isReadOnly) return
    if (invoiceProfileActive && invoiceProfileRequired && !invoiceProfile) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Fatura Senaryosu alanı zorunludur' })
      return
    }
    if (invoiceTypeActive && invoiceTypeRequired && !invoiceType) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Fatura Tipi alanı zorunludur' })
      return
    }
    // bkz. PROGRESS madde 115 QA bulgusu (FINDING-25) - en az bir ürün satırı + pozitif miktar/fiyat.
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
        supplierId: supplierIdActive ? supplierId || undefined : undefined,
        warehouseId: warehouseId || undefined,
        invoiceDate,
        dueDate: dueDate || undefined,
        invoiceProfile: invoiceProfileActive ? invoiceProfile || undefined : undefined,
        invoiceType: invoiceTypeActive ? invoiceType || undefined : undefined,
        waybillNumber: waybillNumber || undefined,
        waybillDate: waybillDate || undefined,
        orderNumber: orderNumberActive ? orderNumber || undefined : undefined,
        contractNumber: contractNumberActive ? contractNumber || undefined : undefined,
        currency: currencyActive ? currency || undefined : undefined,
        notes: notesActive ? notes || undefined : undefined,
        // bkz. PROGRESS madde 162 FAZ 2 - backend artık kalemlerin kendi FK'lerinden
        // (sourceOrderItemId/sourceDeliveryNoteItemId/sourceDespatchId) türeterek senkronize
        // ediyor (bkz. OrderInvoiceLinkService/DeliveryNoteInvoiceLinkService); ayrı bir
        // "seçili id listesi" göndermeye gerek kalmadı.
        items: items.filter((it) => it.productId),
      }
      if (editId) {
        await apiClient.put(`/api/purchases/invoices/${editId}`, payload)
        await submitForApprovalIfDraft(Number(editId))
        showNotification({ type: 'success', title: 'Fatura Güncellendi', message: 'Satın alma faturası başarıyla güncellendi.' })
        navigate('/purchases/invoices')
        return
      }
      // bkz. PROGRESS madde 162 FAZ 8 - PURCH_INV_DUPLICATE_DOC_NO_ACTION=WARN artık gerçekten
      // uyarıyor: backend 409+needsConfirmation dönerse kullanıcıya sorulur, onaylarsa
      // ?force=true ile tekrar denenir (DataTable.tsx#mutateWithConfirm - silme akışıyla AYNI
      // mekanizma).
      let created: { id?: number; invoiceNumber?: string } | undefined
      const ok = await mutateWithConfirm(async (force) => {
        const res = await apiClient.post<{ id?: number; invoiceNumber?: string }>(
          '/api/purchases/invoices', payload, { params: force ? { force: true } : undefined },
        )
        created = res.data
      })
      if (!ok) return
      // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Onay Bekliyor'a taşır +
      // listeye döner (eskiden oluşan faturanın düzenleme ekranına yönlendirip Taslak'ta
      // bırakıyordu, bkz. test.md OBS-B - numara artık toast'ta gösteriliyor, ekranda değil).
      await submitForApprovalIfDraft(created?.id)
      showNotification({
        type: 'success',
        title: 'Fatura Oluşturuldu',
        message: `${created?.invoiceNumber ?? 'Satın alma faturası'} başarıyla oluşturuldu.`,
      })
      navigate('/purchases/invoices')
      return
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Fatura Oluşturulamadı', message: err.response?.data?.message ?? 'Fatura oluşturulamadı' })
    }
  }

  return (
    <div>
      {/* bkz. GÖREV bölüm 3 (madde 46) - belirgin "Listeye Dön" yönlendirmesi. */}
      <FormPageHeader
        backRoute="/purchases/invoices"
        title={editId ? `Satın Alma Faturası ${isReadOnly ? 'İncele (Salt Okunur)' : 'Düzenle'}` : 'Satın Alma Faturası'}
        hideActions
        extraActions={
          !isReadOnly && (
            <button type="button" className="btn btn-secondary" onClick={() => setBelgeCagirOpen(true)}>
              🔗 Belge Çağır
            </button>
          )
        }
      />
      {belgeCagirOpen && (
        <BelgeCagirModal
          targetType="INVOICE"
          customerId={supplierId || null}
          currency={currency}
          direction="PURCHASE"
          importedQtyByLineId={items.reduce<Record<number, number>>((acc, it) => {
            const sid = it.sourceOrderItemId ?? it.sourceDeliveryNoteItemId
            if (sid) acc[sid] = (acc[sid] ?? 0) + (Number(it.quantity) || 0)
            return acc
          }, {})}
          onClose={() => setBelgeCagirOpen(false)}
          onImported={(imported) => {
            setBelgeCagirOpen(false)
            const firstDn = imported.find((im) => im.sourceType === 'DELIVERY_NOTE')
            if (firstDn) setWaybillNumber(firstDn.documentNumber)
            setItems((prev) => {
              const base = prev.filter((it) => it.productId || it.sourceOrderItemId || it.sourceDeliveryNoteItemId)
              // bkz. PROGRESS madde 155 FAZ 10 — aynı kaynak kalem formdaysa MİKTARI ARTIR (birleştir).
              const merged = base.map((it) => {
                const sid = it.sourceOrderItemId ?? it.sourceDeliveryNoteItemId
                const im = sid ? imported.find((x) => x.sourceLineId === sid) : undefined
                return im ? { ...it, quantity: (Number(it.quantity) || 0) + im.quantity } : it
              })
              const inForm = new Set(
                merged.map((it) => it.sourceOrderItemId ?? it.sourceDeliveryNoteItemId).filter(Boolean),
              )
              const rows: PurchaseInvoiceItem[] = imported
                .filter((im) => !inForm.has(im.sourceLineId))
                .map((im) => ({
                  ...emptyItem,
                  productId: im.productId ?? 0,
                  quantity: im.quantity,
                  unitPrice: im.unitPrice ?? 0,
                  vatRate: im.vatRate ?? 20,
                  lotNo: im.lotNo ?? undefined,
                  serialNo: im.serialNo ?? undefined,
                  expiryDate: im.expiryDate ?? undefined,
                  // bkz. PROGRESS madde 161 FAZ 3 - kur dönüşümü denetim izi.
                  originalCurrency: im.originalCurrency ?? undefined,
                  originalUnitPrice: im.originalUnitPrice ?? undefined,
                  // bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barının etiketi.
                  sourceDocLabel: im.documentNumber,
                  ...(im.sourceType === 'ORDER'
                    ? { sourceOrderItemId: im.sourceLineId }
                    : { sourceDeliveryNoteItemId: im.sourceLineId, sourceDespatchId: im.documentId }),
                }))
              return [...merged, ...rows]
            })
            showNotification({ type: 'success', title: 'Eklendi', message: `${imported.length} kalem forma eklendi.` })
          }}
        />
      )}
      <div className="card">
        <form noValidate onSubmit={onSubmit}>
          {/* bkz. SalesInvoiceFormPage.tsx ile AYNI - fieldset ile tüm form kontrolleri
           * (nested SearchableSelect dahil) TEK noktadan Salt Okunur yapılır. */}
          <fieldset disabled={isReadOnly} style={{ border: 'none', margin: 0, padding: 0 }}>
          <div className="card-field-grid">
            {supplierIdActive && (
              <label>
                Tedarikci{supplierIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <LookupField
                  options={suppliers}
                  getId={(s) => s.id!}
                  columns={supplierLookupColumns}
                  getDisplayLabel={partyDisplayLabel}
                  searchText={partySearchText}
                  value={supplierId}
                  onChange={(id) => {
                    setSupplierId(id)
                    dueDateTouchedRef.current = false
                  }}
                  required={supplierIdRequired}
                  placeholder="Tedarikçi ara..."
                />
              </label>
            )}
            {/* bkz. PROGRESS madde 175 - canlı bulgu: PurchaseInvoiceService#confirmEfatura HER
             * ZAMAN depo bekler (admin field_definitions'tan kapatamaz - şirket ayarına bağlı
             * DEĞİL, "Fatura Tarihi" gibi koşulsuz zorunlu); alan bu yüzden diğerlerinin aksine
             * bir xxxActive gate'i OLMADAN, doğrudan zorunlu render edilir. */}
            <label>
              Depo<span style={{ color: 'var(--color-danger)' }}> *</span>
              <LookupField
                options={warehouses}
                getId={(w) => w.id!}
                columns={warehouseLookupColumns}
                getDisplayLabel={warehouseDisplayLabel}
                searchText={warehouseSearchText}
                value={warehouseId}
                onChange={(id) => setWarehouseId(id)}
                required
                placeholder="Depo ara..."
              />
            </label>
            <label>
              Fatura Tarihi
              <DateField value={invoiceDate} onChange={(e) => setInvoiceDate(e.target.value)} required />
            </label>
            <label>
              Vade Tarihi
              <DateField
                value={dueDate}
                onChange={(e) => {
                  const v = e.target.value
                  setDueDate(v)
                  dueDateTouchedRef.current = true
                  if (dueDateAutoRef.current && v && v !== dueDateAutoRef.current) {
                    showNotification({
                      type: 'warning',
                      title: 'Vade Tarihi',
                      message: `Tedarikçi kartındaki standart vadeye göre önerilen tarih ${dueDateAutoRef.current} idi, farklı bir tarih seçtiniz.`,
                    })
                  }
                }}
              />
            </label>
            {invoiceProfileActive && (
              <label>
                Fatura Senaryosu{invoiceProfileRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select value={invoiceProfile} onChange={(e) => setInvoiceProfile(e.target.value)} required={invoiceProfileRequired}>
                  <option value="">Seçiniz</option>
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
                <select
                  value={invoiceType}
                  onChange={(e) => {
                    if (e.target.value === 'IADE') {
                      showNotification({ type: 'info', title: 'İade İşlemleri', message: 'İade faturası İadeler ekranından düzenlenir; oraya yönlendiriliyorsunuz.' })
                      navigate('/purchases/returns')
                      return
                    }
                    setInvoiceType(e.target.value)
                  }}
                  required={invoiceTypeRequired}
                >
                  <option value="">Seçiniz</option>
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
            {/* bkz. PROGRESS madde 161 FAZ 2 - "İrsaliye Bilgisi Ekle" dropdown'ı KALDIRILDI
                (SalesInvoiceFormPage madde 155 FAZ 10 §2.B ile AYNI ilke): irsaliye/sipariş
                seçimi artık "🔗 Belge Çağır" ile yapılır; waybillNumber/waybillDate sessizce
                taşınır. Bağlıysa yalnızca bilgilendirici bir satır gösterilir. */}
            {waybillActive && items.some((it) => it.sourceDespatchId || it.sourceDeliveryNoteItemId) && (
              <label className="field-checkbox" style={{ gridColumn: '1 / -1' }}>
                <span style={{ fontSize: '0.85rem' }}>
                  🔗 Bu fatura {waybillNumber ? `"${waybillNumber}" numaralı ` : ''}İrsaliye'den kalem içeriyor -{' '}
                  <a href="/purchases/delivery-notes" onClick={(e) => { e.preventDefault(); navigate('/purchases/delivery-notes') }}>
                    İrsaliye Listesine Git
                  </a>
                </span>
              </label>
            )}
            {orderNumberActive && (
              <label>
                Sipariş No
                <input value={orderNumber} onChange={(e) => setOrderNumber(e.target.value)} />
              </label>
            )}
            {contractNumberActive && (
              <label>
                Sözleşme No
                <input value={contractNumber} onChange={(e) => setContractNumber(e.target.value)} />
              </label>
            )}
          </div>

          {/* bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barı: tedarikçi/tarih
              alanlarından sonra, kalem tablosundan önce. */}
          {linkedSourceDocs.length > 0 && (
            <div className="source-doc-bar">
              <span className="form-hint" style={{ marginRight: '0.25rem' }}>Bağlı Belgeler:</span>
              {linkedSourceDocs.map((label) => (
                <SourceDocBadge
                  key={label}
                  label={label}
                  disabled={isReadOnly}
                  title="Bu belgeden aktarılmış kalemler var; kaldırırsan tüm kalemleri tablodan düşer."
                  onRemove={() => removeSourceDoc(label)}
                />
              ))}
            </div>
          )}

          <table className="items-table">
            <thead>
              <tr>
                {productIdActive && <th>Ürün{productIdRequired && ' *'}</th>}
                <th>Birim</th>
                {quantityActive && <th>Miktar{quantityRequired && ' *'}</th>}
                {unitPriceActive && <th>Birim Fiyat{unitPriceRequired && ' *'}</th>}
                {vatRateActive && <th>KDV %</th>}
                {/* bkz. test.md ALS-01 (madde 242 FAZ 4) - OrderFormPage'in (Satın Alma Siparişi)
                    her zaman gösterdiği 3 kademeli iskonto ile AYNI, koşulsuz (bir Kurulum
                    toggle'ı gerektirmiyor - Sipariş ekranında da toggle yok). */}
                <th>İsk 1 %</th>
                <th>İsk 2 %</th>
                <th>İsk 3 %</th>
                {withholdingActive && <th>Tevkifat Kodu</th>}
                <th>Lot / Seri / SKT</th>
                {hasSpecialTax && <th>ÖTV</th>}
                <th>Tutar</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => {
                const product = products.find((p) => p.id === item.productId)
                const lineTotals = computeLineTotals(item, product, whCodes)
                const locked = isLockedLine(item)
                return (
                  <tr key={index} style={locked ? { background: 'var(--color-surface-alt, #f8fafc)' } : undefined}>
                    {productIdActive && (
                      <td>
                        {expenseMode[index] ? (
                          <div style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem', minWidth: '11rem' }}>
                            <select
                              value={expenseDraft[index]?.categoryId ?? ''}
                              onChange={(e) => setExpenseDraft((prev) => ({
                                ...prev, [index]: { categoryId: e.target.value ? Number(e.target.value) : '', name: prev[index]?.name ?? '' },
                              }))}
                            >
                              <option value="">Gider kategorisi seç...</option>
                              {categories.map((c) => <option key={c.id} value={c.id}>{c.pathLabel || c.name}</option>)}
                            </select>
                            <input
                              type="text"
                              placeholder="Açıklama (örn. Ofis Kirası - Eylül)"
                              value={expenseDraft[index]?.name ?? ''}
                              onChange={(e) => setExpenseDraft((prev) => ({
                                ...prev, [index]: { categoryId: prev[index]?.categoryId ?? '', name: e.target.value },
                              }))}
                            />
                            <div style={{ display: 'flex', gap: '0.25rem' }}>
                              <button type="button" className="btn btn-secondary btn-sm" disabled={expenseBusy[index]}
                                onClick={() => resolveExpenseLine(index)}>
                                {expenseBusy[index] ? 'Ekleniyor...' : 'Ekle'}
                              </button>
                              <button type="button" className="btn btn-secondary btn-sm"
                                onClick={() => setExpenseMode((prev) => ({ ...prev, [index]: false }))}>
                                Vazgeç
                              </button>
                            </div>
                          </div>
                        ) : (
                          <>
                            <LookupField
                              options={products}
                              getId={(p) => p.id!}
                              columns={productLookupColumns}
                              getDisplayLabel={productDisplayLabel}
                              searchText={productSearchText}
                              value={item.productId || ''}
                              onChange={(productId) => onProductChange(index, productId)}
                              required={productIdRequired}
                              placeholder="Ürün ara..."
                              tableCell
                              disabled={locked}
                            />
                            {locked && (
                              <span className="status-badge status-badge-blue" style={{ marginTop: '0.25rem', display: 'inline-block' }}
                                title="Bu satır bir kaynak belgeden çağrıldı; ürün/fiyat kilitli.">
                                🔗 {item.sourceDocLabel ?? 'Kaynak belge'}
                              </span>
                            )}
                            {!locked && !item.productId && (
                              <button type="button" className="btn btn-secondary btn-sm"
                                onClick={() => setExpenseMode((prev) => ({ ...prev, [index]: true }))}>
                                Ürün değil, gider gir
                              </button>
                            )}
                          </>
                        )}
                      </td>
                    )}
                    <td>
                      {product?.units && product.units.length > 1 ? (
                        <select value={item.unitCode ?? product.unit ?? ''} onChange={(e) => onUnitCodeChange(index, product, e.target.value)} disabled={locked}>
                          {product.units.map((u) => (
                            <option key={u.unitCode} value={u.unitCode}>
                              {u.unitSymbol || u.unitName || u.unitCode}
                              {u.unitCode.toUpperCase() !== (product.unit ?? '').toUpperCase() ? ` (×${u.baseMultiplier})` : ''}
                            </option>
                          ))}
                        </select>
                      ) : product?.secondaryUnit && product?.secondaryUnitMultiplier ? (
                        <select
                          value={item.isSecondaryUnit ? 'secondary' : 'primary'}
                          onChange={(e) => onUnitModeChange(index, product, e.target.value === 'secondary')}
                          disabled={locked}
                        >
                          <option value="primary">{product.unitSymbol || product.unit}</option>
                          <option value="secondary">
                            {product.secondaryUnit} (×{product.secondaryUnitMultiplier})
                          </option>
                        </select>
                      ) : (
                        product?.unitSymbol ?? product?.unit ?? "-"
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
                          disabled={locked}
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
                          disabled={locked}
                        />
                      </td>
                    )}
                    {vatRateActive && (
                      <td>
                        <select value={item.vatRate} onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })} disabled={locked}>
                          {withPreservedValue(vatRateItems, String(item.vatRate)).map((it) => (
                            <option key={masterDataValue(it)} value={masterDataValue(it)}>
                              {it.name}
                            </option>
                          ))}
                        </select>
                      </td>
                    )}
                    <td>
                      <input type="number" step="0.01" min={0} max={100} value={item.discount1 ?? 0}
                        onChange={(e) => updateItem(index, { discount1: Number(e.target.value) })} disabled={locked} style={{ width: '58px' }} />
                    </td>
                    <td>
                      <input type="number" step="0.01" min={0} max={100} value={item.discount2 ?? 0}
                        onChange={(e) => updateItem(index, { discount2: Number(e.target.value) })} disabled={locked} style={{ width: '58px' }} />
                    </td>
                    <td>
                      <input type="number" step="0.01" min={0} max={100} value={item.discount3 ?? 0}
                        onChange={(e) => updateItem(index, { discount3: Number(e.target.value) })} disabled={locked} style={{ width: '58px' }} />
                    </td>
                    {withholdingActive && (
                      <td>
                        <select
                          value={item.withholdingCode ?? ''}
                          onChange={(e) => updateItem(index, { withholdingCode: e.target.value || undefined })}
                          disabled={locked || isReadOnly}
                          style={{ minWidth: '150px' }}
                        >
                          <option value="">— Yok —</option>
                          {whCodes.map((w) => (
                            <option key={w.code} value={w.code}>
                              {w.code} ({w.numerator}/{w.denominator}) {w.name.slice(0, 32)}
                            </option>
                          ))}
                        </select>
                        {lineTotals.withheld > 0 && (
                          <div className="form-hint">Tevkif: {money(lineTotals.withheld)}</div>
                        )}
                      </td>
                    )}
                    <td>
                      {product?.trackingType && product.trackingType !== 'NONE' ? (
                        <div style={{ display: 'flex', flexDirection: 'column', gap: '2px', minWidth: '150px' }}>
                          {product.trackingType !== 'SERIAL' && (
                            <input
                              placeholder="Lot / Parti No"
                              value={item.lotNo ?? ''}
                              onChange={(e) => updateItem(index, { lotNo: e.target.value })}
                            />
                          )}
                          {product.trackingType === 'SERIAL' && (
                            <input
                              placeholder="Seri No"
                              value={item.serialNo ?? ''}
                              onChange={(e) => updateItem(index, { serialNo: e.target.value })}
                            />
                          )}
                          {product.trackingType === 'LOT_EXPIRY' && (
                            <DateField title="Son Kullanma Tarihi"
                              value={item.expiryDate ?? ''}
                              onChange={(e) => updateItem(index, { expiryDate: e.target.value })} />
                          )}
                        </div>
                      ) : !product?.isCatchWeight ? (
                        <span style={{ color: 'var(--color-text-muted)' }}>-</span>
                      ) : null}
                      {product?.isCatchWeight && (
                        <input
                          type="number"
                          step="0.001"
                          placeholder={`Fiili ağırlık (${product.unitSymbol ?? product.unit})`}
                          value={item.catchWeight ?? ''}
                          onChange={(e) => updateItem(index, { catchWeight: e.target.value ? Number(e.target.value) : undefined })}
                          title="Değişken tartılı ürün: satır tutarı ve stok girişi bu fiili ağırlıktan hesaplanır"
                          style={{ minWidth: '130px', marginTop: product?.trackingType && product.trackingType !== 'NONE' ? '2px' : 0 }}
                        />
                      )}
                    </td>
                    {hasSpecialTax && <td>{lineTotals.specialTax > 0 ? money(lineTotals.specialTax) : '-'}</td>}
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
            <button
              type="button"
              className="btn btn-secondary"
              onClick={addItemRow}
              disabled={sourceLocked}
              title={sourceLocked ? 'Kaynak belgeden kalem aktarıldığı için bu taslağa yeni manuel kalem eklenemez — yeni kalem için ayrı bir fatura oluşturun.' : undefined}
            >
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
                <span>Hesaplanan KDV</span>
                <span>{money(totals.vat)}</span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, fontSize: '1.05rem' }}>
                <span>Genel Toplam</span>
                <span>
                  {money(totals.grand)} {currency}
                </span>
              </div>
              <FxRateInfo currency={currency} date={invoiceDate} amount={totals.grand} />
            </div>
          </div>

          {notesActive && (
            <label style={{ display: 'block', marginTop: '1rem' }}>
              Not / Açıklama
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
                {editId ? 'Değişiklikleri Kaydet' : 'Fatura Oluştur (DRAFT)'}
              </button>
            )}
          </div>
        </form>
      </div>
    </div>
  )
}
