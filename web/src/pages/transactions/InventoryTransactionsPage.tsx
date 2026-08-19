import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { Product, StockMovement, Warehouse } from '../../api/types'

/** bkz. serp-spec.md SS3.4 (Stok Hareketleri). */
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

  return (
    <div>
      <h2>Stok Hareketleri</h2>
      <table>
        <thead>
          <tr>
            <th>Tarih</th>
            <th>Islem Tipi</th>
            <th>Urun</th>
            <th>Depo</th>
            <th>Giris</th>
            <th>Cikis</th>
          </tr>
        </thead>
        <tbody>
          {movements.map((m) => (
            <tr key={m.id}>
              <td>{m.movementDate?.replace('T', ' ').slice(0, 19)}</td>
              <td>{m.movementType}</td>
              <td>{productName(m.productId)}</td>
              <td>{warehouseName(m.warehouseId)}</td>
              <td>{m.quantityIn ?? 0}</td>
              <td>{m.quantityOut ?? 0}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
