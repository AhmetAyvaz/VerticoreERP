import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CustomerAgingRow, ProductSalesRow } from '../../api/types'

/** bkz. serp-spec.md SS1.6 (Satis Raporlari). */
export function SalesReportsPage() {
  const [aging, setAging] = useState<CustomerAgingRow[]>([])
  const [productSales, setProductSales] = useState<ProductSalesRow[]>([])

  useEffect(() => {
    apiClient.get<CustomerAgingRow[]>('/api/sales/reports/customer-aging').then((res) => setAging(res.data))
    apiClient.get<ProductSalesRow[]>('/api/sales/reports/product-sales').then((res) => setProductSales(res.data))
  }, [])

  return (
    <div>
      <h2>Satis Raporlari</h2>

      <h3>Musteri Yaslandirma Raporu</h3>
      <table>
        <thead>
          <tr>
            <th>Musteri</th>
            <th>0-30 Gun</th>
            <th>31-60 Gun</th>
            <th>61-90 Gun</th>
            <th>90+ Gun</th>
            <th>Toplam</th>
          </tr>
        </thead>
        <tbody>
          {aging.map((row) => (
            <tr key={row.customerId}>
              <td>{row.customerName}</td>
              <td>{row.bucket0to30.toFixed(2)}</td>
              <td>{row.bucket31to60.toFixed(2)}</td>
              <td>{row.bucket61to90.toFixed(2)}</td>
              <td>{row.bucketOver90.toFixed(2)}</td>
              <td>{row.total.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h3>Urun Bazli Satis Raporu</h3>
      <table>
        <thead>
          <tr>
            <th>Urun</th>
            <th>Toplam Miktar</th>
            <th>Toplam Tutar</th>
          </tr>
        </thead>
        <tbody>
          {productSales.map((row) => (
            <tr key={row.productId}>
              <td>{row.productName}</td>
              <td>{row.totalQuantity}</td>
              <td>{row.totalAmount.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
