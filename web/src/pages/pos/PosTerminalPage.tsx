import { HelpButton } from '../../help/HelpButton'
import {
  Lock,
  Minus,
  Plus,
  Printer,
  Search,
  ShoppingCart,
  SplitSquareHorizontal,
  Trash2,
  Unlock,
  Wallet,
  X,
} from 'lucide-react'
import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { CashBankAccount, Customer, PosReceipt, Product, Warehouse } from '../../api/types'
import { Modal } from '../../components/Modal'
import { customerLookupColumns, partySearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText, cashBankAccountLookupColumns, cashBankAccountDisplayLabel, cashBankAccountSearchText } from '../../components/lookupColumns'
import { LookupField } from '../../components/LookupField'
import { useNotification } from '../../layout/NotificationContext'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { formatMoney } from '../../utils/reportExport'

const MULTIPLIER_PATTERN = /^(\d+)[xX*](.+)$/
const RETAIL_CUSTOMER_TAX_NUMBER = '11111111111'
const QUICK_QUANTITIES = [1, 5, 10, 20]

interface CartLine {
  productId: number
  productName: string
  stockCode?: string
  unit: string
  quantity: number
  unitPrice: number
  vatRate: number
  discountType?: 'AMOUNT' | 'PERCENT'
  discountValue?: number
  /** bkz. PROGRESS madde 193 - canlı bulgu: bu ekranda lot/seri no hiç sorulmuyordu, satılan
   * ürün lot/seri takipliyse stock_lots kalıcı olarak senkron dışı kalıyordu. LOT/LOT_EXPIRY'de
   * boş bırakılırsa satışta FEFO uygulanır (diğer ekranlarla AYNI ilke); SERIAL'de zorunludur. */
  trackingType?: string
  lotNo?: string
  serialNumbersCsv?: string
}

interface Category {
  id?: number
  name: string
  parentId?: number | null
}

/** bkz. PROGRESS madde 193 - sepet satırını `/api/sales/pos-receipts` kalem gövdesine çevirir. */
function cartLineToItemPayload(l: CartLine) {
  const serials = (l.serialNumbersCsv ?? '').split(',').map((s) => s.trim()).filter(Boolean)
  return {
    productId: l.productId,
    quantity: l.quantity,
    unitPrice: l.unitPrice,
    vatRate: l.vatRate,
    discountType: l.discountType,
    discountValue: l.discountValue,
    lotNo: l.trackingType === 'LOT' || l.trackingType === 'LOT_EXPIRY' ? l.lotNo || undefined : undefined,
    serialNumbers: l.trackingType === 'SERIAL' && serials.length > 0 ? serials : undefined,
  }
}

function lineTotals(line: CartLine) {
  const gross = line.quantity * line.unitPrice
  let discountAmount = 0
  if (line.discountType === 'PERCENT' && line.discountValue) discountAmount = gross * (line.discountValue / 100)
  else if (line.discountType === 'AMOUNT' && line.discountValue) discountAmount = line.discountValue
  discountAmount = Math.min(discountAmount, gross)
  const net = gross - discountAmount
  const vat = net * (line.vatRate / 100)
  return { gross, discountAmount, net, vat, total: net + vat }
}

/** bkz. madde 87/88'in AYNI Web Audio API bip senteziyle. */
function playTone(frequency: number, durationSeconds: number) {
  try {
    const AudioContextClass = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext
    const ctx = new AudioContextClass()
    const oscillator = ctx.createOscillator()
    const gain = ctx.createGain()
    oscillator.connect(gain)
    gain.connect(ctx.destination)
    oscillator.type = 'sine'
    oscillator.frequency.value = frequency
    gain.gain.setValueAtTime(0.25, ctx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + durationSeconds)
    oscillator.start()
    oscillator.stop(ctx.currentTime + durationSeconds)
    oscillator.onended = () => ctx.close()
  } catch {
    // Web Audio API desteklenmiyor/engellenmiş - sessizce devam edilir.
  }
}

const money = (n: number) => `${formatMoney(n)} TRY`

/**
 * bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master prompt bölüm
 * 2 - Full-Screen/Modal-Free dokunmatik kasa ekranı. `/sales/pos` (eski `PosPage.tsx`, sepeti
 * DOĞRUDAN bir Fatura'ya çeviren basit prototip) BU EKRANLA DEĞİŞTİRİLDİ - GÖREV'in "fiş önce,
 * fatura sonra (Faturalanmadı)" mimarisi o eski akışla KÖKTEN uyuşmuyordu (bkz. PROGRESS.md
 * madde 91).
 *
 * <p>"Satış Tamamlama İle Tetiklenen Otomatik İşlemler" (bölüm 2.C) BİLİNÇLİ bir mimari kararla
 * uygulanır: (1) `POST /api/sales/pos-receipts` fişi+stok düşümünü (STOK_CIKIS) TEK, atomik bir
 * sunucu işleminde yapar; (2) bu sayfa ARDINDAN mevcut, tam doğrulanmış `POST /api/finance/
 * payments`i (komisyon hesabı/kasa bakiye guard'ı/otomatik yevmiye kaydı ZATEN var) DOĞRUDAN
 * çağırarak Tahsilat Fişini oluşturur - ikinci bir kopya iş mantığı YAZILMADI (bkz.
 * PosReceiptService'in kendi sınıf yorumu, AYNI gerekçe).
 */
export function PosTerminalPage() {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [warehouseId, setWarehouseId] = useState<number | null>(null)
  // bkz. PROGRESS madde 136 MODÜL 1 - çoklu kasa: kasa seçimi + açık vardiya zorunluluğu.
  const [registers, setRegisters] = useState<{ id: number; code: string; name: string; isActive: boolean }[]>([])
  const [registerId, setRegisterId] = useState<number | null>(() => {
    try { const v = localStorage.getItem('serp.pos.registerId'); return v ? Number(v) : null } catch { return null }
  })
  const [currentShift, setCurrentShift] = useState<{ id: number } | null>(null)
  const [shiftChecked, setShiftChecked] = useState(false)
  const [openFloat, setOpenFloat] = useState('')
  const [corporateModal, setCorporateModal] = useState(false)
  const [accounts, setAccounts] = useState<CashBankAccount[]>([])
  const [cashAccountId, setCashAccountId] = useState<number | null>(null)
  const [cardAccountId, setCardAccountId] = useState<number | null>(null)
  const [customers, setCustomers] = useState<Customer[]>([])
  const [customer, setCustomer] = useState<Customer | null>(null)
  const [customerSearch, setCustomerSearch] = useState('')
  const [showCustomerModal, setShowCustomerModal] = useState(false)
  const [products, setProducts] = useState<Product[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  const [activeCategoryId, setActiveCategoryId] = useState<number | 'ALL'>('ALL')
  const [productSearch, setProductSearch] = useState('')
  const [cart, setCart] = useState<CartLine[]>([])
  const [pendingQty, setPendingQty] = useState(1)
  const [barcodeValue, setBarcodeValue] = useState('')
  const [barcodeError, setBarcodeError] = useState<string | null>(null)
  const [locked, setLocked] = useState(false)
  const [paymentMode, setPaymentMode] = useState<'NAKIT' | 'KREDI_KARTI' | 'PARCALI' | null>(null)
  const [receivedCash, setReceivedCash] = useState('')
  const [splitCash, setSplitCash] = useState('')
  const [splitCard, setSplitCard] = useState('')
  // bkz. PROGRESS madde 133 FAZ B ([TC-POS-003/004]) - parçalı ödeme 3.+ bileşenleri.
  const [splitMeal, setSplitMeal] = useState('')
  const [splitCredit, setSplitCredit] = useState('')
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()
  const { getBoolean } = useSystemSettings()
  const posEnabled = getBoolean('POS_ENABLED', false)
  const retailErrorShown = useRef(false)
  const [receiptToPrint, setReceiptToPrint] = useState<PosReceipt | null>(null)
  const barcodeInputRef = useRef<HTMLInputElement>(null)
  // POS_PRINT_AUTO: satış tamamlanınca fiş yazdırma penceresi kendiliğinden açılır.
  const printAuto = useRef(false)

  useEffect(() => {
    apiClient
      .get<Array<{ paramKey: string; value?: string; paramValue?: string }>>('/api/settings/parameters', { params: { module: 'SALES' } })
      .then((r) => {
        const row = r.data.find((p) => p.paramKey === 'POS_PRINT_AUTO')
        printAuto.current = (row?.value ?? row?.paramValue) === 'true'
      })
      .catch(() => { /* okunamazsa otomatik yazdırma kapalı */ })
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => {
      setWarehouses(res.data)
      const def = res.data.find((w) => w.isDefault) ?? res.data[0]
      if (def?.id) setWarehouseId(def.id)
    })
    apiClient.get<CashBankAccount[]>('/api/finance/accounts').then((res) => {
      setAccounts(res.data)
      const cash = res.data.find((a) => a.accountType === 'KASA')
      const card = res.data.find((a) => a.accountType === 'POS') ?? res.data.find((a) => a.accountType === 'BANKA')
      if (cash?.id) setCashAccountId(cash.id)
      if (card?.id) setCardAccountId(card.id)
    })
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data.filter((p) => p.isActive !== false)))
    apiClient.get<Category[]>('/api/inventory/categories').then((res) => setCategories(res.data))
    apiClient.get<{ id: number; code: string; name: string; isActive: boolean }[]>('/api/pos/registers').then((res) => {
      setRegisters(res.data)
      setRegisterId((prev) => prev ?? res.data.find((r) => r.isActive)?.id ?? null)
    })
    loadCustomers()
  }, [])

  // bkz. PROGRESS madde 136 - seçili kasa için açık vardiya kontrolü.
  useEffect(() => {
    if (registerId == null) { setCurrentShift(null); setShiftChecked(true); return }
    try { localStorage.setItem('serp.pos.registerId', String(registerId)) } catch { /* yut */ }
    setShiftChecked(false)
    apiClient.get<{ id: number } | null>('/api/pos/shifts/current', { params: { registerId } })
      .then((r) => setCurrentShift(r.data))
      .catch(() => setCurrentShift(null))
      .finally(() => setShiftChecked(true))
  }, [registerId])

  const startShift = async () => {
    if (registerId == null) return
    try {
      const r = await apiClient.post<{ id: number }>('/api/pos/shifts/open', { registerId, warehouseId, openingFloat: Number(openFloat) || 0 })
      setCurrentShift(r.data)
      setOpenFloat('')
      showNotification({ type: 'success', title: 'Vardiya Başlatıldı', message: 'Kasa açıldı, satışa başlayabilirsiniz.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Vardiya açılamadı' })
    }
  }

  const loadCustomers = () => {
    apiClient.get<Customer[]>('/api/sales/customers').then(async (res) => {
      setCustomers(res.data)
      const existing = res.data.find((c) => c.taxNumber === RETAIL_CUSTOMER_TAX_NUMBER)
      if (existing) {
        setCustomer((prev) => prev ?? existing)
        return
      }
      // bkz. GÖREV bölüm 2.A "Aktif Müşteri" - "PERAKENDE MÜŞTERİ (VKN: 11111111111)" bu
      // projede önceden TANIMLI DEĞİL (bkz. PROGRESS.md madde 91) - terminal ilk açılışta
      // KENDİSİ bir kez oluşturur, böylece varsayılan HER ZAMAN çalışır durumda gelir.
      try {
        const created = await apiClient.post<Customer>('/api/sales/customers', {
          companyName: 'PERAKENDE MÜŞTERİ',
          taxNumber: RETAIL_CUSTOMER_TAX_NUMBER,
          // bkz. CustomerController'ın field_definitions doğrulaması - "Risk Limiti" bu
          // şirkette zorunlu bir alan (deney ile bulundu); Nihai Tüketici için 0 anlamlıdır.
          riskLimit: 0,
        })
        setCustomers((prev) => [...prev, created.data])
        setCustomer((prev) => prev ?? created.data)
      } catch (err) {
        // sayfa açılışında (ve React StrictMode çift çağrısında) aynı hata birden çok kez basılmasın
        if (retailErrorShown.current) return
        retailErrorShown.current = true
        showNotification({
          type: 'error',
          title: 'Perakende Müşteri Oluşturulamadı',
          message: `${(err as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'Bilinmeyen hata'} — Muhasebe > Kurulum > Cari Hesap Bağlantısı ekranında varsayılan Alıcılar (120) hesabını tanımlayın veya Müşteri Listesi'nden Perakende Müşteri'yi elle ekleyin.`,
        })
      }
    })
  }

  useEffect(() => {
    if (!locked) barcodeInputRef.current?.focus()
  }, [locked, cart.length])

  const topCategories = useMemo(() => categories.filter((c) => c.parentId == null), [categories])
  const descendantIds = (rootId: number): Set<number> => {
    const ids = new Set<number>([rootId])
    let added = true
    while (added) {
      added = false
      for (const c of categories) {
        if (c.parentId != null && ids.has(c.parentId) && c.id != null && !ids.has(c.id)) {
          ids.add(c.id)
          added = true
        }
      }
    }
    return ids
  }

  const visibleProducts = useMemo(() => {
    let list = products
    if (activeCategoryId !== 'ALL') {
      const ids = descendantIds(activeCategoryId)
      list = list.filter((p) => p.categoryId != null && ids.has(p.categoryId))
    }
    if (productSearch.trim()) {
      const needle = productSearch.trim().toLowerCase()
      list = list.filter((p) => p.productName.toLowerCase().includes(needle) || (p.stockCode ?? '').toLowerCase().includes(needle))
    }
    return list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [products, activeCategoryId, productSearch, categories])

  const addToCart = (product: Product, qty: number) => {
    if (!product.id) return
    setCart((prev) => {
      const existing = prev.find((l) => l.productId === product.id)
      if (existing) {
        return prev.map((l) => (l.productId === product.id ? { ...l, quantity: l.quantity + qty } : l))
      }
      return [
        ...prev,
        {
          productId: product.id!,
          productName: product.productName,
          stockCode: product.stockCode,
          unit: product.unit ?? 'ADET',
          quantity: qty,
          unitPrice: product.salesPrice ?? 0,
          vatRate: product.salesVatRate ?? 20,
          trackingType: product.trackingType && product.trackingType !== 'NONE' ? product.trackingType : undefined,
        },
      ]
    })
    setPendingQty(1)
  }

  // bkz. PROGRESS madde 193 - lot/seri takipli kalemde kullanıcının girdiği seçim.
  const setLineLot = (productId: number, lotNo: string) => {
    setCart((prev) => prev.map((l) => (l.productId === productId ? { ...l, lotNo } : l)))
  }
  const setLineSerials = (productId: number, serialNumbersCsv: string) => {
    setCart((prev) => prev.map((l) => (l.productId === productId ? { ...l, serialNumbersCsv } : l)))
  }

  const onProductClick = (product: Product) => addToCart(product, pendingQty)

  const adjustQty = (productId: number, delta: number) => {
    setCart((prev) => prev.map((l) => (l.productId === productId ? { ...l, quantity: Math.max(1, l.quantity + delta) } : l)).filter((l) => l.quantity > 0))
  }

  const removeLine = (productId: number) => setCart((prev) => prev.filter((l) => l.productId !== productId))

  const setLineDiscount = (productId: number, discountType: 'AMOUNT' | 'PERCENT' | undefined, discountValue: number | undefined) => {
    setCart((prev) => prev.map((l) => (l.productId === productId ? { ...l, discountType, discountValue } : l)))
  }

  const handleBarcodeSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const raw = barcodeValue.trim()
    if (!raw) return
    setBarcodeValue('')
    setBarcodeError(null)
    const match = raw.match(MULTIPLIER_PATTERN)
    const qty = match ? Number(match[1]) : pendingQty
    const code = match ? match[2].trim() : raw
    try {
      const res = await apiClient.get<Product>(`/api/inventory/products/by-barcode/${encodeURIComponent(code)}`)
      addToCart(res.data, qty)
      playTone(880, 0.12)
    } catch {
      setBarcodeError(`Barkod bulunamadı: ${code}`)
      playTone(220, 0.35)
      setTimeout(() => setBarcodeError(null), 3000)
    } finally {
      barcodeInputRef.current?.focus()
    }
  }

  const totals = useMemo(() => {
    const rows = cart.map(lineTotals)
    return {
      gross: rows.reduce((s, r) => s + r.gross, 0),
      discount: rows.reduce((s, r) => s + r.discountAmount, 0),
      net: rows.reduce((s, r) => s + r.net, 0),
      vat: rows.reduce((s, r) => s + r.vat, 0),
      grand: rows.reduce((s, r) => s + r.total, 0),
    }
  }, [cart])

  const changeAmount = paymentMode === 'NAKIT' && receivedCash ? Math.max(0, Number(receivedCash) - totals.grand) : 0
  const splitRemaining =
    totals.grand - (Number(splitCash) || 0) - (Number(splitCard) || 0) - (Number(splitMeal) || 0) - (Number(splitCredit) || 0)

  // bkz. PROGRESS madde 193 - SERIAL takipli kalemde miktar kadar seri no girilmeden satış
  // tamamlanamaz (backend zaten reddeder - bkz. StockLotService.issue - burada erken/anlık uyarı).
  const cartLotSerialValid = cart.every((l) => {
    if (l.trackingType !== 'SERIAL') return true
    const serials = (l.serialNumbersCsv ?? '').split(',').map((s) => s.trim()).filter(Boolean)
    return serials.length === l.quantity
  })

  const canComplete =
    cart.length > 0 &&
    warehouseId != null &&
    customer?.id != null &&
    paymentMode != null &&
    cartLotSerialValid &&
    (paymentMode !== 'NAKIT' || (Number(receivedCash) || 0) >= totals.grand) &&
    (paymentMode !== 'KREDI_KARTI' || cardAccountId != null) &&
    (paymentMode !== 'NAKIT' || cashAccountId != null) &&
    (paymentMode !== 'PARCALI' || Math.abs(splitRemaining) < 0.01)

  const resetSale = () => {
    setCart([])
    setPaymentMode(null)
    setReceivedCash('')
    setSplitCash('')
    setSplitMeal('')
    setSplitCredit('')
    setSplitCard('')
  }

  const completeSale = async () => {
    if (!canComplete || !warehouseId || !customer?.id || !paymentMode) return
    setSaving(true)
    try {
      // bkz. PROGRESS madde 133 FAZ B ([TC-POS-003/004]) - parçalı ödeme bileşenleri; sunucu
      // her bileşen için dengeli tahsilat yevmiyesini (100/108 → 120) KENDİSİ keser (eski
      // istemci-orkestrasyonlu /api/finance/payments akışı KALDIRILDI).
      const legs: { method: string; amount: number; accountId?: number | null }[] =
        paymentMode === 'NAKIT'
          ? [{ method: 'NAKIT', amount: totals.grand, accountId: cashAccountId }]
          : paymentMode === 'KREDI_KARTI'
            ? [{ method: 'KREDI_KARTI', amount: totals.grand, accountId: cardAccountId }]
            : [
                { method: 'NAKIT', amount: Number(splitCash) || 0, accountId: cashAccountId },
                { method: 'KREDI_KARTI', amount: Number(splitCard) || 0, accountId: cardAccountId },
                { method: 'YEMEK_CEKI', amount: Number(splitMeal) || 0 },
                { method: 'ACIK_HESAP', amount: Number(splitCredit) || 0 },
              ].filter((l) => l.amount > 0)

      const cashPortion = legs.filter((l) => l.method === 'NAKIT').reduce((s, l) => s + l.amount, 0)
      const cardPortion = legs.filter((l) => l.method === 'KREDI_KARTI').reduce((s, l) => s + l.amount, 0)
      const receiptRes = await apiClient.post<PosReceipt>('/api/sales/pos-receipts', {
        warehouseId,
        registerId: registerId ?? undefined,
        customerId: customer.id,
        paymentType: paymentMode,
        cashAmount: cashPortion,
        cardAmount: cardPortion,
        receivedCashAmount: paymentMode === 'KREDI_KARTI' ? undefined : Number(receivedCash) || cashPortion,
        cashAccountId: cashPortion > 0 ? cashAccountId : undefined,
        cardAccountId: cardPortion > 0 ? cardAccountId : undefined,
        payments: legs,
        items: cart.map(cartLineToItemPayload),
      })
      const receipt = receiptRes.data

      setReceiptToPrint(receipt)
      if (printAuto.current) window.setTimeout(() => window.print(), 400)
      showNotification({ type: 'success', title: 'Satış Tamamlandı', message: `${receipt.receiptNumber} numaralı fiş oluşturuldu.` })
      resetSale()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Satış Tamamlanamadı', message: err.response?.data?.message ?? 'Satış tamamlanamadı' })
    } finally {
      setSaving(false)
    }
  }

  const filteredCustomers = customers.filter((c) => partySearchText(c).toLowerCase().includes(customerSearch.toLowerCase()))

  if (locked) {
    return (
      <div className="pos-lock-overlay">
        <Lock size={48} />
        <p>Terminal Kilitli</p>
        <button type="button" className="btn btn-primary" onClick={() => setLocked(false)}>
          <Unlock size={16} /> Kilidi Aç
        </button>
      </div>
    )
  }

  return (
    <div className="pos-terminal">
      {!posEnabled && (
        <div className="form-hint" role="alert" style={{ background: '#fff4e5', padding: '0.75rem 1rem', borderRadius: 8, margin: '0 0 0.75rem' }}>
          POS modülü bu şirket için kapalı; vardiya başlatılamaz. Sistem &gt; Kontrol Paneli &gt; Satış sekmesinde &quot;Hızlı Satış (POS) Aktif mi?&quot; ayarını açın
          (ya da Sistem &gt; Sektörel Profil Sihirbazı&apos;ndan bir profil uygulayın).
        </div>
      )}
      {/* bkz. PROGRESS madde 136 - kasa seçili + açık vardiya yoksa terminal karartılır, zorunlu modal. */}
      {registerId != null && shiftChecked && !currentShift && (
        <div className="pos-lock-overlay">
          <Lock size={44} />
          <p style={{ maxWidth: 420, textAlign: 'center' }}>
            <strong>{registers.find((r) => r.id === registerId)?.name ?? 'Kasa'}</strong> için Açık Vardiya Bulunamadı.
            <br />Lütfen Açılış Kasası (Bozuk Para) Tutarını Girerek Vardiyayı Başlatın.
          </p>
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-end' }}>
            <label style={{ color: 'inherit' }}>Açılış Kasası<br />
              <input type="number" value={openFloat} onChange={(e) => setOpenFloat(e.target.value)} autoFocus />
            </label>
            <button type="button" className="btn btn-primary" onClick={startShift} disabled={!posEnabled}>
              <Unlock size={16} /> Vardiyayı Başlat
            </button>
          </div>
        </div>
      )}
      <div className="pos-header">
      <HelpButton />
        <div className="pos-header-field">
          <label>Kasa</label>
          <select value={registerId ?? ''} onChange={(e) => setRegisterId(e.target.value ? Number(e.target.value) : null)}>
            <option value="">Kasa seçiniz…</option>
            {registers.filter((r) => r.isActive).map((r) => (
              <option key={r.id} value={r.id}>{r.name} ({r.code})</option>
            ))}
          </select>
        </div>
        <div className="pos-header-field">
          <label>Depo</label>
          <LookupField
            options={warehouses}
            getId={(w) => w.id!}
            columns={warehouseLookupColumns}
            getDisplayLabel={warehouseDisplayLabel}
            searchText={warehouseSearchText}
            value={warehouseId ?? ''}
            onChange={(id) => setWarehouseId(id)}
            placeholder="Depo ara..."
          />
        </div>
        <div className="pos-header-field">
          <label>Kasa (Nakit)</label>
          <LookupField
            options={accounts.filter((a) => a.accountType === 'KASA')}
            getId={(a) => a.id!}
            columns={cashBankAccountLookupColumns}
            getDisplayLabel={cashBankAccountDisplayLabel}
            searchText={cashBankAccountSearchText}
            value={cashAccountId ?? ''}
            onChange={(id) => setCashAccountId(id)}
            placeholder="Kasa ara..."
          />
        </div>
        <div className="pos-header-field">
          <label>Banka/POS (Kart)</label>
          <LookupField
            options={accounts.filter((a) => a.accountType === 'POS' || a.accountType === 'BANKA')}
            getId={(a) => a.id!}
            columns={cashBankAccountLookupColumns}
            getDisplayLabel={cashBankAccountDisplayLabel}
            searchText={cashBankAccountSearchText}
            value={cardAccountId ?? ''}
            onChange={(id) => setCardAccountId(id)}
            placeholder="Hesap ara..."
          />
        </div>
        <div className="pos-header-field pos-header-customer">
          <label>Aktif Müşteri</label>
          <button type="button" className="pos-customer-btn" onClick={() => setShowCustomerModal(true)}>
            {customer?.companyName ?? 'Müşteri Seçiniz'}
          </button>
        </div>
        <button type="button" className="pos-lock-btn" onClick={() => setLocked(true)} title="Hızlı Kilit">
          <Lock size={18} />
        </button>
      </div>

      <div className="pos-body">
        <div className="pos-left">
          <form onSubmit={handleBarcodeSubmit} className="pos-barcode-row">
            <input
              ref={barcodeInputRef}
              className="pos-barcode-input"
              value={barcodeValue}
              onChange={(e) => setBarcodeValue(e.target.value)}
              placeholder="Barkod okutun veya yazıp Enter'a basın... (örn. 5*BARKOD)"
              autoFocus
            />
          </form>
          {barcodeError && <p className="form-error">{barcodeError}</p>}

          <div className="pos-category-bar">
            <button type="button" className={`pos-category-btn${activeCategoryId === 'ALL' ? ' active' : ''}`} onClick={() => setActiveCategoryId('ALL')}>
              Tümü
            </button>
            {topCategories.map((c) => (
              <button
                key={c.id}
                type="button"
                className={`pos-category-btn${activeCategoryId === c.id ? ' active' : ''}`}
                onClick={() => setActiveCategoryId(c.id ?? 'ALL')}
              >
                {c.name}
              </button>
            ))}
            <div className="pos-product-search">
              <Search size={14} />
              <input value={productSearch} onChange={(e) => setProductSearch(e.target.value)} placeholder="Ürün ara..." />
            </div>
          </div>

          <div className="pos-quick-qty">
            <span>Hızlı Miktar:</span>
            {QUICK_QUANTITIES.map((q) => (
              <button key={q} type="button" className={`pos-qty-chip${pendingQty === q ? ' active' : ''}`} onClick={() => setPendingQty(q)}>
                {q}
              </button>
            ))}
            {pendingQty !== 1 && (
              <span className="form-hint">Sonraki ürün tıklamasında {pendingQty} adet eklenecek</span>
            )}
          </div>

          <div className="pos-product-grid">
            {visibleProducts.map((p) => {
              const outOfStock = (p.currentStock ?? 0) <= 0
              return (
                <button key={p.id} type="button" className={`pos-product-card${outOfStock ? ' out-of-stock' : ''}`} onClick={() => onProductClick(p)}>
                  <span className="pos-product-name">{p.productName}</span>
                  <span className="pos-product-stock">{outOfStock ? 'STOKTA YOK' : `Stok: ${p.currentStock ?? 0}`}</span>
                  <span className="pos-product-price">{money(p.salesPrice ?? 0)}</span>
                </button>
              )
            })}
            {visibleProducts.length === 0 && <p className="form-hint">Bu kategoride ürün bulunamadı.</p>}
          </div>
        </div>

        <div className="pos-right">
          <div className="pos-cart">
            {cart.length === 0 && (
              <p className="form-hint" style={{ textAlign: 'center', marginTop: '2rem' }}>
                <ShoppingCart size={24} /> Sepet boş
              </p>
            )}
            {cart.map((l) => {
              const t = lineTotals(l)
              return (
                <div key={l.productId} className="pos-cart-line">
                  <div className="pos-cart-line-top">
                    <span className="pos-cart-line-name">{l.productName}</span>
                    <button type="button" className="icon-btn icon-btn-danger" onClick={() => removeLine(l.productId)}>
                      <Trash2 size={14} />
                    </button>
                  </div>
                  <div className="pos-cart-line-mid">
                    <div className="pos-cart-qty">
                      <button type="button" onClick={() => adjustQty(l.productId, -1)}>
                        <Minus size={12} />
                      </button>
                      <span>{l.quantity}</span>
                      <button type="button" onClick={() => adjustQty(l.productId, 1)}>
                        <Plus size={12} />
                      </button>
                    </div>
                    <span className="form-hint">
                      {money(l.unitPrice)} × %{l.vatRate} KDV
                    </span>
                    <span className="pos-cart-line-total">{money(t.total)}</span>
                  </div>
                  <div className="pos-cart-line-discount">
                    <select
                      value={l.discountType ?? ''}
                      onChange={(e) => setLineDiscount(l.productId, (e.target.value || undefined) as 'AMOUNT' | 'PERCENT' | undefined, l.discountValue)}
                    >
                      <option value="">İskonto Yok</option>
                      <option value="PERCENT">İskonto %</option>
                      <option value="AMOUNT">İskonto TL</option>
                    </select>
                    {l.discountType && (
                      <input
                        type="number"
                        min={0}
                        value={l.discountValue ?? ''}
                        onChange={(e) => setLineDiscount(l.productId, l.discountType, Number(e.target.value))}
                        style={{ width: '5rem' }}
                      />
                    )}
                  </div>
                  {/* bkz. PROGRESS madde 193 - canlı bulgu: lot/seri takipli üründe bu giriş hiç
                      yoktu, stock_lots kalıcı olarak senkron dışı kalıyordu. */}
                  {l.trackingType === 'SERIAL' ? (
                    <input
                      type="text"
                      placeholder={l.quantity > 1 ? `${l.quantity} adet Seri No, virgülle ayırın (zorunlu)` : 'Seri No (zorunlu)'}
                      value={l.serialNumbersCsv ?? ''}
                      onChange={(e) => setLineSerials(l.productId, e.target.value)}
                      style={{ marginTop: '0.3rem', fontSize: '0.8rem' }}
                    />
                  ) : (l.trackingType === 'LOT' || l.trackingType === 'LOT_EXPIRY') ? (
                    <input
                      type="text"
                      placeholder="Lot/Parti No (boş = FEFO)"
                      value={l.lotNo ?? ''}
                      onChange={(e) => setLineLot(l.productId, e.target.value)}
                      style={{ marginTop: '0.3rem', fontSize: '0.8rem' }}
                    />
                  ) : null}
                </div>
              )
            })}
          </div>

          <div className="pos-totals">
            <div>
              <span>Ara Toplam</span>
              <span>{money(totals.net)}</span>
            </div>
            <div>
              <span>Toplam İskonto</span>
              <span>{money(totals.discount)}</span>
            </div>
            <div>
              <span>Toplam KDV</span>
              <span>{money(totals.vat)}</span>
            </div>
            <div className="pos-totals-grand">
              <span>Ödenecek Genel Tutar</span>
              <span>{money(totals.grand)}</span>
            </div>
          </div>

          <div className="pos-payment-buttons">
            <button type="button" className={`pos-payment-btn${paymentMode === 'NAKIT' ? ' active' : ''}`} onClick={() => setPaymentMode('NAKIT')}>
              <Wallet size={18} /> NAKİT
            </button>
            <button
              type="button"
              className={`pos-payment-btn${paymentMode === 'KREDI_KARTI' ? ' active' : ''}`}
              onClick={() => setPaymentMode('KREDI_KARTI')}
            >
              <ShoppingCart size={18} /> KREDİ KARTI / POS
            </button>
            <button type="button" className={`pos-payment-btn${paymentMode === 'PARCALI' ? ' active' : ''}`} onClick={() => setPaymentMode('PARCALI')}>
              <SplitSquareHorizontal size={18} /> PARÇALI ÖDEME
            </button>
          </div>

          {paymentMode === 'NAKIT' && (
            <div className="pos-payment-detail">
              <label>
                Alınan Nakit
                <input type="number" min={0} value={receivedCash} onChange={(e) => setReceivedCash(e.target.value)} autoFocus />
              </label>
              <div className="pos-change">Para Üstü: {money(changeAmount)}</div>
            </div>
          )}
          {paymentMode === 'PARCALI' && (
            <div className="pos-payment-detail">
              <label>
                Nakit Tutar
                <input type="number" min={0} value={splitCash} onChange={(e) => setSplitCash(e.target.value)} />
              </label>
              <label>
                Kredi Kartı Tutar
                <input type="number" min={0} value={splitCard} onChange={(e) => setSplitCard(e.target.value)} />
              </label>
              <label>
                Yemek Çeki / Kartı
                <input type="number" min={0} value={splitMeal} onChange={(e) => setSplitMeal(e.target.value)} />
              </label>
              <label>
                Açık Hesap (Veresiye)
                <input type="number" min={0} value={splitCredit} onChange={(e) => setSplitCredit(e.target.value)} />
              </label>
              <div className={Math.abs(splitRemaining) < 0.01 ? 'form-hint' : 'form-error'}>
                {Math.abs(splitRemaining) < 0.01 ? 'Tutarlar eşleşiyor' : `Kalan: ${money(splitRemaining)}`}
              </div>
            </div>
          )}

          <button type="button" className="btn btn-primary pos-complete-btn" disabled={!canComplete || saving} onClick={completeSale}>
            {saving ? 'İşleniyor...' : 'Satışı Tamamla'}
          </button>
          <button
            type="button"
            className="btn btn-secondary pos-complete-btn"
            style={{ marginTop: '0.4rem' }}
            disabled={cart.length === 0 || saving}
            onClick={() => setCorporateModal(true)}
          >
            Münferit E-Fatura / Cari Satış
          </button>
        </div>
      </div>

      {showCustomerModal && (
        <Modal title="Müşteri Seç" onClose={() => setShowCustomerModal(false)}>
          <input placeholder="Müşteri ara..." value={customerSearch} onChange={(e) => setCustomerSearch(e.target.value)} style={{ width: '100%', marginBottom: '0.6rem' }} />
          {/* bkz. PROGRESS madde 234 - "searchable multi-column lookup grid": sadece unvan değil
           * Cari Kodu/VKN-TCKN/Bakiye de hizalı kolonlarda gösterilir (LookupField.tsx'in menü
           * görselini paylaşır, ama bu zaten bir Modal içinde olduğundan portal'lı LookupField
           * yerine AYNI `.lookup-grid-*` sınıfları doğrudan burada kullanılır). */}
          <div className="lookup-grid-menu" style={{ maxHeight: '320px', boxShadow: 'none', border: '1px solid var(--color-border)' }}>
            <div className="lookup-grid-header" style={{ gridTemplateColumns: customerLookupColumns.map((c) => c.width ?? '1fr').join(' ') }}>
              {customerLookupColumns.map((c) => (
                <div key={c.header} className="lookup-grid-cell" style={{ textAlign: c.align ?? 'left' }}>
                  {c.header}
                </div>
              ))}
            </div>
            <div className="lookup-grid-rows">
              {filteredCustomers.length === 0 && <div className="searchable-select-empty">Sonuç bulunamadı</div>}
              {filteredCustomers.map((c) => (
                <div
                  key={c.id}
                  className="lookup-grid-row"
                  style={{ gridTemplateColumns: customerLookupColumns.map((col) => col.width ?? '1fr').join(' ') }}
                  onClick={() => {
                    setCustomer(c)
                    setShowCustomerModal(false)
                  }}
                >
                  {customerLookupColumns.map((col) => (
                    <div key={col.header} className="lookup-grid-cell" style={{ textAlign: col.align ?? 'left' }}>
                      {col.render(c)}
                    </div>
                  ))}
                </div>
              ))}
            </div>
          </div>
        </Modal>
      )}

      {receiptToPrint && <PosReceiptPrintModal receipt={receiptToPrint} onClose={() => setReceiptToPrint(null)} />}
      {corporateModal && (
        <CorporateEinvoiceModal
          cart={cart}
          customers={customers}
          warehouseId={warehouseId}
          registerId={registerId}
          onClose={() => setCorporateModal(false)}
          onDone={(receipt) => {
            setCorporateModal(false)
            setReceiptToPrint(receipt)
            resetSale()
            loadCustomers()
          }}
        />
      )}
    </div>
  )
}

/** bkz. PROGRESS madde 136 MODÜL 1 - kasadan doğrudan kesilen münferit kurumsal e-Fatura/e-Arşiv.
 * Fiş `is_corporate_einvoice=true` işaretlenir (gün sonu icmaline girmez), hemen faturalandırılır. */
function CorporateEinvoiceModal({
  cart,
  customers,
  warehouseId,
  registerId,
  onClose,
  onDone,
}: {
  cart: CartLine[]
  customers: Customer[]
  warehouseId: number | null
  registerId: number | null
  onClose: () => void
  onDone: (receipt: PosReceipt) => void
}) {
  const { showNotification } = useNotification()
  const [companyName, setCompanyName] = useState('')
  const [taxNumber, setTaxNumber] = useState('')
  const [saving, setSaving] = useState(false)

  const submit = async () => {
    if (!companyName.trim() || !taxNumber.trim()) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Unvan ve VKN/TCKN zorunludur.' })
      return
    }
    if (!warehouseId || cart.length === 0) return
    setSaving(true)
    try {
      let customerId = customers.find((c) => c.taxNumber === taxNumber.trim())?.id
      if (!customerId) {
        const created = await apiClient.post<Customer>('/api/sales/customers', {
          companyName: companyName.trim(),
          taxNumber: taxNumber.trim(),
          riskLimit: 0,
        })
        customerId = created.data.id
      }
      const receiptRes = await apiClient.post<PosReceipt>('/api/sales/pos-receipts', {
        warehouseId,
        registerId: registerId ?? undefined,
        customerId,
        corporateEinvoice: true,
        paymentType: 'NAKIT',
        cashAmount: 0,
        payments: [{ method: 'NAKIT', amount: cart.reduce((s, l) => s + l.quantity * l.unitPrice * (1 + l.vatRate / 100), 0) }],
        items: cart.map(cartLineToItemPayload),
      })
      const invoiceRes = await apiClient.post<{ id: number; invoiceNumber: string }>('/api/sales/invoices', {
        customerId,
        invoiceDate: new Date().toISOString().slice(0, 10),
        paymentType: 'CASH',
        invoiceProfile: 'EARSIV',
        invoiceType: 'SATIS',
        notes: `Münferit e-Fatura (POS Fiş ${receiptRes.data.receiptNumber})`,
        items: cart.map((l) => {
          const p = cartLineToItemPayload(l)
          return { productId: p.productId, quantity: p.quantity, unitPrice: p.unitPrice, vatRate: p.vatRate, lotNo: p.lotNo, serialNumbers: p.serialNumbers }
        }),
      })
      await apiClient.post(`/api/sales/invoices/${invoiceRes.data.id}/approve`)
      await apiClient.post(`/api/sales/pos-receipts/${receiptRes.data.id}/link-invoice`, { invoiceId: invoiceRes.data.id })
      showNotification({ type: 'success', title: 'e-Fatura Kesildi', message: `${invoiceRes.data.invoiceNumber} numaralı fatura oluşturuldu.` })
      onDone(receiptRes.data)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'e-Fatura Kesilemedi', message: err.response?.data?.message ?? 'İşlem tamamlanamadı' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal title="Münferit E-Fatura / Cari Satış" onClose={onClose}>
      <div className="card-field-grid">
        <label>Müşteri Unvanı *<input value={companyName} onChange={(e) => setCompanyName(e.target.value)} /></label>
        <label>VKN / TCKN *<input value={taxNumber} onChange={(e) => setTaxNumber(e.target.value)} /></label>
      </div>
      <p className="form-hint">Bu satış icmal havuzuna girmez; doğrudan e-Fatura/e-Arşiv olarak kesilir.</p>
      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={onClose}>Vazgeç</button>
        <button type="button" className="btn btn-primary" disabled={saving} onClick={submit}>
          {saving ? 'Kesiliyor...' : 'e-Fatura Kes'}
        </button>
      </div>
    </Modal>
  )
}

/** bkz. GÖREV bölüm 2.C.4 "80mm Termal Fiş Önizleme ve Yazdır Modalı". */
export function PosReceiptPrintModal({ receipt, onClose }: { receipt: PosReceipt; onClose: () => void }) {
  return (
    <Modal title="Fiş Önizleme" onClose={onClose}>
      <div className="pos-receipt-print" id="pos-receipt-print-area">
        <div className="pos-receipt-header">
          <strong>{receipt.receiptNumber}</strong>
          <span>{receipt.saleDatetime ? new Date(receipt.saleDatetime).toLocaleString('tr-TR') : ''}</span>
        </div>
        <div>Müşteri: {receipt.customerName ?? '-'}</div>
        <div>Depo: {receipt.warehouseName ?? '-'}</div>
        <hr />
        {receipt.items.map((it) => (
          <div key={it.id} className="pos-receipt-item">
            <div>{it.productName}</div>
            <div className="pos-receipt-item-row">
              <span>
                {it.quantity} {it.unit} × {money(it.unitPrice)}
              </span>
              <span>{money(it.lineTotal ?? 0)}</span>
            </div>
          </div>
        ))}
        <hr />
        <div className="pos-receipt-item-row">
          <span>Ara Toplam</span>
          <span>{money(receipt.netTotal ?? 0)}</span>
        </div>
        <div className="pos-receipt-item-row">
          <span>KDV</span>
          <span>{money(receipt.vatTotal ?? 0)}</span>
        </div>
        <div className="pos-receipt-item-row pos-receipt-grand">
          <span>GENEL TOPLAM</span>
          <span>{money(receipt.grandTotal ?? 0)}</span>
        </div>
        <hr />
        <div>Ödeme: {receipt.paymentType}</div>
        {receipt.paymentType !== 'KREDI_KARTI' && receipt.receivedCashAmount != null && (
          <>
            <div className="pos-receipt-item-row">
              <span>Alınan Nakit</span>
              <span>{money(receipt.receivedCashAmount)}</span>
            </div>
            <div className="pos-receipt-item-row">
              <span>Para Üstü</span>
              <span>{money(receipt.changeAmount ?? 0)}</span>
            </div>
          </>
        )}
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={onClose}>
          <X size={14} /> Kapat
        </button>
        <button type="button" className="btn btn-primary" onClick={() => window.print()}>
          <Printer size={14} /> Yazdır
        </button>
      </div>
    </Modal>
  )
}
