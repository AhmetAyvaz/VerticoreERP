import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CheckNote, Customer, Supplier } from '../../api/types'
import { FileSignature } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

const STATUS_LABELS: Record<string, string> = {
  PORTFOYDE: 'Portfoyde',
  TAHSILDE: 'Tahsilde',
  TAHSIL_EDILDI: 'Tahsil Edildi',
  CIRO_EDILDI: 'Ciro Edildi',
  KARSILIKSIZ: 'Karsiliksiz',
  IADE_EDILDI: 'Iade Edildi',
}

const NEXT_STATUSES: Record<string, string[]> = {
  PORTFOYDE: ['TAHSILDE', 'CIRO_EDILDI', 'IADE_EDILDI'],
  TAHSILDE: ['TAHSIL_EDILDI', 'KARSILIKSIZ'],
  TAHSIL_EDILDI: [],
  CIRO_EDILDI: [],
  KARSILIKSIZ: ['TAHSILDE'],
  IADE_EDILDI: [],
}

/** bkz. serp-spec.md SS4.6 (Cek/Senet Hareketleri) ve docs/ui-patterns.md SS3/SS4. */
export function CheckNoteListPage() {
  const [checks, setChecks] = useState<CheckNote[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])

  const load = () => {
    apiClient.get<CheckNote[]>('/api/finance/checks').then((res) => setChecks(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
  }, [])

  const partyName = (c: CheckNote) => {
    const list = c.partyType === 'CUSTOMER' ? customers : suppliers
    return list.find((p) => p.id === c.partyId)?.companyName ?? `#${c.partyId}`
  }

  const changeStatus = async (id: number | undefined, status: string) => {
    if (!id) return
    await apiClient.patch(`/api/finance/checks/${id}/status`, null, { params: { status } })
    load()
  }

  const columns: ColumnDef<CheckNote>[] = [
    { key: 'instrumentNumber', header: 'Enstruman No', accessor: (c) => c.instrumentNumber ?? '-', filterType: 'text' },
    {
      key: 'instrumentType',
      header: 'Tip',
      accessor: (c) => c.instrumentType,
      render: (c) => (c.instrumentType === 'SENET' ? 'Senet' : 'Cek'),
      filterType: 'enum',
      enumOptions: ['CEK', 'SENET'],
    },
    {
      key: 'direction',
      header: 'Yon',
      accessor: (c) => c.direction,
      render: (c) => (c.direction === 'VERILEN' ? 'Verilen' : 'Alinan'),
      filterType: 'enum',
      enumOptions: ['ALINAN', 'VERILEN'],
    },
    { key: 'party', header: 'Cari', accessor: (c) => partyName(c), filterType: 'text' },
    { key: 'dueDate', header: 'Vade Tarihi', accessor: (c) => c.dueDate, filterType: 'text' },
    { key: 'amount', header: 'Tutar', accessor: (c) => c.amount, filterType: 'numberRange' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (c) => STATUS_LABELS[c.status ?? ''] ?? c.status ?? '',
      filterType: 'enum',
      enumOptions: Object.keys(STATUS_LABELS),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Finans Yonetimi', 'Islemler', 'Cek/Senet Hareketleri']}
        title="Cek/Senet Hareketleri"
        badge={{ icon: FileSignature, text: `Toplam: ${checks.length} Kayit` }}
        actions={
          <Link to="/finance/checks/form" className="btn btn-primary">
            + Yeni Cek/Senet
          </Link>
        }
      />
      <DataTable
        rows={checks}
        columns={columns}
        getRowId={(c) => c.id!}
        searchPlaceholder="Cek/Senet ara..."
        actionsWidth="280px"
        renderRowActions={(c) => (
          <>
            {(NEXT_STATUSES[c.status ?? ''] ?? []).map((s) => (
              <button key={s} onClick={() => changeStatus(c.id, s)}>
                {STATUS_LABELS[s]}
              </button>
            ))}
          </>
        )}
      />
    </div>
  )
}
