import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { DeadStockRow, InventoryValuationRow, StockTurnoverRow } from '../../api/types'

/** bkz. serp-spec.md SS3.5 (Stok Raporlari). */
export function InventoryReportsPage() {
  const [valuation, setValuation] = useState<InventoryValuationRow[]>([])
  const [turnover, setTurnover] = useState<StockTurnoverRow[]>([])
  const [deadStock, setDeadStock] = useState<DeadStockRow[]>([])

  useEffect(() => {
    apiClient.get<InventoryValuationRow[]>('/api/inventory/reports/valuation').then((res) => setValuation(res.data))
    apiClient.get<StockTurnoverRow[]>('/api/inventory/reports/turnover').then((res) => setTurnover(res.data))
    apiClient.get<DeadStockRow[]>('/api/inventory/reports/dead-stock').then((res) => setDeadStock(res.data))
  }, [])

  const totalValue = valuation.reduce((sum, r) => sum + r.totalValue, 0)

  return (
    <div>
      <h2>Stok Raporlari</h2>

      <h3>Envanter Deger Raporu</h3>
      <table>
        <thead>
          <tr>
            <th>Urun</th>
            <th>Stok</th>
            <th>Alis Fiyati</th>
            <th>Toplam Deger</th>
          </tr>
        </thead>
        <tbody>
          {valuation.map((row) => (
            <tr key={row.productId}>
              <td>{row.productName}</td>
              <td>{row.currentStock}</td>
              <td>{row.purchasePrice}</td>
              <td>{row.totalValue.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>Toplam Envanter Degeri: {totalValue.toFixed(2)}</p>

      <h3>Stok Devir Hizi Raporu</h3>
      <table>
        <thead>
          <tr>
            <th>Urun</th>
            <th>Toplam Cikis</th>
            <th>Guncel Stok</th>
            <th>Devir Orani</th>
          </tr>
        </thead>
        <tbody>
          {turnover.map((row) => (
            <tr key={row.productId}>
              <td>{row.productName}</td>
              <td>{row.totalOutQuantity}</td>
              <td>{row.currentStock}</td>
              <td>{row.turnoverRatio}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h3>Olu Stok Raporu (90+ gun hareketsiz)</h3>
      <table>
        <thead>
          <tr>
            <th>Urun</th>
            <th>Guncel Stok</th>
            <th>Son Cikis Tarihi</th>
          </tr>
        </thead>
        <tbody>
          {deadStock.map((row) => (
            <tr key={row.productId}>
              <td>{row.productName}</td>
              <td>{row.currentStock}</td>
              <td>{row.lastOutMovementDate?.replace('T', ' ').slice(0, 19) ?? 'Hic cikis yok'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
