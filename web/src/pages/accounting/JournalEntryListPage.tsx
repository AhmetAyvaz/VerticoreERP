import { BookOpen } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { JournalEntry } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Drawer } from '../../components/Drawer'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { JournalEntryForm } from './JournalEntryForm'

const ENTRY_TYPE_LABELS: Record<string, string> = {
  ACILIS: 'Açılış Fişi',
  TAHSIL: 'Tahsil Fişi',
  TEDIYE: 'Tediye Fişi',
  MAHSUP: 'Mahsup Fişi',
  KAPANIS: 'Kapanış Fişi',
  OTOMATIK: 'Otomatik',
}

/**
 * bkz. GÖREV bölüm 2 (madde 47) - "Yevmiye Fiş Listesi" entegre mimarisi:
 * eski bağımsız `/accounting/journal-entries/form` oluşturma sayfası
 * KALDIRILDI (bkz. App.tsx/MenuService.java), yerine bu liste + "+ Yeni
 * Yevmiye Fişi" butonuyla açılan Ultra Geniş Drawer (bkz. Drawer.tsx)
 * kondu. e-Fatura GİB onayında otomatik oluşan fişler (bkz. madde 46,
 * `JournalPostingService`) zaten AYNI `journal_entries` tablosuna
 * yazıldığından, bu liste onları da OTOMATİK olarak (entryType=OTOMATIK
 * rozetiyle) gösterir - ayrı bir entegrasyon kodu GEREKMEDİ.
 */
export function JournalEntryListPage() {
  const [entries, setEntries] = useState<JournalEntry[]>([])
  const [drawerOpen, setDrawerOpen] = useState(false)
  const [detail, setDetail] = useState<JournalEntry | null>(null)

  const load = () => {
    apiClient.get<JournalEntry[]>('/api/accounting/journal-entries').then((res) => setEntries(res.data))
  }

  useEffect(load, [])

  const totalOf = (entry: JournalEntry) => entry.lines.reduce((sum, l) => sum + (Number(l.debit) || 0), 0)
  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const onSaved = () => {
    setDrawerOpen(false)
    load()
  }

  const columns: ColumnDef<JournalEntry>[] = [
    { key: 'entryNumber', header: 'Fiş No', accessor: (e) => e.entryNumber ?? '-', filterType: 'text' },
    { key: 'entryDate', header: 'Tarih', accessor: (e) => e.entryDate, filterType: 'text' },
    {
      key: 'entryType',
      header: 'Fiş Tipi',
      accessor: (e) => ENTRY_TYPE_LABELS[e.entryType ?? ''] ?? e.entryType ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(ENTRY_TYPE_LABELS),
      render: (e) => (
        <span className={`status-badge ${e.entryType === 'OTOMATIK' ? 'status-default' : 'status-approved'}`}>
          {ENTRY_TYPE_LABELS[e.entryType ?? ''] ?? e.entryType ?? '-'}
        </span>
      ),
    },
    { key: 'description', header: 'Açıklama', accessor: (e) => e.description ?? '-', filterType: 'text' },
    { key: 'lineCount', header: 'Satır', accessor: (e) => e.lines.length },
    {
      key: 'total',
      header: 'Tutar',
      accessor: (e) => totalOf(e),
      filterType: 'numberRange',
      render: (e) => money(totalOf(e)),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'İşlemler', 'Yevmiye Fiş Listesi']}
        title="Yevmiye Fiş Listesi"
        badge={{ icon: BookOpen, text: `Toplam: ${entries.length} Fiş` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setDrawerOpen(true)}>
            + Yeni Yevmiye Fişi
          </button>
        }
      />
      <DataTable
        rows={entries}
        columns={columns}
        getRowId={(e) => e.id!}
        onEdit={(e) => setDetail(e)}
        searchPlaceholder="Fiş ara..."
        storageKey="table_journal_entries_v1"
      />
      {drawerOpen && (
        <Drawer title="Yeni Yevmiye Fişi" onClose={() => setDrawerOpen(false)}>
          <JournalEntryForm onSaved={onSaved} />
        </Drawer>
      )}
      {detail && (
        <Modal title={`Yevmiye Fişi - ${detail.entryNumber}`} onClose={() => setDetail(null)} wide>
          <div className="form-grid-2">
            <div>
              <strong>Tarih:</strong> {detail.entryDate}
            </div>
            <div>
              <strong>Fiş Tipi:</strong> {ENTRY_TYPE_LABELS[detail.entryType ?? ''] ?? detail.entryType ?? '-'}
            </div>
            <div className="form-col-span-2">
              <strong>Açıklama:</strong> {detail.description ?? '-'}
            </div>
          </div>
          <table className="items-table" style={{ marginTop: '1rem' }}>
            <thead>
              <tr>
                <th>Hesap Kodu</th>
                <th>Açıklama</th>
                <th>Borç</th>
                <th>Alacak</th>
              </tr>
            </thead>
            <tbody>
              {detail.lines.map((line, idx) => (
                <tr key={idx}>
                  <td>{line.accountCode}</td>
                  <td>{line.description ?? '-'}</td>
                  <td>{money(Number(line.debit) || 0)}</td>
                  <td>{money(Number(line.credit) || 0)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Modal>
      )}
    </div>
  )
}
