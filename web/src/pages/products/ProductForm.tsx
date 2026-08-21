import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { Tabs } from '../../components/Tabs'
import type { Product, Warehouse } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { masterDataValue, useMasterData, withPreservedValue } from '../../hooks/useMasterData'
import { useCategories } from '../../hooks/useCategories'
import { SearchableSelect } from '../../components/SearchableSelect'

const SCREEN_KEY = 'inventory.products.form'

/** bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). bkz. serp-spec.md SS0.1/SS1/SS4/SS13 -
 * tum alanlarin gorunurlugu/zorunlulugu field_definitions'tan (Kurulum > Alan Ayarlari) okunur.
 * bkz. PROGRESS.md madde 40 - GÖREV bölüm 3.A: Genel/Stok/Fiyatlandirma/Birimler 4 sekmesi
 * genisletildi (Barkod, Kategori Kodu, Maks. Stok, Varsayilan Depo, Para Birimi, KDV
 * Dahil/Haric toggle, Ikincil Birim+Carpani). Urun Tipi=HIZMET secildiginde Stok sekmesi
 * tamamen gizlenir (depo zorunlulugu aranmaz - bkz. bölüm 3.A.Stok). */
export function ProductForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  // bkz. PROGRESS.md madde 38 - KDV Orani artik "Sistem Tanimlamalari" master verisinden beslenir.
  const { items: vatRateItems } = useMasterData('VAT_RATE')
  const { items: currencyItems } = useMasterData('CURRENCY')
  // bkz. GÖREV bölüm 3 (V21) - Kategori/Grup Kodu artik serbest metin degil,
  // Kategori Iliski Listesi'nden (Stok > Kurulum) gercek bir agac dugumu secimi.
  const { items: categoryItems } = useCategories()
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [stockCode, setStockCode] = useState('')
  const [productName, setProductName] = useState('')
  const [productType, setProductType] = useState('TICARI_MAL')
  const [barcode, setBarcode] = useState('')
  const [categoryId, setCategoryId] = useState<number | ''>('')
  const [unit, setUnit] = useState('ADET')
  const [purchasePrice, setPurchasePrice] = useState('0')
  const [salesPrice, setSalesPrice] = useState('0')
  const [purchaseVatRate, setPurchaseVatRate] = useState('20')
  const [salesVatRate, setSalesVatRate] = useState('20')
  const [currency, setCurrency] = useState('TRY')
  // bkz. GÖREV bölüm 3.A.Fiyatlandirma - KDV Dahil/Haric toggle: yalnizca giris kolayligi,
  // acildiginda kullanici KDV DAHIL tutar girer, kaydedilirken KDV HARIC tutara cevrilir
  // (PricingCalculator ve tum fatura hesaplamalari zaten KDV HARIC birim fiyat varsayar -
  // bu toggle ile o varsayima dokunulmadan giris kolaylastirilir).
  const [vatIncludedEntry, setVatIncludedEntry] = useState(false)
  const [criticalStockLevel, setCriticalStockLevel] = useState('0')
  const [maxStockLevel, setMaxStockLevel] = useState('')
  const [defaultWarehouseId, setDefaultWarehouseId] = useState('')
  const [secondaryUnit, setSecondaryUnit] = useState('')
  const [secondaryUnitMultiplier, setSecondaryUnitMultiplier] = useState('')
  const [shelfLocationCode, setShelfLocationCode] = useState('')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const productNameActive = isFieldActive(fields, 'product_name')
  const productNameRequired = isFieldRequired(fields, 'product_name')
  const productTypeActive = isFieldActive(fields, 'product_type')
  const unitActive = isFieldActive(fields, 'unit')
  const unitConstraints = getFieldConstraints(fields, 'unit')
  const purchasePriceActive = isFieldActive(fields, 'purchase_price')
  const salesPriceActive = isFieldActive(fields, 'sales_price')
  const purchaseVatRateActive = isFieldActive(fields, 'purchase_vat_rate')
  const salesVatRateActive = isFieldActive(fields, 'sales_vat_rate')
  const criticalStockLevelActive = isFieldActive(fields, 'critical_stock_level')
  const shelfActive = isFieldActive(fields, 'raf_lokasyon_kodu')
  const shelfRequired = isFieldRequired(fields, 'raf_lokasyon_kodu')
  const isService = productType === 'HIZMET'

  useEffect(() => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, [])

  useEffect(() => {
    if (id) {
      apiClient.get<Product>(`/api/inventory/products/${id}`).then((res) => {
        const p = res.data
        setStockCode(p.stockCode ?? '')
        setProductName(p.productName)
        setProductType(p.productType ?? 'TICARI_MAL')
        setBarcode(p.barcode ?? '')
        setCategoryId(p.categoryId ?? '')
        setUnit(p.unit ?? 'ADET')
        setPurchasePrice(String(p.purchasePrice ?? 0))
        setSalesPrice(String(p.salesPrice ?? 0))
        setPurchaseVatRate(String(p.purchaseVatRate ?? 20))
        setSalesVatRate(String(p.salesVatRate ?? 20))
        setCurrency(p.currency ?? 'TRY')
        setCriticalStockLevel(String(p.criticalStockLevel ?? 0))
        setMaxStockLevel(p.maxStockLevel != null ? String(p.maxStockLevel) : '')
        setDefaultWarehouseId(p.defaultWarehouseId != null ? String(p.defaultWarehouseId) : '')
        setSecondaryUnit(p.secondaryUnit ?? '')
        setSecondaryUnitMultiplier(p.secondaryUnitMultiplier != null ? String(p.secondaryUnitMultiplier) : '')
        setShelfLocationCode(p.shelfLocationCode ?? '')
        setIsActive(p.isActive ?? true)
      })
    }
  }, [id])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    // bkz. yorum yukarida - KDV Dahil girisi acikken kaydetmeden once KDV HARIC tutara cevrilir.
    const toExclusive = (amount: string, vatRate: string) =>
      vatIncludedEntry ? Number(amount) / (1 + Number(vatRate) / 100) : Number(amount)
    const payload = {
      stockCode: stockCode.trim() ? stockCode.trim() : undefined,
      productName: productNameActive ? productName : undefined,
      productType: productTypeActive ? productType : undefined,
      barcode: barcode.trim() || undefined,
      categoryId: categoryId || undefined,
      unit: unitActive ? unit : undefined,
      purchasePrice: purchasePriceActive ? toExclusive(purchasePrice, purchaseVatRate) : undefined,
      salesPrice: salesPriceActive ? toExclusive(salesPrice, salesVatRate) : undefined,
      purchaseVatRate: purchaseVatRateActive ? Number(purchaseVatRate) : undefined,
      salesVatRate: salesVatRateActive ? Number(salesVatRate) : undefined,
      currency,
      criticalStockLevel: !isService && criticalStockLevelActive ? Number(criticalStockLevel) : undefined,
      maxStockLevel: !isService && maxStockLevel.trim() ? Number(maxStockLevel) : undefined,
      defaultWarehouseId: !isService && defaultWarehouseId ? Number(defaultWarehouseId) : undefined,
      secondaryUnit: secondaryUnit.trim() || undefined,
      secondaryUnitMultiplier: secondaryUnitMultiplier.trim() ? Number(secondaryUnitMultiplier) : undefined,
      shelfLocationCode: !isService && shelfActive ? shelfLocationCode || undefined : undefined,
      isActive,
    }
    try {
      if (id) {
        await apiClient.put(`/api/inventory/products/${id}`, payload)
      } else {
        await apiClient.post('/api/inventory/products', payload)
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Urun kaydedilemedi')
    }
  }

  const generalTab = (
    <div className="form-grid-2">
      <label>
        Stok Kodu
        <input value={stockCode} onChange={(e) => setStockCode(e.target.value)} placeholder="Bos birakilirsa otomatik olusturulur" />
      </label>
      {productNameActive && (
        <label>
          Urun Adi{productNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={productName} onChange={(e) => setProductName(e.target.value)} required={productNameRequired} />
        </label>
      )}
      <label>
        Barkod (EAN/UPC)
        <input value={barcode} onChange={(e) => setBarcode(e.target.value)} />
      </label>
      <label>
        Kategori
        <SearchableSelect
          options={categoryItems}
          getId={(c) => c.id!}
          getLabel={(c) => c.pathLabel || c.name}
          value={categoryId}
          onChange={(id) => setCategoryId(id)}
          placeholder="Kategori ara... (orn. Istiridye)"
        />
      </label>
      {productTypeActive && (
        <label>
          Urun Tipi
          <select value={productType} onChange={(e) => setProductType(e.target.value)}>
            <option value="TICARI_MAL">Ticari Mal</option>
            <option value="HAMMADDE">Hammadde</option>
            <option value="YARI_MAMUL">Yari Mamul</option>
            <option value="MAMUL">Mamul</option>
            <option value="HIZMET">Hizmet</option>
          </select>
        </label>
      )}
      {id && (
        <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      )}
    </div>
  )

  const stockTab = (
    <div className="form-grid-2">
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
        Varsayilan Depo
        <select value={defaultWarehouseId} onChange={(e) => setDefaultWarehouseId(e.target.value)}>
          <option value="">(secilmedi)</option>
          {warehouses.map((w) => (
            <option key={w.id} value={w.id}>
              {w.warehouseName}
            </option>
          ))}
        </select>
      </label>
      <label>
        Mevcut Stok
        <input value="0" disabled title="Stok yalniz Satin Alma Irsaliyesi/Faturasi veya Stok Acilis Fisi ile artar/azalir" />
      </label>
      {shelfActive && (
        <label>
          Raf/Lokasyon Kodu{shelfRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={shelfLocationCode} onChange={(e) => setShelfLocationCode(e.target.value)} required={shelfRequired} />
        </label>
      )}
    </div>
  )

  const pricingTab = (
    <div className="form-grid-2">
      <label className="field-checkbox">
        <input type="checkbox" checked={vatIncludedEntry} onChange={(e) => setVatIncludedEntry(e.target.checked)} />
        Fiyatlari KDV Dahil Gir
      </label>
      {purchasePriceActive && (
        <label>
          Alis Fiyati {vatIncludedEntry ? '(KDV Dahil)' : '(KDV Haric)'}
          <input type="number" value={purchasePrice} onChange={(e) => setPurchasePrice(e.target.value)} />
        </label>
      )}
      {salesPriceActive && (
        <label>
          Satis Fiyati {vatIncludedEntry ? '(KDV Dahil)' : '(KDV Haric)'}
          <input type="number" value={salesPrice} onChange={(e) => setSalesPrice(e.target.value)} />
        </label>
      )}
      {purchaseVatRateActive && (
        <label>
          Alis KDV %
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
          Satis KDV %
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
  )

  const unitTab = (
    <div className="form-grid-2">
      {unitActive &&
        (unitConstraints.dropdownOptions ? (
          <label>
            Ana Birim
            <select value={unit} onChange={(e) => setUnit(e.target.value)}>
              {unitConstraints.dropdownOptions.map((o) => (
                <option key={o} value={o}>
                  {o}
                </option>
              ))}
            </select>
          </label>
        ) : (
          <label>
            Ana Birim
            <input value={unit} onChange={(e) => setUnit(e.target.value)} />
          </label>
        ))}
      <label>
        Ikincil Birim
        <input value={secondaryUnit} onChange={(e) => setSecondaryUnit(e.target.value)} placeholder="orn. KOLI" />
      </label>
      <label>
        Ikincil Birim Carpani
        <input
          type="number"
          value={secondaryUnitMultiplier}
          onChange={(e) => setSecondaryUnitMultiplier(e.target.value)}
          placeholder="orn. 1 KOLI = 12 ADET icin 12"
        />
      </label>
    </div>
  )

  const tabs = [
    { key: 'general', label: 'Genel', content: generalTab },
    ...(isService ? [] : [{ key: 'stock', label: 'Stok', content: stockTab }]),
    { key: 'pricing', label: 'Fiyatlandirma', content: pricingTab },
    { key: 'unit', label: 'Birimler', content: unitTab },
  ]

  return (
    <form onSubmit={onSubmit}>
      {error && <p className="form-error">{error}</p>}
      <Tabs tabs={tabs} />
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
