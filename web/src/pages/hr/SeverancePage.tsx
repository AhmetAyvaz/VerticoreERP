import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { Calculator, Landmark, Zap } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { Employee, SeveranceCalc } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

/**
 * bkz. PROGRESS madde 132 FAZ A ([TC-BORDRO-017]) - Kıdem & İhbar Tazminatı hesaplama ekranı.
 * Kıdem: giydirilmiş brüt × hizmet süresi, yıllık tavan kontrollü, yalnızca damga vergisi.
 * İhbar: kıdeme göre 2/4/6/8 haftalık brüt, gelir + damga vergisi. Kullanılmayan yıllık izin
 * ayrıca hesaplanır. "Finansa Aktar" ile SEVERANCE_POSTED yevmiye fişi üretilir.
 */
export function SeverancePage() {
  const { showNotification } = useNotification()
  const [employees, setEmployees] = useState<Employee[]>([])
  const [history, setHistory] = useState<SeveranceCalc[]>([])
  const [employeeId, setEmployeeId] = useState<number | ''>('')
  const [exitDate, setExitDate] = useState(new Date().toISOString().slice(0, 10))
  const [exitReason, setExitReason] = useState('ISVEREN_FESHI')
  const [grossWageBase, setGrossWageBase] = useState<number | ''>('')
  const [includeSeverance, setIncludeSeverance] = useState(true)
  const [includeNotice, setIncludeNotice] = useState(true)
  const [unusedLeaveDays, setUnusedLeaveDays] = useState(0)
  const [result, setResult] = useState<SeveranceCalc | null>(null)
  const [busy, setBusy] = useState(false)

  const load = () => apiClient.get<SeveranceCalc[]>('/api/hr/severance').then((r) => setHistory(r.data))

  useEffect(() => {
    apiClient.get<Employee[]>('/api/hr/employees').then((r) => setEmployees(r.data))
    load()
  }, [])

  const employee = useMemo(() => employees.find((e) => e.id === employeeId), [employees, employeeId])

  const calculate = async () => {
    if (!employeeId) return
    setBusy(true)
    try {
      const res = await apiClient.post<SeveranceCalc>('/api/hr/severance/calculate', {
        employeeId,
        exitDate,
        exitReason,
        grossWageBase: grossWageBase === '' ? null : grossWageBase,
        includeSeverance,
        includeNotice,
        unusedLeaveDays,
      })
      setResult(res.data)
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hesaplanamadı', message: e.response?.data?.message ?? 'Tazminat hesaplanamadi' })
    } finally {
      setBusy(false)
    }
  }

  const postToFinance = async (id?: number) => {
    if (!id) return
    if (!await confirmDialog('Bu tazminat hesabı Finansa (yevmiye) aktarılsın mi? Bu işlem GERI ALINAMAZ.')) return
    try {
      const res = await apiClient.post<SeveranceCalc>(`/api/hr/severance/${id}/post`)
      if (result?.id === id) setResult(res.data)
      load()
      showNotification({ type: 'success', title: 'Finansa Aktarıldı', message: `Yevmiye fişi #${res.data.postedJournalEntryId} oluşturuldu.` })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Aktarılamadı', message: e.response?.data?.message ?? 'Finansa aktarılamadı' })
    }
  }

  const row = (label: string, gross?: number, tax?: number, net?: number) => (
    <tr>
      <td>{label}</td>
      <td style={{ textAlign: 'right' }}>{formatMoney(gross ?? 0)}</td>
      <td style={{ textAlign: 'right' }}>{formatMoney(tax ?? 0)}</td>
      <td style={{ textAlign: 'right' }}>
        <strong>{formatMoney(net ?? 0)}</strong>
      </td>
    </tr>
  )

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Kıdem & İhbar Tazminatı Hesaplama']}
        title="Kıdem & İhbar Tazminatı Hesaplama"
        badge={{ icon: Landmark, text: 'Tazminat' }}
      />

      <div className="card">
        <div className="form-grid-2">
          <label>
            Personel *
            <select value={employeeId} onChange={(e) => setEmployeeId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçin</option>
              {employees.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.fullName} {e.status === 'TERMINATED' ? '(Çıkış yapmis)' : ''}
                </option>
              ))}
            </select>
          </label>
          <label>
            Çıkış Tarihi *
            <DateField value={exitDate} onChange={(e) => setExitDate(e.target.value)} />
          </label>
          <label>
            Çıkış Nedeni
            <select value={exitReason} onChange={(e) => setExitReason(e.target.value)}>
              <option value="ISVEREN_FESHI">İşveren Feshi (bildirimsiz)</option>
              <option value="EMEKLILIK">Emeklilik</option>
              <option value="ASKERLIK">Askerlik</option>
              <option value="EVLILIK">Evlilik (kadın, 1 yıl içinde)</option>
              <option value="VEFAT">Vefat</option>
              <option value="ISCI_HAKLI_FESIH">İşçi Hakli Fesih</option>
              <option value="ISTIFA">İstifa (kidem YOK)</option>
            </select>
          </label>
          <label>
            Giydirilmis Brut Aylik Ucret (bos = personel karti)
            <input
              type="number"
              step="0.01"
              value={grossWageBase}
              placeholder={employee?.grossSalary ? String(employee.grossSalary) : ''}
              onChange={(e) => setGrossWageBase(e.target.value === '' ? '' : Number(e.target.value))}
            />
          </label>
          <label>
            <input type="checkbox" checked={includeSeverance} onChange={(e) => setIncludeSeverance(e.target.checked)} /> Kıdem Tazminatı Dahil
          </label>
          <label>
            <input type="checkbox" checked={includeNotice} onChange={(e) => setIncludeNotice(e.target.checked)} /> İhbar Tazminatı Dahil
          </label>
          <label>
            Kullanılmayan Yıllık İzin (gün)
            <input type="number" min={0} value={unusedLeaveDays} onChange={(e) => setUnusedLeaveDays(Number(e.target.value))} />
          </label>
        </div>
        <div style={{ marginTop: 'var(--space-3)' }}>
          <button type="button" className="btn btn-primary" onClick={calculate} disabled={busy || !employeeId}>
            <Calculator size={14} /> {busy ? 'Hesaplanıyor…' : 'Hesapla'}
          </button>
        </div>

        {result && (
          <div style={{ marginTop: 'var(--space-4)' }}>
            <h4>
              Hesap Sonucu - Hizmet Suresi: {result.serviceYears} yil {result.serviceMonths} ay {result.serviceDays} gun
              {result.severanceCeiling ? ` · Kıdem Tavanı: ${formatMoney(result.severanceCeiling)} TL` : ''}
            </h4>
            <p className="form-hint" style={{ marginTop: 0 }}>
              Tazminat tabanı (giydirilmiş brüt): <strong>{formatMoney(result.grossWageBase ?? 0)} TL</strong>
              {(result.bareGrossWage ?? 0) > 0 && (
                <>
                  {' '}= çıplak brüt {formatMoney(result.bareGrossWage ?? 0)} TL
                  {(result.regularBenefitsMonthly ?? 0) > 0 && <> + düzenli yardımlar (yemek/yol) {formatMoney(result.regularBenefitsMonthly ?? 0)} TL</>}
                  {employee?.salaryType === 'NET' && <> (net sözleşme - bordro motoruyla net ücretten brüte çevrildi)</>}
                </>
              )}
              . Kullanılmayan izin ücreti çıplak brütten; ihbar/izin gelir vergisi bu yılın bordro matrahı{' '}
              {formatMoney(result.cumulativeTaxBaseBefore ?? 0)} TL'nin üstüne eklenerek hesaplandı.
            </p>
            <div className="report-table-scroll">
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Kalem</th>
                    <th style={{ textAlign: 'right' }}>Brüt</th>
                    <th style={{ textAlign: 'right' }}>Kesinti (SGK+Gelir+Damga)</th>
                    <th style={{ textAlign: 'right' }}>Net</th>
                  </tr>
                </thead>
                <tbody>
                  {row('Kıdem Tazminatı (yalnızca damga vergisi)', result.severanceGross, result.severanceStampTax, result.severanceNet)}
                  {row(
                    `İhbar Tazminatı (${result.noticeWeeks ?? 0} hafta)`,
                    result.noticeGross,
                    (result.noticeIncomeTax ?? 0) + (result.noticeStampTax ?? 0),
                    result.noticeNet,
                  )}
                  {row(
                    `Kullanılmayan Yıllık İzin (${result.unusedLeaveDays ?? 0} gün)`,
                    result.unusedLeaveGross,
                    (result.unusedLeaveGross ?? 0) - (result.unusedLeaveNet ?? 0),
                    result.unusedLeaveNet,
                  )}
                  {/* test.md IK-06 - izin ücreti SGK primine tabi (5510 m.80): kesinti kırılımı. */}
                  {result.unusedLeaveSgkEmployee != null && (result.unusedLeaveGross ?? 0) > 0 && (
                    <tr>
                      <td colSpan={4} className="form-hint" style={{ fontSize: '0.8rem' }}>
                        İzin kesintisi: SGK işçi {formatMoney(result.unusedLeaveSgkEmployee ?? 0)} + işsizlik işçi{' '}
                        {formatMoney(result.unusedLeaveUnemploymentEmployee ?? 0)} + gelir vergisi{' '}
                        {formatMoney(result.unusedLeaveIncomeTax ?? 0)} + damga {formatMoney(result.unusedLeaveStampTax ?? 0)} TL
                        {' '}· işveren SGK+işsizlik payı (gider){' '}
                        {formatMoney((result.unusedLeaveSgkEmployer ?? 0) + (result.unusedLeaveUnemploymentEmployer ?? 0))} TL
                      </td>
                    </tr>
                  )}
                  <tr>
                    <td>
                      <strong>TOPLAM NET</strong>
                    </td>
                    <td colSpan={2} />
                    <td style={{ textAlign: 'right' }}>
                      <strong>{formatMoney(result.totalNet ?? 0)} TL</strong>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            {result.status !== 'POSTED' && (
              <button type="button" className="btn btn-primary" style={{ marginTop: 'var(--space-3)' }} onClick={() => postToFinance(result.id)}>
                <Zap size={14} /> Finansa Aktar (Yevmiye)
              </button>
            )}
            {result.status === 'POSTED' && (
              <p style={{ marginTop: 'var(--space-3)' }}>Bu hesap yevmiye fisi #{result.postedJournalEntryId} ile finansa aktarildi.</p>
            )}
          </div>
        )}

        <h4 style={{ marginTop: 'var(--space-5)' }}>Geçmiş Hesaplamalar</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Personel</th>
                <th>Hesap Tarihi</th>
                <th>Çıkış Tarihi</th>
                <th style={{ textAlign: 'right' }}>Kıdem Net</th>
                <th style={{ textAlign: 'right' }}>İhbar Net</th>
                <th style={{ textAlign: 'right' }}>Toplam Net</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print" style={{ textAlign: 'center' }}>
                  İşlem
                </th>
              </tr>
            </thead>
            <tbody>
              {history.length === 0 && (
                <tr>
                  <td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Henüz hesaplama yapılmadı.
                  </td>
                </tr>
              )}
              {history.map((h) => (
                <tr key={h.id}>
                  <td>{h.employeeName}</td>
                  <td>{h.calcDate}</td>
                  <td>{h.exitDate}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(h.severanceNet ?? 0)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(h.noticeNet ?? 0)}</td>
                  <td style={{ textAlign: 'right' }}>
                    <strong>{formatMoney(h.totalNet ?? 0)}</strong>
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${h.status === 'POSTED' ? 'status-approved' : 'status-pending'}`}>
                      {h.status === 'POSTED' ? 'AKTARILDI' : 'TASLAK'}
                    </span>
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    {h.status !== 'POSTED' && (
                      <button type="button" className="btn btn-secondary" onClick={() => postToFinance(h.id)}>
                        Finansa Aktar
                      </button>
                    )}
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
