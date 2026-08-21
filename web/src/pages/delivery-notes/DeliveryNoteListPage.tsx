import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, DeliveryNote, Supplier } from '../../api/types'
import { Truck } from 'lucide-react'
import { ActionsMenu } from '../../components/ActionsMenu'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. serp-spec.md SS1.8 (Satis) / SS2.7 (Satin Alma) - Irsaliye Listesi, PROGRESS.md
 * madde 39 - Akilli Islemler menusu (3 kademeli) + coklu secim ile "Secilenleri
 * Birlestirerek Faturalastir". Tekil "Faturalastir" ve coklu birlestirme AYNI backend
 * uc noktasini (POST /api/delivery-notes/convert-to-*-invoice, deliveryNoteIds[]) kullanir -
 * bu uc nokta zaten mevcuttu (bkz. DeliveryNoteToInvoiceService), burada yalnizca
 * frontend UI'si (checkbox + coklu secim butonu) eklendi.
 */
export function DeliveryNoteListPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const navigate = useNavigate()
  const [notes, setNotes] = useState<DeliveryNote[]>([])
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [error, setError] = useState<string | null>(null)
  // bkz. GÖREV bölüm 5.5 (Coklu Secim Checkbox Entegrasyonu) - artik ozel bir
  // "select" kolonu degil, DataTable'in ortak `selectable`/`isRowSelectable`/
  // `onSelectionChange` API'si kullanilir (bkz. asagidaki DataTable cagrisi).
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const [detail, setDetail] = useState<DeliveryNote | null>(null)
  const [printMode, setPrintMode] = useState(false)

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const formRoute = direction === 'SALES' ? '/sales/delivery-notes/form' : '/purchases/delivery-notes/form'
  const convertEndpoint = direction === 'SALES' ? '/api/delivery-notes/convert-to-sales-invoice' : '/api/delivery-notes/convert-to-purchase-invoice'
  const invoiceListRoute = direction === 'SALES' ? '/sales/invoices' : '/purchases/invoices'

  const load = () => {
    apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction } }).then((res) => setNotes(res.data))
  }

  useEffect(() => {
    load()
    setSelectedIds(new Set())
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [direction])

  const partyName = (id: number) => parties.find((p) => p.id === id)?.companyName ?? `#${id}`

  const withError = async (action: () => Promise<void>, fallback: string) => {
    setError(null)
    try {
      await action()
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? fallback)
    }
  }

  const cancel = (note: DeliveryNote) => {
    if (!window.confirm(`${note.deliveryNoteNumber} numarali irsaliye iptal edilsin mi? Stok otomatik olarak geri alinacak.`)) return
    withError(async () => {
      await apiClient.post(`/api/delivery-notes/${note.id}/cancel`)
    }, 'Irsaliye iptal edilemedi')
  }

  const convertOne = (note: DeliveryNote) =>
    withError(async () => {
      await apiClient.post(convertEndpoint, { deliveryNoteIds: [note.id], invoiceDate: new Date().toISOString().slice(0, 10) })
      navigate(invoiceListRoute)
    }, 'Irsaliye faturalastirilamadi')

  const openDetail = (note: DeliveryNote) => setDetail(note)
  const onPrint = (note: DeliveryNote) => {
    setDetail(note)
    setPrintMode(true)
  }
  useEffect(() => {
    if (detail && printMode) {
      const timer = setTimeout(() => {
        window.print()
        setPrintMode(false)
      }, 200)
      return () => clearTimeout(timer)
    }
  }, [detail, printMode])

  const openNotes = notes.filter((n) => n.status === 'OPEN')
  const selectedNotes = openNotes.filter((n) => n.id != null && selectedIds.has(n.id))
  // bkz. yorum yukarida - coklu birlestirme yalnizca AYNI cariye ait secimlerde anlamlidir
  // (backend de bunu DeliveryNoteToInvoiceService'te tekrar dogrular).
  const canMerge = selectedNotes.length >= 2 && new Set(selectedNotes.map((n) => n.partyId)).size === 1

  const mergeSelected = () =>
    withError(async () => {
      await apiClient.post(convertEndpoint, {
        deliveryNoteIds: [...selectedIds],
        invoiceDate: new Date().toISOString().slice(0, 10),
      })
      setSelectedIds(new Set())
      navigate(invoiceListRoute)
    }, 'Secilen irsaliyeler birlestirilemedi')

  const columns: ColumnDef<DeliveryNote>[] = useMemo(
    () => [
      { key: 'deliveryNoteNumber', header: 'Irsaliye No', accessor: (n) => n.deliveryNoteNumber, filterType: 'text' },
      { key: 'party', header: 'Cari', accessor: (n) => partyName(n.partyId), filterType: 'text' },
      { key: 'deliveryDate', header: 'Tarih', accessor: (n) => n.deliveryDate, filterType: 'text' },
      { key: 'actualShipDate', header: 'Fiili Sevk', accessor: (n) => n.actualShipDate ?? '-', filterType: 'text' },
      { key: 'vehiclePlate', header: 'Arac Plakasi', accessor: (n) => n.vehiclePlate ?? '-', filterType: 'text' },
      {
        key: 'status',
        header: 'Durum',
        accessor: (n) => n.status,
        filterType: 'enum',
        enumOptions: ['OPEN', 'INVOICED', 'CANCELLED'],
        render: (n) => (
          <span
            className={`status-badge ${n.status === 'INVOICED' ? 'status-approved' : n.status === 'CANCELLED' ? 'status-cancelled' : 'status-open'}`}
          >
            {n.status === 'INVOICED' ? 'Faturalastirildi' : n.status === 'CANCELLED' ? 'Iptal' : 'Acik'}
          </span>
        ),
      },
    ],
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [parties],
  )

  return (
    <div>
      <PageHeader
        breadcrumb={[direction === 'SALES' ? 'Satis Yonetimi' : 'Satin Alma Yonetimi', 'Islemler', 'Irsaliye Listesi']}
        title={`Irsaliye Listesi ${direction === 'SALES' ? '(Satis)' : '(Satin Alma)'}`}
        badge={{ icon: Truck, text: `${notes.filter((n) => n.status === 'OPEN').length} Acik / ${notes.length} Toplam` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            {canMerge && (
              <button type="button" className="btn btn-secondary" onClick={mergeSelected}>
                Secilenleri Birlestirerek Faturalastir ({selectedNotes.length})
              </button>
            )}
            <button type="button" className="btn btn-primary" onClick={() => navigate(formRoute)}>
              + Irsaliye Olustur
            </button>
          </div>
        }
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={notes}
        columns={columns}
        getRowId={(n) => n.id!}
        searchPlaceholder="Irsaliye ara..."
        actionsWidth="200px"
        selectable
        isRowSelectable={(n) => n.status === 'OPEN'}
        onSelectionChange={setSelectedIds}
        renderRowActions={(n) => {
          const isOpen = n.status === 'OPEN'
          return (
            <ActionsMenu
              primaryAction={isOpen ? { label: 'Faturalastir', onClick: () => convertOne(n) } : undefined}
              items={[
                { key: 'view', label: 'Detay / Goster', onClick: () => openDetail(n) },
                { key: 'print', label: 'Yazdir / PDF', onClick: () => onPrint(n) },
                { key: 'edit', label: 'Duzenle', onClick: () => navigate(`${formRoute}?editId=${n.id}`), hidden: !isOpen },
                { key: 'cancel', label: 'Iptal Et', danger: true, onClick: () => cancel(n), hidden: !isOpen },
              ]}
            />
          )
        }}
      />
      {detail && (
        <Modal title={`Irsaliye Detayi - ${detail.deliveryNoteNumber}`} onClose={() => setDetail(null)} wide>
          <div>
            <div className="form-grid-2">
              <div>
                <strong>Cari:</strong> {partyName(detail.partyId)}
              </div>
              <div>
                <strong>Duzenleme Tarihi:</strong> {detail.deliveryDate}
              </div>
              <div>
                <strong>Fiili Sevk Tarihi/Saati:</strong> {detail.actualShipDate ?? '-'}
              </div>
              <div>
                <strong>Arac Plakasi:</strong> {detail.vehiclePlate ?? '-'}
              </div>
              <div>
                <strong>Tasiyici VKN:</strong> {detail.carrierTaxNumber ?? '-'}
              </div>
              <div>
                <strong>Durum:</strong> {detail.status}
              </div>
            </div>
            <table className="items-table" style={{ marginTop: '1rem' }}>
              <thead>
                <tr>
                  <th>Urun</th>
                  <th>Miktar</th>
                  <th>Birim Fiyat</th>
                  <th>Aciklama</th>
                </tr>
              </thead>
              <tbody>
                {detail.items.map((item, idx) => (
                  <tr key={idx}>
                    <td>#{item.productId}</td>
                    <td>{item.quantity}</td>
                    <td>{item.unitPrice ?? '-'}</td>
                    <td>{item.notes ?? '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Modal>
      )}
    </div>
  )
}
