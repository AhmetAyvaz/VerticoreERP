import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { HrCostAnalysisResponse } from '../../api/types'
import { Award, Calculator, FileSpreadsheet, Percent, PieChart as PieChartIcon, Printer } from 'lucide-react'
import { Cell, Legend, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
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

const PIE_COLORS = ['#1e3a8a', '#2563eb', '#16a34a', '#ca8a04', '#dc2626', '#0891b2', '#c2410c', '#0ea5e9']

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.D (Personel Maliyet & Departman
 * Analizi). Grafik kütüphanesi bu görev kapsamında EKLENDİ (proje önceden hiçbir grafik
 * kütüphanesi KULLANMIYORDU - `recharts`, GÖREV'in kendi önerdiği iki seçenekten biri, npm ile
 * eklendi; PDF/Excel export'ların aksine burada makul bir "kütüphanesiz" ikame YOKTU).
 */
export function HrCostAnalysisPage() {
  const [summaryCollapsed, setSummaryCollapsed] = useState(true)
  const [preset, setPreset] = useState<Preset>('LAST_3_MONTHS')
  const [from, setFrom] = useState(() => presetRange('LAST_3_MONTHS').from)
  const [to, setTo] = useState(() => presetRange('LAST_3_MONTHS').to)
  const [comparison, setComparison] = useState<'NONE' | 'PREVIOUS_PERIOD'>('NONE')
  const [data, setData] = useState<HrCostAnalysisResponse | null>(null)
  const [comparisonData, setComparisonData] = useState<HrCostAnalysisResponse | null>(null)
  const [loading, setLoading] = useState(false)

  const load = (f = from, t = to, cmp = comparison) => {
    setLoading(true)
    const requests = [apiClient.get<HrCostAnalysisResponse>('/api/hr/reports/cost-analysis', { params: { startDate: f, endDate: t } })]
    if (cmp === 'PREVIOUS_PERIOD') {
      const start = new Date(f)
      const end = new Date(t)
      const lengthMs = end.getTime() - start.getTime()
      const cEnd = new Date(start.getTime() - 24 * 60 * 60 * 1000)
      const cStart = new Date(cEnd.getTime() - lengthMs)
      requests.push(
        apiClient.get<HrCostAnalysisResponse>('/api/hr/reports/cost-analysis', {
          params: { startDate: cStart.toISOString().slice(0, 10), endDate: cEnd.toISOString().slice(0, 10) },
        }),
      )
    }
    Promise.all(requests)
      .then(([res, cmpRes]) => {
        setData(res.data)
        setComparisonData(cmpRes ? cmpRes.data : null)
      })
      .finally(() => setLoading(false))
  }

  useEffect(load, []) // eslint-disable-line react-hooks/exhaustive-deps

  const onPresetChange = (p: Preset) => {
    setPreset(p)
    const range = presetRange(p)
    setFrom(range.from)
    setTo(range.to)
    load(range.from, range.to)
  }

  const clearFilters = () => {
    setPreset('LAST_3_MONTHS')
    const range = presetRange('LAST_3_MONTHS')
    setFrom(range.from)
    setTo(range.to)
    setComparison('NONE')
    load(range.from, range.to, 'NONE')
  }

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `personel_maliyet_departman_analizi_${from}_${to}.csv`,
      ['Departman', 'Personel Sayısı', 'Toplam Net Maaş', 'Toplam Mesai/Prim', 'SGK & Vergi', 'Toplam İşveren Maliyeti', 'Bütçe Payı %'],
      data.departments.map((d) => [
        d.department,
        d.employeeCount,
        d.totalNetSalary,
        d.totalOvertimePrim,
        d.totalSgkAndTax,
        d.totalEmployerCost,
        d.budgetSharePct,
      ]),
    )
  }

  const costDelta =
    data && comparisonData && comparisonData.totalCost !== 0
      ? ((data.totalCost - comparisonData.totalCost) / comparisonData.totalCost) * 100
      : null

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'Raporlar', 'Personel Maliyet & Departman Analizi']}
        title="Personel Maliyet & Departman Analizi"
        badge={{ icon: PieChartIcon, text: 'Rapor' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <SummaryToggleButton collapsed={summaryCollapsed} onToggle={() => setSummaryCollapsed((v) => !v)} />
            <button type="button" className="btn btn-primary" onClick={() => load()} disabled={loading}>
          {loading ? 'Yukleniyor…' : 'Getir'}
        </button>
          </div>
        }
      />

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
        <label>
          Karşılaştırma
          <select value={comparison} onChange={(e) => setComparison(e.target.value as typeof comparison)}>
            <option value="NONE">Yok</option>
            <option value="PREVIOUS_PERIOD">Önceki Dönem ile</option>
          </select>
        </label>
        <button type="button" className="btn btn-secondary" onClick={clearFilters}>
          Filtreleri Temizle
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

      <div className="card">

        {!summaryCollapsed && (
        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <PieChartIcon size={13} />
              </span>
              Dönem Toplam IK Maliyeti
            </div>
            <div className="kpi-card-value">{formatMoney(data?.totalCost)} TRY</div>
            {costDelta != null && (
              <div className="kpi-card-sub" style={{ color: costDelta >= 0 ? 'var(--color-danger)' : 'var(--color-success)' }}>
                {costDelta >= 0 ? '+' : ''}
                {costDelta.toFixed(1)}% onceki doneme gore
              </div>
            )}
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <Calculator size={13} />
              </span>
              Kisi Başı Ortalama Maliyet
            </div>
            <div className="kpi-card-value">{formatMoney(data?.avgCostPerEmployee)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-orange">
                <Award size={13} />
              </span>
              En Yüksek Maliyetli Departman
            </div>
            <div className="kpi-card-value" style={{ fontSize: '1.1rem' }}>
              {data?.topDepartment ?? '-'}
            </div>
            <div className="kpi-card-sub">{formatMoney(data?.topDepartmentCost)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <Percent size={13} />
              </span>
              Mesai / Prim Oranı
            </div>
            <div className="kpi-card-value">%{(data?.overtimeRatioPct ?? 0).toFixed(2)}</div>
          </div>
        </div>
        )}

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 'var(--space-5)', marginBottom: 'var(--space-6)' }}>
          <div className="card" style={{ padding: 'var(--space-4)' }}>
            <h4 style={{ marginBottom: 'var(--space-3)' }}>Departman Bazlı Maliyet Dağılımı</h4>
            <ResponsiveContainer width="100%" height={280}>
              <PieChart>
                <Pie
                  data={data?.departments ?? []}
                  dataKey="totalEmployerCost"
                  nameKey="department"
                  cx="50%"
                  cy="50%"
                  outerRadius={100}
                  label={(entry: unknown) => (entry as { department?: string }).department ?? ''}
                >
                  {(data?.departments ?? []).map((_, i) => (
                    <Cell key={i} fill={PIE_COLORS[i % PIE_COLORS.length]} />
                  ))}
                </Pie>
                <Tooltip formatter={(value) => `${formatMoney(Number(value))} TRY`} />
                <Legend />
              </PieChart>
            </ResponsiveContainer>
          </div>
          <div className="card" style={{ padding: 'var(--space-4)' }}>
            <h4 style={{ marginBottom: 'var(--space-3)' }}>Aylık Maliyet Trendi</h4>
            <ResponsiveContainer width="100%" height={280}>
              <LineChart data={data?.monthlyTrend ?? []}>
                <XAxis dataKey="month" fontSize={12} />
                <YAxis fontSize={12} />
                <Tooltip formatter={(value) => `${formatMoney(Number(value))} TRY`} />
                <Line type="monotone" dataKey="totalEmployerCost" stroke="#2563eb" strokeWidth={2} name="İşveren Maliyeti" />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Departman</th>
                <th style={{ textAlign: 'center' }}>Personel Sayısı</th>
                <th style={{ textAlign: 'right' }}>Toplam Net Maaş</th>
                <th style={{ textAlign: 'right' }}>Toplam Mesai/Prim</th>
                <th style={{ textAlign: 'right' }}>SGK & Vergi</th>
                <th style={{ textAlign: 'right' }}>Toplam İşveren Maliyeti</th>
                <th style={{ textAlign: 'right' }}>Bütçe Payı (%)</th>
              </tr>
            </thead>
            <tbody>
              {(!data || data.departments.length === 0) && (
                <tr>
                  <td colSpan={7} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bu dönemde tahakkuk verisi bulunamadı.
                  </td>
                </tr>
              )}
              {data?.departments.map((d) => (
                <tr key={d.department}>
                  <td>{d.department}</td>
                  <td style={{ textAlign: 'center' }}>{d.employeeCount}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(d.totalNetSalary)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(d.totalOvertimePrim)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(d.totalSgkAndTax)}</td>
                  <td style={{ textAlign: 'right' }}>
                    <strong>{formatMoney(d.totalEmployerCost)}</strong>
                  </td>
                  <td style={{ textAlign: 'right' }}>%{d.budgetSharePct.toFixed(2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
