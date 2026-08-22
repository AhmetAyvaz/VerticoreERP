import { Columns2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { BalanceSheetResponse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'

/**
 * Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi, bkz. AGENT_PROGRESS.md) - önceden
 * `AccountingReportsPage.tsx`nin Bilanço bölümüydü (PHASE 5, GÖREV §34-41), artık kendi
 * bağımsız sayfası/route'u (`/accounting/reports/balance-sheet`).
 */
export function BalanceSheetPage() {
  const [balanceSheet, setBalanceSheet] = useState<BalanceSheetResponse | null>(null)
  const [asOfDate, setAsOfDate] = useState(() => todayLocalDate())
  const [detailLevel, setDetailLevel] = useState<'OZET' | 'DETAYLI'>('OZET')

  const load = () => {
    apiClient
      .get<BalanceSheetResponse>('/api/accounting/reports/balance-sheet', { params: { asOfDate, detailLevel } })
      .then((res) => setBalanceSheet(res.data))
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  return (
    <div>
      <PageHeader breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Bilanço']} title="Bilanço" badge={{ icon: Columns2, text: 'Muhasebe Raporları' }} />

      <div className="card">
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
          <button type="button" className="btn btn-primary" onClick={load}>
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
    </div>
  )
}
