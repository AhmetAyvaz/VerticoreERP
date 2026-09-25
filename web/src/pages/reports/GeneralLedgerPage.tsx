import { BookText, FileSpreadsheet, Printer } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { LedgerResponse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

/**
 * Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi, bkz. AGENT_PROGRESS.md) - önceden
 * `AccountingReportsPage.tsx`nin Muavin Defter bölümüydü (PHASE 7), artık kendi bağımsız
 * sayfası/route'u (`/accounting/reports/ledger`). Önceden Mizan ile PAYLAŞILAN tarih
 * filtresi artık YOK - ayrı sayfalara bölünmenin doğal bir sonucu olarak kendi bağımsız
 * Başlangıç/Bitiş Tarihi filtresine sahip. Hesap Kodu girilmeden otomatik yüklenmez (Mizan/
 * Bilanço/Gelir Tablosu'nun aksine - Muavin'in ANLAMLI bir "tümü" varsayılanı yok).
 */
export function GeneralLedgerPage() {
  const [accountCode, setAccountCode] = useState('')
  const [startDate, setStartDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [endDate, setEndDate] = useState(() => todayLocalDate())
  const [ledger, setLedger] = useState<LedgerResponse | null>(null)
  const [searchParams] = useSearchParams()

  const load = (code: string = accountCode) => {
    if (!code) return
    apiClient
      .get<LedgerResponse>('/api/accounting/reports/ledger', { params: { accountCode: code, startDate, endDate } })
      .then((res) => setLedger(res.data))
  }

  // Cari ekstre: yaşlandırma raporundaki cari bağlantısı (?customer_id= / ?supplier_id=) cari kartının hesap kodunu doldurup ekstreyi açar.
  useEffect(() => {
    const customerId = searchParams.get('customer_id')
    const supplierId = searchParams.get('supplier_id')
    const url = customerId ? `/api/sales/customers/${customerId}` : supplierId ? `/api/purchases/suppliers/${supplierId}` : null
    if (!url) return
    apiClient.get<{ accountCode?: string }>(url).then((res) => {
      const code = res.data.accountCode
      if (code) {
        setAccountCode(code)
        load(code)
      }
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchParams])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  // bkz. PROGRESS madde 131 (test.md GAP-08) - Excel (CSV) / PDF (Yazdır) dışa aktarım.
  const exportCsv = () => {
    if (!ledger) return
    const rows: (string | number | null | undefined)[][] = [
      ['Devir Bakiyesi', '', '', '', '', '', '', ledger.openingDebit, ledger.openingCredit],
      ...(ledger.lines ?? []).map((l) => [
        l.entryNumber, l.entryDate, l.entryType ?? '', l.description ?? '', l.counterAccount ?? '',
        l.debit, l.credit, l.balanceDebit, l.balanceCredit,
      ]),
      ['Dönem Toplamı / Kapanış', '', '', '', '', ledger.totalDebit, ledger.totalCredit, ledger.closingDebit, ledger.closingCredit],
    ]
    exportRowsAsCsv(
      `muavin_${ledger.accountCode}_${startDate}_${endDate}.csv`,
      ['Fiş No', 'Tarih', 'Tip', 'Açıklama', 'Karşı Hesap', 'Borç', 'Alacak', 'Bakiye Borç', 'Bakiye Alacak'],
      rows,
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Muavin Defter']}
        title="Muavin Defter"
        badge={{ icon: BookText, text: 'Muhasebe Raporları' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={exportCsv} disabled={!ledger} title="Excel (CSV)">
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
            Hesap Kodu
            <input placeholder="örn. 120.01" value={accountCode} onChange={(e) => setAccountCode(e.target.value)} />
          </label>
          <label>
            Başlangıç Tarihi
            <DateField value={startDate} onChange={(e) => setStartDate(e.target.value)} />
          </label>
          <label>
            Bitiş Tarihi
            <DateField value={endDate} onChange={(e) => setEndDate(e.target.value)} />
          </label>
          <button type="button" className="btn btn-primary" onClick={() => load()}>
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
                    {ledger ? 'Bu dönemde hareket yok.' : "Bir hesap kodu girip Getir'e basın."}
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
