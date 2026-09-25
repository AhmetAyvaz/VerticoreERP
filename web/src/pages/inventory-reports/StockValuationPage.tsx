import { useEffect, useState } from 'react'
import { Layers } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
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
  FIFO: 'FIFO (İlk Giren İlk Çıkar)',
  WEIGHTED_AVERAGE: 'Hareketli Ağırlıklı Ortalama',
  LAST_PURCHASE_PRICE: 'Son Alış Fiyatı',
}

/**
 * bkz. PROGRESS madde 133 FAZ B ([TC-MIZAN-009 / TC-EKRAN-019]) + "UI/UX Standardizasyonu" madde D5.
 * Global UI standardı: PageHeader ("İşlemler" + "Özeti Göster") + camsı anlık filtre + DataTable.
 */
export function StockValuationPage() {
  const [method, setMethod] = useState('')
  const [rows, setRows] = useState<ValRow[]>([])
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)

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
      ['Stok Kodu', 'Ürün', 'Miktar', 'Birim Maliyet', 'Toplam Değer'],
      rows.map((r) => [r.stockCode, r.productName, r.quantity, r.unitCost, r.totalValue]),
    )

  const columns: ColumnDef<ValRow>[] = [
    { key: 'stockCode', header: 'Stok Kodu', accessor: (r) => r.stockCode, filterType: 'text', searchable: true, width: '150px' },
    { key: 'productName', header: 'Ürün', accessor: (r) => r.productName, filterType: 'text', searchable: true },
    { key: 'quantity', header: 'Miktar', accessor: (r) => r.quantity, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{r.quantity}</span>, width: '120px' },
    { key: 'unitCost', header: 'Birim Maliyet', accessor: (r) => r.unitCost, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(r.unitCost)}</span>, width: '140px' },
    { key: 'totalValue', header: 'Toplam Değer', accessor: (r) => r.totalValue, filterType: 'numberRange', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(r.totalValue)}</span>, width: '150px' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Raporlar', 'Stok Değerleme Raporu']}
        title="Stok Değerleme Raporu"
        badge={{ icon: Layers, text: METHOD_LABEL[method] ?? method ?? '—' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
          </div>
        }
      />

      <div className="report-toolbar">
        <span style={{ color: 'var(--color-text-muted)', flex: 1 }}>
          Değerleme Yöntemi: <strong>{METHOD_LABEL[method] ?? method ?? '—'}</strong> (Sistem &gt; Kontrol Paneli &gt; Stok &amp; Depo)
        </span>
        <button type="button" className="btn btn-secondary" onClick={load} disabled={loading}>
          {loading ? 'Yükleniyor…' : 'Yenile'}
        </button>
      </div>

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">Toplam Stok Değeri</div>
            <div className="kpi-card-value">{formatMoney(total)} TL</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Stoklu Ürün Sayısı</div>
            <div className="kpi-card-value">{rows.length}</div>
          </div>
        </div>
      )}

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.productId}
        searchPlaceholder="Stok kodu veya ürün ara…"
        storageKey="table_stock_valuation_v1"
        emptyMessage="Stoklu ürün yok."
      />
    </div>
  )
}
