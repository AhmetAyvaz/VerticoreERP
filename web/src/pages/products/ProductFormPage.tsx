import { Barcode, Boxes, DollarSign, Image as ImageIcon, Link2, Package, Ruler } from 'lucide-react'
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import { FormPageHeader } from '../../components/FormPageHeader'
import { FormSectionCard } from '../../components/FormSectionCard'
import { SearchableSelect } from '../../components/SearchableSelect'
import { LookupField } from '../../components/LookupField'
import { ProductCommercePanel } from '../../components/ProductCommercePanel'
import { warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
import { ProductBarcodeManager, type GenerationStatus } from '../../components/ProductBarcodeManager'
import { ProductImageGallery, type PendingProductImage } from '../../components/ProductImageGallery'
import type { ChartOfAccount, Product, ProductBarcode, ProductType, SpecialTaxDefinition, Unit, Warehouse } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { useCategories } from '../../hooks/useCategories'

const SCREEN_KEY = 'inventory.products.form'

/**
 * bkz. GÖREV bölüm 1-3 (madde 44) - Tam Sayfa Form Donusumu: eski Modal +
 * Sekme (Tabs) yapisi TAMAMEN kaldirildi. Rotalar: `/inventory/products/new`
 * ve `/inventory/products/:id/edit`. bkz. GÖREV bölüm 4 (not) - Stok Karti
 * formu Musteri/Tedarikci'den FARKLI olarak Adres/Iletisim Kisisi dizileri
 * ICERMEZ, kendi icerigine uygun kart bolumleriyle (Genel/Stok/Fiyatlandirma/
 * Birimler - eski 4 Tab'in dogrudan karsiligi) tasarlanir. Urun Tipi=HIZMET
 * secildiginde Stok karti TAMAMEN gizlenir (bkz. eski davranis, degismedi).
 */
export function ProductFormPage() {
  const { id: idParam } = useParams()
  const id = idParam ? Number(idParam) : undefined
  const navigate = useNavigate()
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const { items: vatRateItems } = useMasterData('VAT_RATE')
  const { items: currencyItems } = useMasterData('CURRENCY')
  const { items: categoryItems } = useCategories()
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [stockCode, setStockCode] = useState('')
  const [productName, setProductName] = useState('')
  const [productType, setProductType] = useState('')
  // bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tipi" dropdown'ı artık "Ürün Tip Listesi" tablosundan beslenir.
  const [productTypes, setProductTypes] = useState<ProductType[]>([])
  // bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi" (Muhasebe > Tanımlamalar).
  const [specialTaxDefinitions, setSpecialTaxDefinitions] = useState<SpecialTaxDefinition[]>([])
  // bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar); İkincil
  // Birim ve Alternatif Birimler tablosundaki "Birim Kodu" artık bu merkezi katalogdan seçilir.
  const [units, setUnits] = useState<Unit[]>([])
  // Muhasebe Hesap Bağlantısı (Stok Hesap Bağlantısı vitrini) - hepsi isteğe bağlı; boş bırakılırsa ürün yine
  // kaydedilir ama bu hesabı gerektiren belge onaylanırken engellenir (bağlantı sonradan eklenebilir).
  const [chartOfAccounts, setChartOfAccounts] = useState<ChartOfAccount[]>([])
  const [stockAccountCode, setStockAccountCode] = useState('')
  const [salesAccountCode, setSalesAccountCode] = useState('')
  const [cogsAccountCode, setCogsAccountCode] = useState('')
  const [barcodes, setBarcodes] = useState<ProductBarcode[]>([])
  const [barcodeGenerationStatus, setBarcodeGenerationStatus] = useState<GenerationStatus>('idle')
  const [barcodeGenerationMessage, setBarcodeGenerationMessage] = useState<string | undefined>(undefined)
  const [barcodeConflicts, setBarcodeConflicts] = useState<Record<number, string>>({})
  const [categoryId, setCategoryId] = useState<number | ''>('')
  const [unit, setUnit] = useState('')
  const [purchasePrice, setPurchasePrice] = useState('0')
  const [salesPrice, setSalesPrice] = useState('0')
  const [purchaseVatRate, setPurchaseVatRate] = useState('20')
  const [salesVatRate, setSalesVatRate] = useState('20')
  // bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA..."
  // master prompt bölüm 2 (V43) - Fatura kalem satırına ürün seçilince otomatik aktarılır.
  const [defaultDiscountRate, setDefaultDiscountRate] = useState('0')
  // bkz. PROGRESS madde 131 (test.md GAP-01 / LOGIC-02) - fiyat motoru minimum fiyat / marj kontrolü.
  const [minimumSalePrice, setMinimumSalePrice] = useState('')
  const [minimumPurchasePrice, setMinimumPurchasePrice] = useState('')
  const [minimumMarginPercent, setMinimumMarginPercent] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [vatIncludedEntry, setVatIncludedEntry] = useState(false)
  const [criticalStockLevel, setCriticalStockLevel] = useState('0')
  const [maxStockLevel, setMaxStockLevel] = useState('')
  // bkz. PROGRESS madde 116 bölüm 34 - salt-okunur stok göstergeleri (sistemce hesaplanır).
  const [currentStock, setCurrentStock] = useState(0)
  const [qtyReserved, setQtyReserved] = useState(0)
  const [qtyOnWay, setQtyOnWay] = useState(0)
  const [defaultWarehouseId, setDefaultWarehouseId] = useState('')
  const [secondaryUnit, setSecondaryUnit] = useState('')
  const [secondaryUnitMultiplier, setSecondaryUnitMultiplier] = useState('')
  const [shelfLocationCode, setShelfLocationCode] = useState('')
  const [trackingType, setTrackingType] = useState('NONE')
  // bkz. PROGRESS madde 134 FAZ C ([TC-BIRIM-003]) - değişken tartılı ürün (catch-weight).
  const [isCatchWeight, setIsCatchWeight] = useState(false)
  const [nominalWeight, setNominalWeight] = useState('')
  const [weightTolerancePct, setWeightTolerancePct] = useState('')
  // bkz. PROGRESS madde 135 ([TC-VERGI-050]) - ÖTV/ÖİV alanları.
  const [isSpecialTaxLiable, setIsSpecialTaxLiable] = useState(false)
  const [specialTaxCode, setSpecialTaxCode] = useState('')
  const [specialTaxRate, setSpecialTaxRate] = useState('')
  const [specialTaxFixedAmount, setSpecialTaxFixedAmount] = useState('')
  // bkz. madde 11 ek düzeltme - yeni üründe (henüz id yok) resimler istemci-içi bekletilir,
  // Kaydet'e basılınca ürün oluşturulduktan hemen sonra sunucuya yüklenir.
  const [pendingImages, setPendingImages] = useState<PendingProductImage[]>([])
  // bkz. PROGRESS madde 135 ([TC-BIRIM-006] / [TC-DEPO-013] / [TC-SAT-010]) - lojistik / tedarik / konsinye.
  const [logi, setLogi] = useState({ grossWeightKg: '', netWeightKg: '', widthCm: '', heightCm: '', depthCm: '', volumeM3: '', leadTimeDays: '', minOrderQty: '' })
  const [isConsignmentTracked, setIsConsignmentTracked] = useState(false)
  const [isKit, setIsKit] = useState(false)
  type AltUnit = { unitCode: string; baseMultiplier: string; isStockUnit: boolean; isDefaultSalesUnit: boolean; isPurchaseUnit: boolean; barcode: string }
  const [altUnits, setAltUnits] = useState<AltUnit[]>([])
  // Teknik anahtar (code) yerine kullanıcıya birim sembolü/adı gösterilir (Birim Tanımlama Aşama 2).
  const unitLabel = (code: string) => {
    const u = units.find((x) => x.code === code)
    return u ? u.symbol || u.name : code
  }
  const unitIdOf = (code: string) => units.find((x) => x.code === code)?.id
  const [isActive, setIsActive] = useState(true)
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)
  const [loaded, setLoaded] = useState(!id)

  const productNameRef = useRef<HTMLInputElement>(null)
  const barcodeCardRef = useRef<HTMLDivElement>(null)
  // bkz. GÖREV bölüm 2 (madde 45) - "ilk yukleme"de (duzenleme modunda veriler gelince) otomatik
  // uretimin YANLISLIKLA tetiklenmemesi icin: `armedRef` yalniz kullanicinin GERCEKTEN kategori
  // degistirdigi andan itibaren true olur; `prevCategoryIdRef` onceki degeri tutar (StrictMode-safe).
  const armedRef = useRef(false)
  const prevCategoryIdRef = useRef<number | ''>('')

  const scrollToAndFocus = (el: HTMLElement | null) => {
    if (!el) return
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    el.focus({ preventScroll: true })
  }

  const productNameActive = isFieldActive(fields, 'product_name')
  const productNameRequired = isFieldRequired(fields, 'product_name')
  const productTypeActive = isFieldActive(fields, 'product_type')
  const unitActive = isFieldActive(fields, 'unit')
  const purchasePriceActive = isFieldActive(fields, 'purchase_price')
  const salesPriceActive = isFieldActive(fields, 'sales_price')
  const purchaseVatRateActive = isFieldActive(fields, 'purchase_vat_rate')
  const salesVatRateActive = isFieldActive(fields, 'sales_vat_rate')
  const criticalStockLevelActive = isFieldActive(fields, 'critical_stock_level')
  const shelfActive = isFieldActive(fields, 'raf_lokasyon_kodu')
  const shelfRequired = isFieldRequired(fields, 'raf_lokasyon_kodu')
  // bkz. PROGRESS madde 125 bölüm 1 - "Hizmet" artık Ürün Tip Listesi'ndeki `isService` bayrağından
  // gelir (herhangi bir özel tip de stoksuz işaretlenebilir).
  const isService = productTypes.some((t) => t.code === productType && t.isService)

  // Yeni üründe hesap bağlantısı boş kalırsa fatura onayında "hesap bağlantısı tanımlı değil" hatası çıkar;
  // hesap planında standart alt hesaplar varsa varsayılan olarak önerilir (kullanıcı değiştirebilir).
  useEffect(() => {
    if (idParam || chartOfAccounts.length === 0) return
    const has = (code: string) => chartOfAccounts.some((a) => a.accountCode === code)
    setStockAccountCode((v) => v || (has('153.01') ? '153.01' : v))
    setSalesAccountCode((v) => v || (has('600.01') ? '600.01' : v))
    setCogsAccountCode((v) => v || (has('621.01') ? '621.01' : v))
  }, [idParam, chartOfAccounts])

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setChartOfAccounts(res.data)).catch(() => {})
    apiClient
      .get<ProductType[]>('/api/inventory/product-types', { params: { activeOnly: true } })
      .then((res) => setProductTypes(res.data))
      .catch(() => {})
    apiClient
      .get<SpecialTaxDefinition[]>('/api/accounting/special-taxes', { params: { activeOnly: true } })
      .then((res) => setSpecialTaxDefinitions(res.data))
      .catch(() => {})
    apiClient
      .get<Unit[]>('/api/inventory/units', { params: { activeOnly: true } })
      .then((res) => setUnits(res.data))
      .catch(() => {})
  }, [])

  useEffect(() => {
    if (id) {
      apiClient.get<Product>(`/api/inventory/products/${id}`).then((res) => {
        const p = res.data
        setStockCode(p.stockCode ?? '')
        setProductName(p.productName)
        setProductType(p.productType ?? '')
        setBarcodes(p.barcodes ?? [])
        setCategoryId(p.categoryId ?? '')
        setUnit(p.unit ?? '')
        setPurchasePrice(String(p.purchasePrice ?? 0))
        setSalesPrice(String(p.salesPrice ?? 0))
        setPurchaseVatRate(String(p.purchaseVatRate ?? 20))
        setSalesVatRate(String(p.salesVatRate ?? 20))
        setDefaultDiscountRate(String(p.defaultDiscountRate ?? 0))
        setMinimumSalePrice(p.minimumSalePrice != null ? String(p.minimumSalePrice) : '')
        setMinimumPurchasePrice(p.minimumPurchasePrice != null ? String(p.minimumPurchasePrice) : '')
        setMinimumMarginPercent(p.minimumMarginPercent != null ? String(p.minimumMarginPercent) : '')
        setCurrency(p.currency ?? 'TRY')
        setCriticalStockLevel(String(p.criticalStockLevel ?? 0))
        setMaxStockLevel(p.maxStockLevel != null ? String(p.maxStockLevel) : '')
        setCurrentStock(p.currentStock ?? 0)
        setQtyReserved(p.qtyReserved ?? 0)
        setQtyOnWay(p.qtyOnWay ?? 0)
        setDefaultWarehouseId(p.defaultWarehouseId != null ? String(p.defaultWarehouseId) : '')
        setStockAccountCode(p.stockAccountCode ?? '')
        setSalesAccountCode(p.salesAccountCode ?? '')
        setCogsAccountCode(p.cogsAccountCode ?? '')
        setSecondaryUnit(p.secondaryUnit ?? '')
        setSecondaryUnitMultiplier(p.secondaryUnitMultiplier != null ? String(p.secondaryUnitMultiplier) : '')
        setShelfLocationCode(p.shelfLocationCode ?? '')
        setTrackingType(p.trackingType ?? 'NONE')
        setIsCatchWeight(p.isCatchWeight ?? false)
        setNominalWeight(p.nominalWeight != null ? String(p.nominalWeight) : '')
        setWeightTolerancePct(p.weightTolerancePct != null ? String(p.weightTolerancePct) : '')
        setIsSpecialTaxLiable(p.isSpecialTaxLiable ?? false)
        setSpecialTaxCode(p.specialTaxCode ?? '')
        setSpecialTaxRate(p.specialTaxRate != null ? String(p.specialTaxRate) : '')
        setSpecialTaxFixedAmount(p.specialTaxFixedAmount != null ? String(p.specialTaxFixedAmount) : '')
        setIsConsignmentTracked(p.isConsignmentTracked ?? false)
        setIsKit(p.isKit ?? false)
        setLogi({
          grossWeightKg: p.grossWeightKg != null ? String(p.grossWeightKg) : '',
          netWeightKg: p.netWeightKg != null ? String(p.netWeightKg) : '',
          widthCm: p.widthCm != null ? String(p.widthCm) : '',
          heightCm: p.heightCm != null ? String(p.heightCm) : '',
          depthCm: p.depthCm != null ? String(p.depthCm) : '',
          volumeM3: p.volumeM3 != null ? String(p.volumeM3) : '',
          leadTimeDays: p.leadTimeDays != null ? String(p.leadTimeDays) : '',
          minOrderQty: p.minOrderQty != null ? String(p.minOrderQty) : '',
        })
        setAltUnits(
          (p.units ?? [])
            .filter((u) => (u.unitCode ?? '').toUpperCase() !== (p.unit ?? '').toUpperCase())
            .map((u) => ({
              unitCode: u.unitCode,
              baseMultiplier: String(u.baseMultiplier ?? 1),
              isStockUnit: !!u.isStockUnit,
              isDefaultSalesUnit: !!u.isDefaultSalesUnit,
              isPurchaseUnit: !!u.isPurchaseUnit,
              barcode: u.barcode ?? '',
            })),
        )
        setIsActive(p.isActive ?? true)
        setLoaded(true)
      })
    }
  }, [id])

  // bkz. GÖREV bölüm 2 (madde 45) - Kategori secildiginde/degistiginde Sistem Barkodu asenkron
  // olarak (Numeratör uzerinden) uretilir. Onceki Sistem Barkodu (varsa) DAIMA once kaldirilir
  // ("Kategori Degisim Guard'i" - bkz. GÖREV) - eski kategoriye ait barkod yeni urun icin gecersizdir.
  // `generate` -> `check` ile mukerrerlik dogrulanir; cok dusuk ihtimalli bir cakisma tespit edilirse
  // (`retrying` durumu) uretim en fazla 3 kez tekrar denenir, sonrasinda `error` durumuna dusulur.
  const generateSystemBarcode = async (catId: number) => {
    setBarcodes((prev) => prev.filter((b) => b.sourceType !== 'SYSTEM'))
    setBarcodeGenerationStatus('loading')
    setBarcodeGenerationMessage(undefined)
    const maxAttempts = 3
    for (let attempt = 1; attempt <= maxAttempts; attempt++) {
      try {
        const genRes = await apiClient.post<{ barcode: string }>('/api/inventory/products/barcodes/generate', { categoryId: catId })
        const candidate = genRes.data.barcode
        const checkRes = await apiClient.get<{ conflict: boolean }>('/api/inventory/products/barcodes/check', {
          params: { barcode: candidate, excludeProductId: id },
        })
        if (checkRes.data.conflict) {
          setBarcodeGenerationStatus('retrying')
          continue
        }
        setBarcodes((prev) => {
          const withoutSystem = prev.filter((b) => b.sourceType !== 'SYSTEM')
          const shouldBePrimary = withoutSystem.every((b) => !b.isPrimary)
          return [...withoutSystem, { barcode: candidate, sourceType: 'SYSTEM' as const, isPrimary: shouldBePrimary }]
        })
        setBarcodeGenerationStatus('success')
        return
      } catch {
        // bkz. yorum - agdan gelen gecici bir hata da ayni retry dongusune girer; son denemede asagida "error" olarak isaretlenir.
      }
    }
    setBarcodeGenerationStatus('error')
    setBarcodeGenerationMessage('Sistem barkodu üretilemedi. Lütfen tekrar deneyin veya manuel barkod ekleyin.')
  }

  useEffect(() => {
    if (!loaded) return
    if (!armedRef.current) {
      // bkz. yorum - ilk render (mount veya duzenleme verisi yuklendikten hemen sonraki render) - tetikleme, sadece "kur".
      armedRef.current = true
      prevCategoryIdRef.current = categoryId
      return
    }
    if (categoryId === prevCategoryIdRef.current) return
    prevCategoryIdRef.current = categoryId
    if (!categoryId) {
      setBarcodes((prev) => prev.filter((b) => b.sourceType !== 'SYSTEM'))
      setBarcodeGenerationStatus('idle')
      setBarcodeGenerationMessage(undefined)
      return
    }
    generateSystemBarcode(categoryId)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [categoryId, loaded])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (productNameActive && productNameRequired && !productName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ürün Adı alanı zorunludur' })
      scrollToAndFocus(productNameRef.current)
      return
    }
    // bkz. GÖREV bölüm 3.1 (madde 45) - asenkron Sistem Barkodu uretimi surerken ya da mevcut
    // manuel barkod satirlarindan biri cakisma icindeyken Kaydet ENGELLENIR.
    if (barcodeGenerationStatus === 'loading' || barcodeGenerationStatus === 'retrying') {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Sistem Barkodu üretimi tamamlanmadan kaydedilemez, lütfen bekleyin.' })
      scrollToAndFocus(barcodeCardRef.current)
      return
    }
    if (Object.keys(barcodeConflicts).length > 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Mükerrer barkod hatası cozulmeden kaydedilemez.' })
      scrollToAndFocus(barcodeCardRef.current)
      return
    }
    // bkz. eski yorum - KDV Dahil girisi acikken kaydetmeden once KDV HARIC tutara cevrilir.
    const toExclusive = (amount: string, vatRate: string) =>
      vatIncludedEntry ? Number(amount) / (1 + Number(vatRate) / 100) : Number(amount)
    const payload = {
      stockCode: stockCode.trim() ? stockCode.trim() : undefined,
      productName: productNameActive ? productName : undefined,
      productType: productTypeActive ? productType : undefined,
      barcodes,
      categoryId: categoryId || undefined,
      unit: unitActive ? unit : undefined,
      unitId: unitActive ? unitIdOf(unit) : undefined,
      // Boş metin = bağlantıyı kaldır (sunucu tarafı); alanlar her kayıtta gönderilir.
      stockAccountCode: stockAccountCode.trim(),
      salesAccountCode: salesAccountCode.trim(),
      cogsAccountCode: cogsAccountCode.trim(),
      purchasePrice: purchasePriceActive ? toExclusive(purchasePrice, purchaseVatRate) : undefined,
      salesPrice: salesPriceActive ? toExclusive(salesPrice, salesVatRate) : undefined,
      purchaseVatRate: purchaseVatRateActive ? Number(purchaseVatRate) : undefined,
      salesVatRate: salesVatRateActive ? Number(salesVatRate) : undefined,
      defaultDiscountRate: Number(defaultDiscountRate) || 0,
      minimumSalePrice: minimumSalePrice.trim() ? Number(minimumSalePrice) : undefined,
      minimumPurchasePrice: minimumPurchasePrice.trim() ? Number(minimumPurchasePrice) : undefined,
      minimumMarginPercent: minimumMarginPercent.trim() ? Number(minimumMarginPercent) : undefined,
      currency,
      criticalStockLevel: !isService && criticalStockLevelActive ? Number(criticalStockLevel) : undefined,
      maxStockLevel: !isService && maxStockLevel.trim() ? Number(maxStockLevel) : undefined,
      defaultWarehouseId: !isService && defaultWarehouseId ? Number(defaultWarehouseId) : undefined,
      secondaryUnit: secondaryUnit.trim() || undefined,
      secondaryUnitId: secondaryUnit.trim() ? unitIdOf(secondaryUnit.trim()) : undefined,
      secondaryUnitMultiplier: secondaryUnitMultiplier.trim() ? Number(secondaryUnitMultiplier) : undefined,
      shelfLocationCode: !isService && shelfActive ? shelfLocationCode || undefined : undefined,
      trackingType: !isService ? trackingType : undefined,
      isCatchWeight: !isService ? isCatchWeight : undefined,
      nominalWeight: !isService && isCatchWeight && nominalWeight.trim() ? Number(nominalWeight) : undefined,
      weightTolerancePct: !isService && isCatchWeight && weightTolerancePct.trim() ? Number(weightTolerancePct) : undefined,
      isSpecialTaxLiable,
      specialTaxCode: isSpecialTaxLiable && specialTaxCode.trim() ? specialTaxCode.trim() : undefined,
      specialTaxRate: isSpecialTaxLiable && specialTaxRate.trim() ? Number(specialTaxRate) : undefined,
      specialTaxFixedAmount: isSpecialTaxLiable && specialTaxFixedAmount.trim() ? Number(specialTaxFixedAmount) : undefined,
      isConsignmentTracked: !isService ? isConsignmentTracked : undefined,
      isKit: !isService ? isKit : undefined,
      grossWeightKg: logi.grossWeightKg.trim() ? Number(logi.grossWeightKg) : undefined,
      netWeightKg: logi.netWeightKg.trim() ? Number(logi.netWeightKg) : undefined,
      widthCm: logi.widthCm.trim() ? Number(logi.widthCm) : undefined,
      heightCm: logi.heightCm.trim() ? Number(logi.heightCm) : undefined,
      depthCm: logi.depthCm.trim() ? Number(logi.depthCm) : undefined,
      volumeM3: logi.volumeM3.trim() ? Number(logi.volumeM3) : undefined,
      leadTimeDays: logi.leadTimeDays.trim() ? Number(logi.leadTimeDays) : undefined,
      minOrderQty: logi.minOrderQty.trim() ? Number(logi.minOrderQty) : undefined,
      units: !isService
        ? [
            { unitCode: unit, unitId: unitIdOf(unit), baseMultiplier: 1, isStockUnit: true, isDefaultSalesUnit: true, isPurchaseUnit: true, sortOrder: 0 },
            ...altUnits
              .filter((u) => u.unitCode.trim())
              .map((u, i) => ({
                unitCode: u.unitCode.trim(),
                unitId: unitIdOf(u.unitCode.trim()),
                baseMultiplier: Number(u.baseMultiplier) || 1,
                isStockUnit: u.isStockUnit,
                isDefaultSalesUnit: u.isDefaultSalesUnit,
                isPurchaseUnit: u.isPurchaseUnit,
                barcode: u.barcode.trim() || undefined,
                sortOrder: (i + 1) * 10,
              })),
          ]
        : undefined,
      isActive,
    }
    setSaving(true)
    try {
      let savedId = id
      if (id) {
        await apiClient.put(`/api/inventory/products/${id}`, payload)
      } else {
        const res = await apiClient.post<Product>('/api/inventory/products', payload)
        savedId = res.data.id
      }
      // bkz. madde 11 ek düzeltme - yeni üründe istemci-içi bekletilen resimler, ürün id'sini
      // aldıktan HEMEN SONRA (aynı Kaydet akışında) sunucuya yüklenir.
      if (!id && savedId && pendingImages.length > 0) {
        const uploadedIds: number[] = []
        for (const p of pendingImages) {
          const imgRes = await apiClient.post(`/api/inventory/products/${savedId}/images`, { imageDataUri: p.dataUri })
          uploadedIds.push(imgRes.data.id)
        }
        const primaryIndex = pendingImages.findIndex((p) => p.isPrimary)
        if (primaryIndex > 0) {
          await apiClient.put(`/api/inventory/products/${savedId}/images/${uploadedIds[primaryIndex]}/primary`)
        }
      }
      showNotification({ type: 'success', title: 'Ürün Kaydedildi', message: `${productName} başarıyla kaydedildi.` })
      navigate('/inventory/products')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Ürün Kaydedilemedi', message: err.response?.data?.message ?? 'Ürün kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  if (!loaded) {
    return <p className="form-hint">Yükleniyor...</p>
  }

  return (
    <div className="form-page form-page-flow">
      <form id="product-form" onSubmit={onSubmit}>
        <FormPageHeader
          backRoute="/inventory/products"
          title={id ? 'Ürün Düzenle' : 'Yeni Ürün Oluştur'}
          formId="product-form"
          saving={saving || barcodeGenerationStatus === 'loading' || barcodeGenerationStatus === 'retrying'}
          savingLabel={barcodeGenerationStatus === 'loading' || barcodeGenerationStatus === 'retrying' ? 'Barkod Bekleniyor...' : undefined}
        />
        <div className="form-page-body">
          <FormSectionCard flat icon={Package} title="Genel Bilgiler">
            <div className="form-grid-flow">
              <label>
                Stok Kodu
                <input value={stockCode} onChange={(e) => setStockCode(e.target.value)} placeholder="Boş bırakılırsa otomatik oluşturulur" />
              </label>
              {productNameActive && (
                <label>
                  Ürün Adı{productNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                  <input ref={productNameRef} value={productName} onChange={(e) => setProductName(e.target.value)} required={productNameRequired} />
                </label>
              )}
              <label>
                Kategori
                <SearchableSelect
                  options={categoryItems}
                  getId={(c) => c.id!}
                  getLabel={(c) => c.pathLabel || c.name}
                  value={categoryId}
                  onChange={(cId) => setCategoryId(cId)}
                  placeholder="Kategori ara... (örn. Istiridye)"
                />
              </label>
              {productTypeActive && (
                <label>
                  Ürün Tipi
                  {/* bkz. PROGRESS madde 123 bölüm 3 - seçenekler "Ürün Tip Listesi" tablosundan.
                   * Düzenlemede mevcut değer aktif listede yoksa (pasife alınmış) yine gösterilir. */}
                  <select value={productType} onChange={(e) => setProductType(e.target.value)}>
                    <option value="">Seçiniz</option>
                    {productTypes.map((t) => (
                      <option key={t.id} value={t.code}>
                        {t.name}
                      </option>
                    ))}
                    {productType && !productTypes.some((t) => t.code === productType) && (
                      <option value={productType}>{productType}</option>
                    )}
                  </select>
                </label>
              )}
              {id && (
                <label className="field-checkbox">
                  <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
                  Aktif
                </label>
              )}
            </div>
          </FormSectionCard>

          <FormSectionCard flat ref={barcodeCardRef} icon={Barcode} title="Barkod Yönetimi">
            <ProductBarcodeManager
              value={barcodes}
              onChange={setBarcodes}
              generationStatus={barcodeGenerationStatus}
              generationMessage={barcodeGenerationMessage}
              productId={id}
              onDuplicateCheck={(index, conflictMessage) =>
                setBarcodeConflicts((prev) => {
                  const next = { ...prev }
                  if (conflictMessage) {
                    next[index] = conflictMessage
                  } else {
                    delete next[index]
                  }
                  return next
                })
              }
            />
          </FormSectionCard>

          {/* bkz. UI/UX Yeniden Tasarım Paketi madde 11 - Ürün çoklu resim. Yeni üründe (henüz
              productId yok) resimler istemci-içi bekletilir, Kaydet'te ürünle birlikte yüklenir. */}
          <FormSectionCard flat icon={ImageIcon} title="Ürün Resimleri">
            {id ? (
              <ProductImageGallery productId={id} />
            ) : (
              <ProductImageGallery pending={pendingImages} onPendingChange={setPendingImages} />
            )}
          </FormSectionCard>

          {/* bkz. Faz S / S1a - vitrin: özellikler, varyant grubu, ilişkili ürünler (ürün kaydedildikten sonra) */}
          {id && (
            <FormSectionCard flat icon={Boxes} title="Özellikler ve İlişkili Ürünler">
              <ProductCommercePanel productId={id} />
            </FormSectionCard>
          )}

          {!isService && (
            <FormSectionCard flat icon={Boxes} title="Stok / Depo Bilgileri">
              <div className="form-grid-flow">
                {criticalStockLevelActive && (
                  <label>
                    Kritik Stok Seviyesi
                    <input type="number" value={criticalStockLevel} onChange={(e) => setCriticalStockLevel(e.target.value)} />
                  </label>
                )}
                <label>
                  Maksimum Stok Seviyesi
                  <input type="number" value={maxStockLevel} onChange={(e) => setMaxStockLevel(e.target.value)} />
                </label>
                <label>
                  Varsayılan Depo
                  <LookupField
                    options={warehouses}
                    getId={(w) => w.id!}
                    columns={warehouseLookupColumns}
                    getDisplayLabel={warehouseDisplayLabel}
                    searchText={warehouseSearchText}
                    value={defaultWarehouseId ? Number(defaultWarehouseId) : ''}
                    onChange={(id) => setDefaultWarehouseId(String(id))}
                    placeholder="Depo ara..."
                  />
                </label>
                <label>
                  Fiili Stok
                  <input value={currentStock} disabled title="Stok yalnız Satın Alma İrsaliyesi/Faturası veya Stok Açılış Fişi ile artar/azalir" />
                </label>
                <label>
                  Taahhüt Edilen Stok
                  <input value={qtyReserved} disabled title="Onaylı satış siparişleri nedeniyle rezerve edilen miktar (sistemce hesaplanır)" />
                </label>
                <label>
                  Kullanılabilir Stok
                  <input value={currentStock - qtyReserved} disabled title="Fiili Stok - Taahhüt Edilen" />
                </label>
                <label>
                  Beklenen Tedarik
                  <input value={qtyOnWay} disabled title="Onaylı satın alma siparişleri nedeniyle gelmesi beklenen miktar (sistemce hesaplanır)" />
                </label>
                {shelfActive && (
                  <label>
                    Raf/Lokasyon Kodu{shelfRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                    <input value={shelfLocationCode} onChange={(e) => setShelfLocationCode(e.target.value)} required={shelfRequired} />
                  </label>
                )}
                <label>
                  Seri / Lot / SKT Takibi
                  <select value={trackingType} onChange={(e) => setTrackingType(e.target.value)}>
                    <option value="NONE">Takip Yok</option>
                    <option value="SERIAL">Seri No Takibi</option>
                    <option value="LOT">Lot / Parti Takibi</option>
                    <option value="LOT_EXPIRY">Lot + Son Kullanma Tarihi (FEFO)</option>
                  </select>
                  <small style={{ color: 'var(--color-text-muted)' }}>
                    Kontrol Paneli'nde "Seri/Lot Takibi Aktif" kapalıysa sunucu bu alanı "Takip Yok"a çeker.
                  </small>
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={isCatchWeight} onChange={(e) => setIsCatchWeight(e.target.checked)} />
                  Değişken Tartılı Ürün (Catch-Weight)
                </label>
                {isCatchWeight && (
                  <>
                    <label>
                      Nominal Ağırlık ({unitLabel(unit)})
                      <input
                        type="number"
                        step="0.001"
                        value={nominalWeight}
                        onChange={(e) => setNominalWeight(e.target.value)}
                        title="Bir adet ürünün beklenen ortalama ağırlığı"
                      />
                    </label>
                    <label>
                      Ağırlık Toleransı (%)
                      <input
                        type="number"
                        step="0.01"
                        value={weightTolerancePct}
                        onChange={(e) => setWeightTolerancePct(e.target.value)}
                        title="Fiili tartımın nominal ağırlıktan sapabileceği azami yüzde"
                      />
                    </label>
                  </>
                )}
              </div>
            </FormSectionCard>
          )}

          <FormSectionCard flat icon={DollarSign} title="Fiyatlandırma">
            <div className="form-grid-flow">
              <label className="field-checkbox">
                <input type="checkbox" checked={vatIncludedEntry} onChange={(e) => setVatIncludedEntry(e.target.checked)} />
                Fiyatları KDV Dahil Gir
              </label>
              {purchasePriceActive && (
                <label>
                  Alış Fiyatı {vatIncludedEntry ? '(KDV Dahil)' : '(KDV Hariç)'}
                  <input type="number" value={purchasePrice} onChange={(e) => setPurchasePrice(e.target.value)} />
                </label>
              )}
              {salesPriceActive && (
                <label>
                  Satış Fiyatı {vatIncludedEntry ? '(KDV Dahil)' : '(KDV Hariç)'}
                  <input type="number" value={salesPrice} onChange={(e) => setSalesPrice(e.target.value)} />
                </label>
              )}
              {purchaseVatRateActive && (
                <label>
                  Alış KDV %
                  <select value={purchaseVatRate} onChange={(e) => setPurchaseVatRate(e.target.value)}>
                    {withPreservedValue(vatRateItems, purchaseVatRate).map((it) => (
                      <option key={masterDataValue(it)} value={masterDataValue(it)}>
                        {it.name}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              {salesVatRateActive && (
                <label>
                  Satış KDV %
                  <select value={salesVatRate} onChange={(e) => setSalesVatRate(e.target.value)}>
                    {withPreservedValue(vatRateItems, salesVatRate).map((it) => (
                      <option key={masterDataValue(it)} value={masterDataValue(it)}>
                        {it.name}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              <label>
                Varsayılan İskonto Oranı (%)
                <input
                  type="number"
                  min={0}
                  max={100}
                  step="0.01"
                  value={defaultDiscountRate}
                  onChange={(e) => setDefaultDiscountRate(e.target.value)}
                />
                <span className="form-hint">Fatura kalemine bu ürün seçildiğinde iskonto oranı otomatik doldurulur.</span>
              </label>
              {/* bkz. PROGRESS madde 131 (test.md GAP-01 / LOGIC-02) - fiyat motoru min fiyat / marj kontrolu. */}
              <label>
                Minimum Satış Fiyatı (KDV Hariç)
                <input type="number" min={0} step="0.01" value={minimumSalePrice}
                  onChange={(e) => setMinimumSalePrice(e.target.value)} placeholder="Sınır yok" />
              </label>
              <label>
                Minimum Alış Fiyatı (KDV Hariç)
                <input type="number" min={0} step="0.01" value={minimumPurchasePrice}
                  onChange={(e) => setMinimumPurchasePrice(e.target.value)} placeholder="Sınır yok" />
              </label>
              <label>
                Minimum Kar Marji (%)
                <input type="number" min={0} max={100} step="0.01" value={minimumMarginPercent}
                  onChange={(e) => setMinimumMarginPercent(e.target.value)} placeholder="Sınır yok" />
              </label>
              <label>
                Para Birimi
                <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
                  {withPreservedValue(currencyItems, currency).map((it) => (
                    <option key={masterDataValue(it)} value={masterDataValue(it)}>
                      {it.name}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          </FormSectionCard>

          {!isService && (
            <FormSectionCard flat icon={DollarSign} title="Özel Vergiler (ÖTV / ÖİV)">
              <div className="form-grid-flow">
                <label className="field-checkbox">
                  <input type="checkbox" checked={isSpecialTaxLiable} onChange={(e) => setIsSpecialTaxLiable(e.target.checked)} />
                  ÖTV / ÖİV'ye Tabi Ürün
                </label>
                {isSpecialTaxLiable && (
                  <>
                    <label>
                      Özel Vergi Tanımı
                      <select
                        value={specialTaxDefinitions.find((d) => d.code === specialTaxCode)?.id ?? ''}
                        onChange={(e) => {
                          const def = specialTaxDefinitions.find((d) => d.id === Number(e.target.value))
                          if (!def) return
                          // bkz. madde 12 - seçim yapılınca tanımın nispi oranı/maktu tutarı/GİB kodu
                          // ürünün KENDİ alanlarına KOPYALANIR (snapshot - canlı FK değil, bkz. sınıf
                          // yorumu: ileride tanım düzeltilirse geçmiş faturalar geriye dönük değişmesin).
                          setSpecialTaxCode(def.code)
                          setSpecialTaxRate(String(def.ratePercent ?? 0))
                          setSpecialTaxFixedAmount(String(def.fixedAmount ?? 0))
                        }}
                      >
                        <option value="">Seçiniz...</option>
                        {specialTaxDefinitions.map((d) => (
                          <option key={d.id} value={d.id}>
                            {d.code} - {d.name}
                          </option>
                        ))}
                      </select>
                      <span className="form-hint">
                        Listede yoksa Muhasebe &gt; Tanımlamalar &gt; Özel Vergi Listesi&apos;nden ekleyin.
                      </span>
                    </label>
                    {specialTaxCode && (
                      <div className="form-hint" style={{ alignSelf: 'end', paddingBottom: '0.5rem' }}>
                        Nispi Oran: <strong>%{specialTaxRate || 0}</strong> · Maktu Tutar: <strong>{specialTaxFixedAmount || 0}</strong>
                        <br />
                        ÖTV, KDV matrahına dahil edilir: KDV = (net + ÖTV) × oran. Oranı/tutarı değiştirmek için
                        Muhasebe &gt; Tanımlamalar &gt; Özel Vergi Listesi&apos;ndeki tanımı düzenleyin.
                      </div>
                    )}
                  </>
                )}
              </div>
            </FormSectionCard>
          )}

          {!isService && (
            <FormSectionCard flat icon={Ruler} title="Lojistik / Ölçü / Tedarik">
              <div className="form-grid-flow">
                <label>Brüt Ağırlık (kg)<input type="number" step="0.001" value={logi.grossWeightKg} onChange={(e) => setLogi({ ...logi, grossWeightKg: e.target.value })} /></label>
                <label>Net Ağırlık (kg)<input type="number" step="0.001" value={logi.netWeightKg} onChange={(e) => setLogi({ ...logi, netWeightKg: e.target.value })} /></label>
                <label>Hacim (m³)<input type="number" step="0.0001" value={logi.volumeM3} onChange={(e) => setLogi({ ...logi, volumeM3: e.target.value })} /></label>
                <label>En (cm)<input type="number" step="0.01" value={logi.widthCm} onChange={(e) => setLogi({ ...logi, widthCm: e.target.value })} /></label>
                <label>Boy (cm)<input type="number" step="0.01" value={logi.heightCm} onChange={(e) => setLogi({ ...logi, heightCm: e.target.value })} /></label>
                <label>Yükseklik (cm)<input type="number" step="0.01" value={logi.depthCm} onChange={(e) => setLogi({ ...logi, depthCm: e.target.value })} /></label>
                <label>Tedarik Süresi (gün)<input type="number" value={logi.leadTimeDays} onChange={(e) => setLogi({ ...logi, leadTimeDays: e.target.value })} /></label>
                <label>Min. Sipariş Miktarı<input type="number" step="0.001" value={logi.minOrderQty} onChange={(e) => setLogi({ ...logi, minOrderQty: e.target.value })} /></label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={isConsignmentTracked} onChange={(e) => setIsConsignmentTracked(e.target.checked)} /> Konsinye Takipli
                </label>
                <label className="field-checkbox">
                  <input type="checkbox" checked={isKit} onChange={(e) => setIsKit(e.target.checked)} /> Set / Paket Ürün (satışta bileşenler stoktan düşer)
                </label>
              </div>
            </FormSectionCard>
          )}

          <FormSectionCard flat icon={Ruler} title="Birimler">
            <div className="form-grid-flow">
              {unitActive && (
                <label>
                  Ana Birim
                  {/* bkz. UI/UX Yeniden Tasarım Paketi madde 2 ek düzeltme - serbest metin/ayrı
                      admin-yapılandırılabilir liste yerine "Birim Tanımlama" (Stok > Tanımlamalar)
                      katalogundan seçim, İkincil Birim ile AYNI kaynak. */}
                  <select value={unit} required onChange={(e) => setUnit(e.target.value)}>
                    <option value="">Seçiniz...</option>
                    {units.map((u) => (
                      <option key={u.id} value={u.code}>
                        {u.name}{u.symbol ? ` (${u.symbol})` : ''}
                      </option>
                    ))}
                    {unit && !units.some((u) => u.code === unit) && <option value={unit}>{unit} (kataloğda yok)</option>}
                  </select>
                </label>
              )}
              <label>
                İkincil Birim
                {/* bkz. UI/UX Yeniden Tasarım Paketi madde 2 - serbest metin/sabit liste yerine
                    "Birim Tanımlama" (Stok > Tanımlamalar) katalogundan seçim. */}
                <select value={secondaryUnit} onChange={(e) => setSecondaryUnit(e.target.value)}>
                  <option value="">(secilmedi)</option>
                  {units.map((u) => (
                    <option key={u.id} value={u.code}>
                      {u.name}{u.symbol ? ` (${u.symbol})` : ''}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                İkincil Birim Çarpanı{secondaryUnit && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <input
                  type="number"
                  min={0}
                  step="0.0001"
                  value={secondaryUnitMultiplier}
                  onChange={(e) => setSecondaryUnitMultiplier(e.target.value)}
                  required={!!secondaryUnit}
                  placeholder="örn. 1 KOLI = 12 ADET için 12"
                  title={`1 ${secondaryUnit ? unitLabel(secondaryUnit) : 'Ikincil Birim'} = kac Ana Birim (${unitLabel(unit)})?`}
                />
              </label>
            </div>

            {/* bkz. PROGRESS madde 133 FAZ B ([TC-BIRIM-001/036]) - cok seviyeli birim tablosu.
                Ana birim ({unitLabel(unit)}) otomatik eklenir; alt birimler ana birim cinsinden katsayiyla girilir
                (orn. KOLI = 12, PALET = 480). */}
            <h4 style={{ marginTop: 'var(--space-4)', marginBottom: 'var(--space-2)' }}>
              Alternatif Birimler (Ana Birim: {unit ? unitLabel(unit) : "-"})
            </h4>
            <div className="report-table-scroll">
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Birim Kodu</th>
                    <th style={{ textAlign: 'right' }}>1 birim = kac {unit ? unitLabel(unit) : "ana"}</th>
                    <th style={{ textAlign: 'center' }}>Stok Birimi</th>
                    <th style={{ textAlign: 'center' }}>Varsayılan Satış</th>
                    <th style={{ textAlign: 'center' }}>Alış Birimi</th>
                    <th>Barkod</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {altUnits.length === 0 && (
                    <tr>
                      <td colSpan={7} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                        Alternatif birim yok. "+ Birim Ekle" ile KOLI / PALET / TON vb. tanımlayın.
                      </td>
                    </tr>
                  )}
                  {altUnits.map((u, i) => {
                    const upd = (patch: Partial<AltUnit>) => setAltUnits((prev) => prev.map((x, j) => (j === i ? { ...x, ...patch } : x)))
                    return (
                      <tr key={i}>
                        <td>
                          {/* bkz. UI/UX Yeniden Tasarım Paketi madde 2 - serbest metin yerine
                              "Birim Tanımlama" katalogundan seçim; mevcut kayıtta katalogda
                              olmayan (ör. pasife alınmış) bir kod varsa kaybolmasın diye alt seçenek olarak eklenir. */}
                          <select
                            value={u.unitCode}
                            onChange={(e) => upd({ unitCode: e.target.value })}
                            style={{ width: '110px' }}
                          >
                            <option value="">Seçiniz...</option>
                            {units.map((opt) => (
                              <option key={opt.id} value={opt.code}>
                                {opt.name}{opt.symbol ? ` (${opt.symbol})` : ''}
                              </option>
                            ))}
                            {u.unitCode && !units.some((opt) => opt.code === u.unitCode) && (
                              <option value={u.unitCode}>{u.unitCode} (kataloğda yok)</option>
                            )}
                          </select>
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <input type="number" min={0} step="0.0001" value={u.baseMultiplier}
                            onChange={(e) => upd({ baseMultiplier: e.target.value })} style={{ width: '90px', textAlign: 'right' }} />
                        </td>
                        <td style={{ textAlign: 'center' }}>
                          <input type="checkbox" checked={u.isStockUnit} onChange={(e) => upd({ isStockUnit: e.target.checked })} />
                        </td>
                        <td style={{ textAlign: 'center' }}>
                          <input type="checkbox" checked={u.isDefaultSalesUnit} onChange={(e) => upd({ isDefaultSalesUnit: e.target.checked })} />
                        </td>
                        <td style={{ textAlign: 'center' }}>
                          <input type="checkbox" checked={u.isPurchaseUnit} onChange={(e) => upd({ isPurchaseUnit: e.target.checked })} />
                        </td>
                        <td>
                          <input value={u.barcode} onChange={(e) => upd({ barcode: e.target.value })} style={{ width: '130px' }} />
                        </td>
                        <td>
                          <button type="button" className="btn btn-danger btn-sm" onClick={() => setAltUnits((prev) => prev.filter((_, j) => j !== i))}>
                            Sil
                          </button>
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
            <button
              type="button"
              className="btn btn-secondary"
              style={{ marginTop: 'var(--space-2)' }}
              onClick={() =>
                setAltUnits((prev) => [
                  ...prev,
                  { unitCode: '', baseMultiplier: '1', isStockUnit: false, isDefaultSalesUnit: false, isPurchaseUnit: false, barcode: '' },
                ])
              }
            >
              + Birim Ekle
            </button>
          </FormSectionCard>

          <FormSectionCard
            flat
            icon={Link2}
            title="Muhasebe Hesap Bağlantısı"
            helpKey="product.accounts"
          >
            <div className="form-grid-flow">
              <label className="form-col-span-2">
                Stok Hesabı (153 Ticari Mallar)
                <AccountOrTokenPicker
                  accounts={chartOfAccounts}
                  tokens={[]}
                  value={stockAccountCode}
                  onChange={setStockAccountCode}
                  placeholder="Hesap planından bir hesap seçin..."
                />
              </label>
              <label className="form-col-span-2">
                Satış Geliri Hesabı (600)
                <AccountOrTokenPicker
                  accounts={chartOfAccounts}
                  tokens={[]}
                  value={salesAccountCode}
                  onChange={setSalesAccountCode}
                  placeholder="Hesap planından bir hesap seçin..."
                />
              </label>
              <label className="form-col-span-2">
                Satılan Malın Maliyeti Hesabı (621 STMM)
                <AccountOrTokenPicker
                  accounts={chartOfAccounts}
                  tokens={[]}
                  value={cogsAccountCode}
                  onChange={setCogsAccountCode}
                  placeholder="Hesap planından bir hesap seçin..."
                />
              </label>
            </div>
          </FormSectionCard>
        </div>
      </form>
    </div>
  )
}
