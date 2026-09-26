import { BarChart3, ChevronDown, ChevronRight, FileSpreadsheet, Percent, Printer, TrendingUp, Users, Wallet, X } from 'lucide-react'
import { Fragment, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Bar, BarChart, Cell, Legend, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { apiClient } from '../../api/client'
import type { B2bCustomerDrillDown, B2bSalesAnalysisResponse, B2bSalesRow, PartyGroup } from '../../api/types'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

const CHART_COLORS = ['#1e3a8a', '#2563eb', '#16a34a', '#ca8a04', '#dc2626', '#0891b2', '#c2410c', '#0ea5e9']
const safePct = (n: unknown) => (Number.isFinite(Number(n)) ? Number(n) : 0)
const ABC_BADGE: Record<string, string> = { A: 'status-badge-green', B: 'status-badge-amber', C: 'status-badge-gray' }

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
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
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
  const [expandedId, setExpandedId] = useState<number | null>(null)
  const [drillDown, setDrillDown] = useState<B2bCustomerDrillDown | null>(null)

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

  const toggleRow = (row: B2bSalesRow) => {
    if (expandedId === row.customerId) { setExpandedId(null); return }
    setExpandedId(row.customerId)
    setDrillDown(null)
    apiClient
      .get<B2bCustomerDrillDown>(`/api/reports/b2b-sales-analysis/customers/${row.customerId}/drilldown`, {
        params: { from, to, currency },
      })
      .then((res) => setDrillDown(res.data))
      .catch(() => setDrillDown(null))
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
        breadcrumb={['Satış Yönetimi', 'Raporlar', 'Müşteri Bazlı Satış Analizi']}
        title="Müşteri Bazlı Satış Analizi (B2B)"
        badge={{ icon: BarChart3, text: 'Rapor' }}
        actions={<SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />}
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
            <DateField value={from}
              onChange={(e) => {
                setFrom(e.target.value)
                setPreset('CUSTOM')
              }} />
          </label>
          <label>
            Bitiş
            <DateField value={to}
              onChange={(e) => {
                setTo(e.target.value)
                setPreset('CUSTOM')
              }} />
          </label>
          {!groupsForbidden && (
            <label>
              Müşteri Grubu/Segmenti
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

        {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue"><Wallet size={13} /></span>
              Net B2B Ciro
            </div>
            <div className="kpi-card-value" style={{ fontSize: '1.5rem' }}>
              {formatMoney(kpi?.netRevenue)} {data?.currency}
            </div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green"><Percent size={13} /></span>
              Toplam İskonto Oranı & Tutarı
            </div>
            <div className="kpi-card-value">%{safePct(kpi?.discountPercentOfSales).toFixed(2)}</div>
            <div className="kpi-card-sub">{formatMoney(kpi?.discountAmount)} {data?.currency}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-orange"><TrendingUp size={13} /></span>
              Toplam İade Oranı & Tutarı
            </div>
            <div className="kpi-card-value">%{safePct(kpi?.returnPercentOfSales).toFixed(2)}</div>
            <div className="kpi-card-sub">{formatMoney(kpi?.returnAmount)} {data?.currency} · Net ciroya oranla</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple"><Users size={13} /></span>
              Aktif B2B Cari & Müşteri Başına Ciro
            </div>
            <div className="kpi-card-value">{kpi?.activeCustomerCount ?? 0} cari</div>
            <div className="kpi-card-sub">{formatMoney(kpi?.revenuePerCustomer)} {data?.currency} / cari · {kpi?.invoiceCount ?? 0} fatura</div>
          </div>
        </div>
        )}

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 'var(--space-5)', marginBottom: 'var(--space-5)' }}>
          <div className="card" style={{ padding: 'var(--space-4)' }}>
            <h4 style={{ marginBottom: 'var(--space-3)' }}>Plasiyer Performansı (Net Ciro)</h4>
            <ResponsiveContainer width="100%" height={280}>
              <BarChart data={data?.salesRepPerformance ?? []} layout="vertical" margin={{ left: 20 }}>
                <XAxis type="number" fontSize={11} tickFormatter={(v) => formatMoney(Number(v))} />
                <YAxis type="category" dataKey="label" fontSize={11} width={110} />
                <Tooltip formatter={(value) => `${formatMoney(Number(value))} ${data?.currency ?? ''}`} />
                <Bar dataKey="netRevenue" fill="#2563eb" name="Net Ciro" />
              </BarChart>
            </ResponsiveContainer>
          </div>
          <div className="card" style={{ padding: 'var(--space-4)' }}>
            <h4 style={{ marginBottom: 'var(--space-3)' }}>Segment Bazlı Ciro Dağılımı</h4>
            <ResponsiveContainer width="100%" height={280}>
              <PieChart>
                <Pie data={data?.segmentBreakdown ?? []} dataKey="netRevenue" nameKey="label" cx="50%" cy="50%" innerRadius={55} outerRadius={95}
                  label={(e: unknown) => `${(e as { label?: string }).label ?? ''} %${safePct((e as { sharePercent?: number }).sharePercent).toFixed(0)}`}>
                  {(data?.segmentBreakdown ?? []).map((_, i) => <Cell key={i} fill={CHART_COLORS[i % CHART_COLORS.length]} />)}
                </Pie>
                <Tooltip formatter={(value) => `${formatMoney(Number(value))} ${data?.currency ?? ''}`} />
                <Legend />
              </PieChart>
            </ResponsiveContainer>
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
                <Fragment key={row.customerId}>
                  <tr key={row.customerId} style={{ cursor: 'pointer' }} onClick={() => toggleRow(row)}>
                    <td>
                      {expandedId === row.customerId ? <ChevronDown size={13} /> : <ChevronRight size={13} />}{' '}
                      <Link className="doc-number-badge" to={`/sales/customers/${row.customerId}/edit`} onClick={(e) => e.stopPropagation()}>
                        {row.customerCode}
                      </Link>
                    </td>
                    <td>{row.customerName}</td>
                    <td>
                      {row.customerGroupName && <span className="status-badge status-default">{row.customerGroupName}</span>}
                      {row.abcClass && <span className={`status-badge ${ABC_BADGE[row.abcClass]}`} style={{ marginLeft: 4 }}>{row.abcClass}</span>}
                    </td>
                    <td>{row.salesmanCode ?? '-'}</td>
                    <td>{row.invoiceCount}</td>
                    <td>{formatMoney(row.grossAmount)}</td>
                    <td>{formatMoney(row.discountAmount)}</td>
                    <td>{formatMoney(row.returnAmount)}</td>
                    <td><strong>{formatMoney(row.netAmount)}</strong></td>
                    <td>%{safePct(row.sharePercent).toFixed(2)}</td>
                  </tr>
                  {expandedId === row.customerId && (
                    <tr key={`${row.customerId}-x`}>
                      <td colSpan={10} style={{ background: 'var(--color-bg-subtle, #f8fafc)' }}>
                        {!drillDown ? (
                          <p className="form-hint">Yükleniyor…</p>
                        ) : (
                          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 'var(--space-4)' }}>
                            <div>
                              <strong>Ürün Kategorileri</strong>
                              <ul style={{ margin: '0.3rem 0', paddingLeft: '1rem' }}>
                                {drillDown.categories.slice(0, 8).map((c, i) => (
                                  <li key={i}>{c.category}: {formatMoney(c.netAmount)}</li>
                                ))}
                                {drillDown.categories.length === 0 && <li className="form-hint">-</li>}
                              </ul>
                            </div>
                            <div>
                              <strong>Dönem Faturaları ({drillDown.invoices.length})</strong>
                              <ul style={{ margin: '0.3rem 0', paddingLeft: '1rem', maxHeight: 140, overflow: 'auto' }}>
                                {drillDown.invoices.map((inv) => (
                                  <li key={inv.invoiceId}>{inv.invoiceNumber} · {inv.invoiceDate} · {formatMoney(inv.netAmountConverted)}</li>
                                ))}
                              </ul>
                            </div>
                            <div>
                              <strong>Vadesi Geçmiş Borç Riski</strong>
                              <p style={{ margin: '0.3rem 0' }}>
                                <span className={`status-badge ${drillDown.overdueRisk.overdueAmount > 0 ? 'status-badge-red' : 'status-badge-green'}`}>
                                  Gecikmiş: {formatMoney(drillDown.overdueRisk.overdueAmount)} {data?.currency}
                                </span>
                              </p>
                              <p className="form-hint">
                                Açık toplam: {formatMoney(drillDown.overdueRisk.openAmount)}
                                {drillDown.overdueRisk.oldestDueDate && ` · En eski vade: ${drillDown.overdueRisk.oldestDueDate}`}
                              </p>
                            </div>
                          </div>
                        )}
                      </td>
                    </tr>
                  )}
                </Fragment>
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
    </div>
  )
}
