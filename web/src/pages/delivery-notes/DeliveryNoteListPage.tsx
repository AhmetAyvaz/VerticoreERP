import { useEffect, useMemo, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, DeliveryNote, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import { Eye, FileOutput, Pencil, Printer, Trash2, Truck, XCircle } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'

/**
 * bkz. serp-spec.md SS1.8 (Satis) / SS2.7 (Satin Alma) - Irsaliye Listesi, PROGRESS.md
 * madde 39 - Akilli Islemler menusu (3 kademeli) + coklu secim ile "Secilenleri
 * Birlestirerek Faturalastir". Coklu birlestirme HALEN eski (server-side, dogrudan
 * kaydeden) `POST /api/delivery-notes/convert-to-*-invoice` uc noktasini kullanir
 * (bkz. DeliveryNoteToInvoiceService) - GÖREV bölüm 3 (madde 48) yalnizca TEKIL
 * "📄 Faturalaştır" aksiyonunun davranışını DEĞİŞTİRDİ: artık sunucuda dogrudan
 * fatura oluşturmuyor, bunun yerine Fatura formuna ÖNCEDEN DOLDURULMUŞ (ama henüz
 * kaydedilmemiş) state ile yönlendiriyor (bkz. onFaturalastirClick,
 * SalesInvoiceFormPage/PurchaseInvoiceFormPage `prefillInvoice`) - kullanıcı formu
 * gözden geçirip/değiştirip normal "Fatura Oluştur" ile kaydeder; o an backend
 * `sourceDeliveryNoteIds` üzerinden İrsaliye'yi INVOICED yapar ve join'i kurar
 * (bkz. SalesInvoiceController/PurchaseInvoiceController.linkSourceDeliveryNotes).
 *
 * bkz. GÖREV bölüm 3 (madde 48) - "Statü Kısıt Mimarisi": bu şemada ayrı bir
 * Hazırlanıyor/Yolda/Sevk Edildi katmanı YOK (delivery_notes.status yalnızca
 * OPEN/INVOICED/CANCELLED taşır, bkz. DeliveryNoteStatus.java) - bilinçli kapsam
 * kararı: OPEN = "Hazırlanıyor/Taslak" katmanına (editable/deletable/faturalastirilabilir/
 * iptal edilebilir), INVOICED/CANCELLED = kilitli katmana karşılık gelir (bkz.
 * PROGRESS.md madde 48 "Bilinçli Kapsam Sınırları").
 */
export function DeliveryNoteListPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const despatchNoFilter = searchParams.get('despatch_no')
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
  const invoiceFormRoute = direction === 'SALES' ? '/sales/invoices/form' : '/purchases/invoices/form'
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

  const onDelete = (note: DeliveryNote) => {
    if (!window.confirm(`${note.deliveryNoteNumber} numarali irsaliye silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/delivery-notes/${note.id}`)
    }, 'Irsaliye silinemedi')
  }

  /** bkz. GÖREV bölüm 3 (madde 48) - "📄 Faturalaştır": client-side pre-fill akışı (üstteki dosya
   * yorumuna bkz.) - AYNI cari/depo/kalemlerle önceden doldurulmuş bir Fatura formuna yönlendirir. */
  const onFaturalastir = (note: DeliveryNote) => {
    const prefillInvoice: Partial<Invoice & PurchaseInvoice> = {
      customerId: direction === 'SALES' ? note.partyId : undefined,
      supplierId: direction === 'PURCHASE' ? note.partyId : undefined,
      warehouseId: note.warehouseId,
      invoiceDate: todayLocalDate(),
      paymentType: 'CREDIT',
      source: note.source as any,
      waybillNumber: note.deliveryNoteNumber,
      waybillDate: note.deliveryDate,
      sourceDeliveryNoteIds: [note.id!],
      items: note.items.map((it) => ({
        productId: it.productId,
        quantity: it.quantity,
        unitPrice: it.unitPrice ?? 0,
        vatRate: 20,
        unitMultiplier: it.unitMultiplier ?? 1,
        isSecondaryUnit: it.isSecondaryUnit ?? false,
      })),
    }
    navigate(invoiceFormRoute, { state: { prefillInvoice } })
  }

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
        invoiceDate: todayLocalDate(),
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
      {despatchNoFilter && (
        <p className="form-hint">
          "{despatchNoFilter}" ile filtreleniyor.{' '}
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => {
              searchParams.delete('despatch_no')
              setSearchParams(searchParams)
            }}
          >
            Filtreyi Kaldır
          </button>
        </p>
      )}
      <DataTable
        rows={despatchNoFilter ? notes.filter((n) => n.deliveryNoteNumber === despatchNoFilter) : notes}
        columns={columns}
        getRowId={(n) => n.id!}
        searchPlaceholder="Irsaliye ara..."
        actionsWidth="230px"
        selectable
        isRowSelectable={(n) => n.status === 'OPEN'}
        onSelectionChange={setSelectedIds}
        renderRowActions={(n) => {
          // bkz. GÖREV bölüm 3/5.B (madde 48) - dropdown ActionsMenu TAMAMEN kaldırıldı,
          // yerine icon+tooltip dogrudan butonlar geldi; Duzenle/Sil/Iptal yalnizca OPEN
          // (Hazırlanıyor/Taslak) durumunda GÖRÜNÜR - "UI/UX Gösterim Kuralı" (bkz. GÖREV
          // bölüm 5, "tamamen gizli VEYA disabled+tooltip" ikisinden GİZLEME seçildi).
          const isOpen = n.status === 'OPEN'
          return (
            <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
              <button type="button" title="Detay" onClick={() => openDetail(n)}>
                <Eye size={16} />
              </button>
              <button type="button" title="Yazdır / PDF" onClick={() => onPrint(n)}>
                <Printer size={16} />
              </button>
              {isOpen && (
                <button type="button" title="Faturalaştır" onClick={() => onFaturalastir(n)}>
                  <FileOutput size={16} />
                </button>
              )}
              {isOpen && (
                <button type="button" title="Düzenle" onClick={() => navigate(`${formRoute}?editId=${n.id}`)}>
                  <Pencil size={16} />
                </button>
              )}
              {isOpen && (
                <button type="button" title="İptal Et" onClick={() => cancel(n)}>
                  <XCircle size={16} />
                </button>
              )}
              {isOpen && (
                <button type="button" title="Sil" onClick={() => onDelete(n)}>
                  <Trash2 size={16} />
                </button>
              )}
            </div>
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
                <strong>Çıkış Deposu:</strong> {detail.warehouseName ?? '-'}
              </div>
              <div>
                <strong>Şoför Adı Soyadı:</strong> {detail.driverName ?? '-'}
              </div>
              <div>
                <strong>Arac Plakasi:</strong> {detail.vehiclePlate ?? '-'}
              </div>
              <div>
                <strong>Tasiyici VKN/TCKN:</strong> {detail.carrierTaxNumber ?? '-'}
              </div>
              <div style={{ gridColumn: '1 / -1' }}>
                <strong>Sevk / Teslimat Adresi:</strong> {detail.shippingAddressText ?? '-'}
              </div>
              <div>
                <strong>Durum:</strong> {detail.status === 'INVOICED' ? 'Faturalastirildi' : detail.status === 'CANCELLED' ? 'Iptal' : 'Acik'}
              </div>
              {detail.status === 'INVOICED' && detail.linkedInvoiceNumber && (
                <div>
                  <strong>Fatura No:</strong>{' '}
                  <a
                    href={invoiceListRoute}
                    onClick={(e) => {
                      e.preventDefault()
                      navigate(invoiceListRoute)
                    }}
                  >
                    {detail.linkedInvoiceNumber}
                  </a>{' '}
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => navigate(invoiceListRoute)}>
                    Faturaya Git
                  </button>
                </div>
              )}
            </div>
            <table className="items-table" style={{ marginTop: '1rem' }}>
              <thead>
                <tr>
                  <th>Stok Kodu</th>
                  <th>Urun Adi</th>
                  <th>Miktar</th>
                  <th>Birim</th>
                  <th>Birim Fiyat</th>
                  <th>Aciklama</th>
                </tr>
              </thead>
              <tbody>
                {detail.items.map((item, idx) => (
                  <tr key={idx}>
                    <td>{item.stockCode ?? '-'}</td>
                    <td>{item.productName ?? `#${item.productId}`}</td>
                    <td>{item.quantity}</td>
                    <td>{item.unit ?? '-'}</td>
                    <td>{item.unitPrice ?? '-'}</td>
                    <td>{item.notes ?? '-'}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr>
                  <td colSpan={2} style={{ fontWeight: 700, textAlign: 'right' }}>
                    Genel Miktar Toplamı
                  </td>
                  <td style={{ fontWeight: 700 }}>{detail.items.reduce((sum, it) => sum + (it.quantity ?? 0), 0)}</td>
                  <td colSpan={3}></td>
                </tr>
              </tfoot>
            </table>
          </div>
        </Modal>
      )}
    </div>
  )
}
