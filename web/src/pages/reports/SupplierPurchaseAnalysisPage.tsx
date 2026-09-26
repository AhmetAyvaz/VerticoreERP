import { BarChart3, FileSpreadsheet, FileText, Percent, Printer, TrendingUp, Wallet, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Category, PartyGroup, SupplierPurchaseAnalysisResponse } from '../../api/types'
import { MultiSelectDropdown } from '../../components/MultiSelectDropdown'
import { PageHeader } from '../../components/PageHeader'
import { SummaryToggleButton } from '../../components/SummaryToggleButton'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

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

/**
 * bkz. PROGRESS.md - "PURCHASING MODULE REPORTING EXTENSION" master prompt bölüm 3 (Rapor 2:
 * Tedarikçi Bazlı Satın Alma ve Ürün Analiz Raporu, /purchases/reports/supplier-purchase-
 * analysis). `B2bSalesAnalysisPage` (madde 69, satış tarafı) ile BİREBİR AYNI mimari - "Strict
 * Historical Currency Guard" (her fatura kendi tarihi itibariyle TCMB kuruyla çevrilir) için
 * bkz. SupplierPurchaseAnalysisService (backend) sınıf yorumu.
 */
export function SupplierPurchaseAnalysisPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [preset, setPreset] = useState<Preset>('THIS_MONTH')
  const [from, setFrom] = useState(() => presetRange('THIS_MONTH').from)
  const [to, setTo] = useState(() => presetRange('THIS_MONTH').to)
  const [groups, setGroups] = useState<PartyGroup[]>([])
  const [groupsForbidden, setGroupsForbidden] = useState(false)
  const [selectedGroupIds, setSelectedGroupIds] = useState<number[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  const [categoryId, setCategoryId] = useState('')
  const [currency, setCurrency] = useState('TRY')
  const [sortBy, setSortBy] = useState('netAmount')
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc')
  const [data, setData] = useState<SupplierPurchaseAnalysisResponse | null>(null)
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    apiClient
      .get<PartyGroup[]>('/api/supplier-groups')
      .then((res) => setGroups(res.data))
      .catch(() => setGroupsForbidden(true))
    apiClient.get<Category[]>('/api/inventory/categories').then((res) => setCategories(res.data))
  }, [])

  const load = () => {
    setLoading(true)
    apiClient
      .get<SupplierPurchaseAnalysisResponse>('/api/reports/supplier-purchase-analysis', {
        params: {
          from,
          to,
          supplierGroupIds: selectedGroupIds.length ? selectedGroupIds.join(',') : undefined,
          categoryId: categoryId || undefined,
          currency,
          sortBy,
          sortDir,
        },
      })
      .then((res) => setData(res.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [sortBy, sortDir])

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
  }

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `tedarikci-satinalma-analizi_${from}_${to}.csv`,
      ['Tedarikçi Kodu', 'Tedarikçi', 'Grup', 'Fatura Adedi', 'Brüt Tutar', 'Kazanılan İskonto', 'Tedarikçi İadesi', 'Net Satın Alma', 'Alım Payı %'],
      data.rows.map((r) => [
        r.supplierCode,
        r.supplierName,
        r.supplierGroupName ?? '',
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
        breadcrumb={['Satın Alma Yönetimi', 'Raporlar', 'Tedarikçi Bazlı Satın Alma Analizi']}
        title="Tedarikçi Bazlı Satın Alma ve Ürün Analiz Raporu"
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
              Tedarikçi Grubu
              <MultiSelectDropdown
                options={groups.map((g) => ({ value: g.id!, label: g.name }))}
                value={selectedGroupIds}
                onChange={setSelectedGroupIds}
              />
            </label>
          )}
          <label>
            Ürün / Malzeme Kategorisi
            <select value={categoryId} onChange={(e) => setCategoryId(e.target.value)} style={{ minWidth: 160 }}>
              <option value="">Tümü</option>
              {categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.pathLabel ?? c.name}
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
              setPreset('THIS_MONTH')
              const r = presetRange('THIS_MONTH')
              setFrom(r.from)
              setTo(r.to)
              setSelectedGroupIds([])
              setCategoryId('')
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

        {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <TrendingUp size={13} />
              </span>
              Brüt Satın Alma Tutarı
            </div>
            <div className="kpi-card-value">
              {formatMoney(kpi?.grossPurchaseAmount)} {data?.currency}
            </div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <Percent size={13} />
              </span>
              Alınan İskonto & İade
            </div>
            <div className="kpi-card-value">
              {formatMoney((kpi?.discountAmount ?? 0) + (kpi?.returnAmount ?? 0))} {data?.currency}
            </div>
            <div className="kpi-card-sub">İskonto Oranı %{kpi?.discountPercentOfPurchases ?? 0}</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Wallet size={13} />
              </span>
              Net Satın Alma Hacmi
            </div>
            <div className="kpi-card-value">
              {formatMoney(kpi?.netPurchaseVolume)} {data?.currency}
            </div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-yellow">
                <FileText size={13} />
              </span>
              Gelen Fatura Adedi
            </div>
            <div className="kpi-card-value">{kpi?.invoiceCount ?? 0} Adet</div>
          </div>
        </div>
        )}

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Tedarikçi Kodu</th>
                <th className="sortable-th" onClick={() => toggleSort('supplierName')}>
                  Tedarikçi Ünvanı
                </th>
                <th>Tedarikçi Grubu</th>
                <th className="sortable-th" onClick={() => toggleSort('invoiceCount')}>
                  Fatura Adedi
                </th>
                <th className="sortable-th" onClick={() => toggleSort('grossAmount')}>
                  Brüt Tutar
                </th>
                <th className="sortable-th" onClick={() => toggleSort('discountAmount')}>
                  Kazanılan İskonto
                </th>
                <th className="sortable-th" onClick={() => toggleSort('returnAmount')}>
                  Tedarikçi İadesi
                </th>
                <th className="sortable-th" onClick={() => toggleSort('netAmount')}>
                  Net Satın Alma {sortBy === 'netAmount' ? (sortDir === 'desc' ? '↓' : '↑') : ''}
                </th>
                <th>Alım Payı %</th>
              </tr>
            </thead>
            <tbody>
              {(data?.rows ?? []).map((row) => (
                <tr key={row.supplierId}>
                  <td>
                    <Link className="doc-number-badge" to={`/purchases/suppliers/${row.supplierId}/edit`}>{row.supplierCode}</Link>
                  </td>
                  <td>{row.supplierName}</td>
                  <td>{row.supplierGroupName && <span className="status-badge status-default">{row.supplierGroupName}</span>}</td>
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
                  <td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
