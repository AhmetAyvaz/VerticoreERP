import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Product, Vehicle, Warehouse } from '../../api/types'
import { todayLocalDate } from '../../utils/date'

interface LoadingLine {
  productId: string
  quantity: string
}

/** bkz. serp-spec.md SS1.10 (Arac Stok Yukleme). */
export function VehicleLoadingFormPage() {
  const [vehicles, setVehicles] = useState<Vehicle[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [vehicleId, setVehicleId] = useState('')
  const [sourceWarehouseId, setSourceWarehouseId] = useState('')
  const [loadDate, setLoadDate] = useState(() => todayLocalDate())
  const [lines, setLines] = useState<LoadingLine[]>([{ productId: '', quantity: '1' }])
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  useEffect(() => {
    apiClient.get<Vehicle[]>('/api/sales/vehicles').then((res) => setVehicles(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
  }, [])

  const updateLine = (index: number, patch: Partial<LoadingLine>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }
  const addLine = () => setLines((prev) => [...prev, { productId: '', quantity: '1' }])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    setSuccess(false)
    try {
      await apiClient.post('/api/sales/vehicle-loading', {
        vehicleId: Number(vehicleId),
        sourceWarehouseId: Number(sourceWarehouseId),
        loadDate,
        items: lines.filter((l) => l.productId).map((l) => ({ productId: Number(l.productId), quantity: Number(l.quantity) })),
      })
      setSuccess(true)
      setLines([{ productId: '', quantity: '1' }])
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Arac yuklemesi kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>Arac Stok Yukleme</h2>
      {error && <p className="form-error">{error}</p>}
      {success && <p className="saved-hint">Yukleme kaydedildi</p>}
      <form onSubmit={onSubmit}>
        <div className="invoice-form-header">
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
            Kaynak Depo
            <select value={sourceWarehouseId} onChange={(e) => setSourceWarehouseId(e.target.value)} required>
              <option value="">Seciniz</option>
              {warehouses
                .filter((w) => w.warehouseType !== 'VEHICLE')
                .map((w) => (
                  <option key={w.id} value={w.id}>
                    {w.warehouseName}
                  </option>
                ))}
            </select>
          </label>
          <label>
            Tarih
            <input type="date" value={loadDate} onChange={(e) => setLoadDate(e.target.value)} required />
          </label>
        </div>
        <table className="items-table">
          <thead>
            <tr>
              <th>Urun</th>
              <th>Miktar</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {lines.map((line, index) => (
              <tr key={index}>
                <td>
                  <select value={line.productId} onChange={(e) => updateLine(index, { productId: e.target.value })}>
                    <option value="">Urun seciniz</option>
                    {products.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.productName}
                      </option>
                    ))}
                  </select>
                </td>
                <td>
                  <input type="number" value={line.quantity} onChange={(e) => updateLine(index, { quantity: e.target.value })} />
                </td>
                <td>
                  <button type="button" onClick={() => removeLine(index)}>
                    Sil
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <button type="button" onClick={addLine}>
          + Kalem Ekle
        </button>
        <p>
          <button type="submit">Yuklemeyi Kaydet</button>
        </p>
      </form>
    </div>
  )
}
