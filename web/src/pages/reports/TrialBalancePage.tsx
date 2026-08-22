import { Scale } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { TrialBalanceResponse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'

const LEVEL_LABELS: Record<string, string> = { GRUP: 'Grup', SINIF: 'Sınıf', ANA_HESAP: 'Ana Hesap', ALT_HESAP: 'Alt Hesap' }

/**
 * Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi, bkz. AGENT_PROGRESS.md) - önceden
 * `AccountingReportsPage.tsx`nin Mizan bölümüydü (PHASE 4, GÖREV §28-33), artık kendi
 * bağımsız sayfası/route'u (`/accounting/reports/trial-balance`). Diğer raporlarla
 * PAYLAŞILAN tarih filtresi artık YOK - her rapor sayfası kendi bağımsız filtresine sahip
 * (ayrı sayfalara bölünmenin doğal bir sonucu).
 */
export function TrialBalancePage() {
  const [trialBalance, setTrialBalance] = useState<TrialBalanceResponse | null>(null)
  const [startDate, setStartDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [endDate, setEndDate] = useState(() => todayLocalDate())
  const [levelFilter, setLevelFilter] = useState('')
  const [hideInactive, setHideInactive] = useState(false)
  const [hideZero, setHideZero] = useState(true)

  const load = () => {
    apiClient
      .get<TrialBalanceResponse>('/api/accounting/reports/trial-balance', {
        params: { startDate, endDate, accountLevel: levelFilter || undefined, hideInactive, hideZero },
      })
      .then((res) => setTrialBalance(res.data))
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  return (
    <div>
      <PageHeader breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Mizan']} title="Mizan" badge={{ icon: Scale, text: 'Muhasebe Raporları' }} />

      <div className="card">
        <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', marginBottom: '0.75rem', alignItems: 'flex-end' }}>
          <label>
            Başlangıç Tarihi
            <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
          </label>
          <label>
            Bitiş Tarihi
            <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} />
          </label>
          <label>
            Hesap Seviyesi
            <select value={levelFilter} onChange={(e) => setLevelFilter(e.target.value)}>
              <option value="">Tümü</option>
              {Object.entries(LEVEL_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label className="field-checkbox">
            <input type="checkbox" checked={hideInactive} onChange={(e) => setHideInactive(e.target.checked)} />
            Hareketsizleri (Pasif) Gizle
          </label>
          <label className="field-checkbox">
            <input type="checkbox" checked={hideZero} onChange={(e) => setHideZero(e.target.checked)} />
            Sıfır Bakiyeleri Gizle
          </label>
          <button type="button" className="btn btn-primary" onClick={load}>
            Getir
          </button>
        </div>

        {trialBalance && !trialBalance.balanced && (
          <p className="form-error">
            ⚠ Mizan Denk Değil - Açılış Borç/Alacak, Dönem Borç/Alacak veya Bakiye Borç/Alacak toplamları eşit değil. Fark:{' '}
            {money(Math.abs(trialBalance.totalBalanceDebit - trialBalance.totalBalanceCredit))}
          </p>
        )}
        {trialBalance && trialBalance.balanced && <p className="saved-hint">✓ Mizan Denk (Borç = Alacak)</p>}

        <div style={{ overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Hesap Kodu</th>
                <th>Hesap Adı</th>
                <th>Seviye</th>
                <th>Açılış Borç</th>
                <th>Açılış Alacak</th>
                <th>Dönem Borç</th>
                <th>Dönem Alacak</th>
                <th>Bakiye Borç</th>
                <th>Bakiye Alacak</th>
              </tr>
            </thead>
            <tbody>
              {(trialBalance?.rows ?? []).map((row) => (
                <tr key={row.accountCode}>
                  <td>{row.accountCode}</td>
                  <td>
                    {row.accountName}
                    {row.reverseBalanceWarning && (
                      <span className="status-badge status-cancelled" style={{ marginLeft: '0.35rem', fontSize: '0.7rem' }} title="Bu hesabın normal bakiye yönüne (Borç/Alacak) ters düşen bir bakiyesi var.">
                        Ters Bakiye
                      </span>
                    )}
                  </td>
                  <td>{LEVEL_LABELS[row.accountLevel ?? ''] ?? '-'}</td>
                  <td>{money(row.openingDebit)}</td>
                  <td>{money(row.openingCredit)}</td>
                  <td>{money(row.periodDebit)}</td>
                  <td>{money(row.periodCredit)}</td>
                  <td>
                    <strong>{money(row.balanceDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(row.balanceCredit)}</strong>
                  </td>
                </tr>
              ))}
              {(!trialBalance || trialBalance.rows.length === 0) && (
                <tr>
                  <td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
            </tbody>
            {trialBalance && (
              <tfoot>
                <tr>
                  <td colSpan={3} style={{ textAlign: 'right', fontWeight: 700 }}>
                    Genel Toplam
                  </td>
                  <td>
                    <strong>{money(trialBalance.totalOpeningDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(trialBalance.totalOpeningCredit)}</strong>
                  </td>
                  <td>
                    <strong>{money(trialBalance.totalPeriodDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(trialBalance.totalPeriodCredit)}</strong>
                  </td>
                  <td>
                    <strong>{money(trialBalance.totalBalanceDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(trialBalance.totalBalanceCredit)}</strong>
                  </td>
                </tr>
              </tfoot>
            )}
          </table>
        </div>
      </div>
    </div>
  )
}
