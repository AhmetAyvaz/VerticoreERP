import { ExternalLink, FileText, NotebookPen, Truck } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { DeliveryNote, Invoice, JournalEntry, PurchaseInvoice } from '../../api/types'
import { Accordion } from '../../components/Accordion'

type InvoiceKind = 'SALES' | 'PURCHASE'

interface ResolvedInvoice {
  kind: InvoiceKind
  invoice: Invoice | PurchaseInvoice
  partyName: string
  deliveryNotes: DeliveryNote[]
}

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** bkz. sourceEvent -> hangi API grubundan (Satış/Satın Alma) çözüleceği. `SALES_*` /
 * `PURCHASE_*` önekleri PostingEventType enum'unun TÜM değerlerini kapsar (bkz.
 * com.serp.domain.accounting.PostingEventType) - FISCAL_YEAR_CLOSED gibi diğer değerler
 * hiçbir öneke uymadığından döngü dışında kalır (Manuel Kayıt bar'ına düşer, bkz. aşağı). */
function invoiceKindFor(sourceEvent?: string): InvoiceKind | null {
  if (!sourceEvent) return null
  if (sourceEvent.startsWith('SALES_')) return 'SALES'
  if (sourceEvent.startsWith('PURCHASE_')) return 'PURCHASE'
  return null
}

/**
 * bkz. "ERP Frontend UI/UX İyileştirmeleri" master prompt (bölüm 3) - Yevmiye Fişi Detayı
 * QuickDetailDrawer'ının İzlenebilirlik Ağacı Barı + Fatura Master / İrsaliye Nested akordiyon
 * yapısı. `entry` OTOMATIK değilse VEYA `sourceDocumentId` yoksa (manuel/sistem fişleri, örn.
 * elle girilen MAHSUP fişleri ya da Fiscal Year kapanışının ürettiği KAPANIŞ fişi) bar yalnızca
 * "[ 📑 {FIS_NO} (Manuel Kayıt) ]" olarak render edilir - GÖREV'in "Manuel Fiş Koruması" kuralı.
 *
 * <p>Bilinçli mimari uyarlaması: master prompt Fatura/İrsaliye kartlarının `/sales/invoices/:id`
 * gibi TEKİL kayıt route'larına yönlendirmesini istiyor - ama bu projede öyle bir route YOK
 * (Fatura/İrsaliye detayları kendi Liste ekranlarının İÇİNDE bir modal/drawer olarak açılır,
 * ayrı bir `:id` route'u hiç var olmadı - bkz. App.tsx). Var olmayan bir route'a bağlanmak
 * kırık bir link üretirdi; bunun yerine mevcut, GERÇEK liste route'larına (yeni sekmede,
 * spesifikasyonun "yeni sekmede aç" isteğiyle TUTARLI) yönlendirilir.
 */
export function JournalEntryTraceability({ entry }: { entry: JournalEntry }) {
  const [invoices, setInvoices] = useState<ResolvedInvoice[]>([])
  const [loading, setLoading] = useState(false)

  const kind = entry.entryType === 'OTOMATIK' ? invoiceKindFor(entry.sourceEvent) : null
  const isManual = !kind || !entry.sourceDocumentId

  useEffect(() => {
    if (isManual) {
      setInvoices([])
      return
    }
    let cancelled = false
    setLoading(true)
    const invoiceBase = kind === 'SALES' ? '/api/sales/invoices' : '/api/purchases/invoices'
    const partyBase = kind === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
    apiClient
      .get<Invoice | PurchaseInvoice>(`${invoiceBase}/${entry.sourceDocumentId}`)
      .then(async (invRes) => {
        const invoice = invRes.data
        const partyId = kind === 'SALES' ? (invoice as Invoice).customerId : (invoice as PurchaseInvoice).supplierId
        const [partyRes, deliveryNotes] = await Promise.all([
          partyId ? apiClient.get<{ companyName: string }>(`${partyBase}/${partyId}`).catch(() => null) : Promise.resolve(null),
          Promise.all(
            (invoice.linkedDeliveryNoteIds ?? []).map((id) =>
              apiClient
                .get<DeliveryNote>(`/api/delivery-notes/${id}`)
                .then((r) => r.data)
                .catch(() => null),
            ),
          ),
        ])
        if (cancelled) return
        setInvoices([
          {
            kind: kind as InvoiceKind,
            invoice,
            partyName: partyRes?.data?.companyName ?? '-',
            deliveryNotes: deliveryNotes.filter((d): d is DeliveryNote => d != null),
          },
        ])
      })
      .catch(() => {
        if (!cancelled) setInvoices([])
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [entry.id])

  const openInNewTab = (route: string) => window.open(route, '_blank', 'noopener')

  return (
    <div>
      {/* B. Traceability Flow (İzlenebilirlik Ağacı Barı) */}
      <div className="trace-flow">
        {isManual ? (
          <span className="trace-flow-node trace-flow-node-active">
            <NotebookPen size={13} /> {entry.entryNumber} (Manuel Kayıt)
          </span>
        ) : (
          invoices.map((ri) => (
            <div key={ri.invoice.id} style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
              {ri.deliveryNotes.map((dn) => (
                <span key={dn.id} style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
                  <button type="button" className="trace-flow-node trace-flow-node-link" onClick={() => openInNewTab(ri.kind === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes')}>
                    <Truck size={13} /> {dn.deliveryNoteNumber}
                  </button>
                  <span className="trace-flow-arrow">──►</span>
                </span>
              ))}
              <button type="button" className="trace-flow-node trace-flow-node-link" onClick={() => openInNewTab(ri.kind === 'SALES' ? '/sales/invoices' : '/purchases/invoices')}>
                <FileText size={13} /> {ri.invoice.invoiceNumber}
              </button>
              <span className="trace-flow-arrow">──►</span>
            </div>
          ))
        )}
        {!isManual && (
          <span className="trace-flow-node trace-flow-node-active">
            <NotebookPen size={13} /> {entry.entryNumber} (Aktif)
          </span>
        )}
      </div>

      {/* C/D. Fatura Master Akordiyon + İrsaliye Nested Akordiyon */}
      {loading && <p className="form-hint">Bağlı belgeler yükleniyor...</p>}
      {!loading &&
        invoices.map((ri, idx) => (
          <Accordion
            key={ri.invoice.id}
            defaultOpen={idx === 0}
            title={
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.6rem', flexWrap: 'wrap' }}>
                <div>
                  <strong>{ri.invoice.invoiceNumber}</strong> <span className="form-hint">{ri.partyName}</span>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                  <span>{money(ri.invoice.grandTotal)}</span>
                  {ri.deliveryNotes.length > 0 && (
                    <span className="status-badge status-default" style={{ fontSize: '0.7rem' }}>
                      {ri.deliveryNotes.length} İrsaliye Bağlı
                    </span>
                  )}
                  <button
                    type="button"
                    className="icon-btn"
                    title="Fatura Listesine Git (yeni sekme)"
                    onClick={(e) => {
                      e.stopPropagation()
                      openInNewTab(ri.kind === 'SALES' ? '/sales/invoices' : '/purchases/invoices')
                    }}
                  >
                    <ExternalLink size={14} />
                  </button>
                </div>
              </div>
            }
          >
            <div className="form-grid-2" style={{ marginBottom: '0.75rem' }}>
              <div>
                <strong>Fatura Tarihi:</strong> {ri.invoice.invoiceDate}
              </div>
              <div>
                <strong>Net Tutar:</strong> {money(ri.invoice.netTotal)}
              </div>
              <div>
                <strong>KDV Tutarı:</strong> {money(ri.invoice.vatTotal)}
              </div>
              <div>
                <strong>Genel Toplam:</strong> {money(ri.invoice.grandTotal)}
              </div>
            </div>
            <div className="table-scroll-x">
              <table className="items-table">
                <thead>
                  <tr>
                    <th>Ürün</th>
                    <th>Miktar</th>
                    <th>Birim Fiyat</th>
                    <th>KDV %</th>
                    <th>Tutar</th>
                  </tr>
                </thead>
                <tbody>
                  {ri.invoice.items.map((item, i) => (
                    <tr key={i}>
                      <td>{item.productName ?? item.productId}</td>
                      <td>
                        {item.quantity} {item.unit ?? ''}
                      </td>
                      <td>{money(item.unitPrice)}</td>
                      <td>{item.vatRate}%</td>
                      <td>{money(item.lineTotal)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* D. İrsaliye Nested (İç) Akordiyon Listesi */}
            {ri.deliveryNotes.length > 0 && (
              <div className="accordion-nested" style={{ marginTop: '0.75rem' }}>
                {ri.deliveryNotes.map((dn) => (
                  <Accordion
                    key={dn.id}
                    title={
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.6rem', flexWrap: 'wrap' }}>
                        <div>
                          <Truck size={13} style={{ marginRight: '0.35rem', verticalAlign: 'text-bottom' }} />
                          <strong>{dn.deliveryNoteNumber}</strong> <span className="form-hint">{dn.deliveryDate}</span>
                          {dn.vehiclePlate && <span className="form-hint"> · Plaka: {dn.vehiclePlate}</span>}
                        </div>
                        <button
                          type="button"
                          className="icon-btn"
                          title="İrsaliye Listesine Git (yeni sekme)"
                          onClick={(e) => {
                            e.stopPropagation()
                            openInNewTab(ri.kind === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes')
                          }}
                        >
                          <ExternalLink size={14} />
                        </button>
                      </div>
                    }
                  >
                    <div className="form-grid-2" style={{ marginBottom: '0.75rem' }}>
                      <div>
                        <strong>Sevkiyat Adresi:</strong> {dn.shippingAddressText ?? '-'}
                      </div>
                      <div>
                        <strong>Şoför:</strong> {dn.driverName ?? '-'}
                      </div>
                      <div>
                        <strong>Taşıyıcı VKN:</strong> {dn.carrierTaxNumber ?? '-'}
                      </div>
                      <div>
                        <strong>Fiili Sevk Tarihi:</strong> {dn.actualShipDate ? new Date(dn.actualShipDate).toLocaleString('tr-TR') : '-'}
                      </div>
                    </div>
                    <div className="table-scroll-x">
                      <table className="items-table">
                        <thead>
                          <tr>
                            <th>Ürün</th>
                            <th>Miktar</th>
                            <th>Not</th>
                          </tr>
                        </thead>
                        <tbody>
                          {dn.items.map((item, i) => (
                            <tr key={i}>
                              <td>{item.productName ?? item.productId}</td>
                              <td>
                                {item.quantity} {item.unit ?? ''}
                              </td>
                              <td>{item.notes ?? '-'}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </Accordion>
                ))}
              </div>
            )}
          </Accordion>
        ))}
    </div>
  )
}
