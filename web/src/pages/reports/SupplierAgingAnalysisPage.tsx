import { CalendarPlus, Clock, Download, Hourglass, Receipt, ShieldAlert } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { AgingInvoiceDrilldownRow, PartyGroup, SupplierAgingAnalysisResponse, SupplierAgingRow } from '../../api/types'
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

const PAYMENT_STATUS_LABELS: Record<string, string> = {
  ALL: 'Tümü',
  ONLY_WITH_BALANCE: 'Sadece Borcu Olanlar',
  ONLY_OVERDUE: 'Sadece Vadesi Geçenler',
}

/**
 * bkz. "PURCHASING MODULE REPORTING EXTENSION" + "UI/UX Standardizasyonu" yönergesi madde G2 -
 * AgingAnalysisPage ile BİREBİR AYNI global UI standardı (PageHeader + camsı anlık filtre +
 * DataTable + amount-badge drill-down hücreleri).
 */
export function SupplierAgingAnalysisPage() {
  const navigate = useNavigate()
  const [baseDate, setBaseDate] = useState(() => todayLocalDate())
  const [paymentStatus, setPaymentStatus] = useState('ALL')
  const [groups, setGroups] = useState<PartyGroup[]>([])
  const [groupsForbidden, setGroupsForbidden] = useState(false)
  const [selectedGroupIds, setSelectedGroupIds] = useState<number[]>([])
  const [currency, setCurrency] = useState('TRY')
  const [data, setData] = useState<SupplierAgingAnalysisResponse | null>(null)
  const [loading, setLoading] = useState(false)
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [drilldown, setDrilldown] = useState<{ row: SupplierAgingRow; bucket: string } | null>(null)
  const [drilldownRows, setDrilldownRows] = useState<AgingInvoiceDrilldownRow[]>([])
  const first = useRef(true)

  useEffect(() => {
    apiClient
      .get<PartyGroup[]>('/api/supplier-groups')
      .then((res) => setGroups(res.data))
      .catch(() => setGroupsForbidden(true))
  }, [])

  const load = () => {
    setLoading(true)
    apiClient
      .get<SupplierAgingAnalysisResponse>('/api/reports/supplier-aging', {
        params: {
          baseDate,
          paymentStatus,
          supplierGroupIds: selectedGroupIds.length ? selectedGroupIds.join(',') : undefined,
        },
      })
      .then((res) => setData(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  useEffect(() => {
    if (first.current) { first.current = false; return }
    const t = setTimeout(load, 250)
    return () => clearTimeout(t)
  }, [baseDate, paymentStatus, selectedGroupIds]) // eslint-disable-line react-hooks/exhaustive-deps

  const openDrilldown = (row: SupplierAgingRow, bucket: string) => {
    setDrilldown({ row, bucket })
    apiClient
      .get<AgingInvoiceDrilldownRow[]>(`/api/reports/supplier-aging/suppliers/${row.supplierId}/drilldown`, {
        params: { baseDate, bucket },
      })
      .then((res) => setDrilldownRows(res.data))
  }

  const onOdemePlaniEkle = (row: SupplierAgingRow) => {
    const overdueAmount = row.totalPayable - row.notYetDue
    navigate(
      `/finance/transactions/form?partyType=SUPPLIER&partyId=${row.supplierId}&amount=${overdueAmount > 0 ? overdueAmount : row.totalPayable}`,
    )
  }

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `tedarikci-yaslandirma-raporu_${baseDate}.csv`,
      ['Tedarikçi Kodu', 'Tedarikçi', 'Toplam Borç', 'Vadesi Gelmemiş', '1-30', '31-60', '61-90', '90+', 'Ort. Geciken Gün'],
      data.rows.map((r) => [
        r.supplierCode, r.supplierName, r.totalPayable, r.notYetDue,
        r.bucket1_30, r.bucket31_60, r.bucket61_90, r.bucket90Plus, r.avgOverdueDays,
      ]),
    )
  }

  const kpi = data?.kpi
  const rows = data?.rows ?? []

  const amountCell = (value: number, bucket: string, danger?: boolean) => (row: SupplierAgingRow) => (
    <span style={{ display: 'block', textAlign: 'right' }}>
      <button type="button" className={`amount-badge${danger ? ' amount-badge-danger' : ''}`} title="Detayları görüntüle"
        onClick={() => openDrilldown(row, bucket)}>
        {formatMoney(value)}
      </button>
    </span>
  )

  const columns: ColumnDef<SupplierAgingRow>[] = [
    {
      key: 'supplierCode', header: 'Tedarikçi Kodu', accessor: (r) => r.supplierCode, filterType: 'text', searchable: true, width: '140px',
      render: (r) => <Link className="doc-number-badge" to={`/accounting/reports/ledger?supplier_id=${r.supplierId}`}>{r.supplierCode}</Link>,
    },
    { key: 'supplierName', header: 'Tedarikçi Ünvanı', accessor: (r) => r.supplierName, filterType: 'text', searchable: true },
    { key: 'totalPayable', header: 'Toplam Borç', accessor: (r) => r.totalPayable, filterType: 'numberRange', width: '140px', render: (r) => amountCell(r.totalPayable, 'ALL')(r) },
    { key: 'notYetDue', header: 'Vadesi Gelmemiş', accessor: (r) => r.notYetDue, filterType: 'numberRange', width: '130px', render: (r) => amountCell(r.notYetDue, 'NOT_DUE')(r) },
    { key: 'bucket1_30', header: '1-30 Gün', accessor: (r) => r.bucket1_30, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket1_30, 'D1_30')(r) },
    { key: 'bucket31_60', header: '31-60 Gün', accessor: (r) => r.bucket31_60, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket31_60, 'D31_60')(r) },
    { key: 'bucket61_90', header: '61-90 Gün', accessor: (r) => r.bucket61_90, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket61_90, 'D61_90')(r) },
    { key: 'bucket90Plus', header: '90+ Gün', accessor: (r) => r.bucket90Plus, filterType: 'numberRange', width: '120px', render: (r) => amountCell(r.bucket90Plus, 'D90_PLUS', true)(r) },
    { key: 'avgOverdueDays', header: 'Ort. Geciken Gün', accessor: (r) => r.avgOverdueDays, filterType: 'numberRange', width: '140px', render: (r) => <span style={{ display: 'block', textAlign: 'right' }}>{r.avgOverdueDays}</span> },
  ]

  const renderRowActions = (row: SupplierAgingRow) => (
    <div style={{ display: 'flex', gap: '0.25rem', justifyContent: 'center' }}>
      <button type="button" className="icon-btn" title="Ödeme Planı Ekle" onClick={() => onOdemePlaniEkle(row)}>
        <CalendarPlus size={16} />
      </button>
      <button type="button" className="icon-btn" title="Cari Ekstre İndir"
        onClick={() =>
          exportRowsAsCsv(`ekstre_${row.supplierCode}_${baseDate}.csv`, ['Alan', 'Değer'], [
            ['Tedarikçi Kodu', row.supplierCode], ['Tedarikçi', row.supplierName], ['Toplam Borç', row.totalPayable],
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
        breadcrumb={['Finans Yönetimi', 'Raporlar', 'Tedarikçi Borç ve Yaşlandırma Raporu']}
        title="Tedarikçi Borç ve Yaşlandırma Raporu"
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
            Tedarikçi Grubu
            <MultiSelectDropdown
              options={groups.map((g) => ({ value: g.id!, label: g.name }))}
              value={selectedGroupIds}
              onChange={setSelectedGroupIds}
            />
          </label>
        )}
        <label>
          Ödeme Durumu
          <select value={paymentStatus} onChange={(e) => setPaymentStatus(e.target.value)}>
            {Object.entries(PAYMENT_STATUS_LABELS).map(([code, label]) => <option key={code} value={code}>{label}</option>)}
          </select>
        </label>
        <label>
          Döviz Cinsi
          <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
            <option value="TRY">TRY</option>
            <option value="USD">USD</option>
            <option value="EUR">EUR</option>
          </select>
        </label>
        {loading && <span className="form-hint">Yükleniyor…</span>}
      </div>

      {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-purple"><Receipt size={13} /></span> Toplam Açık Borç</div>
            <div className="kpi-card-value">{formatMoney(kpi?.totalOpenPayable)} {currency}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-blue"><Clock size={13} /></span> Vadesi Gelmemiş Borç</div>
            <div className="kpi-card-value">{formatMoney(kpi?.notYetDuePayable)} {currency}</div>
          </div>
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-orange"><Hourglass size={13} /></span> Vadesi Gecikmiş Borç</div>
            <div className="kpi-card-value">{formatMoney(kpi?.overduePayable)} {currency}</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label"><span className="kpi-card-icon kpi-card-icon-red"><ShieldAlert size={13} /></span> 90+ Gün Kritik Borç</div>
            <div className="kpi-card-value">{formatMoney(kpi?.highRisk90PlusPayable)} {currency}</div>
          </div>
        </div>
      )}

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.supplierId}
        renderRowActions={renderRowActions}
        actionsWidth="110px"
        searchPlaceholder="Tedarikçi kodu veya ünvan ara…"
        storageKey="table_supplier_aging_v1"
        emptyMessage="Kayıt bulunamadı."
      />

      {drilldown && (
        <Modal
          title={`${drilldown.row.supplierName} - ${BUCKET_LABELS[drilldown.bucket] ?? 'Tüm Açık Borç'}`}
          onClose={() => setDrilldown(null)}
        >
          <table className="items-table">
            <thead>
              <tr><th>Fatura No</th><th>Vade Tarihi</th><th>Vade Aşımı (Gün)</th><th>Kalan Borç</th></tr>
            </thead>
            <tbody>
              {drilldownRows.map((r) => (
                <tr key={r.invoiceId}>
                  <td><Link className="doc-number-badge" to={`/purchases/invoices?invoice_no=${encodeURIComponent(r.invoiceNumber)}`}>{r.invoiceNumber}</Link></td>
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
