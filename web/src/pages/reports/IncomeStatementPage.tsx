import { FileSpreadsheet, Printer, TrendingUp } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { IncomeStatementResponse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

/**
 * Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi, bkz. AGENT_PROGRESS.md) - önceden
 * `AccountingReportsPage.tsx`nin Gelir Tablosu bölümüydü (PHASE 6, GÖREV §42-45), artık
 * kendi bağımsız sayfası/route'u (`/accounting/reports/income-statement`). Önceden Mizan ile
 * PAYLAŞILAN tarih filtresi artık YOK - ayrı sayfalara bölünmenin doğal bir sonucu olarak
 * kendi bağımsız Başlangıç/Bitiş Tarihi filtresine sahip.
 */
export function IncomeStatementPage() {
  const [incomeStatement, setIncomeStatement] = useState<IncomeStatementResponse | null>(null)
  const [startDate, setStartDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [endDate, setEndDate] = useState(() => todayLocalDate())
  const [hideZero, setHideZero] = useState(true)

  const load = () => {
    apiClient
      .get<IncomeStatementResponse>('/api/accounting/reports/income-statement', { params: { startDate, endDate, hideZero } })
      .then((res) => setIncomeStatement(res.data))
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  // bkz. PROGRESS madde 131 (test.md GAP-08) - Excel (CSV) / PDF (Yazdır) dışa aktarım.
  const exportCsv = () => {
    if (!incomeStatement) return
    exportRowsAsCsv(
      `gelir-tablosu_${startDate}_${endDate}.csv`,
      ['Kod', 'Kalem', 'Tutar'],
      (incomeStatement.lines ?? []).map((l) => [l.code ?? '', l.label, l.amount]),
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Gelir Tablosu']}
        title="Gelir Tablosu"
        badge={{ icon: TrendingUp, text: 'Muhasebe Raporları' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={exportCsv} disabled={!incomeStatement} title="Excel (CSV)">
              <FileSpreadsheet size={14} /> Excel
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()} title="PDF olarak kaydet / Yazdır">
              <Printer size={14} /> Yazdır / PDF
            </button>
          </div>
        }
      />

      <div className="card">
        <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', marginBottom: '0.75rem', alignItems: 'flex-end' }}>
          <label>
            Başlangıç Tarihi
            <DateField value={startDate} onChange={(e) => setStartDate(e.target.value)} />
          </label>
          <label>
            Bitiş Tarihi
            <DateField value={endDate} onChange={(e) => setEndDate(e.target.value)} />
          </label>
          <label className="field-checkbox">
            <input type="checkbox" checked={hideZero} onChange={(e) => setHideZero(e.target.checked)} />
            Sıfır Kalemleri Gizle
          </label>
          <button type="button" className="btn btn-primary" onClick={load}>
            Getir
          </button>
        </div>

        <div style={{ overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Kalem</th>
                <th>Tutar</th>
              </tr>
            </thead>
            <tbody>
              {(incomeStatement?.lines ?? []).map((line, i) => (
                <tr key={i} style={line.subtotal ? { fontWeight: 700, background: 'var(--color-surface-alt, #f5f5f5)' } : undefined}>
                  <td>
                    {line.code && <span className="form-hint">({line.code}) </span>}
                    {line.label}
                  </td>
                  <td>{money(line.amount)}</td>
                </tr>
              ))}
              {(!incomeStatement || incomeStatement.lines.length === 0) && (
                <tr>
                  <td colSpan={2} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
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
