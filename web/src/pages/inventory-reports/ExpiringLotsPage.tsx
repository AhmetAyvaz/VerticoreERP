import { useEffect, useMemo, useRef, useState } from 'react'
import { CalendarX2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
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
 * bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-002/003]) + "UI/UX Standardizasyonu" madde D4.
 * Eşik (gün) INV_EXPIRY_WARN_DAYS'ten gelir; ekrandan değiştirilince "Getir" olmadan ANLIK
 * (debounce'lu) yeniden çekilir. Global UI standardı: PageHeader + camsı filtre + DataTable.
 */
export function ExpiringLotsPage() {
  const [days, setDays] = useState<number | ''>('')
  const [rows, setRows] = useState<ExpiringLot[]>([])
  const [loading, setLoading] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const first = useRef(true)

  const load = (d: number | '') => {
    setLoading(true)
    apiClient
      .get<ExpiringLot[]>('/api/inventory/stock-lots/expiring', { params: d === '' ? {} : { days: d } })
      .then((res) => setRows(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load('')
  }, [])

  // bkz. yönerge madde 1.3 - "Getir" butonu yok; eşik değişince anlık (300ms debounce) çeker.
  useEffect(() => {
    if (first.current) { first.current = false; return }
    const t = setTimeout(() => load(days), 300)
    return () => clearTimeout(t)
  }, [days])

  const kpi = useMemo(() => {
    const expired = rows.filter((r) => (r.daysToExpiry ?? 0) < 0)
    const soon = rows.filter((r) => (r.daysToExpiry ?? 0) >= 0)
    return { expired: expired.length, soon: soon.length, expiredQty: expired.reduce((s, r) => s + Number(r.qtyOnHand), 0) }
  }, [rows])

  const exportCsv = () =>
    exportRowsAsCsv(
      'skt_yaklasan_gecen_stok.csv',
      ['Urun', 'Depo', 'Lot No', 'Seri No', 'Üretim Tarihi', 'SKT', 'Kalan Gün', 'Miktar', 'Tedarikçi Parti', 'Durum'],
      rows.map((r) => [
        r.productName, r.warehouseName ?? '', r.lotNo ?? '', r.serialNo ?? '',
        r.productionDate ?? '', r.expiryDate ?? '', r.daysToExpiry ?? '', r.qtyOnHand,
        r.supplierBatchRef ?? '', r.status,
      ]),
    )

  const columns: ColumnDef<ExpiringLot>[] = [
    { key: 'productName', header: 'Ürün', accessor: (r) => r.productName, filterType: 'text', searchable: true },
    { key: 'warehouseName', header: 'Depo', accessor: (r) => r.warehouseName ?? '-', filterType: 'text', searchable: true, width: '150px' },
    { key: 'lotNo', header: 'Lot No', accessor: (r) => r.lotNo ?? '-', filterType: 'text', searchable: true, width: '120px' },
    { key: 'serialNo', header: 'Seri No', accessor: (r) => r.serialNo ?? '-', filterType: 'text', width: '120px' },
    { key: 'productionDate', header: 'Üretim', accessor: (r) => r.productionDate ?? '-', filterType: 'dateRange', width: '120px' },
    { key: 'expiryDate', header: 'SKT', accessor: (r) => r.expiryDate ?? '-', filterType: 'dateRange', width: '120px' },
    {
      key: 'daysToExpiry', header: 'Kalan Gün', accessor: (r) => r.daysToExpiry ?? 0, filterType: 'numberRange', width: '110px',
      render: (r) => (
        <span style={{ display: 'block', textAlign: 'right' }} className={(r.daysToExpiry ?? 0) < 0 ? 'cell-danger' : undefined}>
          {r.daysToExpiry ?? '-'}
        </span>
      ),
    },
    { key: 'qtyOnHand', header: 'Miktar', accessor: (r) => r.qtyOnHand, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{r.qtyOnHand}</span>, width: '110px' },
    { key: 'supplierBatchRef', header: 'Tedarikçi Parti', accessor: (r) => r.supplierBatchRef ?? '-', filterType: 'text', width: '140px' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'SKT Yaklaşan / Geçen Stok']}
        title="SKT Yaklaşan / Geçen Stok"
        badge={{ icon: CalendarX2, text: 'FEFO / Geri Çağırma' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Eşik (gün)
          <input type="number" placeholder="parametre" value={days} style={{ width: '120px' }}
            onChange={(e) => setDays(e.target.value === '' ? '' : Number(e.target.value))} />
        </label>
        {loading && <span className="form-hint">Yükleniyor…</span>}
      </div>

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">SKT'si Geçmiş Parti</div>
            <div className="kpi-card-value">{kpi.expired}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">SKT'si Yaklaşan Parti</div>
            <div className="kpi-card-value">{kpi.soon}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Geçmiş Parti Toplam Miktar</div>
            <div className="kpi-card-value">{kpi.expiredQty}</div>
          </div>
        </div>
      )}

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="Ürün / lot / depo ara…"
        storageKey="table_expiring_lots_v1"
        emptyMessage="Bu eşikte SKT yaklaşan/geçen parti yok."
      />
    </div>
  )
}
