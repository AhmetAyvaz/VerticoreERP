import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product, Vehicle } from '../../api/types'
import { todayLocalDate } from '../../utils/date'

/** bkz. serp-spec.md SS1.12 (Gun Sonu Arac Mutabakati). */
export function VehicleReconciliationPage() {
  const [vehicles, setVehicles] = useState<Vehicle[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [vehicleId, setVehicleId] = useState('')
  const [productId, setProductId] = useState('')
  const [reconciliationDate, setReconciliationDate] = useState(() => todayLocalDate())
  const [loadedQuantity, setLoadedQuantity] = useState('0')
  const [soldQuantity, setSoldQuantity] = useState('0')
  const [returnedQuantity, setReturnedQuantity] = useState('0')
  const [result, setResult] = useState<any>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    apiClient.get<Vehicle[]>('/api/sales/vehicles').then((res) => setVehicles(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setResult(null)
    try {
      const res = await apiClient.post('/api/sales/vehicle-reconciliation', {
        vehicleId: Number(vehicleId),
        productId: Number(productId),
        reconciliationDate,
        loadedQuantity: Number(loadedQuantity),
        soldQuantity: Number(soldQuantity),
        returnedQuantity: Number(returnedQuantity),
      })
      setResult(res.data)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Mutabakat kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>Gun Sonu Arac Mutabakati</h2>
      {error && <p className="form-error">{error}</p>}
      <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column', maxWidth: 420 }}>
        <label>
          Arac
          <select value={vehicleId} onChange={(e) => setVehicleId(e.target.value)} required>
            <option value="">Seciniz</option>
            {vehicles.map((v) => (
              <option key={v.id} value={v.id}>
                {v.plateNumber}
              </option>
            ))}
          </select>
        </label>
        <label>
          Urun
          <select value={productId} onChange={(e) => setProductId(e.target.value)} required>
            <option value="">Seciniz</option>
            {products.map((p) => (
              <option key={p.id} value={p.id}>
                {p.productName}
              </option>
            ))}
          </select>
        </label>
        <label>
          Tarih
          <input type="date" value={reconciliationDate} onChange={(e) => setReconciliationDate(e.target.value)} required />
        </label>
        <label>
          Yuklenen Miktar
          <input type="number" value={loadedQuantity} onChange={(e) => setLoadedQuantity(e.target.value)} />
        </label>
        <label>
          Satilan Miktar
          <input type="number" value={soldQuantity} onChange={(e) => setSoldQuantity(e.target.value)} />
        </label>
        <label>
          Iade Edilen Miktar
          <input type="number" value={returnedQuantity} onChange={(e) => setReturnedQuantity(e.target.value)} />
        </label>
        <button type="submit">Mutabakati Calistir</button>
      </form>
      {result && (
        <div style={{ marginTop: '1rem' }}>
          <p>
            Durum: <strong>{result.status}</strong>
          </p>
          <p>Fark (discrepancy): {result.discrepancyQuantity}</p>
          {result.status === 'DISCREPANCY_CORRECTED' && (
            <p className="saved-hint">Fark tespit edildi, stok otomatik duzeltme hareketiyle giderildi.</p>
          )}
        </div>
      )}
    </div>
  )
}
