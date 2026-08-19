import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Vehicle, Warehouse } from '../../api/types'

/** bkz. serp-spec.md SS1.9 (Arac/Rota Tanimlama). */
export function VehicleFormPage() {
  const [vehicles, setVehicles] = useState<Vehicle[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [plateNumber, setPlateNumber] = useState('')
  const [warehouseId, setWarehouseId] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<Vehicle[]>('/api/sales/vehicles').then((res) => setVehicles(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/sales/vehicles', {
        plateNumber,
        warehouseId: warehouseId ? Number(warehouseId) : undefined,
        isActive: true,
      })
      setPlateNumber('')
      setWarehouseId('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Arac olusturulamadi')
    }
  }

  const warehouseName = (id?: number) => warehouses.find((w) => w.id === id)?.warehouseName ?? '-'

  return (
    <div>
      <h2>Araclar / Rotalar</h2>
      <p className="form-error">
        {warehouses.filter((w) => w.warehouseType === 'VEHICLE').length === 0 &&
          'Not: once Depolar sayfasindan "Arac (Sanal)" tipinde bir depo olusturun.'}
      </p>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Plaka" value={plateNumber} onChange={(e) => setPlateNumber(e.target.value)} required />
        <select value={warehouseId} onChange={(e) => setWarehouseId(e.target.value)} required>
          <option value="">Sanal Depo Seciniz</option>
          {warehouses
            .filter((w) => w.warehouseType === 'VEHICLE')
            .map((w) => (
              <option key={w.id} value={w.id}>
                {w.warehouseName}
              </option>
            ))}
        </select>
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Plaka</th>
            <th>Sanal Depo</th>
            <th>Aktif</th>
          </tr>
        </thead>
        <tbody>
          {vehicles.map((v) => (
            <tr key={v.id}>
              <td>{v.plateNumber}</td>
              <td>{warehouseName(v.warehouseId)}</td>
              <td>{v.isActive ? 'Evet' : 'Hayir'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
