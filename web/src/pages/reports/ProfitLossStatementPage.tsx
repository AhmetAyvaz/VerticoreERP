import { Fragment, useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { ProfitLossStatementResponse } from '../../api/types'
import { BarChart3, ChevronDown, ChevronRight, DollarSign, FileSpreadsheet, Printer, TrendingDown, TrendingUp } from 'lucide-react'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

type Preset = 'THIS_MONTH' | 'THIS_QUARTER' | 'THIS_YEAR' | 'CUSTOM'
type ComparisonMode = 'NONE' | 'PREVIOUS_YEAR' | 'PREVIOUS_PERIOD'

function presetRange(preset: Preset): { from: string; to: string } {
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  const year = now.getFullYear()
  const month = now.getMonth()
  switch (preset) {
    case 'THIS_QUARTER': {
      const quarterStartMonth = Math.floor(month / 3) * 3
      return { from: `${year}-${pad(quarterStartMonth + 1)}-01`, to: todayLocalDate() }
    }
    case 'THIS_YEAR':
      return { from: `${year}-01-01`, to: todayLocalDate() }
    case 'THIS_MONTH':
    default:
      return { from: `${year}-${pad(month + 1)}-01`, to: todayLocalDate() }
  }
}

/** {@code from}/{@code to} (YYYY-MM-DD) için karşılaştırma dönemi aralığını hesaplar. */
function comparisonRange(mode: ComparisonMode, from: string, to: string): { from: string; to: string } | null {
  if (mode === 'NONE' || !from || !to) return null
  const start = new Date(from)
  const end = new Date(to)
  if (mode === 'PREVIOUS_YEAR') {
    const cStart = new Date(start)
    cStart.setFullYear(cStart.getFullYear() - 1)
    const cEnd = new Date(end)
    cEnd.setFullYear(cEnd.getFullYear() - 1)
    return { from: cStart.toISOString().slice(0, 10), to: cEnd.toISOString().slice(0, 10) }
  }
  // PREVIOUS_PERIOD - aynı uzunlukta, hemen öncesindeki dönem.
  const lengthMs = end.getTime() - start.getTime()
  const cEnd = new Date(start.getTime() - 24 * 60 * 60 * 1000)
  const cStart = new Date(cEnd.getTime() - lengthMs)
  return { from: cStart.toISOString().slice(0, 10), to: cEnd.toISOString().slice(0, 10) }
}

/**
 * bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2.D (Ekran 4 - Gelir-Gider
 * ve Özet Gelir Tablosu / P&L). Hesaplama motoru için bkz. `FinanceStatementService.java` sınıf
 * yorumu (mevcut, doğrulanmış `ProfitLossCalculationService`i yeniden kullanır - Muhasebe'nin
 * "Gelir Tablosu"ndan (`/accounting/reports/income-statement`, 9 kova, tam yasal format) AYRI,
 * bu ekrana özel sadeleştirilmiş 5 adımlı yapı).
 *
 * <p>"Accordion Tree Layout": 3 alt-toplam satırı (Net Satışlar/Brüt Kâr/Net Faaliyet Kârı)
 * kendi detay kalemlerini (60+61 / 62 / 63) açıp kapatabilir bir ok ikonuyla gösterir/gizler.
 */
export function ProfitLossStatementPage() {
  const [preset, setPreset] = useState<Preset>('THIS_YEAR')
  const [from, setFrom] = useState(() => presetRange('THIS_YEAR').from)
  const [to, setTo] = useState(() => presetRange('THIS_YEAR').to)
  const [comparisonMode, setComparisonMode] = useState<ComparisonMode>('NONE')
  const [data, setData] = useState<ProfitLossStatementResponse | null>(null)
  const [loading, setLoading] = useState(false)
  const [expanded, setExpanded] = useState<Set<number>>(new Set([0, 1, 2]))

  const load = (f = from, t = to, cMode = comparisonMode) => {
    setLoading(true)
    const cmp = comparisonRange(cMode, f, t)
    apiClient
      .get<ProfitLossStatementResponse>('/api/finance/reports/profit-loss-statement', {
        params: {
          startDate: f,
          endDate: t,
          comparisonStartDate: cmp?.from,
          comparisonEndDate: cmp?.to,
        },
      })
      .then((res) => setData(res.data))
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
    setPreset('THIS_YEAR')
    const range = presetRange('THIS_YEAR')
    setFrom(range.from)
    setTo(range.to)
    setComparisonMode('NONE')
    load(range.from, range.to, 'NONE')
  }

  const toggleSection = (idx: number) => {
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(idx)) next.delete(idx)
      else next.add(idx)
      return next
    })
  }

  const exportCsv = () => {
    if (!data) return
    exportRowsAsCsv(
      `gelir_gider_tablosu_${from}_${to}.csv`,
      ['Kalem', 'Tutar', 'Karşılaştırma Tutarı'],
      data.lines.map((l) => [l.label, l.amount, l.comparisonAmount ?? '']),
    )
  }

  const netProfitPositive = (data?.netProfit ?? 0) >= 0

  // Sabit satir sirasi (bkz. FinanceStatementService#profitLossStatement): 0=60,1=61,
  // 2=NetSatislar(subtotal),3=62,4=BrutKar(subtotal),5=63,6=NetKar(subtotal).
  const lines = data?.lines ?? []
  const sections = [
    { subtotalIndex: 2, detailIndexes: [0, 1] },
    { subtotalIndex: 4, detailIndexes: [3] },
    { subtotalIndex: 6, detailIndexes: [5] },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yönetimi', 'Raporlar', 'Gelir - Gider ve Özet Gelir Tablosu']}
        title="Gelir - Gider ve Özet Gelir Tablosu"
        badge={{ icon: BarChart3, text: 'Rapor' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Dönem
            <select value={preset} onChange={(e) => onPresetChange(e.target.value as Preset)}>
              <option value="THIS_MONTH">Bu Ay</option>
              <option value="THIS_QUARTER">Bu Çeyrek</option>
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
          <label>
            Karşılaştırma Dönemi
            <select value={comparisonMode} onChange={(e) => setComparisonMode(e.target.value as ComparisonMode)}>
              <option value="NONE">Yok</option>
              <option value="PREVIOUS_YEAR">Önceki Yıl</option>
              <option value="PREVIOUS_PERIOD">Önceki Dönem</option>
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={() => load()} disabled={loading}>
            {loading ? 'Yükleniyor…' : 'Getir'}
          </button>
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

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <TrendingUp size={13} />
              </span>
              Net Satış Gelirleri
            </div>
            <div className="kpi-card-value">{formatMoney(data?.netSales)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-red">
                <TrendingDown size={13} />
              </span>
              Satılan Malın Maliyeti (STMM)
            </div>
            <div className="kpi-card-value">{formatMoney(data?.cogs)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <BarChart3 size={13} />
              </span>
              Brüt Faaliyet Kârı
            </div>
            <div className="kpi-card-value">{formatMoney(data?.grossProfit)} TRY</div>
            <div className="kpi-card-sub">Kâr Marjı: %{(data?.grossMarginPct ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}</div>
          </div>
          <div className={`kpi-card ${netProfitPositive ? '' : 'kpi-card-danger'}`}>
            <div className="kpi-card-label">
              <span className={`kpi-card-icon ${netProfitPositive ? 'kpi-card-icon-green' : 'kpi-card-icon-red'}`}>
                <DollarSign size={13} />
              </span>
              Net Kâr / Zarar
            </div>
            <div className="kpi-card-value">{formatMoney(data?.netProfit)} TRY</div>
          </div>
        </div>

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Kalem</th>
                <th style={{ textAlign: 'right' }}>Tutar</th>
                {comparisonMode !== 'NONE' && <th style={{ textAlign: 'right' }}>Karşılaştırma Dönemi</th>}
              </tr>
            </thead>
            <tbody>
              {lines.length === 0 && (
                <tr>
                  <td colSpan={comparisonMode !== 'NONE' ? 3 : 2} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
              {sections.map((section, sIdx) => {
                const subtotalLine = lines[section.subtotalIndex]
                if (!subtotalLine) return null
                const isOpen = expanded.has(sIdx)
                return (
                  <Fragment key={`section-${sIdx}`}>
                    {section.detailIndexes.map((di) => {
                      const line = lines[di]
                      if (!line || !isOpen) return null
                      return (
                        <tr key={`detail-${di}`}>
                          <td style={{ paddingLeft: '2rem', color: 'var(--color-text-muted)' }}>
                            {line.code && <span className="form-hint">({line.code}) </span>}
                            {line.label}
                          </td>
                          <td style={{ textAlign: 'right' }}>{formatMoney(line.amount)}</td>
                          {comparisonMode !== 'NONE' && <td style={{ textAlign: 'right' }}>{formatMoney(line.comparisonAmount)}</td>}
                        </tr>
                      )
                    })}
                    <tr key={`subtotal-${sIdx}`} style={{ fontWeight: 700, background: 'var(--color-surface-alt, #f5f5f5)', cursor: 'pointer' }} onClick={() => toggleSection(sIdx)}>
                      <td>
                        {isOpen ? <ChevronDown size={14} /> : <ChevronRight size={14} />} {subtotalLine.label}
                      </td>
                      <td style={{ textAlign: 'right' }}>{formatMoney(subtotalLine.amount)}</td>
                      {comparisonMode !== 'NONE' && <td style={{ textAlign: 'right' }}>{formatMoney(subtotalLine.comparisonAmount)}</td>}
                    </tr>
                  </Fragment>
                )
              })}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
