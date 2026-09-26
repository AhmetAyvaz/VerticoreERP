import { useEffect, useState } from 'react'
import { Scale } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface Row {
  ledger: string
  glAccountPrefix: string
  subLedgerTotal: number
  glBalance: number
  difference: number
  status: 'OK' | 'MISMATCH'
}

const STATUS_LABEL: Record<Row['status'], string> = { OK: 'Tutuyor', MISMATCH: 'Tutarsız' }

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-009]) - Alt Defter ↔ Mizan Mutabakatı. Her yardımcı
 * defer (cari, kasa/banka, çek/senet, stok) toplamı ile Mizan'daki karşılık hesabının net
 * bakiyesi karşılaştırılır; fark > 1 TL ise MISMATCH (eksik/çift yevmiye, elle düzeltme göstergesi).
 * Ekran standardı: "Mutabakatı Çalıştır" başlıkta birincil, tarih filtresi şeffaf araç çubuğunda, sonuç DataTable.
 */
export function SubLedgerReconciliationPage() {
  const [asOf, setAsOf] = useState(new Date().toISOString().slice(0, 10))
  const [rows, setRows] = useState<Row[]>([])
  const [loading, setLoading] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)

  const load = () => {
    setLoading(true)
    apiClient
      .get<Row[]>('/api/accounting/sub-ledger-reconciliation', { params: { asOf } })
      .then((r) => setRows(r.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const mismatchCount = rows.filter((r) => r.status === 'MISMATCH').length

  const columns: ColumnDef<Row>[] = [
    { key: 'ledger', header: 'Yardımcı Defter', accessor: (r) => r.ledger, filterType: 'text' },
    { key: 'glAccountPrefix', header: 'Mizan Hesabı', accessor: (r) => r.glAccountPrefix, filterType: 'text', render: (r) => <span className="doc-number-badge">{r.glAccountPrefix}</span> },
    { key: 'subLedgerTotal', header: 'Alt Defter Toplamı', accessor: (r) => r.subLedgerTotal, filterType: 'numberRange', render: (r) => formatMoney(r.subLedgerTotal) },
    { key: 'glBalance', header: 'Mizan Bakiyesi', accessor: (r) => r.glBalance, filterType: 'numberRange', render: (r) => formatMoney(r.glBalance) },
    {
      key: 'difference',
      header: 'Fark',
      accessor: (r) => r.difference,
      filterType: 'numberRange',
      render: (r) => <span className={r.status === 'MISMATCH' ? 'cell-danger' : undefined}>{formatMoney(r.difference)}</span>,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => STATUS_LABEL[r.status],
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      render: (r) => <span className={`status-badge ${r.status === 'OK' ? 'status-approved' : 'status-rejected'}`}>{STATUS_LABEL[r.status].toUpperCase()}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Alt Defter / Mizan Mutabakatı']}
        title="Alt Defter ↔ Mizan Mutabakatı"
        badge={{ icon: Scale, text: 'Sub-ledger ↔ GL' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
            <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
              {loading ? 'Kontrol ediliyor…' : 'Mutabakatı Çalıştır'}
            </button>
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Tarih İtibarıyla
          <DateField value={asOf} onChange={(e) => setAsOf(e.target.value)} />
        </label>
      </div>

      {!summaryCollapsed && rows.length > 0 && (
        <div className="kpi-grid">
          <div className={`kpi-card ${mismatchCount > 0 ? 'kpi-card-warning' : ''}`}>
            <div className="kpi-card-label">Tutarsız Defter</div>
            <div className="kpi-card-value">{mismatchCount}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">Kontrol Edilen Defter</div>
            <div className="kpi-card-value">{rows.length}</div>
          </div>
        </div>
      )}

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.ledger}
        searchPlaceholder="Defter ara..."
        storageKey="table_sub_ledger_reconciliation_v1"
        emptyMessage="Mutabakatı çalıştırın."
      />
      <p className="form-hint">
        Not: Dövizli kasa/banka ve çek/senet için alt defter tutarı nominal (yerel-para varsayımı) alınır;
        gerçek TL karşılığı için önce "Dönem Sonu Kur Değerleme" çalıştırılmalıdır.
      </p>
    </div>
  )
}
