import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Product, StockMovement, Warehouse } from '../../api/types'
import { Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

/** bkz. serp-spec.md SS3.4 (Stok Hareketleri) ve docs/ui-patterns.md SS3/SS4. */
export function InventoryTransactionsPage() {
  const [movements, setMovements] = useState<StockMovement[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])

  useEffect(() => {
    apiClient.get<StockMovement[]>('/api/inventory/stock-movements').then((res) => setMovements(res.data))
    apiClient.get<Product[]>('/api/inventory/products').then((res) => setProducts(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, [])

  const productName = (id: number) => products.find((p) => p.id === id)?.productName ?? `#${id}`
  const warehouseName = (id?: number) => warehouses.find((w) => w.id === id)?.warehouseName ?? '-'

  const columns: ColumnDef<StockMovement>[] = [
    {
      key: 'movementDate',
      header: 'Tarih',
      accessor: (m) => m.movementDate?.replace('T', ' ').slice(0, 19) ?? '',
      filterType: 'text',
    },
    { key: 'movementType', header: 'Islem Tipi', accessor: (m) => m.movementType, filterType: 'text' },
    { key: 'product', header: 'Urun', accessor: (m) => productName(m.productId), filterType: 'text' },
    { key: 'warehouse', header: 'Depo', accessor: (m) => warehouseName(m.warehouseId), filterType: 'text' },
    { key: 'quantityIn', header: 'Giris', accessor: (m) => m.quantityIn ?? 0, filterType: 'numberRange' },
    { key: 'quantityOut', header: 'Cikis', accessor: (m) => m.quantityOut ?? 0, filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Islemler', 'Stok Hareketleri']}
        title="Stok Hareketleri"
        badge={{ icon: Repeat, text: `Toplam: ${movements.length} Hareket` }}
      />
      <DataTable rows={movements} columns={columns} getRowId={(m) => m.id!} searchPlaceholder="Hareket ara..." />
    </div>
  )
}
