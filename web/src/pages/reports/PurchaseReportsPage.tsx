import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { SupplierSummaryRow } from '../../api/types'

/** bkz. serp-spec.md SS2.5 (Satin Alma Raporlari). */
export function PurchaseReportsPage() {
  const [summary, setSummary] = useState<SupplierSummaryRow[]>([])

  useEffect(() => {
    apiClient.get<SupplierSummaryRow[]>('/api/purchases/reports/supplier-summary').then((res) => setSummary(res.data))
  }, [])

  return (
    <div>
      <h2>Satin Alma Raporlari</h2>
      <h3>Tedarikci Bazli Ozet (Onayli Faturalar)</h3>
      <table>
        <thead>
          <tr>
            <th>Tedarikci</th>
            <th>Fatura Adedi</th>
            <th>Toplam Tutar</th>
          </tr>
        </thead>
        <tbody>
          {summary.map((row) => (
            <tr key={row.supplierId}>
              <td>{row.supplierName}</td>
              <td>{row.invoiceCount}</td>
              <td>{row.totalAmount.toFixed(2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
