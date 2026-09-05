import { useEffect, useState } from 'react'
import { Layers } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

interface ValRow {
  productId: number
  stockCode: string
  productName: string
  quantity: number
  unitCost: number
  totalValue: number
}

const METHOD_LABEL: Record<string, string> = {
  FIFO: 'FIFO (Ilk Giren Ilk Cikar)',
  WEIGHTED_AVERAGE: 'Hareketli Agirlikli Ortalama',
  LAST_PURCHASE_PRICE: 'Son Alis Fiyati',
}

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009 / TC-EKRAN-019]) - Stok Değerleme Raporu.
 * Yöntem Sistem Kontrol Paneli'ndeki INV_VALUATION_METHOD parametresinden gelir.
 */
export function StockValuationPage() {
  const [method, setMethod] = useState('')
  const [rows, setRows] = useState<ValRow[]>([])
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(false)

  const load = () => {
    setLoading(true)
    apiClient
      .get<{ method: string; rows: ValRow[]; totalValue: number }>('/api/inventory/stock-valuation')
      .then((r) => {
        setMethod(r.data.method)
        setRows(r.data.rows)
        setTotal(r.data.totalValue)
      })
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const exportCsv = () =>
    exportRowsAsCsv(
      'stok_degerleme_raporu.csv',
      ['Stok Kodu', 'Urun', 'Miktar', 'Birim Maliyet', 'Toplam Deger'],
      rows.map((r) => [r.stockCode, r.productName, r.quantity, r.unitCost, r.totalValue]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Stok Degerleme Raporu']}
        title="Stok Degerleme Raporu"
        badge={{ icon: Layers, text: METHOD_LABEL[method] ?? method ?? '—' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <span style={{ color: 'var(--color-text-muted)' }}>
            Degerleme Yontemi: <strong>{METHOD_LABEL[method] ?? method ?? '—'}</strong> (Sistem Kontrol Paneli → INV_VALUATION_METHOD)
          </span>
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Yukleniyor…' : 'Yenile'}
          </button>
          <div className="report-toolbar-actions">
            <button type="button" className="btn btn-secondary" onClick={exportCsv}>
              Excel (CSV)
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Stok Degeri</div>
            <div className="kpi-card-value">{formatMoney(total)} TL</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Stoklu Urun Sayisi</div>
            <div className="kpi-card-value">{rows.length}</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Stok Kodu</th>
                <th>Urun</th>
                <th style={{ textAlign: 'right' }}>Miktar</th>
                <th style={{ textAlign: 'right' }}>Birim Maliyet</th>
                <th style={{ textAlign: 'right' }}>Toplam Deger</th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && (
                <tr>
                  <td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Stoklu urun yok.
                  </td>
                </tr>
              )}
              {rows.map((r) => (
                <tr key={r.productId}>
                  <td>{r.stockCode}</td>
                  <td>{r.productName}</td>
                  <td style={{ textAlign: 'right' }}>{r.quantity}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.unitCost)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.totalValue)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
