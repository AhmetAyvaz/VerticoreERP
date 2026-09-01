import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { Repeat } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

interface Row {
  id: number
  realId?: number
  entryNumber: string
  entryDate: string
  entryType: string
  description: string
  totalDebit: number
  totalCredit: number
}

/** bkz. serp-spec.md SS5.4 (Muhasebe Hareketleri) ve docs/ui-patterns.md SS3/SS4. */
export function AccountingTransactionsPage() {
  const [rows, setRows] = useState<Row[]>([])
  const navigate = useNavigate()

  useEffect(() => {
    apiClient.get<JournalEntry[]>('/api/accounting/journal-entries').then((res) => {
      setRows(
        res.data.map((e, i) => ({
          id: i,
          realId: e.id,
          entryNumber: e.entryNumber ?? '',
          entryDate: e.entryDate,
          entryType: e.entryType ?? '',
          description: e.description ?? '-',
          totalDebit: e.lines.reduce((sum, l) => sum + l.debit, 0),
          totalCredit: e.lines.reduce((sum, l) => sum + l.credit, 0),
        })),
      )
    })
  }, [])

  const columns: ColumnDef<Row>[] = [
    {
      key: 'entryNumber',
      header: 'Fis No',
      accessor: (r) => r.entryNumber,
      filterType: 'text',
      width: '150px',
      // bkz. PROGRESS madde 119 bölüm 1 - belge numarası ortak MAVİ `.doc-number-badge`.
      render: (r) =>
        r.realId != null ? (
          <button type="button" className="doc-number-badge" onClick={() => navigate(`/accounting/journal-entries/view/${r.realId}`)}>
            {r.entryNumber}
          </button>
        ) : (
          <span>{r.entryNumber}</span>
        ),
    },
    { key: 'entryDate', header: 'Tarih', accessor: (r) => r.entryDate, filterType: 'text' },
    { key: 'entryType', header: 'Tip', accessor: (r) => r.entryType, filterType: 'enum', enumOptions: ['TAHSIL', 'TEDIYE', 'MAHSUP', 'OTOMATIK'] },
    { key: 'description', header: 'Aciklama', accessor: (r) => r.description, filterType: 'text' },
    { key: 'totalDebit', header: 'Toplam Borc', accessor: (r) => r.totalDebit, render: (r) => r.totalDebit.toFixed(2), filterType: 'numberRange' },
    { key: 'totalCredit', header: 'Toplam Alacak', accessor: (r) => r.totalCredit, render: (r) => r.totalCredit.toFixed(2), filterType: 'numberRange' },
  ]

  return (
    <div>
      <PageHeader
        // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
        // bölüm 4.A - sayfa MUHASEBE > İŞLEMLER'den MUHASEBE > RAPORLAR'a taşındı (route
        // /accounting/transactions -> /accounting/reports/transactions, madde 90'ın
        // Satış/Satın Alma/Stok Hareketleri'nde kullandığı AYNI "rota adı REPORTS'a
        // otomatik yerleştirir" mekanizması).
        breadcrumb={['Muhasebe Yonetimi', 'Raporlar', 'Muhasebe Hareketleri']}
        title="Muhasebe Hareketleri"
        badge={{ icon: Repeat, text: `Toplam: ${rows.length} Hareket` }}
      />
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.entryNumber || r.id} searchPlaceholder="Hareket ara..." />
    </div>
  )
}
