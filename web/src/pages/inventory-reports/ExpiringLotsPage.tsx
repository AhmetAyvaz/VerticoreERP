import { useEffect, useMemo, useState } from 'react'
import { CalendarX2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { exportRowsAsCsv } from '../../utils/reportExport'

interface ExpiringLot {
  id: number
  productName: string
  warehouseName?: string | null
  lotNo?: string
  serialNo?: string
  productionDate?: string
  expiryDate?: string
  qtyOnHand: number
  supplierBatchRef?: string
  status: string
  daysToExpiry?: number | null
}

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-002/003]) - SKT'si yaklaşan veya geçmiş parti stok
 * raporu. Eşik (gün) INV_EXPIRY_WARN_DAYS parametresinden gelir, ekrandan geçici değiştirilebilir.
 */
export function ExpiringLotsPage() {
  const [days, setDays] = useState<number | ''>('')
  const [rows, setRows] = useState<ExpiringLot[]>([])
  const [loading, setLoading] = useState(false)

  const load = () => {
    setLoading(true)
    apiClient
      .get<ExpiringLot[]>('/api/inventory/stock-lots/expiring', { params: days === '' ? {} : { days } })
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const kpi = useMemo(() => {
    const expired = rows.filter((r) => (r.daysToExpiry ?? 0) < 0)
    const soon = rows.filter((r) => (r.daysToExpiry ?? 0) >= 0)
    return { expired: expired.length, soon: soon.length, expiredQty: expired.reduce((s, r) => s + Number(r.qtyOnHand), 0) }
  }, [rows])

  const exportCsv = () =>
    exportRowsAsCsv(
      'skt_yaklasan_gecen_stok.csv',
      ['Urun', 'Depo', 'Lot No', 'Seri No', 'Uretim Tarihi', 'SKT', 'Kalan Gun', 'Miktar', 'Tedarikci Parti', 'Durum'],
      rows.map((r) => [
        r.productName,
        r.warehouseName ?? '',
        r.lotNo ?? '',
        r.serialNo ?? '',
        r.productionDate ?? '',
        r.expiryDate ?? '',
        r.daysToExpiry ?? '',
        r.qtyOnHand,
        r.supplierBatchRef ?? '',
        r.status,
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yonetimi', 'Raporlar', 'SKT Yaklasan / Gecen Stok']}
        title="SKT Yaklasan / Gecen Stok"
        badge={{ icon: CalendarX2, text: 'FEFO / Geri Cagirma' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Esik (gun)
            <input
              type="number"
              placeholder="parametre"
              value={days}
              onChange={(e) => setDays(e.target.value === '' ? '' : Number(e.target.value))}
              style={{ width: '100px' }}
            />
          </label>
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Yukleniyor…' : 'Getir'}
          </button>
          <div className="report-toolbar-actions">
            <button type="button" className="btn btn-secondary" onClick={exportCsv}>
              Excel (CSV)
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">SKT'si Gecmis Parti</div>
            <div className="kpi-card-value">{kpi.expired}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">SKT'si Yaklasan Parti</div>
            <div className="kpi-card-value">{kpi.soon}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Gecmis Parti Toplam Miktar</div>
            <div className="kpi-card-value">{kpi.expiredQty}</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Urun</th>
                <th>Depo</th>
                <th>Lot No</th>
                <th>Seri No</th>
                <th>Uretim</th>
                <th>SKT</th>
                <th style={{ textAlign: 'right' }}>Kalan Gun</th>
                <th style={{ textAlign: 'right' }}>Miktar</th>
                <th>Tedarikci Parti</th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && (
                <tr>
                  <td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bu esikte SKT yaklasan/gecen parti yok.
                  </td>
                </tr>
              )}
              {rows.map((r) => (
                <tr key={r.id} className={(r.daysToExpiry ?? 0) < 0 ? 'row-danger' : undefined}>
                  <td>{r.productName}</td>
                  <td>{r.warehouseName ?? '-'}</td>
                  <td>{r.lotNo ?? '-'}</td>
                  <td>{r.serialNo ?? '-'}</td>
                  <td>{r.productionDate ?? '-'}</td>
                  <td>{r.expiryDate ?? '-'}</td>
                  <td style={{ textAlign: 'right' }} className={(r.daysToExpiry ?? 0) < 0 ? 'cell-danger' : undefined}>
                    {r.daysToExpiry ?? '-'}
                  </td>
                  <td style={{ textAlign: 'right' }}>{r.qtyOnHand}</td>
                  <td>{r.supplierBatchRef ?? '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
