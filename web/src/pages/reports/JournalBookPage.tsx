import { displayCellText } from '../../utils/date'
import { FileSpreadsheet, Printer, ScrollText } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { JournalBookResponse } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

/**
 * PHASE 8 (Muhasebe Altyapısı) — bkz. GÖREV bölümü (Yevmiye Defteri / Journal Book) ve
 * `AccountingReportController` sınıf yorumu. Mevcut `/accounting/transactions` (Muhasebe
 * Hareketleri) İLE KARIŞTIRILMASIN - o ekran DURUM'dan bağımsız, fiş-bazında bir operasyonel
 * çalışma listesidir; bu sayfa ise GÖREV'in kastettiği yasal anlamdaki Yevmiye Defteri'dir:
 * yalnızca POSTED fişler, kesin tarih+fiş no sıralaması, satır bazında döküm, ardışık bir
 * "Yevmiye Sıra No" ile.
 */
export function JournalBookPage() {
  const [journalBook, setJournalBook] = useState<JournalBookResponse | null>(null)
  const [startDate, setStartDate] = useState(() => `${new Date().getFullYear()}-01-01`)
  const [endDate, setEndDate] = useState(() => todayLocalDate())

  const load = () => {
    apiClient.get<JournalBookResponse>('/api/accounting/reports/journal-book', { params: { startDate, endDate } }).then((res) => setJournalBook(res.data))
  }

  useEffect(load, [])

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  // bkz. PROGRESS madde 131 (test.md GAP-08) - Excel (CSV) / PDF (Yazdır) dışa aktarım.
  const exportCsv = () => {
    if (!journalBook) return
    const rows: (string | number | null | undefined)[][] = [
      ...(journalBook.lines ?? []).map((l) => [
        l.sequenceNo, l.entryNumber, l.entryDate, l.entryType ?? '', l.accountCode, l.accountName,
        l.description ?? '', l.debit, l.credit,
      ]),
      ['', '', '', '', '', '', 'GENEL TOPLAM', journalBook.totalDebit, journalBook.totalCredit],
    ]
    exportRowsAsCsv(
      `yevmiye-defteri_${startDate}_${endDate}.csv`,
      ['Sıra No', 'Fiş No', 'Tarih', 'Tip', 'Hesap Kodu', 'Hesap Adı', 'Açıklama', 'Borç', 'Alacak'],
      rows,
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Yevmiye Defteri']}
        title="Yevmiye Defteri"
        badge={{ icon: ScrollText, text: 'Muhasebe Raporları' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={exportCsv} disabled={!journalBook} title="Excel (CSV)">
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
          <button type="button" className="btn btn-primary" onClick={load}>
            Getir
          </button>
        </div>

        {journalBook && !journalBook.balanced && (
          <p className="form-error">⚠ Yevmiye Defteri Denk Değil - Toplam Borç/Alacak eşit değil. Fark: {money(Math.abs(journalBook.totalDebit - journalBook.totalCredit))}</p>
        )}
        {journalBook && journalBook.balanced && <p className="saved-hint">✓ Denk (Toplam Borç = Toplam Alacak)</p>}

        <div style={{ overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Sıra No</th>
                <th>Fiş No</th>
                <th>Tarih</th>
                <th>Tip</th>
                <th>Hesap Kodu</th>
                <th>Hesap Adı</th>
                <th>Açıklama</th>
                <th>Borç</th>
                <th>Alacak</th>
              </tr>
            </thead>
            <tbody>
              {(journalBook?.lines ?? []).map((line) => (
                <tr key={line.sequenceNo}>
                  <td>{line.sequenceNo}</td>
                  <td>{line.entryNumber}</td>
                  <td>{displayCellText(line.entryDate)}</td>
                  <td>{line.entryType ?? '-'}</td>
                  <td>{line.accountCode}</td>
                  <td>{line.accountName}</td>
                  <td>{line.description ?? '-'}</td>
                  <td>{money(line.debit)}</td>
                  <td>{money(line.credit)}</td>
                </tr>
              ))}
              {(!journalBook || journalBook.lines.length === 0) && (
                <tr>
                  <td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                    Kayıt bulunamadı.
                  </td>
                </tr>
              )}
            </tbody>
            {journalBook && (
              <tfoot>
                <tr>
                  <td colSpan={7} style={{ textAlign: 'right', fontWeight: 700 }}>
                    Genel Toplam
                  </td>
                  <td>
                    <strong>{money(journalBook.totalDebit)}</strong>
                  </td>
                  <td>
                    <strong>{money(journalBook.totalCredit)}</strong>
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
