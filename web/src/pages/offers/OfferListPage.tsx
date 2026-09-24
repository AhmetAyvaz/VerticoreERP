import { confirmDialog } from '../../components/ConfirmDialog'
import { CheckCircle2, FileText, Link2, Mail, Pencil, Printer, Save, ShoppingCart, Trash2, XCircle } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CompanyProfile, Customer, Offer, Supplier } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { ProgressBadge } from '../../components/ProgressBadge'
import { RelatedDocsCell, RelatedDocumentsDrawer } from '../../components/RelatedDocumentsDrawer'
import { usePermissions } from '../../hooks/usePermissions'
import { useNotification } from '../../layout/NotificationContext'
import { type ModuleKind, OFFER_STATUS_LABELS, money, statusBadgeClass } from '../orders/orderShared'
import { BulkOfferActionsBar } from './BulkOfferActionsBar'
import { OfferOfficialTemplate } from './OfferOfficialTemplate'

/** bkz. PROGRESS madde 116/118 + madde 136 MODÜL 3 - Satış/Satın Alma Teklifi Listesi (ortak bileşen).
 * `embedded` true iken konsol sekmesi olarak render edilir (PageHeader gizli).
 * bkz. "UI/UX Standardizasyonu" yönergesi madde C - `hideEmbeddedActions` true iken sekmenin
 * kendi "Toplu İşlemler / + Yeni Teklif" barı RENDER EDİLMEZ; seçim/satır state'i
 * `onEmbeddedState` ile üst konsola taşınır (Toplu İşlemler konsol başlığına konur). */
export function OfferListPage({
  kind,
  embedded = false,
  hideEmbeddedActions = false,
  onEmbeddedState,
}: {
  kind: ModuleKind
  embedded?: boolean
  hideEmbeddedActions?: boolean
  onEmbeddedState?: (s: { selectedIds: Set<string | number>; rows: Offer[]; reload: () => void }) => void
}) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const { hasPermission } = usePermissions()
  const [rows, setRows] = useState<Offer[]>([])
  const [chainDrawer, setChainDrawer] = useState<{ type: string; id: number } | null>(null)
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  // bkz. PROGRESS madde 119 bölüm 6 - Teklif kurumsal PDF/yazdırma + e-posta (SATIŞ: müşteri,
  // SATIN ALMA: tedarikçi).
  const [docOffer, setDocOffer] = useState<Offer | null>(null)
  const [company, setCompany] = useState<CompanyProfile | null>(null)
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [emailReq, setEmailReq] = useState<
    { offer: Offer; to: string; subject: string; message: string; pdfBase64: string; fileName: string; sending: boolean } | null
  >(null)

  const base = kind === 'SALES' ? '/api/sales/offers' : '/api/purchases/offers'
  const uiBase = kind === 'SALES' ? '/sales/offers' : '/purchases/offers'
  const perm = kind === 'SALES' ? 'SALES.OFFERS' : 'PURCHASE.OFFERS'
  const chainType = kind === 'SALES' ? 'SALES_OFFER' : 'PURCHASE_OFFER'
  const orderUiBase = kind === 'SALES' ? '/sales/orders' : '/purchases/orders'
  const partyLabel = kind === 'SALES' ? 'Müşteri' : 'Tedarikçi'
  const title = kind === 'SALES' ? 'Satış Teklifleri' : 'Satın Alma Teklifleri'

  const load = useCallback(() => {
    apiClient.get<Offer[]>(base).then((res) => setRows(res.data))
  }, [base])

  useEffect(load, [load])

  // bkz. yönerge madde C - konsol, "Toplu İşlemler" barını kendi başlığında render edebilsin diye
  // seçim + satır + reload state'i yukarı taşınır.
  useEffect(() => {
    onEmbeddedState?.({ selectedIds, rows, reload: load })
  }, [onEmbeddedState, selectedIds, rows, load])

  useEffect(() => {
    apiClient.get<CompanyProfile>('/api/company/profile').then((res) => setCompany(res.data)).catch(() => {})
    const partyEndpoint = kind === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data)).catch(() => {})
  }, [kind])

  const partyOf = (o: Offer) => parties.find((p) => p.id === (kind === 'SALES' ? o.customerId : o.supplierId))

  /** Teklif belgesini (kalemler dahil) çekip kurumsal şablon modalını açar. */
  const openDoc = async (o: Offer) => {
    try {
      const full = (await apiClient.get<Offer>(`${base}/${o.id}`)).data
      setDocOffer(full)
    } catch {
      setDocOffer(o)
    }
  }

  const sendEmail = async () => {
    if (!emailReq) return
    setEmailReq({ ...emailReq, sending: true })
    try {
      await apiClient.post(`${base}/${emailReq.offer.id}/send-email`, {
        to: emailReq.to,
        subject: emailReq.subject,
        message: emailReq.message,
        pdfBase64: emailReq.pdfBase64,
        fileName: emailReq.fileName,
      })
      showNotification({ type: 'success', title: 'Gönderildi', message: `Teklif ${emailReq.to} adresine e-posta ile gönderildi.` })
      setEmailReq(null)
      setDocOffer(null)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Gönderilemedi', message: err.response?.data?.message ?? err.response?.data?.error ?? 'E-posta gönderilemedi.' })
      setEmailReq({ ...emailReq, sending: false })
    }
  }

  const act = async (o: Offer, action: string, confirmMsg?: string) => {
    if (confirmMsg && !await confirmDialog(confirmMsg)) return
    try {
      if (action === 'convert-to-order') {
        const res = await apiClient.post<{ id: number }>(`${base}/${o.id}/convert-to-order`, {})
        showNotification({ type: 'success', title: 'Siparişe Dönüştürüldü', message: `Sipariş oluşturuldu (#${res.data.id}).` })
        navigate(`${orderUiBase}/${res.data.id}`)
        return
      }
      await apiClient.post(`${base}/${o.id}/${action}`)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: err.response?.data?.message ?? err.response?.data?.error ?? 'İşlem yapılamadı.' })
    }
  }

  const onDelete = async (o: Offer) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`${base}/${o.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<Offer>[] = [
    {
      key: 'offerNumber',
      header: 'Teklif No',
      accessor: (o) => o.offerNumber,
      width: '160px',
      render: (o) => (
        <button
          type="button"
          className="doc-number-badge"
          onClick={() => navigate(`${uiBase}/${o.id}`)}
        >
          {o.offerNumber}
        </button>
      ),
    },
    { key: 'partyName', header: partyLabel, accessor: (o) => o.partyName, filterType: 'text' },
    { key: 'salesRep', header: 'Plasiyer', accessor: (o) => o.salesRepresentativeLabel ?? '-', filterType: 'text', width: '160px' },
    { key: 'offerDate', header: 'Tarih', accessor: (o) => o.offerDate, filterType: 'dateRange', width: '120px' },
    { key: 'validUntilDate', header: 'Son Geçerlilik', accessor: (o) => o.validUntilDate, filterType: 'dateRange', width: '130px' },
    { key: 'revisionNo', header: 'Rev.', accessor: (o) => o.revisionNo ?? 0, width: '70px' },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (o) => o.grandTotal ?? 0,
      render: (o) => `${money(o.grandTotal)} ${o.currency ?? 'TRY'}`,
      width: '150px',
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (o) => OFFER_STATUS_LABELS[o.status ?? ''] ?? o.status,
      filterType: 'enum',
      enumOptions: Object.values(OFFER_STATUS_LABELS),
      width: '150px',
      render: (o) => <span className={statusBadgeClass(o.status)}>{OFFER_STATUS_LABELS[o.status ?? ''] ?? o.status}</span>,
    },
    // bkz. PROGRESS madde 155 FAZ 6 - SİPARİŞ DURUMU süreç izleme (mevcut DURUM'a dokunmadan)
    ...(kind === 'SALES'
      ? [
          {
            key: 'orderStatus',
            header: 'Sipariş Durumu',
            accessor: (o: Offer) =>
              (o.totalQuantity ?? 0) > 0 ? Math.round(((o.orderedQuantityTotal ?? 0) / (o.totalQuantity ?? 1)) * 100) : 0,
            width: '150px',
            render: (o: Offer) =>
              (o.totalQuantity ?? 0) === 0 ? '-' : <ProgressBadge done={o.orderedQuantityTotal} total={o.totalQuantity} />,
          } as ColumnDef<Offer>,
        ]
      : []),
    {
      key: 'relatedDocuments',
      header: 'Bağlı Belgeler',
      accessor: (o) => (o.relatedDocuments ?? []).map((d) => d.number).join(', '),
      width: '160px',
      render: (o) => (
        <RelatedDocsCell docs={o.relatedDocuments} onOpen={() => setChainDrawer({ type: chainType, id: o.id! })} />
      ),
    },
  ]

  const renderRowActions = (o: Offer) => {
    const s = o.status
    const icon = (title: string, Icon: typeof FileText, onClick: () => void, danger = false) => (
      <button type="button" title={title} onClick={onClick} className={danger ? 'icon-btn icon-btn-danger' : 'icon-btn'}>
        <Icon size={16} />
      </button>
    )
    return (
      <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end', flexWrap: 'wrap' }}>
        {/* bkz. PROGRESS madde 119 bölüm 5 - "Görüntüle" göz ikonu KALDIRILDI (mavi belge no
         * rozeti zaten detaya götürüyor); Fatura listesindeki gibi disk/"Kaydet" ikonu. */}
        {s === 'DRAFT' && hasPermission(`${perm}.UPDATE`) && icon('Düzenle', Pencil, () => navigate(`${uiBase}/${o.id}/edit`))}
        {s === 'DRAFT' && hasPermission(`${perm}.SEND`) && icon('Kaydet', Save, () => act(o, 'send'))}
        {s === 'SENT' && hasPermission(`${perm}.ACCEPT`) && icon('Kabul Et', CheckCircle2, () => act(o, 'accept'))}
        {s === 'SENT' && hasPermission(`${perm}.REJECT`) && icon('Reddet', XCircle, () => act(o, 'reject'), true)}
        {s === 'ACCEPTED' &&
          hasPermission(`${perm}.CONVERT_ORDER`) &&
          icon('Siparişe Dönüştür', ShoppingCart, () => act(o, 'convert-to-order'))}
        {s !== 'CONVERTED_TO_ORDER' &&
          s !== 'CANCELLED' &&
          hasPermission(`${perm}.CANCEL`) &&
          icon('İptal Et', XCircle, () => act(o, 'cancel', 'Teklif iptal edilecek. Emin misiniz?'), true)}
        {s === 'DRAFT' && !o.convertedOrderId && hasPermission(`${perm}.DELETE`) && icon('Sil', Trash2, () => onDelete(o), true)}
        {/* bkz. PROGRESS madde 119 bölüm 6 - kurumsal PDF/Yazdır + E-Posta (Satış & Satın Alma). */}
        {icon('Yazdır / PDF', Printer, () => openDoc(o))}
        {hasPermission(`${perm}.SEND`) && icon('E-Posta Gönder', Mail, () => openDoc(o))}
        {icon('Bağlı Belgeler', Link2, () => setChainDrawer({ type: chainType, id: o.id! }))}
      </div>
    )
  }

  return (
    <div>
      {!embedded && (
        <PageHeader
          breadcrumb={[kind === 'SALES' ? 'Satış' : 'Satın Alma', 'İşlemler', title]}
          title={title}
          badge={{ icon: FileText, text: `Toplam: ${rows.length}` }}
          actions={
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              <BulkOfferActionsBar kind={kind} selectedIds={selectedIds} rows={rows} onDone={() => { setSelectedIds(new Set()); load() }} />
              <PermissionGuard permission={`${perm}.CREATE`}>
                <button type="button" className="btn btn-primary" onClick={() => navigate(`${uiBase}/new`)}>
                  + Yeni Teklif
                </button>
              </PermissionGuard>
            </div>
          }
        />
      )}
      {embedded && !hideEmbeddedActions && (
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginBottom: 'var(--space-3)' }}>
          <BulkOfferActionsBar kind={kind} selectedIds={selectedIds} rows={rows} onDone={() => { setSelectedIds(new Set()); load() }} />
          <PermissionGuard permission={`${perm}.CREATE`}>
            <button type="button" className="btn btn-primary" onClick={() => navigate(`${uiBase}/new`)}>+ Yeni Teklif</button>
          </PermissionGuard>
        </div>
      )}
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(o) => o.id!}
        renderRowActions={renderRowActions}
        actionsWidth="300px"
        selectable
        onSelectionChange={setSelectedIds}
        searchPlaceholder="Teklif ara..."
        storageKey={`table_offer_${kind.toLowerCase()}_v2`}
      />
      {chainDrawer && (
        <RelatedDocumentsDrawer type={chainDrawer.type} id={chainDrawer.id} onClose={() => setChainDrawer(null)} />
      )}
      {docOffer && (
        <Modal title={`Teklif Belgesi - ${docOffer.offerNumber ?? ''}`} onClose={() => setDocOffer(null)} wide>
          <OfferOfficialTemplate
            offer={docOffer}
            company={company}
            party={partyOf(docOffer)}
            kind={kind}
            onRequestEmail={
              hasPermission(`${perm}.SEND`)
                ? (pdfBase64, fileName) => {
                    const p = partyOf(docOffer)
                    const noun = kind === 'SALES' ? 'fiyat teklifimiz' : 'satın alma teklif talebimiz'
                    setEmailReq({
                      offer: docOffer,
                      to: p?.email ?? '',
                      subject: `${docOffer.offerNumber ?? 'Teklif'} - ${kind === 'SALES' ? 'Fiyat Teklifi' : 'Satın Alma Teklif Talebi'}`,
                      message: `Sayın ${p?.companyName ?? docOffer.partyName ?? 'Yetkili'},\n\n${docOffer.offerNumber ?? ''} numaralı ${noun} ekte yer almaktadır.\n\nBilgilerinize sunarız.\n\nSaygılarımızla,\n${company?.name ?? ''}`,
                      pdfBase64,
                      fileName,
                      sending: false,
                    })
                  }
                : undefined
            }
          />
        </Modal>
      )}
      {emailReq && (
        <Modal title="Teklifi E-Posta ile Gönder" onClose={() => !emailReq.sending && setEmailReq(null)}>
          <div className="form-grid" style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
            <label>
              Alıcı E-Posta
              <input
                type="email"
                value={emailReq.to}
                onChange={(e) => setEmailReq({ ...emailReq, to: e.target.value })}
                placeholder="musteri@firma.com"
              />
            </label>
            <label>
              Konu
              <input value={emailReq.subject} onChange={(e) => setEmailReq({ ...emailReq, subject: e.target.value })} />
            </label>
            <label>
              Mesaj
              <textarea
                rows={7}
                value={emailReq.message}
                onChange={(e) => setEmailReq({ ...emailReq, message: e.target.value })}
              />
            </label>
            <p className="form-hint">Ek: {emailReq.fileName} (PDF)</p>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" disabled={emailReq.sending} onClick={() => setEmailReq(null)}>
                Vazgeç
              </button>
              <button type="button" className="btn btn-primary" disabled={emailReq.sending || !emailReq.to.trim()} onClick={sendEmail}>
                {emailReq.sending ? 'Gönderiliyor...' : 'Gönder'}
              </button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  )
}
