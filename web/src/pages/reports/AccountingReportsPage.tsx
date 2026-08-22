import { BarChart3 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { BalanceSheetResponse, IncomeStatementResponse, LedgerResponse, TrialBalanceResponse } from '../../api/types'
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
 * KIRMIZI "Mizan Denk Değil" banner'ı (GÖREV §32).
 *
 * PHASE 5 (Muhasebe Altyapısı) - Bilanço bölümü GÖREV §34-41'e göre TAM yeniden yazıldı:
 * Tarih (asOfDate)/Özet-Detaylı filtreleri, Aktif (Dönen+Duran Varlık) / Pasif (KV+UV Yabancı
 * Kaynak+Özkaynak) iki kolonlu düzen, 590/591 dinamik Dönem Net Kâr/Zarar satırı (rozet ile
 * işaretli), KIRMIZI "Bilanço Denk Değil" + Fark Tutarı banner'ı (GÖREV §41).
 *
 * PHASE 6 (Muhasebe Altyapısı) - Gelir Tablosu bölümü GÖREV §42-45'e göre TAM yeniden
 * yazıldı: waterfall satırları (Brüt Satışlar→Net Satışlar→Brüt Satış Kârı→Faaliyet Kârı→
 * Olağan Kâr→Dönem Kârı→Dönem Net Kârı), ara toplam satırları KALIN, Mizan'ın Başlangıç/
 * Bitiş Tarihi filtresiyle PAYLAŞILIR (Gelir Tablosu da bir DÖNEM raporu - ayrı bir tarih
 * seçici EKLEMEK yerine bilinçli olarak Mizan'ınkiyle birleştirildi, UI sadeliği).
 *
 * PHASE 7 (Muhasebe Altyapısı) - Muavin Defter bölümü TAM yeniden yazıldı: devir bakiyesi
 * satırı, her satırdan sonra running balance (Bakiye Borç/Alacak), karşı hesap sütunu; Mizan/
 * Gelir Tablosu ile AYNI paylaşılan Başlangıç/Bitiş Tarihi filtresini kullanır.
 */
export function AccountingReportsPage() {
  const [trialBalance, setTrialBalance] = useState<TrialBalanceResponse | null>(null)
  const [balanceSheet, setBalanceSheet] = useState<BalanceSheetResponse | null>(null)
  const [incomeStatement, setIncomeStatement] = useState<IncomeStatementResponse | null>(null)
  const [ledgerAccountCode, setLedgerAccountCode] = useState('')
  const [ledger, setLedger] = useState<LedgerResponse | null>(null)

  const [startDate, setStartDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [endDate, setEndDate] = useState(() => todayLocalDate())
  const [levelFilter, setLevelFilter] = useState('')
  const [hideInactive, setHideInactive] = useState(false)
  const [hideZero, setHideZero] = useState(true)

  const [asOfDate, setAsOfDate] = useState(() => todayLocalDate())
  const [detailLevel, setDetailLevel] = useState<'OZET' | 'DETAYLI'>('OZET')

  const loadTrialBalance = () => {
    apiClient
      .get<TrialBalanceResponse>('/api/accounting/reports/trial-balance', {
        params: { startDate, endDate, accountLevel: levelFilter || undefined, hideInactive, hideZero },
      })
      .then((res) => setTrialBalance(res.data))
  }

  const loadBalanceSheet = () => {
    apiClient
      .get<BalanceSheetResponse>('/api/accounting/reports/balance-sheet', { params: { asOfDate, detailLevel } })
      .then((res) => setBalanceSheet(res.data))
  }

  const loadIncomeStatement = () => {
    apiClient
      .get<IncomeStatementResponse>('/api/accounting/reports/income-statement', { params: { startDate, endDate, hideZero } })
      .then((res) => setIncomeStatement(res.data))
  }

  useEffect(() => {
    loadTrialBalance()
    loadBalanceSheet()
    loadIncomeStatement()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const loadLedger = () => {
    if (!ledgerAccountCode) return
    apiClient
      .get<LedgerResponse>('/api/accounting/reports/ledger', { params: { accountCode: ledgerAccountCode, startDate, endDate } })
      .then((res) => setLedger(res.data))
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
          <button
            type="button"
            className="btn btn-primary"
            onClick={() => {
              loadTrialBalance()
              loadIncomeStatement()
            }}
          >
            Getir
          </button>
        </div>
        <p className="form-hint">Bu tarih aralığı aşağıdaki Gelir Tablosu için de kullanılır.</p>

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
        <h3>Bilanço</h3>
        <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', marginBottom: '0.75rem', alignItems: 'flex-end' }}>
          <label>
            Tarih İtibarıyla
            <input type="date" value={asOfDate} onChange={(e) => setAsOfDate(e.target.value)} />
          </label>
          <label>
            Görünüm
            <select value={detailLevel} onChange={(e) => setDetailLevel(e.target.value as 'OZET' | 'DETAYLI')}>
              <option value="OZET">Özet (Sınıf)</option>
              <option value="DETAYLI">Detaylı (Ana Hesap)</option>
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={loadBalanceSheet}>
            Getir
          </button>
        </div>

        {balanceSheet && !balanceSheet.balanced && (
          <p className="form-error">
            ⚠ Bilanço Denk Değil - Aktif Toplam ile Pasif Toplam eşit değil. Fark: {money(Math.abs(balanceSheet.difference))}
          </p>
        )}
        {balanceSheet && balanceSheet.balanced && <p className="saved-hint">✓ Bilanço Denk (Aktif = Pasif)</p>}
        {balanceSheet && balanceSheet.netResultSource === 'DYNAMIC_INJECTED' && (
          <p className="form-hint">
            ℹ Dönem Net Kâr/Zarar satırı, Özkaynaklar bölümünde henüz gerçek bir KAPANIŞ fişi bulunmadığı için Gelir Tablosu'ndan{' '}
            <strong>dinamik olarak hesaplanıp</strong> gösteriliyor (herhangi bir fiş oluşturulmadı). Gerçek bir KAPANIŞ fişi girildiğinde
            otomatik olarak onun bakiyesi esas alınır.
          </p>
        )}

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: '1rem' }}>
          <div>
            <h4>AKTİF</h4>
            {(balanceSheet?.aktifSections ?? []).map((section) => (
              <div key={section.classCode} style={{ marginBottom: '0.75rem' }}>
                <table className="items-table">
                  <thead>
                    <tr>
                      <th colSpan={2}>{section.title}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {section.rows.map((row) => (
                      <tr key={row.accountCode}>
                        <td>
                          {row.accountName} <span className="form-hint">({row.accountCode})</span>
                        </td>
                        <td style={{ textAlign: 'right' }}>{money(row.amount)}</td>
                      </tr>
                    ))}
                    {section.rows.length === 0 && (
                      <tr>
                        <td colSpan={2} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                          Kayıt yok
                        </td>
                      </tr>
                    )}
                  </tbody>
                  <tfoot>
                    <tr>
                      <td style={{ fontWeight: 700 }}>Ara Toplam</td>
                      <td style={{ textAlign: 'right', fontWeight: 700 }}>{money(section.subtotal)}</td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            ))}
            <p style={{ fontWeight: 700, textAlign: 'right' }}>AKTİF TOPLAM: {money(balanceSheet?.totalAktif)}</p>
          </div>

          <div>
            <h4>PASİF</h4>
            {(balanceSheet?.pasifSections ?? []).map((section) => (
              <div key={section.classCode} style={{ marginBottom: '0.75rem' }}>
                <table className="items-table">
                  <thead>
                    <tr>
                      <th colSpan={2}>{section.title}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {section.rows.map((row) => (
                      <tr key={row.accountCode}>
                        <td>
                          {row.accountName} <span className="form-hint">({row.accountCode})</span>
                          {row.synthetic && (
                            <span className="status-badge status-draft" style={{ marginLeft: '0.35rem', fontSize: '0.7rem' }} title="Gerçek bir fişe karşılık gelmez, dinamik hesaplanmıştır.">
                              Dinamik
                            </span>
                          )}
                        </td>
                        <td style={{ textAlign: 'right' }}>{money(row.amount)}</td>
                      </tr>
                    ))}
                    {section.rows.length === 0 && (
                      <tr>
                        <td colSpan={2} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                          Kayıt yok
                        </td>
                      </tr>
                    )}
                  </tbody>
                  <tfoot>
                    <tr>
                      <td style={{ fontWeight: 700 }}>Ara Toplam</td>
                      <td style={{ textAlign: 'right', fontWeight: 700 }}>{money(section.subtotal)}</td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            ))}
            <p style={{ fontWeight: 700, textAlign: 'right' }}>PASİF TOPLAM: {money(balanceSheet?.totalPasif)}</p>
          </div>
        </div>
      </div>

      <div className="card" style={{ marginTop: '1rem' }}>
        <h3>Gelir Tablosu</h3>
        <p className="form-hint">
          {incomeStatement ? `${incomeStatement.startDate} — ${incomeStatement.endDate} dönemi (yukarıdaki Mizan tarih aralığı ile aynı).` : ''}
        </p>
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

      <div className="card" style={{ marginTop: '1rem' }}>
        <h3>Muavin Defter (Hesap Bazlı Döküm)</h3>
        <p className="form-hint">Yukarıdaki Mizan tarih aralığı kullanılır.</p>
        <div style={{ display: 'flex', gap: '0.5rem', marginBottom: '0.75rem' }}>
          <input placeholder="Hesap Kodu (örn. 120.01)" value={ledgerAccountCode} onChange={(e) => setLedgerAccountCode(e.target.value)} />
          <button type="button" className="btn btn-secondary" onClick={loadLedger}>
            Getir
          </button>
        </div>
        {ledger && (
          <p className="form-hint">
            {ledger.accountCode} — {ledger.accountName} ({ledger.startDate} — {ledger.endDate})
          </p>
        )}
        <div style={{ overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Fiş No</th>
                <th>Tarih</th>
                <th>Tip</th>
                <th>Açıklama</th>
                <th>Karşı Hesap</th>
                <th>Borç</th>
                <th>Alacak</th>
                <th>Bakiye Borç</th>
                <th>Bakiye Alacak</th>
              </tr>
            </thead>
            <tbody>
              {ledger && (
                <tr style={{ fontWeight: 700, background: 'var(--color-surface-alt, #f5f5f5)' }}>
                  <td colSpan={7} style={{ textAlign: 'right' }}>
                    Devir Bakiyesi
                  </td>
                  <td>{money(ledger.openingDebit)}</td>
                  <td>{money(ledger.openingCredit)}</td>
                </tr>
              )}
              {(ledger?.lines ?? []).map((line, i) => (
                <tr key={i}>
                  <td>{line.entryNumber}</td>
                  <td>{line.entryDate}</td>
                  <td>{line.entryType ?? '-'}</td>
                  <td>{line.description ?? '-'}</td>
                  <td>{line.counterAccount ?? '-'}</td>
                  <td>{money(line.debit)}</td>
                  <td>{money(line.credit)}</td>
                  <td>
                    <strong>{money(line.balanceDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(line.balanceCredit)}</strong>
                  </td>
                </tr>
              ))}
              {(!ledger || ledger.lines.length === 0) && (
                <tr>
                  <td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                    {ledger ? 'Bu dönemde hareket yok.' : 'Bir hesap kodu girip Getir\'e basın.'}
                  </td>
                </tr>
              )}
            </tbody>
            {ledger && (
              <tfoot>
                <tr>
                  <td colSpan={5} style={{ textAlign: 'right', fontWeight: 700 }}>
                    Dönem Toplamı / Kapanış Bakiyesi
                  </td>
                  <td>
                    <strong>{money(ledger.totalDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(ledger.totalCredit)}</strong>
                  </td>
                  <td>
                    <strong>{money(ledger.closingDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(ledger.closingCredit)}</strong>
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
