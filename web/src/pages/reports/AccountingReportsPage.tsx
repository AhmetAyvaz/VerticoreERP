import { BarChart3 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { LedgerLine, TrialBalanceResponse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'

const LEVEL_LABELS: Record<string, string> = { GRUP: 'Grup', SINIF: 'Sınıf', ANA_HESAP: 'Ana Hesap', ALT_HESAP: 'Alt Hesap' }

/**
 * bkz. serp-spec.md SS5.5 (Muhasebe Raporlari). Yevmiye Defteri icin
 * /accounting/transactions'a bakiniz.
 *
 * PHASE 4 (Muhasebe Altyapısı) - Mizan bölümü GÖREV §28-33'e göre TAM yeniden yazıldı:
 * Başlangıç/Bitiş Tarihi filtreleri, Açılış/Dönem/Bakiye 6 sütunu, Hesap Seviyesi/
 * Hareketsizleri-Gizle/Sıfır-Bakiyeleri-Gizle filtreleri, ters-bakiye uyarı rozeti ve
 * KIRMIZI "Mizan Denk Değil" banner'ı (GÖREV §32). Bilanço/Gelir Tablosu/Muavin BİLİNÇLİ
 * olarak DEĞİŞTİRİLMEDİ - PHASE 5/6/7'de kendi dedike mantıklarıyla yeniden yazılacak (bkz.
 * PROGRESS.md madde 52 kapsam sınırı).
 */
export function AccountingReportsPage() {
  const [trialBalance, setTrialBalance] = useState<TrialBalanceResponse | null>(null)
  const [balanceSheet, setBalanceSheet] = useState<Record<string, number>>({})
  const [incomeStatement, setIncomeStatement] = useState<Record<string, number>>({})
  const [ledgerAccountCode, setLedgerAccountCode] = useState('')
  const [ledgerLines, setLedgerLines] = useState<LedgerLine[]>([])

  const [startDate, setStartDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [endDate, setEndDate] = useState(() => todayLocalDate())
  const [levelFilter, setLevelFilter] = useState('')
  const [hideInactive, setHideInactive] = useState(false)
  const [hideZero, setHideZero] = useState(true)

  const loadTrialBalance = () => {
    apiClient
      .get<TrialBalanceResponse>('/api/accounting/reports/trial-balance', {
        params: { startDate, endDate, accountLevel: levelFilter || undefined, hideInactive, hideZero },
      })
      .then((res) => setTrialBalance(res.data))
  }

  useEffect(() => {
    loadTrialBalance()
    apiClient.get<Record<string, number>>('/api/accounting/reports/balance-sheet').then((res) => setBalanceSheet(res.data))
    apiClient.get<Record<string, number>>('/api/accounting/reports/income-statement').then((res) => setIncomeStatement(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const loadLedger = () => {
    if (!ledgerAccountCode) return
    apiClient
      .get<LedgerLine[]>('/api/accounting/reports/ledger', { params: { accountCode: ledgerAccountCode } })
      .then((res) => setLedgerLines(res.data))
  }

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  return (
    <div>
      <PageHeader breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Muhasebe Raporları']} title="Muhasebe Raporları" badge={{ icon: BarChart3, text: 'Mizan / Bilanço / Gelir Tablosu / Muavin' }} />
      <p className="form-hint">
        Yevmiye Defteri için <Link to="/accounting/transactions">Muhasebe Hareketleri</Link> sayfasına bakınız.
      </p>

      <div className="card">
        <h3>Mizan</h3>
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
          <button type="button" className="btn btn-primary" onClick={loadTrialBalance}>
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

      <div className="card" style={{ marginTop: '1rem' }}>
        <h3>Bilanço (Aktif/Pasif Özet)</h3>
        <p className="form-hint">Bilinçli kapsam sınırı: PHASE 5'te Dönen/Duran Varlık, KV/UV Yabancı Kaynak, Özkaynak hiyerarşisiyle yeniden yazılacak.</p>
        <table className="items-table">
          <thead>
            <tr>
              <th>Aktif</th>
              <th>Pasif</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>{money(balanceSheet.AKTIF)}</td>
              <td>{money(balanceSheet.PASIF)}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div className="card" style={{ marginTop: '1rem' }}>
        <h3>Gelir Tablosu (Özet)</h3>
        <p className="form-hint">Bilinçli kapsam sınırı: PHASE 6'da Brüt Satış→...→Dönem Net Kârı waterfall yapısıyla yeniden yazılacak.</p>
        <table className="items-table">
          <thead>
            <tr>
              <th>Gelir</th>
              <th>Gider</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>{money(incomeStatement.GELIR)}</td>
              <td>{money(incomeStatement.GIDER)}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div className="card" style={{ marginTop: '1rem' }}>
        <h3>Muavin Defter (Hesap Bazlı Döküm)</h3>
        <p className="form-hint">Bilinçli kapsam sınırı: PHASE 7'de running balance/devir bakiyesi/karşı hesap ile yeniden yazılacak.</p>
        <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '0.75rem' }}>
          <input placeholder="Hesap Kodu (örn. 120.01)" value={ledgerAccountCode} onChange={(e) => setLedgerAccountCode(e.target.value)} />
          <button type="button" className="btn btn-secondary" onClick={loadLedger}>
            Getir
          </button>
        </div>
        <table className="items-table">
          <thead>
            <tr>
              <th>Fiş No</th>
              <th>Tarih</th>
              <th>Açıklama</th>
              <th>Borç</th>
              <th>Alacak</th>
            </tr>
          </thead>
          <tbody>
            {ledgerLines.map((line, i) => (
              <tr key={i}>
                <td>{line.entryNumber}</td>
                <td>{line.entryDate}</td>
                <td>{line.description ?? '-'}</td>
                <td>{money(line.debit)}</td>
                <td>{money(line.credit)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
