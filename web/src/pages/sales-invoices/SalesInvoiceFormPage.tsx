import { Calculator, Printer } from 'lucide-react'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { calculatePricingBatch, pricingSnapshotFields } from '../../api/pricing'
import type {
  ComponentSerialSelection,
  Customer,
  Invoice,
  InvoiceItem,
  PartyAddress,
  PricingLineResult,
  Product,
  ProductKitComponent,
  Warehouse,
} from '../../api/types'
import { SerialSelectionModal, type SerialSlot, type SerialSelectionResult } from '../../components/SerialSelectionModal'
import { PricingBadges } from '../../components/pricing/PricingBadges'
import { PricingDetailModal } from '../../components/pricing/PricingDetailModal'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { addDaysIso, todayLocalDate } from '../../utils/date'
import { BelgeCagirModal } from '../../components/BelgeCagirModal'
import { SourceDocBadge } from '../../components/SourceDocBadge'
import { LineNotePopover } from '../../components/LineNotePopover'
import { PartySummaryCard } from '../../components/PartySummaryCard'
import { FormCard, HeaderGrid } from '../../components/DocumentFormLayout'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FxRateInfo } from '../../components/FxRateInfo'
import { LookupField } from '../../components/LookupField'
import { customerLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'
import { DateField } from '../../components/DateField'

const SCREEN_KEY = 'sales.invoices.form'

interface FormItem extends InvoiceItem {
  /** Yalnizca UI - '%' modundaysa discount1/discount2, 'TL' modundaysa discountAmount gonderilir. */
  discountMode: 'percent' | 'amount'
  /** bkz. PROGRESS madde 126 FAZ 5 - "Fiyatlandır" sonucu (rozet/tooltip/detay modalı + kayıt
   * anında payload'a taşınan snapshot alanları). `pricing` alanının kendisi payload'a gitmez. */
  pricing?: PricingLineResult
  /** bkz. PROGRESS madde 143 FAZ 4 - "Sonra Gönderilmek Üzere Rezerve Et" seçilen hediye satırı
   * (yalnızca UI göstergesi; kayıt payload'ına gitmez). */
  pendingFulfillment?: boolean
  /** bkz. PROGRESS madde 155 FAZ 10 — "Belge Çağır" kaynak belge no rozeti (yalnızca UI). */
  sourceDocLabel?: string
  /** bkz. PROGRESS madde 155 FAZ 10 — kaynak kalem kalan miktarı (kilitli satırda miktar üst sınırı). */
  sourceMaxQty?: number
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
interface WithholdingCode { code: string; name: string; numerator: number; denominator: number }
interface ExemptionReason { code: string; name: string; appliesTo: string }

function computeLineTotals(item: FormItem, whCodes: WithholdingCode[] = [], product?: Product) {
  // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı kalemde brüt = fiili ağırlık × birim fiyat.
  const catchWeightLine = (item.catchWeight || 0) > 0
  const multiplier = catchWeightLine ? 1 : item.unitMultiplier || 1
  const effectiveQty = catchWeightLine ? item.catchWeight || 0 : item.quantity || 0
  // bkz. PROGRESS madde 115 QA bulgusu (FINDING-25) - negatif miktar/fiyat geçersiz bir
  // satırdır; brüt tutar 0'a sabitlenir ki "Toplam İskonto" negatif görünmesin (submit ayrıca
  // onSubmit'te engellenir).
  const gross = Math.max(0, effectiveQty * (item.unitPrice || 0) * multiplier)
  const afterD1 = gross * (100 - (item.discount1 || 0)) / 100
  const afterD2 = afterD1 * (100 - (item.discount2 || 0)) / 100
  // bkz. PROGRESS madde 135 ([TC-FIYAT-001]) - 3+ kademeli bileşik iskonto.
  const afterD3 = afterD2 * (100 - (item.discount3 || 0)) / 100
  const afterD4 = afterD3 * (100 - (item.discount4 || 0)) / 100
  let net = afterD4 - (item.discountAmount || 0)
  if (net < 0) net = 0
  net = Math.round(net * 100) / 100
  // bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV: net üzerinden, KDV matrahına DAHİL.
  let specialTax = 0
  if (product?.isSpecialTaxLiable) {
    specialTax = Math.round((net * (product.specialTaxRate || 0) / 100 + effectiveQty * multiplier * (product.specialTaxFixedAmount || 0)) * 100) / 100
  }
  const vat = Math.round(((net + specialTax) * (item.vatRate || 0)) / 100 * 100) / 100
  // bkz. PROGRESS madde 132 FAZ A ([TC-VERGI-003]) - tevkif edilen KDV (kesir × hesaplanan KDV).
  let withheld = 0
  const wc = item.withholdingCode ? whCodes.find((w) => w.code === item.withholdingCode) : undefined
  if (wc && vat > 0) withheld = Math.round((vat * wc.numerator) / wc.denominator * 100) / 100
  return { gross, net: net + specialTax, specialTax, vat, grand: net + specialTax + vat, withheld }
}

/** bkz. PROGRESS madde 126 FAZ 5 - DRAFT fatura düzenlemede, kayıtlı snapshot alanlarından
 * salt-gösterim amaçlı bir {@link PricingLineResult} kurar (badge + detay modalı için).
 * Fiyatı YENİDEN HESAPLAMAZ (RULE-002). Snapshot yoksa undefined döner. */
function pricingFromStoredItem(it: InvoiceItem): PricingLineResult | undefined {
  if (!it.priceSourceType && !it.pricingSnapshot) return undefined
  let snap: any = {}
  try {
    if (it.pricingSnapshot) snap = JSON.parse(it.pricingSnapshot)
  } catch {
    snap = {}
  }
  const sourceBadge: Record<string, { text: string; color: string }> = {
    COMMERCIAL_AGREEMENT: { text: 'Sözleşme Fiyatı', color: 'green' },
    PRICE_LIST: { text: 'Liste Fiyatı', color: 'purple' },
    MANUAL_OVERRIDE: { text: 'Manuel Fiyat', color: 'blue' },
  }
  const b = sourceBadge[it.priceSourceType ?? '']
  return {
    productId: it.productId,
    baseUnitPrice: it.baseUnitPrice ?? snap.base_price,
    rawUnitPrice: snap.raw_unit_price,
    netUnitPrice: it.netUnitPrice ?? snap.final_price ?? it.unitPrice,
    currency: it.pricingCurrency ?? snap.currency,
    exchangeRate: it.exchangeRate ?? snap.exchange_rate,
    priceSourceType: it.priceSourceType ?? snap.price_source_type,
    priceSourceId: it.priceSourceId,
    priceRuleId: it.priceRuleId,
    agreementId: it.agreementId ?? snap.agreement_id,
    agreementVersion: it.agreementVersion ?? snap.agreement_version,
    appliedRuleSummary: snap.applied_rule_summary,
    pricingSnapshot: it.pricingSnapshot,
    adjustments: Array.isArray(snap.adjustments) ? snap.adjustments : [],
    validationAction: 'ALLOWED',
    badges: b ? [{ text: b.text, color: b.color, tooltip: snap.applied_rule_summary ?? '' }] : [],
  }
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

  // bkz. PROGRESS madde 130 (test.md BUG-L-001 / BUG-L-002) - KDV açılır listesi YALNIZCA
  // sayısal kodlu oranları (0/1/10/20 ...) gösterir; "KDV-37" gibi çöp master-data kayıtları
  // Number(code)=NaN -> vatRate null -> sessiz 0-KDV faturasına yol açıyordu.
  const { items: vatRateItemsRaw } = useMasterData('VAT_RATE')
  const vatRateItems = vatRateItemsRaw.filter((it) => it.code != null && it.code.trim() !== '' && !Number.isNaN(Number(it.code)))
  const { items: invoiceProfileItems } = useMasterData('INVOICE_PROFILE')
  const { items: invoiceTypeItems } = useMasterData('INVOICE_TYPE')
  const { items: currencyItems } = useMasterData('CURRENCY')
  const [customers, setCustomers] = useState<Customer[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const [customerId, setCustomerId] = useState<number | ''>('')
  // bkz. PROGRESS madde 174 - canlı bulgu (bug-hunting fork'u): bu formda depo seçimi hiç yoktu -
  // her doğrudan fatura warehouse_id=NULL kaydediyordu; bu da Sayım modülünün depo-bazlı sistem
  // miktarını (StockMovementRepository#sumBalanceByWarehouse), madde 171'in depo-bazlı maliyet ve
  // lokasyon senkronunu SESSİZCE atlıyordu (current_stock doğru güncellenirken depo-bazlı
  // defterler bu satışı hiç görmüyordu) - Sayım'da hayali fazlalık/eksik ve olası İKİNCİ bir
  // stok düşümüne yol açabiliyordu.
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [warehouseId, setWarehouseId] = useState<number | ''>('')
  const [billingAddresses, setBillingAddresses] = useState<PartyAddress[]>([])
  const [billingAddressId, setBillingAddressId] = useState<number | ''>('')
  const [paymentType, setPaymentType] = useState<'CASH' | 'CREDIT'>('CREDIT')
  const [invoiceDate, setInvoiceDate] = useState(() => todayLocalDate())
  const [dueDate, setDueDate] = useState('')
  // bkz. aşağıdaki "cari kartındaki vade bilgisi" otomatik doldurma efekti.
  const formReadyRef = useRef(false)
  const dueDateAutoRef = useRef<string | null>(null)
  const dueDateTouchedRef = useRef(false)
  const [invoiceProfile, setInvoiceProfile] = useState('')
  const [invoiceType, setInvoiceType] = useState('')
  // Yeni faturada tip boş kalmasın: Satış varsayılan (kullanıcı değiştirebilir).
  useEffect(() => {
    if (invoiceTypeItems.some((it) => it.code === 'SATIS')) setInvoiceType((prev) => prev || 'SATIS')
  }, [invoiceTypeItems])
  // bkz. PROGRESS madde 153 - İADE tipli faturada iade edilen orijinal fatura (GİB BillingReference ZORUNLU).
  const [originalInvoiceId, setOriginalInvoiceId] = useState<number | ''>('')
  const [approvedInvoices, setApprovedInvoices] = useState<Invoice[]>([])
  const [waybillNumber, setWaybillNumber] = useState('')
  const [waybillDate, setWaybillDate] = useState('')
  const [orderNumber, setOrderNumber] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [notes, setNotes] = useState('')
  const [items, setItems] = useState<FormItem[]>([{ ...emptyItem }])
  // bkz. PROGRESS madde 184 - kit/BOM bileşen lot/seri seçimi + kit-dışı çoklu-seri modalı.
  const [serialModalIndex, setSerialModalIndex] = useState<number | null>(null)
  const [serialModalSlots, setSerialModalSlots] = useState<SerialSlot[]>([])
  // bkz. PROGRESS madde 143 FAZ 4 - hediye ürün stoğu yetersizse açılan 3 seçenekli modal.
  const [giftShortageModal, setGiftShortageModal] = useState<PricingLineResult[] | null>(null)
  const [belgeCagirOpen, setBelgeCagirOpen] = useState(false)
  // bkz. PROGRESS madde 132 FAZ A - KDV tevkifatı / istisna / dip iskonto / e-Arşiv internet satış
  const [whCodes, setWhCodes] = useState<WithholdingCode[]>([])
  const [exemptionReasons, setExemptionReasons] = useState<ExemptionReason[]>([])
  const [headerDiscountAmount, setHeaderDiscountAmount] = useState(0)
  // bkz. PROGRESS madde 143 FAZ 3 - eşiği geçince otomatik uygulanan sepet kampanyası indirimi
  // (sunucu hesaplar; kayıt sonrası okunur, salt-okunur özet satırı).
  const [basketCampaignDiscount, setBasketCampaignDiscount] = useState(0)
  // bkz. PROGRESS madde 135 ([TC-VERGI-052]) - konaklama vergisi (%2).
  const [showAccommodation, setShowAccommodation] = useState(false)
  const [applyAccommodationTax, setApplyAccommodationTax] = useState(false)
  const accommodationRate = 2
  const [taxExemptionReasonCode, setTaxExemptionReasonCode] = useState('')
  const [deliveryTerms, setDeliveryTerms] = useState('')
  const [earsiv, setEarsiv] = useState({ siteUrl: '', paymentMethod: '', paymentAgent: '', paymentDate: '', carrierVkn: '', carrierName: '', shipmentDate: '' })
  useEffect(() => {
    apiClient.get<WithholdingCode[]>('/api/accounting/tax-reference/withholding-codes').then((r) => setWhCodes(r.data)).catch(() => {})
    apiClient.get<ExemptionReason[]>('/api/accounting/tax-reference/exemption-reasons').then((r) => setExemptionReasons(r.data)).catch(() => {})
  }, [])
  const { showNotification } = useNotification()
  // bkz. GÖREV bölüm 4 (madde 48) - "[ ] İrsaliye Bilgisi Ekle" toggle'ı: kapalıyken Irsaliye
  // No/Tarihi alanları gizlenir. Faturalaştır akışından geldiyse (bkz. sourceDeliveryNoteIds)
  // OTOMATİK açılır ve alanlar salt-okunur/geri-linkli gösterilir (bkz. render altında).
  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1 -
  // Durum Bazlı Yetkilendirme Kontrolü: `status!=='DRAFT'` olan bir kayıt bu forma `?editId=`
  // ile geldiğinde SALT OKUNUR render edilir (DeliveryNoteFormPage.tsx'teki `isReadOnly`
  // ilkesiyle AYNI).
  const [invoiceStatus, setInvoiceStatus] = useState<string | undefined>(undefined)
  const [invoiceNumber, setInvoiceNumber] = useState('')
  // bkz. PROGRESS madde 126 FAZ 5 - "Fiyatlandır" (Pricing Engine) durumu + detay modalı.
  const [pricingBusy, setPricingBusy] = useState(false)
  const [pricingModalIndex, setPricingModalIndex] = useState<number | null>(null)

  useEffect(() => {
    if (!prefill) return
    setCustomerId(prefill.customerId ?? '')
    setWarehouseId(prefill.warehouseId ?? '')
    setPaymentType(prefill.paymentType ?? 'CREDIT')
    setInvoiceDate(prefill.invoiceDate || todayLocalDate())
    setInvoiceProfile(prefill.invoiceProfile ?? '')
    setInvoiceType(prefill.invoiceType ?? '')
    setOriginalInvoiceId(prefill.originalInvoiceId ?? '')
    setWaybillNumber(prefill.waybillNumber ?? '')
    setWaybillDate(prefill.waybillDate ?? '')
    setCurrency(prefill.currency ?? 'TRY')
    setItems(
      prefill.items.length
        ? prefill.items.map((it) => ({ ...emptyItem, ...it, discountMode: 'percent' as const }))
        : [{ ...emptyItem }],
    )
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => {
      setWarehouses(res.data)
      // Varsayılan depo boş formda hazır gelsin (her faturada elle seçim gerekmesin).
      const def = res.data.find((w) => w.isDefault && w.isActive !== false)
      if (def?.id) setWarehouseId((prev) => (prev === '' ? def.id! : prev))
    })
    // bkz. GÖREV bölüm 3.C.2 - pasif kategorideki urunler YENI fatura olusturma
    // ekranindaki secimden gizlenir (gecmis kayitlar etkilenmez, ProductListPage
    // bu parametreyi hic gondermez).
    apiClient.get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } }).then((res) => setProducts(res.data))
    // bkz. PROGRESS madde 153 - İADE faturası için "iade edilen fatura" seçimi (onaylı, İADE olmayan).
    apiClient
      .get<Invoice[]>('/api/sales/invoices')
      .then((res) => setApprovedInvoices(res.data.filter((i) => i.status === 'APPROVED' && i.invoiceType !== 'IADE')))
      .catch(() => {})
  }, [])

  // bkz. PROGRESS madde 155 FAZ 9 — "Sipariş Seçimi" çoklu dropdown KALDIRILDI; kaynak sipariş /
  // irsaliye kalemleri "Belge Çağır" modalından (istemci-taraflı) forma eklenir.

  useEffect(() => {
    if (!editId) {
      // Yeni fatura - vade tarihi otomatik doldurma efekti başlangıçtan itibaren aktif olabilir.
      formReadyRef.current = true
      return
    }
    apiClient.get<Invoice>(`/api/sales/invoices/${editId}`).then((res) => {
      const inv = res.data
      setCustomerId(inv.customerId ?? '')
      setWarehouseId(inv.warehouseId ?? '')
      setBillingAddressId(inv.billingAddressId ?? '')
      setPaymentType(inv.paymentType ?? 'CREDIT')
      setInvoiceDate(inv.invoiceDate)
      setDueDate(inv.dueDate ?? '')
      setInvoiceProfile(inv.invoiceProfile ?? '')
      setInvoiceType(inv.invoiceType ?? '')
      setOriginalInvoiceId(inv.originalInvoiceId ?? '')
      setWaybillNumber(inv.waybillNumber ?? '')
      setWaybillDate(inv.waybillDate ?? '')
      setOrderNumber(inv.orderNumber ?? '')
      setCurrency(inv.currency ?? 'TRY')
      setNotes(inv.notes ?? '')
      setInvoiceStatus(inv.status)
      setInvoiceNumber(inv.invoiceNumber ?? '')
      // bkz. PROGRESS madde 132 FAZ A
      setHeaderDiscountAmount(inv.headerDiscountAmount ?? 0)
      setBasketCampaignDiscount(inv.basketCampaignDiscountAmount ?? 0)
      setApplyAccommodationTax((inv.accommodationTaxRate ?? 0) > 0)
      setTaxExemptionReasonCode(inv.taxExemptionReasonCode ?? '')
      setDeliveryTerms(inv.deliveryTerms ?? '')
      setEarsiv({
        siteUrl: inv.earsivSiteUrl ?? '', paymentMethod: inv.earsivPaymentMethod ?? '',
        paymentAgent: inv.earsivPaymentAgent ?? '', paymentDate: inv.earsivPaymentDate ?? '',
        carrierVkn: inv.earsivCarrierVkn ?? '', carrierName: inv.earsivCarrierName ?? '',
        shipmentDate: inv.earsivShipmentDate ?? '',
      })
      setItems(
        inv.items.map((it) => ({
          ...it,
          discountMode: it.discountAmount && it.discountAmount > 0 ? 'amount' : 'percent',
          // bkz. PROGRESS madde 126 FAZ 5 - kayıtlı snapshot'tan rozet/detay modalını yeniden
          // kur (RULE-002: fiyat yeniden hesaplanmaz, yalnızca saklanan değer gösterilir).
          pricing: pricingFromStoredItem(it),
        })),
      )
      // Kayıtlı vade tarihi az önce yüklendi - otomatik doldurma efekti artık kullanıcının
      // BİZZAT cari/ödeme tipi değiştirmesi dışında bu değere dokunmayacak.
      formReadyRef.current = true
    })
  }, [editId])

  // bkz. PROGRESS.md madde 34 - musteri secildiginde adres serbest metin degil, o
  // carinin tanimli BILLING/BOTH adreslerinden dropdown ile secilir.
  useEffect(() => {
    setBillingAddressId('')
    // bkz. PROGRESS madde 124 bölüm 1 - müşteri değişince önceki müşterinin sipariş/irsaliyeden
    // gelen kalemler temizlenir. bkz. PROGRESS madde 162 FAZ 4 - eskiden hiç kullanılmayan
    // (hep undefined) `sourceOrderId` alanına bakıyordu, bu yüzden fiilen hiçbir zaman
    // tetiklenmiyordu; artık gerçek kilit tanımı `isLockedLine` ile tutarlı.
    setItems((prev) => {
      const kept = prev.filter((it) => it.productId && !isLockedLine(it))
      return kept.length ? kept : [{ ...emptyItem }]
    })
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

  /** bkz. kullanıcının "cari kartındaki vade bilgisi" talimatı - Vade Tarihi'ni cari kartındaki
   * `paymentTermDays`'e göre OTOMATİK doldurur (kilitlemez, kullanıcı isterse elle değiştirebilir
   * - bkz. dueDate DateField'daki onChange, farklı bir değere değiştirince uyarı verir). Kart
   * üzerinde vade bilgisi TANIMLI DEĞİLSE (null) bu "cari peşin çalışıyor" demektir, vade tarihi
   * zorla ÜRETİLMEZ. `formReadyRef` sayesinde var olan bir faturayı DÜZENLERKEN ilk yüklemede
   * kayıtlı vade tarihine dokunulmaz; yalnızca YENİ fatura oluştururken veya kullanıcı düzenleme
   * sırasında cariyi/ödeme tipini BİZZAT değiştirdiğinde devreye girer. */
  useEffect(() => {
    if (!formReadyRef.current) {
      return
    }
    if (paymentType !== 'CREDIT' || !invoiceDate) {
      return
    }
    const termDays = selectedCustomer?.paymentTermDays
    if (termDays == null) {
      return
    }
    const suggested = addDaysIso(invoiceDate, termDays)
    if (!dueDateTouchedRef.current) {
      setDueDate(suggested)
      dueDateAutoRef.current = suggested
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [customerId, paymentType, invoiceDate])

  const customerIdActive = isFieldActive(fields, 'customer_id')
  const customerIdRequired = isFieldRequired(fields, 'customer_id')
  const warehouseIdActive = isFieldActive(fields, 'warehouse_id')
  const warehouseIdRequired = isFieldRequired(fields, 'warehouse_id')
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
  const orderNumberActive = isFieldActive(fields, 'order_number')
  const currencyActive = isFieldActive(fields, 'currency')
  const notesActive = isFieldActive(fields, 'notes')


  const updateItem = (index: number, patch: Partial<FormItem>) => {
    setItems((prev) =>
      prev.map((it, i) => {
        if (i !== index) return it
        const next = { ...it, ...patch }
        // bkz. PROGRESS madde 126 FAZ 6 (spec §7) - "Fiyatlandır" çalıştırılmış bir satırda
        // kullanıcı birim fiyatı motor sonucundan FARKLI bir değere elle çekerse satır
        // "manuel override" olarak işaretlenir; kaydetmeden önce gerekçe zorunlu olur ve
        // backend yetki (CAN_OVERRIDE_CONTRACT_PRICE / CAN_SELL_BELOW_MIN_PRICE) kontrol eder.
        if ('unitPrice' in patch && it.pricing && typeof it.pricing.netUnitPrice === 'number') {
          const drift = Math.abs(Number(next.unitPrice) - it.pricing.netUnitPrice) > 0.0001
          next.isPriceOverridden = drift
          if (!drift) next.overrideReason = undefined
        }
        return next
      }),
    )
  }

  // bkz. PROGRESS madde 184 - kit satırında bileşenlerin lot/seri seçimi (yalnızca lot/seri
  // takipli bileşenler için slot açılır); kit-dışı SERIAL kalemde miktar>1 ise tek slot.
  const openSerialModal = async (index: number) => {
    const item = items[index]
    const product = products.find((p) => p.id === item.productId)
    if (!product) return
    if (product.isKit) {
      const res = await apiClient.get<ProductKitComponent[]>(`/api/inventory/products/${product.id}/components`)
      const slots: SerialSlot[] = res.data
        .map((c) => {
          const compProduct = products.find((p) => p.id === c.componentProductId)
          if (!compProduct?.trackingType || compProduct.trackingType === 'NONE') return null
          const existing = item.componentSerialSelections?.find((s) => s.componentProductId === c.componentProductId)
          return {
            key: String(c.componentProductId),
            label: compProduct.productName ?? `Ürün #${c.componentProductId}`,
            requiredQty: c.quantity * (item.quantity || 0),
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
      setServiceSlotsAndOpen(index, slots)
    } else if (product.trackingType === 'SERIAL' && (item.quantity || 0) > 1) {
      setServiceSlotsAndOpen(index, [
        {
          key: 'self',
          label: product.productName ?? 'Ürün',
          requiredQty: item.quantity || 0,
          trackingType: 'SERIAL',
          initialSerialNumbers: item.serialNumbers,
        },
      ])
    }
  }

  const setServiceSlotsAndOpen = (index: number, slots: SerialSlot[]) => {
    setSerialModalSlots(slots)
    setSerialModalIndex(index)
  }

  const handleSerialModalSave = (results: SerialSelectionResult[]) => {
    if (serialModalIndex === null) return
    const item = items[serialModalIndex]
    const product = products.find((p) => p.id === item.productId)
    if (product?.isKit) {
      const selections: ComponentSerialSelection[] = results.map((r) => ({
        componentProductId: Number(r.key),
        lotNo: r.lotNo ?? undefined,
        serialNumbers: r.serialNumbers ?? undefined,
      }))
      updateItem(serialModalIndex, { componentSerialSelections: selections })
    } else {
      updateItem(serialModalIndex, { serialNumbers: results[0]?.serialNumbers ?? undefined })
    }
    setSerialModalIndex(null)
    setSerialModalSlots([])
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
      // bkz. PROGRESS madde 126 FAZ 5/6 - ürün değişince eski fiyat snapshot'ı + override
      // işareti bayatlar; temizlenir (kullanıcı tekrar "Fiyatlandır"a basana kadar rozet yok).
      pricing: undefined,
      isPriceOverridden: false,
      overrideReason: undefined,
      pricingSnapshot: undefined,
    })
  }

  /** bkz. GÖREV bölüm 4 (madde 46) - Ana/Ikincil Birim secimi degisince ilgili carpan uygulanir. */
  const onUnitModeChange = (index: number, product: Product | undefined, useSecondary: boolean) => {
    updateItem(index, {
      isSecondaryUnit: useSecondary,
      unitMultiplier: useSecondary ? Number(product?.secondaryUnitMultiplier ?? 1) : 1,
    })
  }

  /** bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - cok seviyeli birim secimi. */
  const onUnitCodeChange = (index: number, product: Product | undefined, unitCode: string) => {
    const u = (product?.units ?? []).find((x) => x.unitCode === unitCode)
    const isBase = !u || u.unitCode.toUpperCase() === (product?.unit ?? '').toUpperCase()
    updateItem(index, {
      unitCode,
      unitMultiplier: isBase ? 1 : Number(u?.baseMultiplier ?? 1),
      isSecondaryUnit: !isBase,
    })
  }


  const addItemRow = () => setItems((prev) => [...prev, { ...emptyItem }])
  const removeItemRow = (index: number) => setItems((prev) => prev.filter((_, i) => i !== index))

  // bkz. PROGRESS madde 155 FAZ 5 - "Belge Çağır" ile aktarılan satır: fiyat KİLİTLİ (kaynak
  // belgeden gelir, Pricing Engine ÇALIŞMAZ, kullanıcı değiştiremez).
  const isLockedLine = (it: FormItem) =>
    !!(it.sourceDespatchId || it.sourceOrderItemId || it.sourceDeliveryNoteItemId)

  // bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barı: her farklı kaynak belge için
  // (etiketine göre gruplu) tek bir rozet. ✕ o belgeye ait TÜM kalemleri tablodan düşürür.
  // Satış'ta (Satın Alma'nın aksine) bu, yeni serbest kalem eklemeyi ENGELLEMEZ.
  const linkedSourceDocs = Array.from(
    new Set(items.filter((it) => isLockedLine(it) && it.sourceDocLabel).map((it) => it.sourceDocLabel as string)),
  )
  const removeSourceDoc = (label: string) => {
    setItems((prev) => {
      const kept = prev.filter((it) => it.sourceDocLabel !== label)
      return kept.length ? kept : [{ ...emptyItem }]
    })
  }

  // bkz. PROGRESS madde 155 FAZ 5 (kullanıcı kararı) - manuel "Fiyatlandır" butonu KALDIRILDI;
  // Pricing Engine cari/ürün/miktar değişiminde OTOMATİK (sessiz) çalışır. Fiyat hesabının TEK
  // OTORİTESİ backend'dir - burada hiçbir fiyat/iskonto matematiği yapılmaz. Kilitli satırlar hariç.
  const handleRepricing = async (opts?: { silent?: boolean }) => {
    const silent = opts?.silent ?? false
    if (isReadOnly) return
    const targets = items
      .map((it, index) => ({ it, index }))
      .filter(({ it }) => it.productId && Number(it.quantity) > 0 && !isLockedLine(it))
    if (targets.length === 0) {
      if (!silent) {
        showNotification({ type: 'error', title: 'Fiyatlandırma', message: 'Fiyatlandırılacak (ürün + pozitif miktar) satır yok.' })
      }
      return
    }
    setPricingBusy(true)
    try {
      const results = await calculatePricingBatch(
        targets.map(({ it, index }) => {
          const product = products.find((p) => p.id === it.productId)
          return {
            lineRef: String(index),
            productId: it.productId,
            quantity: Number(it.quantity),
            unit: it.isSecondaryUnit ? product?.secondaryUnit ?? null : null,
            partyType: 'CUSTOMER' as const,
            partyId: typeof customerId === 'number' ? customerId : undefined,
            priceType: 'SALES' as const,
            documentDate: invoiceDate || undefined,
            targetCurrency: currency || undefined,
          }
        }),
      )
      // bkz. PROGRESS madde 143 FAZ 4 - sentetik hediye satırları (lineRef "GIFT-...") ayrıştırılır.
      const giftResults = results.filter((r) => r.isPromotionalGift)
      const byRef = new Map(results.filter((r) => !r.isPromotionalGift).map((r) => [r.lineRef, r]))
      setItems((prev) =>
        prev.map((it, index) => {
          const r = byRef.get(String(index))
          if (!r) return it
          // bkz. PROGRESS madde 155 FAZ 8 — split-iskonto modeli: anlaşma YÜZDE iskontosu birim
          // fiyata GÖMÜLMEZ. Birim Fiyat = liste (baseUnitPrice), İSK 1/2/3 % = öncelik sıralı
          // anlaşma iskontosu. Motor anlaşma iskontosu çözmediyse mevcut iskontolar korunur.
          const hasEngineDiscount =
            r.discountRate1 != null || r.discountRate2 != null || r.discountRate3 != null ||
            (r.discountAmountPerUnit != null && r.discountAmountPerUnit > 0)
          const nextPrice = r.baseUnitPrice ?? r.netUnitPrice ?? it.unitPrice
          if (!hasEngineDiscount) {
            return { ...it, unitPrice: nextPrice, discountMode: 'percent', pricing: r }
          }
          return {
            ...it,
            unitPrice: nextPrice,
            discount1: r.discountRate1 ?? 0,
            discount2: r.discountRate2 ?? 0,
            discount3: r.discountRate3 ?? 0,
            discountAmount: r.discountAmountPerUnit != null && r.discountAmountPerUnit > 0
              ? Number((r.discountAmountPerUnit * (Number(it.quantity) || 0)).toFixed(2))
              : 0,
            discountMode: 'percent',
            pricing: r,
          }
        }),
      )
      const giftsInStock = giftResults.filter((g) => !g.giftStockShort)
      const giftsShort = giftResults.filter((g) => g.giftStockShort)
      if (giftsInStock.length > 0) addGiftRows(giftsInStock)
      if (giftsShort.length > 0) setGiftShortageModal(giftsShort)
      const blocked = results.filter((r) => r.validationAction === 'BLOCKED')
      const warned = results.filter((r) => r.validationAction === 'WARNING')
      if (blocked.length > 0) {
        showNotification({ type: 'error', title: 'Fiyatlandırma - Engellendi', message: blocked.flatMap((r) => r.validationMessages ?? []).join(' ') || 'Bir veya daha fazla satır minimum fiyat/marj kuralını ihlal ediyor.' })
      } else if (warned.length > 0) {
        showNotification({ type: 'info', title: 'Fiyatlandırma - Uyarı', message: warned.flatMap((r) => r.validationMessages ?? []).join(' ') })
      } else if (!silent) {
        showNotification({ type: 'success', title: 'Fiyatlandırıldı', message: `${results.length} satır güncellendi.` })
      }
    } catch (err: any) {
      if (!silent) {
        showNotification({ type: 'error', title: 'Fiyatlandırılamadı', message: err.response?.data?.message ?? 'Fiyat motoru çağrısı başarısız.' })
      }
    } finally {
      setPricingBusy(false)
    }
  }

  // bkz. PROGRESS madde 155 FAZ 5 - otomatik fiyatlandırma: cari / ürün / miktar / birim / tarih /
  // döviz değişiminde (debounce) Pricing Engine sessiz çalışır. İmza fiyat/iskonto alanlarını
  // İÇERMEZ → kendini tetiklemez. Kilitli (Belge Çağır) satırlar hariç.
  const pricingSignature = JSON.stringify([
    customerId,
    invoiceDate,
    currency,
    items.map((it) => [it.productId, it.quantity, it.isSecondaryUnit, it.unitCode, isLockedLine(it)]),
  ])
  useEffect(() => {
    if (isReadOnly) return
    const hasReprisable = items.some((it) => it.productId && Number(it.quantity) > 0 && !isLockedLine(it))
    if (!hasReprisable) return
    const t = setTimeout(() => {
      handleRepricing({ silent: true })
    }, 600)
    return () => clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pricingSignature])

  // bkz. PROGRESS madde 143 FAZ 4 - hediye ürün satırı: yeni 0 TL kalem, arka plan yeşil, fiyat kilitli.
  const addGiftRows = (gifts: PricingLineResult[], opts?: { pendingFulfillment?: boolean; clearProduct?: boolean }) => {
    setItems((prev) => {
      const existing = new Set(prev.filter((it) => it.isPromotionalGift).map((it) => it.productId))
      const rows: FormItem[] = gifts
        .filter((g) => opts?.clearProduct || !existing.has(g.productId ?? 0))
        .map((g) => {
          const prod = products.find((p) => p.id === g.productId)
          return {
            ...emptyItem,
            productId: opts?.clearProduct ? 0 : g.productId ?? 0,
            quantity: 1,
            unitPrice: 0,
            vatRate: prod?.salesVatRate ?? 20,
            isPromotionalGift: true,
            appliedCampaignId: g.appliedCampaignId,
            pendingFulfillment: opts?.pendingFulfillment,
            pricing: g,
          }
        })
      return rows.length ? [...prev, ...rows] : prev
    })
  }

  // 3 seçenekli modal aksiyonları (bkz. ADIM 3.5)
  const giftModalPickEquivalent = () => {
    if (giftShortageModal) addGiftRows(giftShortageModal, { clearProduct: true })
    setGiftShortageModal(null)
    showNotification({ type: 'info', title: 'Muadil Ürün', message: 'Hediye satırı eklendi - lütfen muadil ürünü seçin (fiyat 0 TL kilitli).' })
  }
  const giftModalConvertToDiscount = () => {
    if (giftShortageModal) {
      setItems((prev) => {
        const next = [...prev]
        for (const g of giftShortageModal) {
          const prod = products.find((p) => p.id === g.productId)
          const giftValue = Math.round((prod?.salesPrice ?? 0) * 100) / 100
          const srcIdx = g.giftSourceLineRef != null ? Number(g.giftSourceLineRef) : NaN
          if (!Number.isNaN(srcIdx) && next[srcIdx] && giftValue > 0) {
            next[srcIdx] = {
              ...next[srcIdx],
              discountMode: 'amount',
              discountAmount: (next[srcIdx].discountAmount ?? 0) + giftValue,
            }
          }
        }
        return next
      })
    }
    setGiftShortageModal(null)
    showNotification({ type: 'info', title: 'Ekstra İndirime Çevrildi', message: 'Hediye ürün bedeli, kaynak satıra ek indirim (TL) olarak yansıtıldı.' })
  }
  const giftModalReserve = () => {
    if (giftShortageModal) addGiftRows(giftShortageModal, { pendingFulfillment: true })
    setGiftShortageModal(null)
    showNotification({ type: 'info', title: 'Rezerve Edildi', message: 'Hediye satırı "sonra gönderilmek üzere" işaretiyle eklendi (stok kontrolünü bloklamaz).' })
  }

  const { getParam } = useSystemSettings()
  const backdateDays = Number(getParam('SALES_INV_MAX_BACKDATE_DAYS', '7')) || 7
  const minInvoiceDate = daysAgoIso(backdateDays)
  const listRoute = '/sales/invoices'
  // bkz. sınıf yorumu - InvoiceListPage.tsx'in `table-link` tıklama kuralıyla AYNI TASLAK
  // (status==='DRAFT') tanımı.
  const isReadOnly = !!editId && invoiceStatus !== undefined && invoiceStatus !== 'DRAFT'

  const rawTotals = items.reduce(
    (acc, item) => {
      const t = computeLineTotals(item, whCodes, products.find((p) => p.id === item.productId))
      return { gross: acc.gross + t.gross, net: acc.net + t.net, vat: acc.vat + t.vat, grand: acc.grand + t.grand, withheld: acc.withheld + t.withheld, specialTax: acc.specialTax + t.specialTax }
    },
    { gross: 0, net: 0, vat: 0, grand: 0, withheld: 0, specialTax: 0 },
  )
  // bkz. PROGRESS madde 132 FAZ A ([TC-FIYAT-002]) - belge (dip) iskontosu matrahı ve KDV'yi orantılı azaltır.
  const totals = (() => {
    let { net, vat } = rawTotals
    if (headerDiscountAmount > 0 && net > 0) {
      const ratio = Math.max(0, (net - headerDiscountAmount) / net)
      vat = Math.round(vat * ratio * 100) / 100
      net = Math.round((net - headerDiscountAmount) * 100) / 100
    }
    // bkz. PROGRESS madde 143 FAZ 3 - sepet kampanyası indirimi (sunucu değeri); matrahı ve KDV'yi
    // orantılı azaltır (backend KDV gruplarına orantılı dağıtır, burada özet için blended oran).
    if (basketCampaignDiscount > 0 && net > 0) {
      const ratio = Math.max(0, (net - basketCampaignDiscount) / net)
      vat = Math.round(vat * ratio * 100) / 100
      net = Math.round((net - basketCampaignDiscount) * 100) / 100
    }
    // bkz. PROGRESS madde 135 ([TC-VERGI-052]) - konaklama vergisi %2 (KDV matrahına dahil değil).
    const accBase = net - rawTotals.specialTax
    const accAmount = applyAccommodationTax ? Math.round(accBase * accommodationRate) / 100 : 0
    net = Math.round((net + accAmount) * 100) / 100
    return { gross: rawTotals.gross, net, vat, grand: net + vat, withheld: rawTotals.withheld, specialTax: rawTotals.specialTax, accAmount }
  })()
  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
  // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - kolon yalnızca en az bir kalemde ÖTV varsa gösterilir.
  const hasSpecialTax = totals.specialTax > 0

  // bkz. kullanıcı talebi - "Kaydet" Taslak'ta bırakmadan Onay Bekliyor'a taşır (hiçbir
  // stok/muhasebe/GİB etkisi yok, salt statü geçişi - bkz. SalesInvoiceController#submitForApproval).
  // Bu ikinci adım (ör. eksik zorunlu alan) başarısız olsa bile fatura Taslak olarak
  // GÜVENDE kalır - kullanıcıya sadece bilgilendirici bir uyarı gösterilir, kayıt kaybolmaz.
  const submitForApprovalIfDraft = async (id: number | undefined) => {
    if (!id) return
    try {
      await apiClient.post(`/api/sales/invoices/${id}/submit-for-approval`)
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
    const errors: string[] = []
    const lineItems = items.filter((it) => it.productId)
    if (invoiceProfileActive && invoiceProfileRequired && !invoiceProfile) {
      errors.push('Fatura Senaryosu alanı zorunludur')
    }
    if (invoiceTypeActive && invoiceTypeRequired && !invoiceType) {
      errors.push('Fatura Tipi alanı zorunludur')
    }
    if (invoiceDate < minInvoiceDate) {
      errors.push(`Fatura Tarihi bugünden en fazla ${backdateDays} gün geriye seçilebilir`)
    }
    // bkz. PROGRESS madde 115 QA bulgusu (FINDING-25) - en az bir ürün satırı + pozitif
    // miktar/fiyat zorunlu. Aksi halde negatif miktar "Toplam İskonto"yu bozuyor ve satırsız
    // 0,00 TL taslak fatura oluşuyordu.
    if (lineItems.length === 0) {
      errors.push('En az bir ürün satırı eklemelisiniz.')
    }
    // bkz. PROGRESS madde 153 - İADE faturası GİB'e gönderilecekse iade edilen orijinal fatura ZORUNLU.
    if (invoiceType === 'IADE' && originalInvoiceId === '') {
      errors.push('İade faturası için "İade Edilen Fatura" seçilmelidir (GİB zorunlu kılar).')
    }
    if (lineItems.some((it) => !(Number(it.quantity) > 0))) {
      errors.push('Her satırda Miktar 0’dan büyük olmalıdır.')
    }
    if (lineItems.some((it) => Number(it.unitPrice) < 0)) {
      errors.push('Birim Fiyat negatif olamaz.')
    }
    // bkz. PROGRESS madde 126 FAZ 6 (spec §7) - manuel fiyat override'ı olan her satırda gerekçe zorunlu.
    if (lineItems.some((it) => it.isPriceOverridden && !it.overrideReason?.trim())) {
      errors.push('Sözleşme/liste fiyatını elle değiştirdiğiniz satır(lar) için override gerekçesi zorunludur.')
    }
    if (errors.length > 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: errors.map((m) => '• ' + m).join(String.fromCharCode(10)) })
      return
    }
    try {
      const payload = {
        customerId: customerIdActive ? customerId || undefined : undefined,
        warehouseId: warehouseIdActive ? warehouseId || undefined : undefined,
        billingAddressId: billingAddressIdActive ? billingAddressId || undefined : undefined,
        invoiceDate,
        dueDate: dueDate || undefined,
        paymentType: paymentTypeActive ? paymentType : undefined,
        source: 'STANDARD',
        invoiceProfile: invoiceProfileActive ? invoiceProfile || undefined : undefined,
        invoiceType: invoiceTypeActive ? invoiceType || undefined : undefined,
        // bkz. PROGRESS madde 153 - İADE faturasında iade edilen orijinal fatura id'si.
        originalInvoiceId: invoiceType === 'IADE' && originalInvoiceId !== '' ? originalInvoiceId : undefined,
        // bkz. PROGRESS madde 155 FAZ 10 §2.B — irsaliye no/tarih artık UI'dan girilmez; yalnızca
        // "Faturalaştır"/edit akışından gelen değer sessizce taşınır (e-Fatura DespatchDocumentReference).
        waybillNumber: waybillNumber || undefined,
        waybillDate: waybillDate || undefined,
        orderNumber: orderNumberActive ? orderNumber || undefined : undefined,
        currency: currencyActive ? currency || undefined : undefined,
        notes: notesActive ? notes || undefined : undefined,
        // bkz. PROGRESS madde 132 FAZ A - tevkifat / istisna / dip iskonto / e-Arşiv internet satış
        headerDiscountAmount: headerDiscountAmount > 0 ? headerDiscountAmount : undefined,
        applyAccommodationTax: applyAccommodationTax || undefined,
        taxExemptionReasonCode: taxExemptionReasonCode || undefined,
        deliveryTerms: deliveryTerms || undefined,
        earsivSiteUrl: earsiv.siteUrl || undefined,
        earsivPaymentMethod: earsiv.paymentMethod || undefined,
        earsivPaymentAgent: earsiv.paymentAgent || undefined,
        earsivPaymentDate: earsiv.paymentDate || undefined,
        earsivCarrierVkn: earsiv.carrierVkn || undefined,
        earsivCarrierName: earsiv.carrierName || undefined,
        earsivShipmentDate: earsiv.shipmentDate || undefined,
        // bkz. PROGRESS madde 162 FAZ 2 - backend artık kalemlerin kendi FK'lerinden
        // (sourceOrderItemId/sourceDeliveryNoteItemId/sourceDespatchId) türeterek senkronize
        // ediyor (bkz. OrderInvoiceLinkService/DeliveryNoteInvoiceLinkService); ayrı bir
        // "seçili id listesi" göndermeye gerek kalmadı.
        items: items
          .filter((it) => it.productId)
          .map(({ discountMode: _discountMode, pendingFulfillment: _pendingFulfillment, sourceDocLabel: _sdl, sourceMaxQty: _smq, pricing, ...rest }) => ({
            ...rest,
            // bkz. PROGRESS madde 126 FAZ 5 (spec §5, RULE-001) - "Fiyatlandır" çalıştırıldıysa
            // Pricing Engine snapshot alanları payload'a eklenir; backend bunları DRAFT
            // create/update'te invoice_items'a yazar.
            ...(pricing ? pricingSnapshotFields(pricing) : {}),
          })),
      }
      const invoiceId = editId ? Number(editId) : undefined
      if (editId) {
        await apiClient.put(`/api/sales/invoices/${editId}`, payload)
      } else {
        const created = await apiClient.post<{ id?: number; invoiceNumber?: string }>('/api/sales/invoices', payload)
        // bkz. kullanıcı talebi - "Kaydet" artık Taslak'ta BEKLETMEDEN Onay Bekliyor'a
        // taşır (submitForApprovalIfDraft) + listeye döner; eskiden oluşan faturanın
        // düzenleme ekranına yönlendirip Taslak'ta bırakıyordu.
        await submitForApprovalIfDraft(created.data?.id)
        showNotification({
          type: 'success',
          title: 'Fatura Oluşturuldu',
          message: `${created.data?.invoiceNumber ?? 'Satış faturası'} başarıyla oluşturuldu.`,
        })
        navigate('/sales/invoices')
        return
      }
      await submitForApprovalIfDraft(invoiceId)
      showNotification({ type: 'success', title: 'Fatura Güncellendi', message: 'Satış faturası başarıyla güncellendi.' })
      navigate('/sales/invoices')
      return
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Fatura Oluşturulamadı', message: err.response?.data?.message ?? 'Fatura oluşturulamadı' })
    }
  }

  return (
    <div className="form-page" style={{ maxWidth: 'none' }}>
      {/* bkz. PROGRESS madde 155 FAZ 9 — üst aksiyon barı: Fatura Oluştur + Belge Çağır. */}
      <FormPageHeader
        backRoute="/sales/invoices"
        title={editId ? `Satış Faturası — ${isReadOnly ? 'İncele (Salt Okunur)' : 'Düzenle'}` : 'Satış Faturası'}
        formId="invoice-form"
        hideSave={isReadOnly}
        extraActions={
          <>
            {!isReadOnly && (
              <button type="button" className="btn btn-secondary" onClick={() => setBelgeCagirOpen(true)} disabled={!customerId} title={customerId ? undefined : 'Önce müşteri seçin'}>
                🔗 Belge Çağır
              </button>
            )}
            {isReadOnly && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => navigate(`${listRoute}?invoice_no=${encodeURIComponent(invoiceNumber)}&open_print=1`)}
              >
                <Printer size={14} /> Yazdır / e-Belge
              </button>
            )}
          </>
        }
      />
      {belgeCagirOpen && (
        <BelgeCagirModal
          targetType="INVOICE"
          customerId={customerId || null}
          currency={currency}
          importedQtyByLineId={items.reduce<Record<number, number>>((acc, it) => {
            const sid = it.sourceOrderItemId ?? it.sourceDeliveryNoteItemId
            if (sid) acc[sid] = (acc[sid] ?? 0) + (Number(it.quantity) || 0)
            return acc
          }, {})}
          onClose={() => setBelgeCagirOpen(false)}
          onImported={(imported) => {
            setBelgeCagirOpen(false)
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
              const rows: FormItem[] = imported
                .filter((im) => !inForm.has(im.sourceLineId))
                .map((im) => ({
                  ...emptyItem,
                  productId: im.productId ?? 0,
                  quantity: im.quantity,
                  unitPrice: im.unitPrice ?? 0,
                  vatRate: im.vatRate ?? 20,
                  discountMode: 'percent' as const,
                  discount1: im.discountRate ?? 0,
                  discount2: im.discount2 ?? 0,
                  discount3: im.discount3 ?? 0,
                  lotNo: im.lotNo ?? undefined,
                  serialNo: im.serialNo ?? undefined,
                  expiryDate: im.expiryDate ?? undefined,
                  lineNote: im.lineNote ?? undefined,
                  sourceDocLabel: im.documentNumber,
                  sourceMaxQty: im.remainingQuantity,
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
      {/* bkz. PROGRESS madde 155 FAZ 10 §2.C — çift cari bilgi barı: ÜST kopya kaldırıldı;
          tek bar sol kolonda (Para Birimi altında) kalır. */}
      {/* bkz. PROGRESS madde 162 FAZ 4 - "Bağlı Belgeler" rozet barı. */}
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
      <form id="invoice-form" noValidate onSubmit={onSubmit} className="form-page-body">
          {/* bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI..." master prompt bölüm 1
           * - Salt Okunur modda TÜM form kontrollerini (nested SearchableSelect dahil) TEK
           * bir noktadan devre dışı bırakmak için native `<fieldset disabled>` kullanılır
           * (DeliveryNoteFormPage.tsx'te alan-alan `disabled={isReadOnly}` uygulanmıştı - bu
           * formda kalem satırı başına daha fazla alan olduğundan fieldset daha az riskli). */}
          <fieldset disabled={isReadOnly} style={{ border: 'none', margin: 0, padding: 0 }}>
          <FormCard>
          <HeaderGrid
            left={
              <>
                {customerIdActive && (
                  <label>
                    Müşteri{customerIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                    <LookupField
                      options={customers}
                      getId={(c) => c.id!}
                      columns={customerLookupColumns}
                      getDisplayLabel={partyDisplayLabel}
                      searchText={partySearchText}
                      value={customerId}
                      onChange={(id) => {
                        setCustomerId(id)
                        // bkz. Vade Tarihi otomatik doldurma efekti - cari değişince önceki
                        // "kullanıcı elle değiştirdi" kilidi sıfırlanır, yeni cariye göre
                        // taze bir öneri hesaplanabilsin.
                        dueDateTouchedRef.current = false
                      }}
                      required={customerIdRequired}
                      placeholder="Müşteri ara..."
                    />
                    {selectedCustomer && Number(selectedCustomer.riskLimit) > 0 && (() => {
                      const limit = Number(selectedCustomer.riskLimit)
                      const remaining = limit - Number(selectedCustomer.balance ?? 0)
                      return (
                        <span className="form-hint" style={remaining < 0 ? { color: 'var(--color-danger, #dc2626)' } : undefined}>
                          Risk limiti {money(limit)} · Bakiye {money(Number(selectedCustomer.balance ?? 0))} · Kalan {money(remaining)}
                        </span>
                      )
                    })()}
                  </label>
                )}
                {warehouseIdActive && (
                  <label>
                    Depo{warehouseIdRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                    <LookupField
                      options={warehouses}
                      getId={(w) => w.id!}
                      columns={warehouseLookupColumns}
                      getDisplayLabel={warehouseDisplayLabel}
                      searchText={warehouseSearchText}
                      value={warehouseId}
                      onChange={(id) => setWarehouseId(id)}
                      required={warehouseIdRequired}
                      placeholder="Depo ara..."
                    />
                  </label>
                )}
                {billingAddressIdActive && customerIdActive && customerId && (
                  <label>
                    Fatura Adresi
                    <select value={billingAddressId} onChange={(e) => setBillingAddressId(e.target.value ? Number(e.target.value) : '')}>
                      <option value="">Seçiniz</option>
                      {billingAddresses.map((a) => (
                        <option key={a.id} value={a.id}>
                          {a.title || a.fullAddress} ({a.city ?? '-'})
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                {paymentTypeActive && (
                  <label>
                    Ödeme Tipi
                    <select
                      value={paymentType}
                      onChange={(e) => {
                        setPaymentType(e.target.value as 'CASH' | 'CREDIT')
                        dueDateTouchedRef.current = false
                      }}
                    >
                      <option value="CREDIT">Vadeli</option>
                      <option value="CASH">Peşin</option>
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
                {selectedCustomer && (
                  <PartySummaryCard
                    name={selectedCustomer.companyName}
                    taxNumber={selectedCustomer.taxNumber}
                    balance={selectedCustomer.balance}
                    riskLimit={selectedCustomer.riskLimit}
                  />
                )}
              </>
            }
            right={
              <>
            <label>
              Fatura Tarihi
              {/* bkz. PROGRESS madde 155 FAZ 10 §2.B — Fatura Tarihi ile İrsaliye Tarihi BAĞIMSIZ
                  iş tarihleridir; irsaliye bağlansa dahi zorla senkronlanmaz / salt-okunur olmaz. */}
              <DateField value={invoiceDate}
                min={minInvoiceDate}
                onChange={(e) => setInvoiceDate(e.target.value)}
                required />
            </label>
            <label>
              Vade Tarihi
              <DateField
                value={dueDate}
                onChange={(e) => {
                  const v = e.target.value
                  setDueDate(v)
                  dueDateTouchedRef.current = true
                  // bkz. kullanıcının "kilitleme ama uyarı ver" talimatı - cari kartındaki
                  // standart vadeden FARKLI bir tarih seçilirse (kayıt engellenmez) uyarı verilir.
                  if (dueDateAutoRef.current && v && v !== dueDateAutoRef.current) {
                    showNotification({
                      type: 'warning',
                      title: 'Vade Tarihi',
                      message: `Cari kartındaki standart vadeye göre önerilen tarih ${dueDateAutoRef.current} idi, farklı bir tarih seçtiniz.`,
                    })
                  }
                }}
              />
            </label>
            {invoiceProfileActive && (
              <label>
                Fatura Senaryosu{invoiceProfileRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <select
                  value={invoiceProfile}
                  onChange={(e) => setInvoiceProfile(e.target.value)}
                  required={invoiceProfileRequired}
                  disabled={profileLocked}
                  title={profileLocked ? 'Müşteri e-Fatura mukellefi değil - E-Arşiv Fatura zorunlu' : undefined}
                >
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
                      navigate('/sales/returns')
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
            {notesActive && (
              <label className="doc-col-2">
                Not / Açıklama
                <textarea value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
              </label>
            )}
              </>
            }
            bottom={
              invoiceType === 'IADE' ? (
                <div className="doc-bottom-grid">
                  {/* bkz. PROGRESS madde 153 - GİB Şematron: İADE faturası iade edilen orijinali referanslamalı. */}
                  <label>
                    İade Edilen Fatura<span style={{ color: 'var(--color-danger)' }}> *</span>
                    <select
                      value={originalInvoiceId}
                      onChange={(e) => setOriginalInvoiceId(e.target.value ? Number(e.target.value) : '')}
                    >
                      <option value="">Seçiniz</option>
                      {approvedInvoices
                        .filter((i) => customerId === '' || i.customerId === customerId)
                        .map((i) => (
                          <option key={i.id} value={i.id}>
                            {i.invoiceNumber} — {i.invoiceDate} ({(i.grandTotal ?? 0).toLocaleString('tr-TR')} {i.currency ?? 'TRY'})
                          </option>
                        ))}
                    </select>
                  </label>
                </div>
              ) : undefined
            }
          />
          </FormCard>

          {/* bkz. PROGRESS madde 155 FAZ 10 §2.B — "İrsaliye Bilgisi Ekle" checkbox + blok +
              "⚙️ e-Belge / İrsaliye Bilgisi" akordiyonu TAMAMEN KALDIRILDI. İrsaliye no/tarih
              artık YALNIZCA "Belge Çağır" (İrsaliye→Fatura) veya "Faturalaştır" akışından otomatik
              gelir; waybillNumber/waybillDate payload'da sessizce taşınır (e-Fatura
              DespatchDocumentReference). Kullanıcı manuel irsaliye referansı GİREMEZ. */}

          <FormCard>
          <div style={{ width: '100%', overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                {productIdActive && <th>Ürün{productIdRequired && ' *'}</th>}
                <th>Birim</th>
                {quantityActive && <th>Miktar{quantityRequired && ' *'}</th>}
                {unitPriceActive && <th>Birim Fiyat{unitPriceRequired && ' *'}</th>}
                {vatRateActive && <th>KDV %</th>}
                {(discount1Active || discount2Active) && (
                  <>
                    <th>İsk 1 %</th>
                    <th>İsk 2 %</th>
                    <th>İsk 3 %</th>
                  </>
                )}
                {withholdingActive && <th>Tevkifat Kodu</th>}
                <th>Lot / Seri</th>
                {hasSpecialTax && <th>ÖTV</th>}
                <th>Tutar</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item, index) => {
                const product = products.find((p) => p.id === item.productId)
                const lineTotals = computeLineTotals(item, whCodes, product)
                // bkz. PROGRESS madde 155 FAZ 10 §2.A — "Belge Çağır" ile gelen satır: ürün/birim/
                // MİKTAR/fiyat/iskonto/KDV KİLİTLİ (İrsaliye/Sipariş'ten birebir faturalanır).
                const locked = isLockedLine(item)
                return (
                  <tr key={index}
                      style={item.isPromotionalGift ? { background: 'var(--color-success-bg, #ecfdf5)' }
                        : locked ? { background: 'var(--color-surface-alt, #f8fafc)' } : undefined}
                      title={item.isPromotionalGift ? (item.pendingFulfillment ? 'Kampanya hediyesi - sonra gönderilmek üzere rezerve' : 'Kampanya hediyesi (bedelsiz)') : undefined}>
                    {productIdActive && (
                      <td>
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
                        {product && product.availableStock != null && !item.isPromotionalGift && (() => {
                          const avail = Number(product.availableStock)
                          const qty = Number(item.quantity) || 0
                          // Odoo ATP göstergesi gibi: yetersiz → kırmızı, tam sınırda → mavi; engel yok (onayda uyarı sürer).
                          const color = qty > avail ? 'var(--color-danger, #dc2626)' : qty > 0 && qty === avail ? 'var(--color-info, #2563eb)' : 'var(--color-text-muted)'
                          return (
                            <div style={{ fontSize: '.75rem', color }} title="Kullanılabilir stok = fiili stok − rezerve">
                              Kullanılabilir: {avail}{qty > avail ? ' (yetersiz)' : ''}
                            </div>
                          )
                        })()}
                        {locked && (
                          <span className="status-badge status-badge-blue" style={{ marginTop: '0.25rem', display: 'inline-block' }}
                            title="Bu kalem bir Sipariş/İrsaliyeden çağrıldı; alanları kilitli.">
                            🔗 {item.sourceDocLabel ?? 'Kaynak belge'}
                          </span>
                        )}
                        {!locked && item.pricing && (
                          <div style={{ marginTop: '0.2rem' }}>
                            <PricingBadges result={item.pricing} onOpenDetail={() => setPricingModalIndex(index)} />
                          </div>
                        )}
                        {item.isPriceOverridden && (
                          <div style={{ marginTop: '0.25rem' }}>
                            <span className="status-badge status-badge-amber" style={{ display: 'inline-block', marginBottom: '0.2rem' }}>
                              Manuel Fiyat
                            </span>
                            <input
                              type="text"
                              placeholder="Override gerekçesi (zorunlu)"
                              value={item.overrideReason ?? ''}
                              onChange={(e) => updateItem(index, { overrideReason: e.target.value })}
                              style={{ width: '100%', fontSize: '0.8rem' }}
                            />
                          </div>
                        )}
                      </td>
                    )}
                    <td>
                      {/* bkz. PROGRESS madde 133 FAZ B - çok seviyeli birim; product.units varsa
                          tam liste, yoksa legacy ikincil birim toggle'i, o da yoksa salt-okunur. */}
                      {product?.units && product.units.length > 1 ? (
                        <select
                          value={item.unitCode ?? product.unit ?? ''}
                          onChange={(e) => onUnitCodeChange(index, product, e.target.value)}
                          disabled={locked}
                        >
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
                          style={{ width: '90px' }}
                        />
                      </td>
                    )}
                    {unitPriceActive && (
                      <td>
                        <input
                          type="number"
                          step="0.01"
                          required={unitPriceRequired}
                          value={item.isPromotionalGift ? 0 : item.unitPrice}
                          disabled={item.isPromotionalGift || locked}
                          title={item.isPromotionalGift ? 'Kampanya hediyesi - fiyat 0,00 TL (kilitli)' : undefined}
                          onChange={(e) => updateItem(index, { unitPrice: Number(e.target.value) })}
                          style={{ width: '110px' }}
                        />
                      </td>
                    )}
                    {vatRateActive && (
                      <td>
                        <select value={item.vatRate} onChange={(e) => updateItem(index, { vatRate: Number(e.target.value) })} disabled={locked} style={{ width: '120px' }}>
                          {withPreservedValue(vatRateItems, String(item.vatRate)).map((it) => (
                            <option key={masterDataValue(it)} value={masterDataValue(it)}>
                              {it.name}
                            </option>
                          ))}
                        </select>
                      </td>
                    )}
                    {(discount1Active || discount2Active) && (
                      <>
                        <td>
                          <input
                            type="number" step="0.01" min={discount1Constraints.min} max={discount1Constraints.max}
                            required={discount1Required} value={item.discount1 ?? 0}
                            onChange={(e) => updateItem(index, { discount1: Number(e.target.value), discountMode: 'percent' })}
                            disabled={locked}
                            style={{ width: '52px' }}
                          />
                        </td>
                        <td>
                          <input type="number" step="0.01" min={0} value={item.discount2 ?? 0}
                            onChange={(e) => updateItem(index, { discount2: Number(e.target.value) })} disabled={locked} style={{ width: '52px' }} />
                        </td>
                        <td>
                          <input type="number" step="0.01" min={0} value={item.discount3 ?? 0}
                            onChange={(e) => updateItem(index, { discount3: Number(e.target.value) })} disabled={locked} style={{ width: '52px' }} />
                        </td>
                      </>
                    )}
                    {withholdingActive && (
                      <td>
                        <select
                          value={item.withholdingCode ?? ''}
                          onChange={(e) => updateItem(index, { withholdingCode: e.target.value || undefined })}
                          disabled={isReadOnly}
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
                      {/* bkz. PROGRESS madde 184 - kit satırında bileşen lot/seri seçimi modal
                          üzerinden yapılır (tek bir skaler alan yeterli değil, N bileşen olabilir). */}
                      {product?.isKit ? (
                        <>
                          <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                            onClick={() => openSerialModal(index)} disabled={locked}>
                            Bileşen Seri/Lot Seç
                          </button>
                          {(item.componentSerialSelections?.length ?? 0) > 0 && (
                            <div className="form-hint">{item.componentSerialSelections!.length} bileşen seçildi</div>
                          )}
                        </>
                      ) : product?.trackingType === 'SERIAL' && (item.quantity || 0) > 1 ? (
                        <>
                          <button type="button" className="btn btn-secondary" style={{ padding: '2px 8px', fontSize: '0.8rem' }}
                            onClick={() => openSerialModal(index)} disabled={locked}>
                            Seri No(lar)ı Seç ({item.quantity} adet)
                          </button>
                          {(item.serialNumbers?.length ?? 0) > 0 && (
                            <div className="form-hint">{item.serialNumbers!.length} seri seçildi</div>
                          )}
                        </>
                      ) : product?.trackingType && product.trackingType !== 'NONE' ? (
                        <input
                          placeholder={product.trackingType === 'SERIAL' ? 'Seri No' : 'Lot No (boş = FEFO)'}
                          value={(product.trackingType === 'SERIAL' ? item.serialNo : item.lotNo) ?? ''}
                          onChange={(e) =>
                            updateItem(
                              index,
                              product.trackingType === 'SERIAL'
                                ? { serialNo: e.target.value || undefined }
                                : { lotNo: e.target.value || undefined },
                            )
                          }
                          style={{ minWidth: '120px' }}
                        />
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
                          title="Değişken tartılı ürün: satır tutarı ve stok çıkışı bu fiili ağırlıktan hesaplanır"
                          style={{ minWidth: '120px', marginTop: product?.trackingType && product.trackingType !== 'NONE' ? '0.25rem' : 0 }}
                        />
                      )}
                    </td>
                    {hasSpecialTax && <td>{lineTotals.specialTax > 0 ? money(lineTotals.specialTax) : '-'}</td>}
                    {/* bkz. PROGRESS madde 155 FAZ 10 §2.A — "Fiyat Kaynağı" kolonu kaldırıldı;
                        rozetler ürün adının altına (kaynak rozeti + Sözleşme/Liste rozeti + Manuel
                        Fiyat override) taşındı. */}
                    <td>{money(lineTotals.grand)}</td>
                    <td style={{ whiteSpace: 'nowrap' }}>
                      {/* bkz. PROGRESS madde 155 FAZ 4 - satır bazlı not (💬 popover) */}
                      <LineNotePopover
                        value={item.lineNote ?? ''}
                        onChange={(v) => updateItem(index, { lineNote: v })}
                        disabled={isReadOnly}
                      />
                      {!isReadOnly && (
                        <button type="button" className="btn btn-danger btn-sm" onClick={() => removeItemRow(index)}>
                          Sil
                        </button>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
          <div className="card-actions" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <button type="button" className="btn btn-secondary" onClick={addItemRow}>
              + Kalem Ekle
            </button>
            {/* bkz. PROGRESS madde 155 FAZ 5 - manuel "Fiyatlandır" butonu KALDIRILDI; Pricing Engine
                cari/ürün/miktar değişiminde otomatik çalışır. */}
            {pricingBusy && (
              <span className="form-hint">
                <Calculator size={12} /> Fiyatlandırılıyor…
              </span>
            )}
          </div>
          </div>
          {/* bkz. PROGRESS madde 155 FAZ 10 §3.C - Dip Toplam Özet Kartı AYNI kalem kartı içinde, sağ altta. */}
          <div className="doc-footer" style={{ marginTop: '1rem' }}>
            <div className="doc-footer-card">
              <div className="doc-footer-row muted">
                <span>Ara Toplam (Matrah)</span>
                <span>{money(totals.net)}</span>
              </div>
              <div className="doc-footer-row muted">
                <span>Toplam İskonto</span>
                <span>{money(totals.gross - totals.net)}</span>
              </div>
              <label className="doc-footer-row muted" style={{ gap: '0.5rem' }}>
                <span>Belge Geneli İskonto (TL)</span>
                <input type="number" step="0.01" min={0} value={headerDiscountAmount}
                  onChange={(e) => setHeaderDiscountAmount(Math.max(0, Number(e.target.value)))}
                  disabled={isReadOnly} style={{ width: '100px', textAlign: 'right' }} />
              </label>
              {basketCampaignDiscount > 0 && (
                <div className="doc-footer-row" style={{ color: 'var(--color-primary, #2563eb)' }}>
                  <span>🎁 Sepet Kampanya İndirimi (−)</span>
                  <span>{money(basketCampaignDiscount)}</span>
                </div>
              )}
              {totals.specialTax > 0 && (
                <div className="doc-footer-row muted">
                  <span>ÖTV (matraha dahil)</span>
                  <span>{money(totals.specialTax)}</span>
                </div>
              )}
              {!applyAccommodationTax && !showAccommodation && !isReadOnly && (
                <button type="button" className="btn btn-link btn-sm" onClick={() => setShowAccommodation(true)}>+ Konaklama vergisi ekle</button>
              )}
              {(applyAccommodationTax || showAccommodation) && (
              <label className="doc-footer-row muted" style={{ gap: '0.5rem' }}>
                <span>
                  <input type="checkbox" checked={applyAccommodationTax}
                    onChange={(e) => setApplyAccommodationTax(e.target.checked)} disabled={isReadOnly} /> Konaklama Vergisi (%2)
                </span>
                <span>{money(totals.accAmount ?? 0)}</span>
              </label>
              )}
              <div className="doc-footer-row">
                <span>Hesaplanan KDV</span>
                <span>{money(totals.vat)}</span>
              </div>
              <div className="doc-footer-row grand">
                <span>GENEL TOPLAM</span>
                <span>{money(totals.grand)} {currency}</span>
              </div>
              <FxRateInfo currency={currency} date={invoiceDate} amount={totals.grand} />
              {totals.withheld > 0 && (
                <>
                  <div className="doc-footer-row" style={{ color: 'var(--color-danger, #b91c1c)' }}>
                    <span>Tevkif Edilen KDV (−)</span>
                    <span>{money(totals.withheld)}</span>
                  </div>
                  <div className="doc-footer-row" style={{ fontWeight: 700 }}>
                    <span>Ödenecek Tutar</span>
                    <span>{money(totals.grand - totals.withheld)} {currency}</span>
                  </div>
                </>
              )}
            </div>
          </div>
          </FormCard>

          {(invoiceType === 'ISTISNA' || invoiceType === 'IHRACAT' || invoiceProfile === 'EARSIV') && (
          <FormCard>
          {(invoiceType === 'ISTISNA' || invoiceType === 'IHRACAT') && (
            <div style={{ marginBottom: '0.75rem' }}>
              <h4 style={{ margin: '0 0 0.5rem' }}>İstisna / Özel Matrah Bilgisi (GİB)</h4>
              <label>
                İstisna Gerekçe Kodu *
                <select value={taxExemptionReasonCode} onChange={(e) => setTaxExemptionReasonCode(e.target.value)} disabled={isReadOnly} required>
                  <option value="">— Seçiniz —</option>
                  {exemptionReasons.map((r) => (
                    <option key={r.code} value={r.code}>{r.code} — {r.name}</option>
                  ))}
                </select>
              </label>
              {invoiceType === 'IHRACAT' && (
                <label>
                  Teslim Şekli (Incoterms)
                  <select value={deliveryTerms} onChange={(e) => setDeliveryTerms(e.target.value)} disabled={isReadOnly}>
                    <option value="">—</option>
                    {['EXW', 'FCA', 'FAS', 'FOB', 'CFR', 'CIF', 'CPT', 'CIP', 'DAP', 'DPU', 'DDP'].map((t) => (
                      <option key={t} value={t}>{t}</option>
                    ))}
                  </select>
                </label>
              )}
            </div>
          )}

          {invoiceProfile === 'EARSIV' && (
            <details className="form-accordion" style={{ marginTop: '0.25rem' }}>
              <summary style={{ cursor: 'pointer', fontWeight: 600 }}>⚙️ e-Arşiv İnternet Satışı Bilgileri (opsiyonel)</summary>
              <div className="form-grid-2" style={{ marginTop: '0.75rem' }}>
                <label>Web Adresi
                  <input value={earsiv.siteUrl} onChange={(e) => setEarsiv({ ...earsiv, siteUrl: e.target.value })} disabled={isReadOnly} placeholder="https://..." />
                </label>
                <label>Ödeme Şekli
                  <select value={earsiv.paymentMethod} onChange={(e) => setEarsiv({ ...earsiv, paymentMethod: e.target.value })} disabled={isReadOnly}>
                    <option value="">—</option>
                    {['KREDIKARTI/BANKAKARTI', 'EFT/HAVALE', 'KAPIDAODEME', 'ODEMEARACISI', 'DIGER'].map((m) => <option key={m} value={m}>{m}</option>)}
                  </select>
                </label>
                <label>Ödeme Aracısı (banka/BKM)
                  <input value={earsiv.paymentAgent} onChange={(e) => setEarsiv({ ...earsiv, paymentAgent: e.target.value })} disabled={isReadOnly} />
                </label>
                <label>Ödeme Tarihi
                  <DateField value={earsiv.paymentDate} onChange={(e) => setEarsiv({ ...earsiv, paymentDate: e.target.value })} disabled={isReadOnly} />
                </label>
                <label>Kargo Firma Ünvanı
                  <input value={earsiv.carrierName} onChange={(e) => setEarsiv({ ...earsiv, carrierName: e.target.value })} disabled={isReadOnly} />
                </label>
                <label>Kargo Firma VKN
                  <input value={earsiv.carrierVkn} onChange={(e) => setEarsiv({ ...earsiv, carrierVkn: e.target.value })} disabled={isReadOnly} maxLength={11} />
                </label>
                <label>Gönderi Tarihi
                  <DateField value={earsiv.shipmentDate} onChange={(e) => setEarsiv({ ...earsiv, shipmentDate: e.target.value })} disabled={isReadOnly} />
                </label>
              </div>
            </details>
          )}

          </FormCard>
          )}
          </fieldset>

        </form>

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

      {pricingModalIndex !== null && items[pricingModalIndex]?.pricing && (
        <PricingDetailModal
          result={items[pricingModalIndex]!.pricing!}
          productName={products.find((p) => p.id === items[pricingModalIndex]!.productId)?.productName}
          onClose={() => setPricingModalIndex(null)}
        />
      )}

      {/* bkz. PROGRESS madde 143 FAZ 4 (ADIM 3.5) - hediye ürün stoğu yetersiz: 3 seçenekli modal. */}
      {giftShortageModal && (
        <div className="modal-overlay" style={{ position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.4)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000 }}>
          <div className="card" style={{ maxWidth: '520px', width: '90%' }}>
            <h3 style={{ marginTop: 0 }}>🎁 Hediye Ürün Stoğu Yetersiz</h3>
            <ul style={{ fontSize: '0.9rem', paddingLeft: '1.1rem' }}>
              {giftShortageModal.map((g, i) => {
                const prod = products.find((p) => p.id === g.productId)
                return <li key={i}>{prod?.productName ?? `Ürün #${g.productId}`} — {(g.validationMessages ?? []).join(' ')}</li>
              })}
            </ul>
            <p className="form-hint">Nasıl devam edilsin?</p>
            <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={giftModalPickEquivalent}>Muadil Ürün Seç</button>
              <button type="button" className="btn btn-secondary" onClick={giftModalConvertToDiscount}>Ekstra % İndirime Çevir</button>
              <button type="button" className="btn btn-secondary" onClick={giftModalReserve}>Sonra Gönderilmek Üzere Rezerve Et</button>
              <button type="button" className="btn btn-link" onClick={() => setGiftShortageModal(null)}>Vazgeç (hediye ekleme)</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
