import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CheckNote, Customer, Supplier } from '../../api/types'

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

/** bkz. serp-spec.md SS4.6 (Cek/Senet Hareketleri). */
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

  return (
    <div>
      <h2>Cek/Senet Hareketleri</h2>
      <p>
        <Link to="/finance/checks/form">+ Yeni Cek/Senet</Link>
      </p>
      <table>
        <thead>
          <tr>
            <th>Enstruman No</th>
            <th>Tip</th>
            <th>Yon</th>
            <th>Cari</th>
            <th>Vade Tarihi</th>
            <th>Tutar</th>
            <th>Durum</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {checks.map((c) => (
            <tr key={c.id}>
              <td>{c.instrumentNumber ?? '-'}</td>
              <td>{c.instrumentType === 'SENET' ? 'Senet' : 'Cek'}</td>
              <td>{c.direction === 'VERILEN' ? 'Verilen' : 'Alinan'}</td>
              <td>{partyName(c)}</td>
              <td>{c.dueDate}</td>
              <td>{c.amount}</td>
              <td>{STATUS_LABELS[c.status ?? ''] ?? c.status}</td>
              <td>
                {(NEXT_STATUSES[c.status ?? ''] ?? []).map((s) => (
                  <button key={s} onClick={() => changeStatus(c.id, s)} style={{ marginRight: 4 }}>
                    {STATUS_LABELS[s]}
                  </button>
                ))}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
