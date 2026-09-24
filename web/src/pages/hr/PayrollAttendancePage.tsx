import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { CalendarClock, Save } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Employee, PayrollAttendanceDay, PayrollPeriod } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

const MONTH_LABELS = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık']

const STATUS_OPTIONS: { code: string; label: string }[] = [
  { code: 'N', label: 'Normal' },
  { code: 'I', label: 'Ücretli İzin' },
  { code: 'U', label: 'Ucretsiz İzin' },
  { code: 'R', label: 'Raporlu' },
  { code: 'T', label: 'Tatil' },
  { code: 'X', label: 'Devamsiz' },
]

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-PUANTAJ-001], [TC-BORDRO-011]) - aylık puantaj (devam
 * cetveli). Bir dönem + çalışan seçilir; her gün için durum, SGK eksik gün nedeni ve %50/%100
 * fazla mesai saatleri girilir. Bordro oluşturulurken eksik gün / mesai buradan türetilir.
 *
 * bkz. İK Modülü Komple Ele Alış Faz 2 (hafıza hr-module-comprehensive-overhaul-plan.md) - artık
 * `?periodId=&employeeId=` query parametreleriyle (PayrollPeriodDetailPage.tsx'in "Puantajı Gör/
 * Düzenle" linki) doğrudan o dönem+personel önceden seçili açılabiliyor - eskiden kullanıcı
 * hangi dönemi/personeli seçeceğini kendi hatırlamak zorundaydı.
 */
export function PayrollAttendancePage() {
  const { showNotification } = useNotification()
  const [searchParams] = useSearchParams()
  const [periods, setPeriods] = useState<PayrollPeriod[]>([])
  const [employees, setEmployees] = useState<Employee[]>([])
  const [absenceReasons, setAbsenceReasons] = useState<{ code: string; name: string }[]>([])
  const [periodId, setPeriodId] = useState<number | ''>(() => {
    const raw = searchParams.get('periodId')
    return raw ? Number(raw) : ''
  })
  const [employeeId, setEmployeeId] = useState<number | ''>(() => {
    const raw = searchParams.get('employeeId')
    return raw ? Number(raw) : ''
  })
  const [days, setDays] = useState<PayrollAttendanceDay[]>([])
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    apiClient.get<PayrollPeriod[]>('/api/hr/payroll/periods').then((r) => setPeriods(r.data))
    apiClient.get<Employee[]>('/api/hr/employees').then((r) => setEmployees(r.data.filter((e) => e.status === 'ACTIVE')))
    apiClient.get<{ code: string; name: string }[]>('/api/hr/sgk-absence-reasons').then((r) => setAbsenceReasons(r.data))
  }, [])

  const period = useMemo(() => periods.find((p) => p.id === periodId), [periods, periodId])
  const locked = period?.status === 'POSTED_TO_FINANCE'

  const monthDays = useMemo(() => {
    if (!period) return [] as string[]
    const last = new Date(period.periodYear, period.periodMonth, 0).getDate()
    return Array.from({ length: last }, (_, i) => `${period.periodYear}-${String(period.periodMonth).padStart(2, '0')}-${String(i + 1).padStart(2, '0')}`)
  }, [period])

  const load = () => {
    if (!periodId || !employeeId) return
    setLoading(true)
    apiClient
      .get<PayrollAttendanceDay[]>('/api/hr/payroll/attendance', { params: { periodId } })
      .then((r) => {
        const mine = r.data.filter((d) => d.employeeId === employeeId)
        const byDay = new Map(mine.map((d) => [d.workDay, d]))
        setDays(
          monthDays.map(
            (wd) =>
              byDay.get(wd) ?? {
                workDay: wd,
                statusCode: isWeekend(wd) ? 'T' : 'N',
                sgkAbsenceCode: null,
                normalHours: isWeekend(wd) ? 0 : 7.5,
                ot50Hours: 0,
                ot100Hours: 0,
                nightHours: 0,
              },
          ),
        )
      })
      .finally(() => setLoading(false))
  }

  useEffect(load, [periodId, employeeId, monthDays.length])

  const setDay = (wd: string, patch: Partial<PayrollAttendanceDay>) =>
    setDays((prev) => prev.map((d) => (d.workDay === wd ? { ...d, ...patch } : d)))

  const save = async () => {
    if (!periodId || !employeeId) return
    setSaving(true)
    try {
      await apiClient.put('/api/hr/payroll/attendance', days, { params: { periodId, employeeId } })
      showNotification({ type: 'success', title: 'Puantaj Kaydedildi', message: 'Bordro oluşturulurken bu puantaj esas alınacak.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Puantaj kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const summary = useMemo(() => {
    const missing = days.filter((d) => ['U', 'R', 'X'].includes(d.statusCode)).length
    const ot50 = days.reduce((s, d) => s + (Number(d.ot50Hours) || 0), 0)
    const ot100 = days.reduce((s, d) => s + (Number(d.ot100Hours) || 0), 0)
    return { missing, ot50, ot100, worked: days.length - missing }
  }, [days])

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Aylık Puantaj (Devam Cetveli)']}
        title="Aylık Puantaj (Devam Cetveli)"
        badge={{ icon: CalendarClock, text: 'Puantaj' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Dönem
            <select value={periodId} onChange={(e) => setPeriodId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçin</option>
              {periods
                .slice()
                .sort((a, b) => b.periodYear - a.periodYear || b.periodMonth - a.periodMonth)
                .map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.periodYear} - {MONTH_LABELS[p.periodMonth - 1]}
                  </option>
                ))}
            </select>
          </label>
          <label>
            Personel
            <select value={employeeId} onChange={(e) => setEmployeeId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçin</option>
              {employees.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.fullName}
                </option>
              ))}
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={save} disabled={saving || locked || !periodId || !employeeId}>
            <Save size={14} /> {saving ? 'Kaydediliyor…' : 'Puantajı Kaydet'}
          </button>
        </div>

        {locked && (
          <p className="cell-danger" style={{ marginBottom: 'var(--space-3)' }}>
            Bu dönem Finansa tahakkuk ettirildi - puantaj salt-okunur.
          </p>
        )}

        {periodId && employeeId && (
          <div className="kpi-grid" style={{ marginBottom: 'var(--space-4)' }}>
            <div className="kpi-card">
              <div className="kpi-card-label">Çalışılan Gün</div>
              <div className="kpi-card-value">{summary.worked}</div>
            </div>
            <div className="kpi-card kpi-card-warning">
              <div className="kpi-card-label">Eksik Gün</div>
              <div className="kpi-card-value">{summary.missing}</div>
            </div>
            <div className="kpi-card">
              <div className="kpi-card-label">FM %50 (saat)</div>
              <div className="kpi-card-value">{summary.ot50}</div>
            </div>
            <div className="kpi-card">
              <div className="kpi-card-label">FM %100 (saat)</div>
              <div className="kpi-card-value">{summary.ot100}</div>
            </div>
          </div>
        )}

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Gün</th>
                <th>Durum</th>
                <th>SGK Eksik Gün Nedeni</th>
                <th style={{ textAlign: 'right' }}>Normal Saat</th>
                <th style={{ textAlign: 'right' }}>FM %50</th>
                <th style={{ textAlign: 'right' }}>FM %100</th>
                <th style={{ textAlign: 'right' }}>Gece Saat</th>
                <th>Not</th>
              </tr>
            </thead>
            <tbody>
              {(!periodId || !employeeId) && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Bir dönem ve personel seçin.
                  </td>
                </tr>
              )}
              {loading && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center' }}>
                    Yükleniyor…
                  </td>
                </tr>
              )}
              {!loading &&
                periodId &&
                employeeId &&
                days.map((d) => {
                  const needsReason = ['U', 'R', 'X'].includes(d.statusCode)
                  return (
                    <tr key={d.workDay} className={isWeekend(d.workDay) ? 'row-muted' : undefined}>
                      <td>
                        {d.workDay.slice(8)} {MONTH_LABELS[Number(d.workDay.slice(5, 7)) - 1]} ({weekdayLabel(d.workDay)})
                      </td>
                      <td>
                        <select
                          disabled={locked}
                          value={d.statusCode}
                          onChange={(e) => setDay(d.workDay, { statusCode: e.target.value, sgkAbsenceCode: ['U', 'R', 'X'].includes(e.target.value) ? d.sgkAbsenceCode : null })}
                        >
                          {STATUS_OPTIONS.map((s) => (
                            <option key={s.code} value={s.code}>
                              {s.label}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td>
                        <select
                          disabled={locked || !needsReason}
                          value={d.sgkAbsenceCode ?? ''}
                          onChange={(e) => setDay(d.workDay, { sgkAbsenceCode: e.target.value || null })}
                        >
                          <option value="">{needsReason ? 'Secin' : '-'}</option>
                          {absenceReasons.map((r) => (
                            <option key={r.code} value={r.code}>
                              {r.code} - {r.name}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <input type="number" step="0.5" disabled={locked} style={{ width: '70px', textAlign: 'right' }}
                          value={d.normalHours} onChange={(e) => setDay(d.workDay, { normalHours: Number(e.target.value) })} />
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <input type="number" step="0.5" disabled={locked} style={{ width: '70px', textAlign: 'right' }}
                          value={d.ot50Hours} onChange={(e) => setDay(d.workDay, { ot50Hours: Number(e.target.value) })} />
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <input type="number" step="0.5" disabled={locked} style={{ width: '70px', textAlign: 'right' }}
                          value={d.ot100Hours} onChange={(e) => setDay(d.workDay, { ot100Hours: Number(e.target.value) })} />
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <input type="number" step="0.5" disabled={locked} style={{ width: '70px', textAlign: 'right' }}
                          value={d.nightHours} onChange={(e) => setDay(d.workDay, { nightHours: Number(e.target.value) })} />
                      </td>
                      <td>
                        <input type="text" disabled={locked} style={{ width: '140px' }}
                          value={d.note ?? ''} onChange={(e) => setDay(d.workDay, { note: e.target.value })} />
                      </td>
                    </tr>
                  )
                })}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}

function isWeekend(iso: string): boolean {
  const d = new Date(iso).getDay()
  return d === 0 || d === 6
}

function weekdayLabel(iso: string): string {
  return ['Paz', 'Pzt', 'Sal', 'Car', 'Per', 'Cum', 'Cmt'][new Date(iso).getDay()]
}
