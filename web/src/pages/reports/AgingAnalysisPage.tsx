import { AlertCircle, AlertOctagon, Bell, CalendarClock, Coins, Download, Hourglass } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { AgingAnalysisResponse, AgingInvoiceDrilldownRow, AgingRow, PartyGroup } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { DateField } from '../../components/DateField'
import { Modal } from '../../components/Modal'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { ReportActionsMenu } from '../../components/ReportActionsMenu'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

const BUCKET_LABELS: Record<string, string> = {
  NOT_DUE: 'Vadesi Gelmemiş',
  D1_30: '1-30 Gün',
  D31_60: '31-60 Gün',
  D61_90: '61-90 Gün',
  D90_PLUS: '90+ Gün',
}

/**
 * bkz. PROGRESS.md madde 69 + "UI/UX Standardizasyonu" yönergesi madde G1 - Global UI standardı:
 * PageHeader ("İşlemler" + "Özeti Göster") + camsı ANLIK filtre (Getir yok) + ortak DataTable
 * (sütun-başlığı popover filtreleme). `.amount-badge` drill-down hücreleri sütun render ile korunur.
 */
export function AgingAnalysisPage() {
  const [baseDate, setBaseDate] = useState(() => todayLocalDate())
  const [onlyWithBalance, setOnlyWithBalance] = useState(true)
  const [onlyOverdue, setOnlyOverdue] = useState(false)
  const [groups, setGroups] = useState<PartyGroup[]>([])
  const [groupsForbidden, setGroupsForbidden] = useState(false)
  const [selectedGroupIds, setSelectedGroupIds] = useState<number[]>([])
  const [salesmen, setSalesmen] = useState<string[]>([])
  const [salesmanCode, setSalesmanCode] = useState('')
  const [data, setData] = useState<AgingAnalysisResponse | null>(null)
  const [loading, setLoading] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [drilldown, setDrilldown] = useState<{ row: AgingRow; bucket: string } | null>(null)
  const [drilldownRows, setDrilldownRows] = useState<AgingInvoiceDrilldownRow[]>([])
  const first = useRef(true)

  useEffect(() => {
    apiClient
      .get<PartyGroup[]>('/api/customer-groups')
      .then((res) => setGroups(res.data))
      .catch(() => setGroupsForbidden(true))
    apiClient.get<string[]>('/api/reports/b2b-sales-analysis/salesmen').then((res) => setSalesmen(res.data))
  }, [])

  const load = () => {
    setLoading(true)
    apiClient
      .get<AgingAnalysisResponse>('/api/reports/aging-analysis', {
        params: {
          baseDate,
          onlyWithBalance,
          onlyOverdue,
          salesmanCode: salesmanCode || undefined,
          customerGroupIds: selectedGroupIds.length ? selectedGroupIds.join(',') : undefined,
        },
      })
      .then((res) => setData(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  // bkz. yönerge madde 1.3 - "Getir" butonu yok; filtre değişince anlık (250ms debounce) çeker.
  useEffect(() => {
    if (first.current) { first.current = false; return }
    const t = setTimeout(load, 250)
    return () => clearTimeout(t)
  }, [baseDate, onlyWithBalance, onlyOverdue, salesmanCode, selectedGroupIds]) // eslint-disable-line react-hooks/exhaustive-deps

  const openDrilldown = (row: AgingRow, bucket: string) => {
    setDrilldown({ row, bucket })
    apiClient
      .get<AgingInvoiceDrilldownRow[]>(`/api/reports/aging-analysis/customers/${row.customerId}/drilldown`, {
        params: { baseDate, bucket },
      })
      .then((res) => setDrilldownRows(res.data))
  }

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `yaslandirma-raporu_${baseDate}.csv`,
      ['Cari Kodu', 'Müşteri', 'Risk Limiti', 'Toplam Bakiye', 'Vadesi Gelmemiş', '1-30', '31-60', '61-90', '90+', 'Ort. Vade Aşılan Gün'],
      data.rows.map((r) => [
        r.customerCode, r.customerName, r.riskLimit, r.totalBalance, r.notYetDue,
        r.bucket1_30, r.bucket31_60, r.bucket61_90, r.bucket90Plus, r.avgOverdueDays,
      ]),
    )
  }

  const kpi = data?.kpi
  const rows = data?.rows ?? []

  const amountCell = (value: number, bucket: string, danger?: boolean) => (row: AgingRow) => (
    <span style={{ display: 'block', textAlign: 'right' }}>
      <button type="button" className={`amount-badge${danger ? ' amount-badge-danger' : ''}`} title="Detayları görüntüle"
        onClick={() => openDrilldown(row, bucket)}>
        {formatMoney(value)}
      </button>
    </span>
  )

  const columns: ColumnDef<AgingRow>[] = [
    {
      key: 'customerCode', header: 'Cari Kodu', accessor: (r) => r.customerCode, filterType: 'text', searchable: true, width: '130px',
      render: (r) => <Link className="doc-number-badge" to={`/accounting/reports/ledger?customer_id=${r.customerId}`}>{r.customerCode}</Link>,
    },
    { key: 'customerName', header: 'Müşteri Ticari Unvanı', accessor: (r) => r.customerName, filterType: 'text', searchable: true },
    {
      key: 'riskLimit', header: 'Risk Limiti', accessor: (r) => r.riskLimit, filterType: 'numberRange', width: '130px',
      render: (r) => <span style={{ display: 'block', textAlign: 'right' }} className={r.riskLimitExceeded ? 'cell-danger' : undefined}>{formatMoney(r.riskLimit)}</span>,
    },
    { key: 'totalBalance', header: 'Toplam Bakiye', accessor: (r) => r.totalBalance, filterType: 'numberRange', width: '140px', render: (r) => amountCell(r.totalBalance, 'ALL')(r) },
    { key: 'notYetDue', header: 'Vadesi Gelmemiş', accessor: (r) => r.notYetDue, filterType: 'numberRange', width: '130px', render: (r) => amountCell(r.notYetDue, 'NOT_DUE')(r) },
    { key: 'bucket1_30', header: '1-30 Gün', accessor: (r) => r.bucket1_30, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket1_30, 'D1_30')(r) },
    { key: 'bucket31_60', header: '31-60 Gün', accessor: (r) => r.bucket31_60, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket31_60, 'D31_60')(r) },
    { key: 'bucket61_90', header: '61-90 Gün', accessor: (r) => r.bucket61_90, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket61_90, 'D61_90')(r) },
    { key: 'bucket90Plus', header: '90+ Gün', accessor: (r) => r.bucket90Plus, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket90Plus, 'D90_PLUS', true)(r) },
    { key: 'avgOverdueDays', header: 'Ort. Vade Aşılan Gün', accessor: (r) => r.avgOverdueDays, filterType: 'numberRange', width: '150px', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{r.avgOverdueDays}</span> },
  ]

  const renderRowActions = (row: AgingRow) => (
    <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center' }}>
      <button type="button" className="icon-btn" disabled
        title="E-posta/SMS sağlayıcı entegrasyonu bu görev kapsamında henüz yapılandırılmadı (bkz. PROGRESS.md madde 69)">
        <Bell size={16} />
      </button>
      <button type="button" className="icon-btn" title="Cari Ekstre İndir"
        onClick={() =>
          exportRowsAsCsv(`ekstre_${row.customerCode}_${baseDate}.csv`, ['Alan', 'Değer'], [
            ['Cari Kodu', row.customerCode], ['Müşteri', row.customerName], ['Toplam Bakiye', row.totalBalance],
            ['Vadesi Gelmemiş', row.notYetDue], ['1-30 Gün', row.bucket1_30], ['31-60 Gün', row.bucket31_60],
            ['61-90 Gün', row.bucket61_90], ['90+ Gün', row.bucket90Plus],
          ])
        }>
        <Download size={16} />
      </button>
    </div>
  )

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Raporlar', 'Müşteri Alacak ve Yaşlandırma Raporu']}
        title="Müşteri Alacak ve Yaşlandırma Raporu"
        badge={{ icon: Hourglass, text: 'Rapor' }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ReportActionsMenu onExcel={exportCsv} />
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
          </div>
        }
      />

      <div className="report-toolbar">
        <label>
          Baz Tarihi
          <DateField value={baseDate} onChange={(e) => setBaseDate(e.target.value)} />
        </label>
        {!groupsForbidden && (
          <label>
            Müşteri Grubu
            <MultiSelectDropdown
              options={groups.map((g) => ({ value: g.id!, label: g.name }))}
              value={selectedGroupIds}
              onChange={setSelectedGroupIds}
            />
          </label>
        )}
        <label>
          Plasiyer
          <select value={salesmanCode} onChange={(e) => setSalesmanCode(e.target.value)}>
            <option value="">Tümü</option>
            {salesmen.map((s) => <option key={s} value={s}>{s}</option>)}
          </select>
        </label>
        <label className="field-checkbox">
          <input type="checkbox" checked={onlyWithBalance} onChange={(e) => setOnlyWithBalance(e.target.checked)} />
          Sadece Bakiyesi Olanlar
        </label>
        <label className="field-checkbox">
          <input type="checkbox" checked={onlyOverdue} onChange={(e) => setOnlyOverdue(e.target.checked)} />
          Sadece Vadesi Geçenler
        </label>
        {loading && <span className="form-hint">Yükleniyor…</span>}
      </div>

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-purple"><Coins size={13} /></span> Toplam Açık Alacak</div>
            <div className="kpi-card-value">{formatMoney(kpi?.totalOpenReceivable)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-blue"><CalendarClock size={13} /></span> Vadesi Gelmemiş Alacak</div>
            <div className="kpi-card-value">{formatMoney(kpi?.notYetDueReceivable)} TRY</div>
          </div>
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-orange"><AlertCircle size={13} /></span> Vadesi Gecikmiş Alacak</div>
            <div className="kpi-card-value">{formatMoney(kpi?.overdueReceivable)} TRY</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-red"><AlertOctagon size={13} /></span> 90+ Gün Yüksek Riskli Alacak</div>
            <div className="kpi-card-value">{formatMoney(kpi?.highRisk90PlusReceivable)} TRY</div>
          </div>
        </div>
      )}

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.customerId}
        renderRowActions={renderRowActions}
        actionsWidth="110px"
        searchPlaceholder="Cari kodu veya unvan ara…"
        storageKey="table_customer_aging_v1"
        emptyMessage="Kayıt bulunamadı."
      />

      {drilldown && (
        <Modal
          title={`${drilldown.row.customerName} - ${BUCKET_LABELS[drilldown.bucket] ?? 'Tüm Açık Bakiye'}`}
          onClose={() => setDrilldown(null)}
        >
          <table className="items-table">
            <thead>
              <tr><th>Fatura No</th><th>Vade Tarihi</th><th>Vade Aşımı (Gün)</th><th>Kalan Borç</th></tr>
            </thead>
            <tbody>
              {drilldownRows.map((r) => (
                <tr key={r.invoiceId}>
                  <td><Link className="doc-number-badge" to={`/sales/invoices?invoice_no=${encodeURIComponent(r.invoiceNumber)}`}>{r.invoiceNumber}</Link></td>
                  <td>{r.dueDate}</td>
                  <td>{r.overdueDays > 0 ? r.overdueDays : '-'}</td>
                  <td>{formatMoney(r.remainingBalance)}</td>
                </tr>
              ))}
              {drilldownRows.length === 0 && (
                <tr><td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Bu grupta açık fatura yok.</td></tr>
              )}
            </tbody>
          </table>
        </Modal>
      )}
    </div>
  )
}
