import { BarChart3, FileSpreadsheet, FileText, Percent, Printer, TrendingUp, Wallet, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { B2bCustomerInvoiceRow, B2bSalesAnalysisResponse, B2bSalesRow, PartyGroup } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

type Preset = 'THIS_MONTH' | 'LAST_3_MONTHS' | 'THIS_YEAR' | 'CUSTOM'

function presetRange(preset: Preset): { from: string; to: string } {
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  const year = now.getFullYear()
  const month = now.getMonth()
  switch (preset) {
    case 'LAST_3_MONTHS': {
      const d = new Date(year, month - 2, 1)
      return { from: `${d.getFullYear()}-${pad(d.getMonth() + 1)}-01`, to: todayLocalDate() }
    }
    case 'THIS_YEAR':
      return { from: `${year}-01-01`, to: todayLocalDate() }
    case 'THIS_MONTH':
    default:
      return { from: `${year}-${pad(month + 1)}-01`, to: todayLocalDate() }
  }
}

const INVOICE_TYPE_LABELS: Record<string, string> = { ALL: 'Tümü', CREDIT: 'Açık Hesap', CASH: 'Peşin' }

/**
 * bkz. PROGRESS.md madde 69 - GÖREV "Rapor 1: Müşteri Bazlı Satış Analizi (B2B)"
 * (/reports/b2b-sales-analysis). Eski "/sales/reports" (SalesReportsPage.tsx) sayfasının
 * YERİNE geçer (o dosya kaldırıldı).
 *
 * Bilinçli kapsam kararı: GÖREV'in "Fatura Tipi" filtresindeki "Fason" seçeneği kaldırılmadı -
 * SERP'in mevcut veri modelinde (PaymentType enum'ı) yalnızca CASH/CREDIT (Peşin/Açık Hesap)
 * var, "Fason" (taşeron/dış işletme) ayrı bir iş kavramı ve hiçbir yerde MODELLENMİYOR; filtre
 * bu yüzden Tümü/Açık Hesap/Peşin ile sınırlı tutuldu.
 */
export function B2bSalesAnalysisPage() {
  const [preset, setPreset] = useState<Preset>('THIS_MONTH')
  const [from, setFrom] = useState(() => presetRange('THIS_MONTH').from)
  const [to, setTo] = useState(() => presetRange('THIS_MONTH').to)
  const [groups, setGroups] = useState<PartyGroup[]>([])
  const [groupsForbidden, setGroupsForbidden] = useState(false)
  const [selectedGroupIds, setSelectedGroupIds] = useState<number[]>([])
  const [salesmen, setSalesmen] = useState<string[]>([])
  const [salesmanCode, setSalesmanCode] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [invoiceType, setInvoiceType] = useState('ALL')
  const [sortBy, setSortBy] = useState('netAmount')
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc')
  const [page, setPage] = useState(0)
  const size = 20
  const [data, setData] = useState<B2bSalesAnalysisResponse | null>(null)
  const [loading, setLoading] = useState(false)
  const [detailCustomer, setDetailCustomer] = useState<B2bSalesRow | null>(null)
  const [detailInvoices, setDetailInvoices] = useState<B2bCustomerInvoiceRow[]>([])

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
      .get<B2bSalesAnalysisResponse>('/api/reports/b2b-sales-analysis', {
        params: {
          from,
          to,
          customerGroupIds: selectedGroupIds.length ? selectedGroupIds.join(',') : undefined,
          salesmanCode: salesmanCode || undefined,
          currency,
          invoiceType,
          sortBy,
          sortDir,
          page,
          size,
        },
      })
      .then((res) => setData(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [page, sortBy, sortDir])

  const onPresetChange = (p: Preset) => {
    setPreset(p)
    if (p !== 'CUSTOM') {
      const r = presetRange(p)
      setFrom(r.from)
      setTo(r.to)
    }
  }

  const toggleSort = (col: string) => {
    if (sortBy === col) {
      setSortDir(sortDir === 'asc' ? 'desc' : 'asc')
    } else {
      setSortBy(col)
      setSortDir('desc')
    }
    setPage(0)
  }

  const openCustomerDetail = (row: B2bSalesRow) => {
    setDetailCustomer(row)
    apiClient
      .get<B2bCustomerInvoiceRow[]>(`/api/reports/b2b-sales-analysis/customers/${row.customerId}/invoices`, {
        params: { from, to, currency },
      })
      .then((res) => setDetailInvoices(res.data))
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElements / size)) : 1

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `b2b-satis-analizi_${from}_${to}.csv`,
      ['Cari Kodu', 'Müşteri', 'Grup', 'Plasiyer', 'Fatura Adedi', 'Brüt Tutar', 'İskonto', 'İade', 'Net Ciro', 'Ciro Payı %'],
      data.rows.map((r) => [
        r.customerCode,
        r.customerName,
        r.customerGroupName ?? '',
        r.salesmanCode ?? '',
        r.invoiceCount,
        r.grossAmount,
        r.discountAmount,
        r.returnAmount,
        r.netAmount,
        r.sharePercent,
      ]),
    )
  }

  const kpi = data?.kpi

  return (
    <div>
      <PageHeader
        breadcrumb={['Raporlar']}
        title="Müşteri Bazlı Satış Analizi (B2B)"
        badge={{ icon: BarChart3, text: 'Rapor' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Dönem
            <select value={preset} onChange={(e) => onPresetChange(e.target.value as Preset)}>
              <option value="THIS_MONTH">Bu Ay</option>
              <option value="LAST_3_MONTHS">Son 3 Ay</option>
              <option value="THIS_YEAR">Bu Yıl</option>
              <option value="CUSTOM">Özel Tarih Aralığı</option>
            </select>
          </label>
          <label>
            Başlangıç
            <input
              type="date"
              value={from}
              onChange={(e) => {
                setFrom(e.target.value)
                setPreset('CUSTOM')
              }}
            />
          </label>
          <label>
            Bitiş
            <input
              type="date"
              value={to}
              onChange={(e) => {
                setTo(e.target.value)
                setPreset('CUSTOM')
              }}
            />
          </label>
          {!groupsForbidden && (
            <label>
              Müşteri Grubu/Segmenti
              <select
                multiple
                size={1}
                value={selectedGroupIds.map(String)}
                onChange={(e) => setSelectedGroupIds(Array.from(e.target.selectedOptions).map((o) => Number(o.value)))}
                style={{ minWidth: 160 }}
              >
                {groups.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.name}
                  </option>
                ))}
              </select>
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
          <label>
            Döviz Cinsi
            <select value={currency} onChange={(e) => setCurrency(e.target.value)}>
              <option value="TRY">TRY</option>
              <option value="USD">USD</option>
              <option value="EUR">EUR</option>
            </select>
          </label>
          <label>
            Fatura Tipi
            <select value={invoiceType} onChange={(e) => setInvoiceType(e.target.value)}>
              {Object.entries(INVOICE_TYPE_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => {
              setPage(0)
              load()
            }}
            disabled={loading}
          >
            {loading ? 'Yükleniyor…' : 'Getir'}
          </button>
          <button
            type="button"
            className="btn btn-secondary"
            title="Filtreleri Temizle"
            onClick={() => {
              setPreset('THIS_MONTH')
              const r = presetRange('THIS_MONTH')
              setFrom(r.from)
              setTo(r.to)
              setSelectedGroupIds([])
              setSalesmanCode('')
              setCurrency('TRY')
              setInvoiceType('ALL')
              setPage(0)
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
            <button type="button" className="btn btn-secondary" onClick={() => window.print()}>
              <Printer size={14} /> Yazdır
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <TrendingUp size={13} />
              </span>
              Brüt Satış Tutarı
            </div>
            <div className="kpi-card-value">
              {formatMoney(kpi?.grossSalesAmount)} {data?.currency}
            </div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <Percent size={13} />
              </span>
              Toplam İskonto & İade
            </div>
            <div className="kpi-card-value">
              {formatMoney((kpi?.discountAmount ?? 0) + (kpi?.returnAmount ?? 0))} {data?.currency}
            </div>
            <div className="kpi-card-sub">
              İskonto %{kpi?.discountPercentOfSales ?? 0} · İade %{kpi?.returnPercentOfSales ?? 0}
            </div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Wallet size={13} />
              </span>
              Net Ciro
            </div>
            <div className="kpi-card-value">
              {formatMoney(kpi?.netRevenue)} {data?.currency}
            </div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-yellow">
                <FileText size={13} />
              </span>
              Toplam Fatura Adedi
            </div>
            <div className="kpi-card-value">{kpi?.invoiceCount ?? 0}</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Cari Kodu</th>
                <th className="sortable-th" onClick={() => toggleSort('customerName')}>
                  Müşteri Ticari Unvanı
                </th>
                <th>Müşteri Grubu</th>
                <th>Plasiyer</th>
                <th className="sortable-th" onClick={() => toggleSort('invoiceCount')}>
                  Fatura Adedi
                </th>
                <th className="sortable-th" onClick={() => toggleSort('grossAmount')}>
                  Brüt Tutar
                </th>
                <th className="sortable-th" onClick={() => toggleSort('discountAmount')}>
                  İskonto Tutarı
                </th>
                <th className="sortable-th" onClick={() => toggleSort('returnAmount')}>
                  İade Tutarı
                </th>
                <th className="sortable-th" onClick={() => toggleSort('netAmount')}>
                  Net Ciro {sortBy === 'netAmount' ? (sortDir === 'desc' ? '↓' : '↑') : ''}
                </th>
                <th>Ciro Payı %</th>
              </tr>
            </thead>
            <tbody>
              {(data?.rows ?? []).map((row) => (
                <tr key={row.customerId} style={{ cursor: 'pointer' }} onClick={() => openCustomerDetail(row)}>
                  <td>
                    <Link to={`/sales/customers/${row.customerId}/edit`} onClick={(e) => e.stopPropagation()}>
                      {row.customerCode}
                    </Link>
                  </td>
                  <td>{row.customerName}</td>
                  <td>{row.customerGroupName && <span className="status-badge status-default">{row.customerGroupName}</span>}</td>
                  <td>{row.salesmanCode ?? '-'}</td>
                  <td>{row.invoiceCount}</td>
                  <td>{formatMoney(row.grossAmount)}</td>
                  <td>{formatMoney(row.discountAmount)}</td>
                  <td>{formatMoney(row.returnAmount)}</td>
                  <td>
                    <strong>{formatMoney(row.netAmount)}</strong>
                  </td>
                  <td>%{row.sharePercent}</td>
                </tr>
              ))}
              {(!data || data.rows.length === 0) && (
                <tr>
                  <td colSpan={10} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>

        {data && data.totalElements > size && (
          <div className="report-toolbar" style={{ marginTop: 'var(--space-3)', marginBottom: 0 }}>
            <button type="button" className="btn btn-secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>
              ← Önceki
            </button>
            <span>
              Sayfa {page + 1} / {totalPages}
            </span>
            <button type="button" className="btn btn-secondary" disabled={page + 1 >= totalPages} onClick={() => setPage(page + 1)}>
              Sonraki →
            </button>
          </div>
        )}
      </div>

      {detailCustomer && (
        <Modal title={`${detailCustomer.customerName} - Dönem Faturaları`} onClose={() => setDetailCustomer(null)} wide>
          <table className="items-table">
            <thead>
              <tr>
                <th>Fatura No</th>
                <th>Tarih</th>
                <th>Fatura Tipi</th>
                <th>Para Birimi</th>
                <th>Tutar</th>
                <th>Tutar ({data?.currency})</th>
              </tr>
            </thead>
            <tbody>
              {detailInvoices.map((inv) => (
                <tr key={inv.invoiceId}>
                  <td>{inv.invoiceNumber}</td>
                  <td>{inv.invoiceDate}</td>
                  <td>{inv.paymentType === 'CREDIT' ? 'Açık Hesap' : 'Peşin'}</td>
                  <td>{inv.currency}</td>
                  <td>{formatMoney(inv.netAmount)}</td>
                  <td>{formatMoney(inv.netAmountConverted)}</td>
                </tr>
              ))}
              {detailInvoices.length === 0 && (
                <tr>
                  <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bu dönemde fatura bulunamadı.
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
