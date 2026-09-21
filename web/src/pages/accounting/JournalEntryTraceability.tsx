import { CornerDownRight, ExternalLink, FileText, NotebookPen, Truck, Undo2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, DeliveryNote, Invoice, JournalEntry, PurchaseInvoice } from '../../api/types'
import { UnitText } from '../../hooks/useUnitLabel'

type InvoiceKind = 'SALES' | 'PURCHASE'

interface ResolvedInvoice {
  kind: InvoiceKind
  invoice: Invoice | PurchaseInvoice
  partyName: string
  deliveryNotes: DeliveryNote[]
  /** bkz. sınıf yorumu B - İade Senaryo Guard. */
  returnEntry: { creditNoteNumber: string; journalEntryNumber?: string } | null
}

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** bkz. "İRSALİYE / FATURA / YEVMİYE FİŞİ DÜZENLEME MODLARI, ÜRÜN İSKONTO OTO-DOLDURMA VE
 * ÇOKLU İRSALİYE BAĞLI BELGELER GÖRSELLEŞTİRMESİ" master prompt bölüm 3 - "Mevcut Hata":
 * 2+ irsaliyenin birleştiği bir faturada eski görünüm irsaliyeleri BİRBİRİ ARDINA (doğrusal
 * bir zincir: IRS-A──►IRS-B──►FAT──►YEV) gösteriyordu - bu, irsaliyelerin birbirine bağlı
 * olduğu YANLIŞ algısını veriyordu. Bu SVG bileşeni, N adet bağımsız irsaliyenin TEK bir
 * faturaya PARALEL/dallanan bir köşeli ayraçla (`┐`/`┘` biçiminde) beslendiğini gösterir -
 * satır yüksekliği/boşluğu `.trace-branch-sources`teki CSS `gap`/düğüm yüksekliğiyle BİREBİR
 * eşleşecek şekilde sabit `ROW_H`/`GAP` sabitleriyle hesaplanır. */
function BranchConnector({ count }: { count: number }) {
  const ROW_H = 30
  const GAP = 8
  const W = 28
  const totalH = count * ROW_H + (count - 1) * GAP
  const firstCenter = ROW_H / 2
  const lastCenter = totalH - ROW_H / 2
  const midY = (firstCenter + lastCenter) / 2
  const stroke = { stroke: 'var(--color-border)' }
  return (
    <svg width={W} height={totalH} style={{ flexShrink: 0 }} aria-hidden="true">
      {Array.from({ length: count }).map((_, i) => {
        const y = i * (ROW_H + GAP) + ROW_H / 2
        return <line key={i} x1={0} y1={y} x2={W / 2} y2={y} strokeWidth={2} style={stroke} />
      })}
      <line x1={W / 2} y1={firstCenter} x2={W / 2} y2={lastCenter} strokeWidth={2} style={stroke} />
      <line x1={W / 2} y1={midY} x2={W} y2={midY} strokeWidth={2} style={stroke} />
    </svg>
  )
}

function invoiceKindFor(sourceEvent?: string): InvoiceKind | null {
  if (!sourceEvent) return null
  if (sourceEvent.startsWith('SALES_')) return 'SALES'
  if (sourceEvent.startsWith('PURCHASE_')) return 'PURCHASE'
  return null
}

/**
 * bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt (bölüm 2) - Traceability Drawer
 * (Bağlı Belgeler Paneli): Üst Stepper Akışı + İçerik Kartları (Fatura/İrsaliye). Önceki
 * ("ERP Frontend UI/UX İyileştirmeleri") master prompt'un akordiyon tabanlı sürümünün YERİNE
 * geçer - bu sürüm kartları HER ZAMAN açık/statik gösterir (akordiyon/aç-kapa YOK, daha basit
 * bir sunum istendi).
 *
 * <p>A. Üst Stepper Akışı + İade Senaryo Guard: `entry` OTOMATIK değilse VEYA
 * `sourceDocumentId` yoksa (manuel/sistem kaynaklı fişler) bar yalnızca
 * "[ 📑 {FIS_NO} (Manuel Kayıt) ]" gösterir. Orijinal faturaya bağlı ONAYLANMIŞ bir İade
 * (CreditNote) varsa, Fatura düğümünden dikey kırılan bir alt şube ile
 * "[ ↩️ İade Faturası ] ──► [ 📑 İade Yevmiyesi ]" eklenir (mevcut `/api/returns` +
 * `/api/accounting/journal-entries` uç noktaları client-side birleştirilerek çözülür - YENİ
 * bir backend uç noktası GEREKMEDİ).
 *
 * <p>B. İçerik Kartları: Fatura Kartı (mavi sol kenar çizgili) + altında dikey kesikli
 * çizgiyle bağlı İrsaliye Kartı/Kartları (yeşil sol kenar çizgili) - bkz. `.doc-card-invoice`/
 * `.doc-card-delivery`/`.doc-card-connector` (index.css).
 *
 * <p>Bilinçli mimari uyarlaması (DEĞİŞMEDİ): GÖREV'in `/sales/invoices/:id` gibi TEKİL kayıt
 * route'larına yönlendirme isteği bu projede KARŞILIĞI OLMAYAN bir route'a atıfta bulunuyordu
 * - bunun yerine mevcut, GERÇEK liste route'larına `invoice_no`/`despatch_no` sorgu
 * parametreleriyle (bkz. "ERP Muhasebe, Fatura ve İade Yönetimi" master prompt bölüm 3),
 * yeni sekmede yönlendirilir.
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
    const returnEventType = kind === 'SALES' ? 'SALES_RETURN_APPROVED' : 'PURCHASE_RETURN_APPROVED'
    apiClient
      .get<Invoice | PurchaseInvoice>(`${invoiceBase}/${entry.sourceDocumentId}`)
      .then(async (invRes) => {
        const invoice = invRes.data
        const partyId = kind === 'SALES' ? (invoice as Invoice).customerId : (invoice as PurchaseInvoice).supplierId
        const [partyRes, deliveryNotes, creditNotes, journalEntries] = await Promise.all([
          partyId ? apiClient.get<{ companyName: string }>(`${partyBase}/${partyId}`).catch(() => null) : Promise.resolve(null),
          Promise.all(
            (invoice.linkedDeliveryNoteIds ?? []).map((id) =>
              apiClient
                .get<DeliveryNote>(`/api/delivery-notes/${id}`)
                .then((r) => r.data)
                .catch(() => null),
            ),
          ),
          apiClient
            .get<CreditNote[]>('/api/returns', { params: { direction: kind } })
            .then((r) => r.data)
            .catch(() => [] as CreditNote[]),
          apiClient
            .get<JournalEntry[]>('/api/accounting/journal-entries')
            .then((r) => r.data)
            .catch(() => [] as JournalEntry[]),
        ])
        if (cancelled) return

        const linkedReturn = creditNotes.find((cn) => cn.originalInvoiceId === invoice.id && cn.status === 'APPROVED')
        let returnEntry: ResolvedInvoice['returnEntry'] = null
        if (linkedReturn) {
          const returnJournalEntry = journalEntries.find((je) => je.sourceEvent === returnEventType && je.sourceDocumentId === linkedReturn.id)
          returnEntry = { creditNoteNumber: linkedReturn.creditNoteNumber ?? '-', journalEntryNumber: returnJournalEntry?.entryNumber }
        }

        setInvoices([
          {
            kind: kind as InvoiceKind,
            invoice,
            partyName: partyRes?.data?.companyName ?? '-',
            deliveryNotes: deliveryNotes.filter((d): d is DeliveryNote => d != null),
            returnEntry,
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
  const invoiceListRoute = (k: InvoiceKind) => (k === 'SALES' ? '/sales/invoices' : '/purchases/invoices')
  const deliveryListRoute = (k: InvoiceKind) => (k === 'SALES' ? '/sales/delivery-notes' : '/purchases/delivery-notes')

  return (
    <div>
      {/* A. Üst Stepper Akışı */}
      <div className="trace-flow">
        {isManual ? (
          <span className="trace-flow-node trace-flow-node-active">
            <NotebookPen size={13} /> {entry.entryNumber} (Manuel Kayıt)
          </span>
        ) : (
          invoices.map((ri) => (
            <div key={ri.invoice.id} style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', flexWrap: 'wrap' }}>
              {/* bkz. sınıf yorumu (bölüm 3) - 2+ irsaliye varsa DALLANMA (bracket) görseli;
               * 0/1 irsaliye varsa eskisi gibi tek bir doğrusal ok yeterli/doğrudur. */}
              {ri.deliveryNotes.length >= 2 ? (
                <div style={{ display: 'flex', alignItems: 'center' }}>
                  <div className="trace-branch-sources">
                    {ri.deliveryNotes.map((dn) => (
                      <button
                        key={dn.id}
                        type="button"
                        className="trace-flow-node trace-flow-node-link"
                        onClick={() => openInNewTab(`${deliveryListRoute(ri.kind)}?despatch_no=${encodeURIComponent(dn.deliveryNoteNumber ?? '')}`)}
                      >
                        <Truck size={13} /> {dn.deliveryNoteNumber}
                      </button>
                    ))}
                  </div>
                  <BranchConnector count={ri.deliveryNotes.length} />
                </div>
              ) : (
                ri.deliveryNotes.map((dn) => (
                  <span key={dn.id} style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
                    <button
                      type="button"
                      className="trace-flow-node trace-flow-node-link"
                      onClick={() => openInNewTab(`${deliveryListRoute(ri.kind)}?despatch_no=${encodeURIComponent(dn.deliveryNoteNumber ?? '')}`)}
                    >
                      <Truck size={13} /> {dn.deliveryNoteNumber}
                    </button>
                    <span className="trace-flow-arrow">──►</span>
                  </span>
                ))
              )}
              <button
                type="button"
                className="trace-flow-node trace-flow-node-link"
                onClick={() => openInNewTab(`${invoiceListRoute(ri.kind)}?invoice_no=${encodeURIComponent(ri.invoice.invoiceNumber ?? '')}`)}
              >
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

      {/* A. İade Senaryo Guard - Fatura düğümünden dikey kırılan alt şube. */}
      {!isManual &&
        invoices.map(
          (ri) =>
            ri.returnEntry && (
              <div key={`return-${ri.invoice.id}`} className="trace-flow-subbranch">
                <CornerDownRight size={14} className="trace-flow-subbranch-icon" />
                <span className="trace-flow-node trace-flow-node-link" style={{ background: '#fef2f2', borderColor: '#fecaca' }}>
                  <Undo2 size={13} /> {ri.returnEntry.creditNoteNumber}
                </span>
                {ri.returnEntry.journalEntryNumber && (
                  <>
                    <span className="trace-flow-arrow">──►</span>
                    <span className="trace-flow-node trace-flow-node-active" style={{ background: '#b91c1c', borderColor: '#b91c1c' }}>
                      <NotebookPen size={13} /> {ri.returnEntry.journalEntryNumber}
                    </span>
                  </>
                )}
              </div>
            ),
        )}

      {/* B. İçerik Kartları */}
      {loading && <p className="form-hint">Bağlı belgeler yükleniyor...</p>}
      {!loading &&
        invoices.map((ri) => (
          <div key={ri.invoice.id}>
            <div className="doc-card doc-card-invoice">
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.6rem', flexWrap: 'wrap' }}>
                <div>
                  <FileText size={14} style={{ marginRight: '0.35rem', verticalAlign: 'text-bottom' }} />
                  <strong>{ri.invoice.invoiceNumber}</strong> <span className="form-hint">{ri.partyName}</span>
                </div>
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                  <span>{money(ri.invoice.grandTotal)}</span>
                  <button
                    type="button"
                    className="icon-btn"
                    title="Fatura Listesine Git (yeni sekme)"
                    onClick={() => openInNewTab(`${invoiceListRoute(ri.kind)}?invoice_no=${encodeURIComponent(ri.invoice.invoiceNumber ?? '')}`)}
                  >
                    <ExternalLink size={14} />
                  </button>
                </div>
              </div>
              <div className="form-grid-2" style={{ marginTop: '0.6rem' }}>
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
              <div className="table-scroll-x" style={{ marginTop: '0.6rem' }}>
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
                          {item.quantity} <UnitText code={item.unit} />
                        </td>
                        <td>{money(item.unitPrice)}</td>
                        <td>{item.vatRate}%</td>
                        <td>{money(item.lineTotal)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {ri.deliveryNotes.map((dn) => (
              <div key={dn.id}>
                <div className="doc-card-connector" />
                <div className="doc-card doc-card-delivery">
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.6rem', flexWrap: 'wrap' }}>
                    <div>
                      <Truck size={14} style={{ marginRight: '0.35rem', verticalAlign: 'text-bottom' }} />
                      <strong>{dn.deliveryNoteNumber}</strong> <span className="form-hint">{dn.deliveryDate}</span>
                      {dn.vehiclePlate && <span className="form-hint"> · Plaka: {dn.vehiclePlate}</span>}
                    </div>
                    <button
                      type="button"
                      className="icon-btn"
                      title="İrsaliye Listesine Git (yeni sekme)"
                      onClick={() => openInNewTab(`${deliveryListRoute(ri.kind)}?despatch_no=${encodeURIComponent(dn.deliveryNoteNumber ?? '')}`)}
                    >
                      <ExternalLink size={14} />
                    </button>
                  </div>
                  <div className="form-grid-2" style={{ marginTop: '0.6rem' }}>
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
                  <div className="table-scroll-x" style={{ marginTop: '0.6rem' }}>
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
                              {item.quantity} <UnitText code={item.unit} />
                            </td>
                            <td>{item.notes ?? '-'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              </div>
            ))}
          </div>
        ))}
    </div>
  )
}
