import { AlertCircle, AlertOctagon, CalendarClock, Coins, FileSpreadsheet, Hourglass, Printer } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { AgingAnalysisResponse, AgingInvoiceDrilldownRow, AgingRow, PartyGroup } from '../../api/types'
import { Modal } from '../../components/Modal'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

const BUCKET_LABELS: Record<string, string> = {
  NOT_DUE: 'Vadesi Gelmemiş',
  D1_30: '1-30 Gün',
  D31_60: '31-60 Gün',
  D61_90: '61-90 Gün',
  D90_PLUS: '90+ Gün',
}

/**
 * bkz. PROGRESS.md madde 69 - GÖREV "Rapor 2: Müşteri Alacak ve Yaşlandırma Raporu"
 * (/reports/aging-analysis). FIFO algoritması ve Performance Guard için bkz.
 * AgingAnalysisService (backend) sınıf yorumu.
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
  const [drilldown, setDrilldown] = useState<{ row: AgingRow; bucket: string } | null>(null)
  const [drilldownRows, setDrilldownRows] = useState<AgingInvoiceDrilldownRow[]>([])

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
        r.customerCode,
        r.customerName,
        r.riskLimit,
        r.totalBalance,
        r.notYetDue,
        r.bucket1_30,
        r.bucket31_60,
        r.bucket61_90,
        r.bucket90Plus,
        r.avgOverdueDays,
      ]),
    )
  }

  const kpi = data?.kpi

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Raporlar', 'Müşteri Alacak ve Yaşlandırma Raporu']}
        title="Müşteri Alacak ve Yaşlandırma Raporu"
        badge={{ icon: Hourglass, text: 'Rapor' }}
      />

      <div className="card">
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
              {salesmen.map((s) => (
                <option key={s} value={s}>
                  {s}
                </option>
              ))}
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
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Yükleniyor…' : 'Getir'}
          </button>
          <div className="report-toolbar-actions no-print">
            <button type="button" className="btn btn-secondary" onClick={exportCsv} title="Excel (CSV)">
              <FileSpreadsheet size={14} /> Excel
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()} title="PDF olarak kaydet">
              <Printer size={14} /> PDF
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()}>
              <Printer size={14} /> Yazdır
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Coins size={13} />
              </span>
              Toplam Açık Alacak
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.totalOpenReceivable)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <CalendarClock size={13} />
              </span>
              Vadesi Gelmemiş Alacak
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.notYetDueReceivable)} TRY</div>
          </div>
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-orange">
                <AlertCircle size={13} />
              </span>
              Vadesi Gecikmiş Alacak
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.overdueReceivable)} TRY</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-red">
                <AlertOctagon size={13} />
              </span>
              90+ Gün Yüksek Riskli Alacak
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.highRisk90PlusReceivable)} TRY</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Cari Kodu</th>
                <th>Müşteri Ticari Unvanı</th>
                <th>Tanımlı Risk Limiti</th>
                <th>Toplam Bakiye</th>
                <th>Vadesi Gelmemiş</th>
                <th>1-30 Gün</th>
                <th>31-60 Gün</th>
                <th>61-90 Gün</th>
                <th>90+ Gün</th>
                <th>Ort. Vade Aşılan Gün</th>
                <th className="no-print">İşlemler</th>
              </tr>
            </thead>
            <tbody>
              {(data?.rows ?? []).map((row) => (
                <tr key={row.customerId}>
                  <td>
                    <Link to={`/accounting/reports/ledger?customer_id=${row.customerId}`}>{row.customerCode}</Link>
                  </td>
                  <td>{row.customerName}</td>
                  <td className={row.riskLimitExceeded ? 'cell-danger' : undefined}>{formatMoney(row.riskLimit)}</td>
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'ALL')}>
                      {formatMoney(row.totalBalance)}
                    </button>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'NOT_DUE')}>
                      {formatMoney(row.notYetDue)}
                    </button>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'D1_30')}>
                      {formatMoney(row.bucket1_30)}
                    </button>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'D31_60')}>
                      {formatMoney(row.bucket31_60)}
                    </button>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'D61_90')}>
                      {formatMoney(row.bucket61_90)}
                    </button>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge amount-badge-danger" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'D90_PLUS')}>
                      {formatMoney(row.bucket90Plus)}
                    </button>
                  </td>
                  <td>{row.avgOverdueDays}</td>
                  <td className="no-print" style={{ whiteSpace: 'nowrap' }}>
                    <button
                      type="button"
                      className="btn btn-secondary"
                      disabled
                      title="E-posta/SMS sağlayıcı entegrasyonu bu görev kapsamında henüz yapılandırılmadı (bilinçli kapsam kararı, bkz. PROGRESS.md madde 69)"
                    >
                      Ödeme Hatırlat
                    </button>{' '}
                    <button
                      type="button"
                      className="btn btn-secondary"
                      onClick={() =>
                        exportRowsAsCsv(`ekstre_${row.customerCode}_${baseDate}.csv`, ['Alan', 'Değer'], [
                          ['Cari Kodu', row.customerCode],
                          ['Müşteri', row.customerName],
                          ['Toplam Bakiye', row.totalBalance],
                          ['Vadesi Gelmemiş', row.notYetDue],
                          ['1-30 Gün', row.bucket1_30],
                          ['31-60 Gün', row.bucket31_60],
                          ['61-90 Gün', row.bucket61_90],
                          ['90+ Gün', row.bucket90Plus],
                        ])
                      }
                    >
                      Ekstre İndir
                    </button>
                  </td>
                </tr>
              ))}
              {(!data || data.rows.length === 0) && (
                <tr>
                  <td colSpan={11} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {drilldown && (
        <Modal
          title={`${drilldown.row.customerName} - ${BUCKET_LABELS[drilldown.bucket] ?? 'Tüm Açık Bakiye'}`}
          onClose={() => setDrilldown(null)}
        >
          <table className="items-table">
            <thead>
              <tr>
                <th>Fatura No</th>
                <th>Vade Tarihi</th>
                <th>Vade Aşımı (Gün)</th>
                <th>Kalan Borç</th>
              </tr>
            </thead>
            <tbody>
              {drilldownRows.map((r) => (
                <tr key={r.invoiceId}>
                  <td>{r.invoiceNumber}</td>
                  <td>{r.dueDate}</td>
                  <td>{r.overdueDays > 0 ? r.overdueDays : '-'}</td>
                  <td>{formatMoney(r.remainingBalance)}</td>
                </tr>
              ))}
              {drilldownRows.length === 0 && (
                <tr>
                  <td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bu grupta açık fatura yok.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </Modal>
      )}
    </div>
  )
}
