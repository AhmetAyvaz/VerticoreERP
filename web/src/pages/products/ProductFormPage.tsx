import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product } from '../../api/types'

/** bkz. serp-spec.md SS3.1 (Urun Karti Tanimlama). */
export function ProductFormPage() {
  const [params] = useSearchParams()
  const id = params.get('id')
  const navigate = useNavigate()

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
  const [saved, setSaved] = useState(false)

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
    setSaved(false)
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
        const res = await apiClient.post<Product>('/api/inventory/products', payload)
        navigate(`/inventory/products/form?id=${res.data.id}`, { replace: true })
      }
      setSaved(true)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Urun kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>{id ? 'Urun Duzenle' : 'Yeni Urun'}</h2>
      {error && <p className="form-error">{error}</p>}
      {saved && <p className="saved-hint">Kaydedildi</p>}
      <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column', maxWidth: 420 }}>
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
        <button type="submit">Kaydet</button>
      </form>
    </div>
  )
}
