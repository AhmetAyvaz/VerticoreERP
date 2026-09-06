import { Clock, FileSpreadsheet, Hourglass, Printer, Receipt, ShieldAlert, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { AgingInvoiceDrilldownRow, PartyGroup, SupplierAgingAnalysisResponse, SupplierAgingRow } from '../../api/types'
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

const PAYMENT_STATUS_LABELS: Record<string, string> = {
  ALL: 'Tümü',
  ONLY_WITH_BALANCE: 'Sadece Borcu Olanlar',
  ONLY_OVERDUE: 'Sadece Vadesi Geçenler',
}

/**
 * bkz. PROGRESS.md - "PURCHASING MODULE REPORTING EXTENSION" master prompt bölüm 2 (Rapor 1:
 * Tedarikçi Borç ve Yaşlandırma Raporu, /purchases/reports/supplier-aging). `AgingAnalysisPage`
 * (madde 69, Satış > Cari Alacak tarafı) ile BİREBİR AYNI mimari - FIFO/Performance Guard için
 * bkz. SupplierAgingAnalysisService (backend) sınıf yorumu.
 *
 * <p>Bilinçli kapsam kararı ("Ödeme Planı Ekle" → `/finance/payment-allocations/new`): SERP'te
 * ayrı bir "Ödeme Planlama" ekranı/route'u YOK - tüm Kasa/Banka çıkışları TEK bir ekrandan
 * (`/finance/transactions/form`) girilir. Bu buton InvoiceListPage.tsx'teki "Tahsilat Ekle"
 * (`partyType`/`partyId`/`amount` query param'larıyla ön-doldurulmuş yönlendirme) ile BİREBİR
 * AYNI, zaten üretimde olan deseni kullanır.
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
  const [drilldown, setDrilldown] = useState<{ row: SupplierAgingRow; bucket: string } | null>(null)
  const [drilldownRows, setDrilldownRows] = useState<AgingInvoiceDrilldownRow[]>([])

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
        r.supplierCode,
        r.supplierName,
        r.totalPayable,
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
        breadcrumb={['Finans Yönetimi', 'Raporlar', 'Tedarikçi Borç ve Yaşlandırma Raporu']}
        title="Tedarikçi Borç ve Yaşlandırma Raporu"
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
              {Object.entries(PAYMENT_STATUS_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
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
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Yükleniyor…' : 'Getir'}
          </button>
          <button
            type="button"
            className="btn btn-secondary"
            title="Filtreleri Temizle"
            onClick={() => {
              setBaseDate(todayLocalDate())
              setPaymentStatus('ALL')
              setSelectedGroupIds([])
              setCurrency('TRY')
            }}
          >
            <X size={14} /> Filtreleri Temizle
          </button>
          <div className="report-toolbar-actions no-print">
            <button type="button" className="btn btn-secondary" onClick={exportCsv} title="Excel (CSV)">
              <FileSpreadsheet size={14} /> Excel
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()} title="PDF olarak kaydet">
              <Printer size={14} /> PDF
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Receipt size={13} />
              </span>
              Toplam Açık Borç
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.totalOpenPayable)} {currency}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Clock size={13} />
              </span>
              Vadesi Gelmemiş Borç
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.notYetDuePayable)} {currency}</div>
          </div>
          <div className="kpi-card kpi-card-warning">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-orange">
                <Hourglass size={13} />
              </span>
              Vadesi Gecikmiş Borç
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.overduePayable)} {currency}</div>
          </div>
          <div className="kpi-card kpi-card-danger">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-red">
                <ShieldAlert size={13} />
              </span>
              90+ Gün Kritik Borç
            </div>
            <div className="kpi-card-value">{formatMoney(kpi?.highRisk90PlusPayable)} {currency}</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Tedarikçi Kodu</th>
                <th>Tedarikçi Ünvanı</th>
                <th>Toplam Borç</th>
                <th>Vadesi Gelmemiş</th>
                <th>1-30 Gün</th>
                <th>31-60 Gün</th>
                <th>61-90 Gün</th>
                <th>90+ Gün</th>
                <th>Ort. Geciken Gün</th>
                <th className="no-print">İşlemler</th>
              </tr>
            </thead>
            <tbody>
              {(data?.rows ?? []).map((row) => (
                <tr key={row.supplierId}>
                  <td>
                    <Link to={`/purchases/suppliers/${row.supplierId}/edit`}>{row.supplierCode}</Link>
                  </td>
                  <td>{row.supplierName}</td>
                  {/* bkz. PROGRESS madde 144/1 - tıklanabilir tutarlar rounded-badge oldu. */}
                  <td style={{ textAlign: 'right' }}>
                    <button type="button" className="amount-badge" title="Detayları görüntüle" onClick={() => openDrilldown(row, 'ALL')}>
                      {formatMoney(row.totalPayable)}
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
                    <button type="button" className="btn btn-secondary" onClick={() => onOdemePlaniEkle(row)}>
                      Ödeme Planı Ekle
                    </button>{' '}
                    <button
                      type="button"
                      className="btn btn-secondary"
                      onClick={() =>
                        exportRowsAsCsv(`ekstre_${row.supplierCode}_${baseDate}.csv`, ['Alan', 'Değer'], [
                          ['Tedarikçi Kodu', row.supplierCode],
                          ['Tedarikçi', row.supplierName],
                          ['Toplam Borç', row.totalPayable],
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
          title={`${drilldown.row.supplierName} - ${BUCKET_LABELS[drilldown.bucket] ?? 'Tüm Açık Borç'}`}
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
