import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { Tabs } from '../../components/Tabs'
import type { Product } from '../../api/types'
import { getFieldConstraints, isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'

const SCREEN_KEY = 'inventory.products.form'

/** bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). bkz. serp-spec.md SS0.1/SS1/SS4/SS13 -
 * tum alanlarin gorunurlugu/zorunlulugu field_definitions'tan (Kurulum > Alan Ayarlari) okunur.
 * bkz. PROGRESS.md madde 34 - Sekmeli (Genel/Stok/Fiyatlandirma/Birimler) ve 2'li Grid
 * yerlesimli tanimlama formu standardina gecirildi; Birim ve KDV Oranlari artik serbest
 * metin/sayi degil, Kurulum'daki dropdown_options'tan beslenen standart secim listeleri
 * (bkz. V15 migration - field_type DROPDOWN). */
export function ProductForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [productName, setProductName] = useState('')
  const [productType, setProductType] = useState('TICARI_MAL')
  const [unit, setUnit] = useState('ADET')
  const [purchasePrice, setPurchasePrice] = useState('0')
  const [salesPrice, setSalesPrice] = useState('0')
  const [purchaseVatRate, setPurchaseVatRate] = useState('20')
  const [salesVatRate, setSalesVatRate] = useState('20')
  const [criticalStockLevel, setCriticalStockLevel] = useState('0')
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
  const purchaseVatRateConstraints = getFieldConstraints(fields, 'purchase_vat_rate')
  const salesVatRateActive = isFieldActive(fields, 'sales_vat_rate')
  const salesVatRateConstraints = getFieldConstraints(fields, 'sales_vat_rate')
  const criticalStockLevelActive = isFieldActive(fields, 'critical_stock_level')
  const shelfActive = isFieldActive(fields, 'raf_lokasyon_kodu')
  const shelfRequired = isFieldRequired(fields, 'raf_lokasyon_kodu')

  useEffect(() => {
    if (id) {
      apiClient.get<Product>(`/api/inventory/products/${id}`).then((res) => {
        const p = res.data
        setProductName(p.productName)
        setProductType(p.productType ?? 'TICARI_MAL')
        setUnit(p.unit ?? 'ADET')
        setPurchasePrice(String(p.purchasePrice ?? 0))
        setSalesPrice(String(p.salesPrice ?? 0))
        setPurchaseVatRate(String(p.purchaseVatRate ?? 20))
        setSalesVatRate(String(p.salesVatRate ?? 20))
        setCriticalStockLevel(String(p.criticalStockLevel ?? 0))
        setShelfLocationCode(p.shelfLocationCode ?? '')
        setIsActive(p.isActive ?? true)
      })
    }
  }, [id])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    const payload = {
      productName: productNameActive ? productName : undefined,
      productType: productTypeActive ? productType : undefined,
      unit: unitActive ? unit : undefined,
      purchasePrice: purchasePriceActive ? Number(purchasePrice) : undefined,
      salesPrice: salesPriceActive ? Number(salesPrice) : undefined,
      purchaseVatRate: purchaseVatRateActive ? Number(purchaseVatRate) : undefined,
      salesVatRate: salesVatRateActive ? Number(salesVatRate) : undefined,
      criticalStockLevel: criticalStockLevelActive ? Number(criticalStockLevel) : undefined,
      shelfLocationCode: shelfActive ? shelfLocationCode || undefined : undefined,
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
      {productNameActive && (
        <label className="form-col-span-2">
          Urun Adi{productNameRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
          <input value={productName} onChange={(e) => setProductName(e.target.value)} required={productNameRequired} />
        </label>
      )}
      {productTypeActive && (
        <label>
          Urun Tipi
          <select value={productType} onChange={(e) => setProductType(e.target.value)}>
            <option value="TICARI_MAL">Ticari Mal</option>
            <option value="HAMMADDE">Hammadde</option>
            <option value="YARI_MAMUL">Yari Mamul</option>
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
      {purchasePriceActive && (
        <label>
          Alis Fiyati
          <input type="number" value={purchasePrice} onChange={(e) => setPurchasePrice(e.target.value)} />
        </label>
      )}
      {salesPriceActive && (
        <label>
          Satis Fiyati
          <input type="number" value={salesPrice} onChange={(e) => setSalesPrice(e.target.value)} />
        </label>
      )}
      {purchaseVatRateActive &&
        (purchaseVatRateConstraints.dropdownOptions ? (
          <label>
            Alis KDV %
            <select value={purchaseVatRate} onChange={(e) => setPurchaseVatRate(e.target.value)}>
              {purchaseVatRateConstraints.dropdownOptions.map((o) => (
                <option key={o} value={o}>
                  %{o}
                </option>
              ))}
            </select>
          </label>
        ) : (
          <label>
            Alis KDV %
            <input type="number" value={purchaseVatRate} onChange={(e) => setPurchaseVatRate(e.target.value)} />
          </label>
        ))}
      {salesVatRateActive &&
        (salesVatRateConstraints.dropdownOptions ? (
          <label>
            Satis KDV %
            <select value={salesVatRate} onChange={(e) => setSalesVatRate(e.target.value)}>
              {salesVatRateConstraints.dropdownOptions.map((o) => (
                <option key={o} value={o}>
                  %{o}
                </option>
              ))}
            </select>
          </label>
        ) : (
          <label>
            Satis KDV %
            <input type="number" value={salesVatRate} onChange={(e) => setSalesVatRate(e.target.value)} />
          </label>
        ))}
    </div>
  )

  const unitTab = (
    <div className="form-grid-2">
      {unitActive &&
        (unitConstraints.dropdownOptions ? (
          <label>
            Birim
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
            Birim
            <input value={unit} onChange={(e) => setUnit(e.target.value)} />
          </label>
        ))}
    </div>
  )

  return (
    <form onSubmit={onSubmit}>
      {error && <p className="form-error">{error}</p>}
      <Tabs
        tabs={[
          { key: 'general', label: 'Genel', content: generalTab },
          { key: 'stock', label: 'Stok', content: stockTab },
          { key: 'pricing', label: 'Fiyatlandirma', content: pricingTab },
          { key: 'unit', label: 'Birimler', content: unitTab },
        ]}
      />
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
