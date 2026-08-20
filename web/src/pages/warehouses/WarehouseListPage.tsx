import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'

/** bkz. serp-spec.md SS3.3 (Depo/Sanal Depo Listesi) ve docs/ui-patterns.md SS3/SS4. */
export function WarehouseListPage() {
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [warehouseName, setWarehouseName] = useState('')
  const [warehouseType, setWarehouseType] = useState<'FIXED' | 'VEHICLE'>('FIXED')
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }

  useEffect(load, [])

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/inventory/warehouses', { warehouseName, warehouseType })
      setWarehouseName('')
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Depo olusturulamadi')
    }
  }

  const columns: ColumnDef<Warehouse>[] = [
    { key: 'warehouseName', header: 'Depo Adi', accessor: (w) => w.warehouseName, filterType: 'text' },
    {
      key: 'warehouseType',
      header: 'Tip',
      accessor: (w) => w.warehouseType,
      render: (w) => (w.warehouseType === 'VEHICLE' ? 'Arac (Sanal)' : 'Sabit'),
      filterType: 'enum',
      enumOptions: ['FIXED', 'VEHICLE'],
    },
  ]

  return (
    <div>
      <h2>Depolar / Sanal Depolar</h2>
      <form className="inline-form" onSubmit={onCreate}>
        <input placeholder="Depo Adi" value={warehouseName} onChange={(e) => setWarehouseName(e.target.value)} required />
        <select value={warehouseType} onChange={(e) => setWarehouseType(e.target.value as 'FIXED' | 'VEHICLE')}>
          <option value="FIXED">Sabit</option>
          <option value="VEHICLE">Arac (Sanal)</option>
        </select>
        <button type="submit">Ekle</button>
      </form>
      {error && <p className="form-error">{error}</p>}
      <DataTable rows={warehouses} columns={columns} getRowId={(w) => w.id!} searchPlaceholder="Depo ara..." />
    </div>
  )
}
