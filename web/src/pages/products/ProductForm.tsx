import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'

/** bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). */
export function ProductForm({ id, onSaved }: { id?: number; onSaved: () => void }) {
  const [productName, setProductName] = useState('')
  const [productType, setProductType] = useState('TICARI_MAL')
  const [unit, setUnit] = useState('ADET')
  const [purchasePrice, setPurchasePrice] = useState('0')
  const [salesPrice, setSalesPrice] = useState('0')
  const [purchaseVatRate, setPurchaseVatRate] = useState('20')
  const [salesVatRate, setSalesVatRate] = useState('20')
  const [criticalStockLevel, setCriticalStockLevel] = useState('0')
  const [isActive, setIsActive] = useState(true)
  const [error, setError] = useState<string | null>(null)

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
        setIsActive(p.isActive ?? true)
      })
    }
  }, [id])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    const payload = {
      productName,
      productType,
      unit,
      purchasePrice: Number(purchasePrice),
      salesPrice: Number(salesPrice),
      purchaseVatRate: Number(purchaseVatRate),
      salesVatRate: Number(salesVatRate),
      criticalStockLevel: Number(criticalStockLevel),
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

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {error && <p className="form-error">{error}</p>}
      <label>
        Urun Adi
        <input value={productName} onChange={(e) => setProductName(e.target.value)} required />
      </label>
      <label>
        Urun Tipi
        <select value={productType} onChange={(e) => setProductType(e.target.value)}>
          <option value="TICARI_MAL">Ticari Mal</option>
          <option value="HAMMADDE">Hammadde</option>
          <option value="YARI_MAMUL">Yari Mamul</option>
          <option value="HIZMET">Hizmet</option>
        </select>
      </label>
      <label>
        Birim
        <input value={unit} onChange={(e) => setUnit(e.target.value)} />
      </label>
      <label>
        Alis Fiyati
        <input type="number" value={purchasePrice} onChange={(e) => setPurchasePrice(e.target.value)} />
      </label>
      <label>
        Satis Fiyati
        <input type="number" value={salesPrice} onChange={(e) => setSalesPrice(e.target.value)} />
      </label>
      <label>
        Alis KDV %
        <input type="number" value={purchaseVatRate} onChange={(e) => setPurchaseVatRate(e.target.value)} />
      </label>
      <label>
        Satis KDV %
        <input type="number" value={salesVatRate} onChange={(e) => setSalesVatRate(e.target.value)} />
      </label>
      <label>
        Kritik Stok Seviyesi
        <input type="number" value={criticalStockLevel} onChange={(e) => setCriticalStockLevel(e.target.value)} />
      </label>
      {id && (
        <label style={{ flexDirection: 'row', alignItems: 'center', gap: '0.5rem' }}>
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      )}
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
