import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, DeliveryNote, Supplier } from '../../api/types'

/** bkz. serp-spec.md SS1.8 (Satis) / SS2.7 (Satin Alma) - Acik Irsaliye Listesi. */
export function DeliveryNoteListPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const [notes, setNotes] = useState<DeliveryNote[]>([])
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [error, setError] = useState<string | null>(null)

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const formRoute = direction === 'SALES' ? '/sales/delivery-notes/form' : '/purchases/delivery-notes/form'

  const load = () => {
    apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction } }).then((res) => setNotes(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
  }, [direction])

  const partyName = (id: number) => parties.find((p) => p.id === id)?.companyName ?? `#${id}`

  const cancel = async (id: number | undefined) => {
    if (!id) return
    setError(null)
    try {
      await apiClient.post(`/api/delivery-notes/${id}/cancel`)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Irsaliye iptal edilemedi')
    }
  }

  return (
    <div>
      <h2>{direction === 'SALES' ? 'Acik Irsaliyeler (Satis)' : 'Acik Irsaliyeler (Satin Alma)'}</h2>
      <p>
        <Link to={formRoute}>+ Yeni Irsaliye</Link>
      </p>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Irsaliye No</th>
            <th>Cari</th>
            <th>Tarih</th>
            <th>Durum</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {notes.map((n) => (
            <tr key={n.id}>
              <td>{n.deliveryNoteNumber}</td>
              <td>{partyName(n.partyId)}</td>
              <td>{n.deliveryDate}</td>
              <td>{n.status}</td>
              <td>
                {n.status === 'OPEN' && (
                  <button type="button" onClick={() => cancel(n.id)}>
                    Iptal Et
                  </button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
