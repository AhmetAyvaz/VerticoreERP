import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { PayrollLine, PayrollPeriod } from '../../api/types'
import { Building, CheckCircle2, FileSpreadsheet, Printer, TrendingUp, Wallet, Zap } from 'lucide-react'
import { PageHeader } from '../../components/PageHeader'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

const MONTH_LABELS = ['Ocak', 'Subat', 'Mart', 'Nisan', 'Mayis', 'Haziran', 'Temmuz', 'Agustos', 'Eylul', 'Ekim', 'Kasim', 'Aralik']

/**
 * bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ..." master prompt bölüm 3.C (Aylık Bordro & Maaş Tahakkuk
 * Listesi). Tahakkuk formülü ve Finans/Muhasebe Entegrasyonu ("[⚡ Finansa Tahakkuk Ettir]") için
 * bkz. `PayrollService`/`PayrollLine.java` sınıf yorumları (backend).
 */
export function PayrollPage() {
  const now = new Date()
  const [periods, setPeriods] = useState<PayrollPeriod[]>([])
  const [year, setYear] = useState(now.getFullYear())
  const [month, setMonth] = useState(now.getMonth() + 1)
  const [current, setCurrent] = useState<PayrollPeriod | null>(null)
  const [loading, setLoading] = useState(false)
  const [departmentFilter, setDepartmentFilter] = useState('')
  const [historyStatusFilter, setHistoryStatusFilter] = useState('')

  const loadPeriods = () => apiClient.get<PayrollPeriod[]>('/api/hr/payroll/periods').then((res) => setPeriods(res.data))

  useEffect(() => {
    loadPeriods()
  }, [])

  const loadCurrent = () => {
    setLoading(true)
    apiClient
      .post<PayrollPeriod>('/api/hr/payroll/periods/generate', null, { params: { year, month } })
      .then((res) => {
        setCurrent(res.data)
        loadPeriods()
      })
      .finally(() => setLoading(false))
  }

  const clearFilters = () => {
    setYear(now.getFullYear())
    setMonth(now.getMonth() + 1)
    setDepartmentFilter('')
    setHistoryStatusFilter('')
  }

  const lines = current?.lines ?? []
  const departments = useMemo(() => Array.from(new Set(lines.map((l) => l.department).filter(Boolean))) as string[], [lines])
  const filteredLines = useMemo(
    () => (departmentFilter ? lines.filter((l) => l.department === departmentFilter) : lines),
    [lines, departmentFilter],
  )

  const kpi = useMemo(
    () => ({
      totalEmployerCost: filteredLines.reduce((sum, l) => sum + l.employerCost, 0),
      totalNetPayable: filteredLines.reduce((sum, l) => sum + l.netPayable, 0),
      totalOvertimePrim: filteredLines.reduce((sum, l) => sum + l.overtimeBonus, 0),
    }),
    [filteredLines],
  )

  const filteredHistory = useMemo(
    () => (historyStatusFilter ? periods.filter((p) => p.status === historyStatusFilter) : periods),
    [periods, historyStatusFilter],
  )

  const updateLine = async (
    line: PayrollLine,
    field: 'overtimeBonus' | 'advanceDeduction' | 'overtime50Hours' | 'overtime100Hours' | 'garnishmentDeduction',
    value: number,
  ) => {
    const updated = { ...line, [field]: value }
    setCurrent((prev) => (prev ? { ...prev, lines: prev.lines?.map((l) => (l.id === line.id ? updated : l)) } : prev))
    const res = await apiClient.put<PayrollLine>(`/api/hr/payroll/lines/${line.id}`, {
      overtimeBonus: updated.overtimeBonus,
      advanceDeduction: updated.advanceDeduction,
      overtime50Hours: updated.overtime50Hours ?? 0,
      overtime100Hours: updated.overtime100Hours ?? 0,
      garnishmentDeduction: updated.garnishmentDeduction ?? 0,
    })
    setCurrent((prev) => (prev ? { ...prev, lines: prev.lines?.map((l) => (l.id === line.id ? res.data : l)) } : prev))
  }

  const postToFinance = async () => {
    if (!current?.id) return
    if (!window.confirm(`${year}-${String(month).padStart(2, '0')} donemi Finansa tahakkuk ettirilsin mi? Bu islem GERI ALINAMAZ.`)) return
    const res = await apiClient.post<PayrollPeriod>(`/api/hr/payroll/periods/${current.id}/post-to-finance`)
    setCurrent(res.data)
    loadPeriods()
  }

  const exportBankEft = () =>
    exportRowsAsCsv(
      `banka_eft_listesi_${year}_${String(month).padStart(2, '0')}.csv`,
      ['Ad Soyad', 'IBAN', 'Net Odeme Tutari'],
      filteredLines.map((l) => [l.employeeName ?? '', l.iban ?? '', l.netPayable]),
    )

  const exportCsv = () =>
    exportRowsAsCsv(
      `bordro_${year}_${String(month).padStart(2, '0')}.csv`,
      [
        'Personel', 'Departman', 'Brut', 'FM %50 Saat', 'FM %100 Saat', 'FM Tutari', 'Prim/Ikramiye',
        'SGK Isci', 'Issizlik Isci', 'GV Matrahi', 'Kumulatif GV Matrahi', 'Gelir V.', 'Asg. Ucret GV Ist.',
        'Damga V.', 'Asg. Ucret DV Ist.', 'Engellilik Ind.', 'BES', 'Icra', 'Avans', 'Eksik Gun',
        'Toplam SGK (isci+isveren)', 'Odenecek Net', 'Isveren Maliyeti',
      ],
      filteredLines.map((l) => [
        l.employeeName ?? '',
        l.department ?? '',
        l.grossSalary ?? 0,
        l.overtime50Hours ?? 0,
        l.overtime100Hours ?? 0,
        l.overtimeAmount ?? 0,
        l.overtimeBonus,
        l.sgkEmployee ?? 0,
        l.unemploymentEmployee ?? 0,
        l.incomeTaxBase ?? 0,
        l.incomeTaxBaseCumulative ?? 0,
        l.incomeTax ?? 0,
        l.minwageIncomeTaxExemption ?? 0,
        l.stampTax ?? 0,
        l.minwageStampTaxExemption ?? 0,
        l.disabilityDeduction ?? 0,
        l.besDeduction ?? 0,
        l.garnishmentDeduction ?? 0,
        l.advanceDeduction,
        l.missingDayDeduction,
        l.sgkEmployer,
        l.netPayable,
        l.employerCost,
      ]),
    )

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Aylik Bordro & Maas Tahakkuk Listesi']}
        title="Aylik Bordro & Maas Tahakkuk Listesi"
        badge={{ icon: Wallet, text: 'Bordro Yonetimi' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Yil
            <select value={year} onChange={(e) => setYear(Number(e.target.value))}>
              {[now.getFullYear() - 1, now.getFullYear(), now.getFullYear() + 1].map((y) => (
                <option key={y} value={y}>
                  {y}
                </option>
              ))}
            </select>
          </label>
          <label>
            Ay
            <select value={month} onChange={(e) => setMonth(Number(e.target.value))}>
              {MONTH_LABELS.map((label, i) => (
                <option key={label} value={i + 1}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label>
            Departman
            <select value={departmentFilter} onChange={(e) => setDepartmentFilter(e.target.value)}>
              <option value="">Tumu</option>
              {departments.map((d) => (
                <option key={d} value={d}>
                  {d}
                </option>
              ))}
            </select>
          </label>
          <label>
            Tahakkuk Durumu (Gecmis)
            <select value={historyStatusFilter} onChange={(e) => setHistoryStatusFilter(e.target.value)}>
              <option value="">Tumu</option>
              <option value="POSTED_TO_FINANCE">Tahakkuk Edenler</option>
              <option value="DRAFT">Bekleyenler</option>
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={loadCurrent} disabled={loading}>
            {loading ? 'Yukleniyor…' : 'Getir'}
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
              <Printer size={14} /> Yazdir
            </button>
          </div>
        </div>

        <div className="kpi-grid">
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-purple">
                <Building size={13} />
              </span>
              Toplam Isveren Maliyeti
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalEmployerCost)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-green">
                <Wallet size={13} />
              </span>
              Odenecek Toplam Net Maas
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalNetPayable)} TRY</div>
          </div>
          <div className="kpi-card">
            <div className="kpi-card-label">
              <span className="kpi-card-icon kpi-card-icon-blue">
                <TrendingUp size={13} />
              </span>
              Toplam Mesai / Prim Odemesi
            </div>
            <div className="kpi-card-value">{formatMoney(kpi.totalOvertimePrim)} TRY</div>
          </div>
          <div className={`kpi-card ${current?.status === 'POSTED_TO_FINANCE' ? '' : 'kpi-card-warning'}`}>
            <div className="kpi-card-label">
              <span className={`kpi-card-icon ${current?.status === 'POSTED_TO_FINANCE' ? 'kpi-card-icon-green' : 'kpi-card-icon-yellow'}`}>
                <CheckCircle2 size={13} />
              </span>
              Odeme / Tahakkuk Durumu
            </div>
            <div className="kpi-card-value" style={{ fontSize: '1rem' }}>
              {current ? (current.status === 'POSTED_TO_FINANCE' ? 'TAHAKKUK ETTI' : 'BEKLIYOR') : '-'}
            </div>
          </div>
        </div>

        {current && (
          <div className="report-toolbar-actions no-print" style={{ marginBottom: 'var(--space-4)' }}>
            <button type="button" className="btn btn-primary" onClick={postToFinance} disabled={current.status === 'POSTED_TO_FINANCE'}>
              <Zap size={14} /> Finansa Tahakkuk Ettir
            </button>
            <button type="button" className="btn btn-secondary" onClick={exportBankEft}>
              <FileSpreadsheet size={14} /> Banka EFT Listesi Al (Excel)
            </button>
          </div>
        )}

        <p style={{ fontSize: '0.8rem', color: 'var(--color-text-muted)', marginBottom: 'var(--space-2)' }}>
          Yasal brütten hesap: SGK İşçi %14 + İşsizlik %1, kümülatif artan-oranlı gelir vergisi, damga vergisi %0,759,
          asgari ücret gelir/damga vergisi istisnası, engellilik indirimi ve BES otomatik katılım kesintisi dahildir.
          Fazla mesai saatleri Puantaj ekranından da beslenebilir.
        </p>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Personel</th>
                <th>Departman</th>
                <th style={{ textAlign: 'right' }}>Brut</th>
                <th style={{ textAlign: 'right' }}>FM %50 (saat)</th>
                <th style={{ textAlign: 'right' }}>FM %100 (saat)</th>
                <th style={{ textAlign: 'right' }}>Prim/Ikramiye</th>
                <th style={{ textAlign: 'right' }}>SGK Isci</th>
                <th style={{ textAlign: 'right' }}>Issizlik Isci</th>
                <th style={{ textAlign: 'right' }}>GV Matrahi</th>
                <th style={{ textAlign: 'right' }}>Gelir V. (net)</th>
                <th style={{ textAlign: 'right' }}>Damga V. (net)</th>
                <th style={{ textAlign: 'right' }}>Asg. Ucret Ist.</th>
                <th style={{ textAlign: 'right' }}>BES</th>
                <th style={{ textAlign: 'right' }}>Icra</th>
                <th style={{ textAlign: 'right' }}>Avans</th>
                <th style={{ textAlign: 'right' }}>Eksik Gun</th>
                <th style={{ textAlign: 'right' }}>Odenecek Net</th>
                <th style={{ textAlign: 'right' }}>Isveren Maliyeti</th>
              </tr>
            </thead>
            <tbody>
              {!current && (
                <tr>
                  <td colSpan={18} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bir donem secip "Getir"e basin.
                  </td>
                </tr>
              )}
              {current && filteredLines.length === 0 && (
                <tr>
                  <td colSpan={18} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bu donemde aktif personel bulunamadi.
                  </td>
                </tr>
              )}
              {filteredLines.map((l) => {
                const locked = current?.status === 'POSTED_TO_FINANCE'
                const incomeTaxNet = Math.max(0, (l.incomeTax ?? 0) - (l.minwageIncomeTaxExemption ?? 0))
                const stampTaxNet = Math.max(0, (l.stampTax ?? 0) - (l.minwageStampTaxExemption ?? 0))
                return (
                  <tr key={l.id}>
                    <td>{l.employeeName}</td>
                    <td>{l.department ?? '-'}</td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(l.grossSalary ?? 0)}</td>
                    <td style={{ textAlign: 'right' }}>
                      <input type="number" step="0.5" disabled={locked} style={{ width: '70px', textAlign: 'right' }}
                        value={l.overtime50Hours ?? 0}
                        onChange={(e) => updateLine(l, 'overtime50Hours', Number(e.target.value))} />
                    </td>
                    <td style={{ textAlign: 'right' }}>
                      <input type="number" step="0.5" disabled={locked} style={{ width: '70px', textAlign: 'right' }}
                        value={l.overtime100Hours ?? 0}
                        onChange={(e) => updateLine(l, 'overtime100Hours', Number(e.target.value))} />
                    </td>
                    <td style={{ textAlign: 'right' }}>
                      <input type="number" step="0.01" disabled={locked} style={{ width: '90px', textAlign: 'right' }}
                        value={l.overtimeBonus}
                        onChange={(e) => updateLine(l, 'overtimeBonus', Number(e.target.value))} />
                    </td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(l.sgkEmployee ?? 0)}</td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(l.unemploymentEmployee ?? 0)}</td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(l.incomeTaxBase ?? 0)}</td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(incomeTaxNet)}</td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(stampTaxNet)}</td>
                    <td style={{ textAlign: 'right' }} className={(l.minwageIncomeTaxExemption ?? 0) > 0 ? 'cell-success' : undefined}>
                      {formatMoney((l.minwageIncomeTaxExemption ?? 0) + (l.minwageStampTaxExemption ?? 0))}
                    </td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(l.besDeduction ?? 0)}</td>
                    <td style={{ textAlign: 'right' }}>
                      <input type="number" step="0.01" disabled={locked} style={{ width: '90px', textAlign: 'right' }}
                        value={l.garnishmentDeduction ?? 0}
                        onChange={(e) => updateLine(l, 'garnishmentDeduction', Number(e.target.value))} />
                    </td>
                    <td style={{ textAlign: 'right' }}>
                      <input type="number" step="0.01" disabled={locked} style={{ width: '90px', textAlign: 'right' }}
                        value={l.advanceDeduction}
                        onChange={(e) => updateLine(l, 'advanceDeduction', Number(e.target.value))} />
                    </td>
                    <td style={{ textAlign: 'right' }} className={l.missingDayDeduction > 0 ? 'cell-danger' : undefined}>
                      {formatMoney(l.missingDayDeduction)}
                    </td>
                    <td style={{ textAlign: 'right' }}>
                      <strong>{formatMoney(l.netPayable)}</strong>
                    </td>
                    <td style={{ textAlign: 'right' }}>{formatMoney(l.employerCost)}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>

        <h4 style={{ marginTop: 'var(--space-5)', marginBottom: 'var(--space-2)' }}>Gecmis Donemler</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Donem</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print" style={{ textAlign: 'center' }}>
                  Islemler
                </th>
              </tr>
            </thead>
            <tbody>
              {filteredHistory.length === 0 && (
                <tr>
                  <td colSpan={3} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henuz olusturulmus bir donem yok.
                  </td>
                </tr>
              )}
              {filteredHistory
                .sort((a, b) => b.periodYear - a.periodYear || b.periodMonth - a.periodMonth)
                .map((p) => (
                  <tr key={p.id}>
                    <td>
                      {p.periodYear} - {MONTH_LABELS[p.periodMonth - 1]}
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <span className={`status-badge ${p.status === 'POSTED_TO_FINANCE' ? 'status-approved' : 'status-pending'}`}>
                        {p.status === 'POSTED_TO_FINANCE' ? 'TAHAKKUK ETTI' : 'BEKLIYOR'}
                      </span>
                    </td>
                    <td className="no-print" style={{ textAlign: 'center' }}>
                      <button
                        type="button"
                        className="btn btn-secondary"
                        onClick={() => {
                          setYear(p.periodYear)
                          setMonth(p.periodMonth)
                          setCurrent(p)
                        }}
                      >
                        Yukle
                      </button>
                    </td>
                  </tr>
                ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
