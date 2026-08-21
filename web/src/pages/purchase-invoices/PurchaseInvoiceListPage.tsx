import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PurchaseInvoice, Supplier } from '../../api/types'
import { FileText } from 'lucide-react'
import { ActionsMenu } from '../../components/ActionsMenu'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'

/** bkz. PROGRESS.md madde 39 - "Fatura Listesi" (Satin Alma), InvoiceListPage.tsx (Satis) ile
 * ayni desende ama GiB/e-Fatura adimlari YOK (satin alma faturasi alici degil, ODEYEN taraf). */
export function PurchaseInvoiceListPage() {
  const navigate = useNavigate()
  const [invoices, setInvoices] = useState<PurchaseInvoice[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [error, setError] = useState<string | null>(null)
  const [detail, setDetail] = useState<PurchaseInvoice | null>(null)
  const [printMode, setPrintMode] = useState(false)

  const load = () => {
    apiClient.get<PurchaseInvoice[]>('/api/purchases/invoices').then((res) => setInvoices(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
  }, [])

  const supplierName = (id?: number) => suppliers.find((s) => s.id === id)?.companyName ?? (id ? `#${id}` : '-')

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const statusBadgeClass = (status?: string) =>
    status === 'APPROVED' ? 'status-approved' : status === 'CANCELLED' ? 'status-cancelled' : 'status-draft'
  const statusLabel = (status?: string) => (status === 'APPROVED' ? 'Onayli' : status === 'CANCELLED' ? 'Iptal' : 'Taslak')

  const withError = async (action: () => Promise<void>, fallback: string) => {
    setError(null)
    try {
      await action()
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? fallback)
    }
  }

  const onApprove = (invoice: PurchaseInvoice) =>
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/approve`)
    }, 'Fatura onaylanamadi')

  const onCancel = (invoice: PurchaseInvoice) => {
    if (!window.confirm(`${invoice.invoiceNumber} numarali fatura iptal edilsin mi? Stok ve cari bakiye otomatik ters kayitla duzeltilecek.`)) return
    withError(async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/cancel`)
    }, 'Fatura iptal edilemedi')
  }

  const onDelete = (invoice: PurchaseInvoice) => {
    if (!window.confirm(`${invoice.invoiceNumber} numarali taslak fatura silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/purchases/invoices/${invoice.id}`)
    }, 'Fatura silinemedi')
  }

  const onDuplicate = (invoice: PurchaseInvoice) =>
    withError(async () => {
      const full = (await apiClient.get<PurchaseInvoice>(`/api/purchases/invoices/${invoice.id}`)).data
      await apiClient.post('/api/purchases/invoices', {
        supplierId: full.supplierId,
        invoiceDate: new Date().toISOString().slice(0, 10),
        invoiceProfile: full.invoiceProfile,
        invoiceType: full.invoiceType,
        currency: full.currency,
        notes: full.notes,
        items: full.items.map((it) => ({ ...it, lineTotal: undefined })),
      })
    }, 'Fatura kopyalanamadi')

  const openDetail = async (invoice: PurchaseInvoice) => {
    const full = (await apiClient.get<PurchaseInvoice>(`/api/purchases/invoices/${invoice.id}`)).data
    setDetail(full)
  }

  const onPrint = async (invoice: PurchaseInvoice) => {
    await openDetail(invoice)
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

  const columns: ColumnDef<PurchaseInvoice>[] = [
    { key: 'invoiceNumber', header: 'Fatura No', accessor: (i) => i.invoiceNumber, filterType: 'text' },
    { key: 'supplier', header: 'Cari', accessor: (i) => supplierName(i.supplierId), filterType: 'text' },
    { key: 'invoiceDate', header: 'Tarih', accessor: (i) => i.invoiceDate, filterType: 'text' },
    { key: 'dueDate', header: 'Vade', accessor: (i) => i.dueDate ?? '-', filterType: 'text' },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (i) => i.grandTotal ?? 0,
      filterType: 'numberRange',
      render: (i) => `${money(i.grandTotal)} ${i.currency ?? 'TRY'}`,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (i) => i.status ?? '-',
      filterType: 'enum',
      enumOptions: ['DRAFT', 'APPROVED', 'CANCELLED'],
      render: (i) => <span className={`status-badge ${statusBadgeClass(i.status)}`}>{statusLabel(i.status)}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satin Alma Yonetimi', 'Islemler', 'Fatura Listesi']}
        title="Fatura Listesi (Satin Alma)"
        badge={{
          icon: FileText,
          text: `${invoices.filter((i) => i.status === 'DRAFT').length} Taslak / ${invoices.filter((i) => i.status === 'APPROVED').length} Onayli`,
        }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => navigate('/purchases/invoices/form')}>
            + Fatura Olustur
          </button>
        }
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={invoices}
        columns={columns}
        getRowId={(i) => i.id!}
        searchPlaceholder="Fatura ara..."
        actionsWidth="200px"
        selectable
        renderRowActions={(invoice) => {
          // bkz. GÖREV bölüm 7 (madde 46) - bkz. InvoiceListPage.tsx'teki AYNI aciklama.
          const isDraft = invoice.status === 'DRAFT'
          const isApproved = invoice.status === 'APPROVED'
          const isConfirmed = invoice.efaturaStatus === 'CONFIRMED'
          return (
            <ActionsMenu
              primaryAction={isDraft ? { label: "Onayla & GİB'e Gönder", onClick: () => onApprove(invoice) } : undefined}
              items={[
                { key: 'view', label: 'Goruntule / Detay', onClick: () => openDetail(invoice) },
                { key: 'print', label: 'Yazdir / Indir (PDF)', onClick: () => onPrint(invoice) },
                { key: 'copy', label: 'Kopyala / Yinele', onClick: () => onDuplicate(invoice) },
                { key: 'edit', label: 'Duzenle', onClick: () => navigate(`/purchases/invoices/form?editId=${invoice.id}`), hidden: !isDraft },
                { key: 'delete', label: 'Sil', danger: true, onClick: () => onDelete(invoice), hidden: !isDraft },
                {
                  key: 'return',
                  label: 'Iade Et',
                  onClick: () => navigate(`/purchases/returns/form?originalInvoiceId=${invoice.id}`),
                  hidden: !isApproved,
                },
                {
                  key: 'payment',
                  label: 'Odeme Ekle',
                  onClick: () =>
                    navigate(
                      `/finance/transactions/form?partyType=SUPPLIER&partyId=${invoice.supplierId}&invoiceId=${invoice.id}&amount=${invoice.grandTotal}`,
                    ),
                  hidden: !isApproved,
                },
                {
                  key: 'cancel',
                  label: 'Iptal Et',
                  danger: true,
                  onClick: () => onCancel(invoice),
                  hidden: !isApproved || !isConfirmed,
                },
              ]}
            />
          )
        }}
      />
      {detail && (
        <Modal title={`Fatura Detayi - ${detail.invoiceNumber}`} onClose={() => setDetail(null)} wide>
          <div>
            <div className="form-grid-2">
              <div>
                <strong>Cari:</strong> {supplierName(detail.supplierId)}
              </div>
              <div>
                <strong>Fatura Tarihi:</strong> {detail.invoiceDate}
              </div>
              <div>
                <strong>Vade Tarihi:</strong> {detail.dueDate ?? '-'}
              </div>
              <div>
                <strong>Fatura Senaryosu / Tipi:</strong> {detail.invoiceProfile ?? '-'} / {detail.invoiceType ?? '-'}
              </div>
              <div>
                <strong>Durum:</strong> <span className={`status-badge ${statusBadgeClass(detail.status)}`}>{statusLabel(detail.status)}</span>
              </div>
              <div>
                <strong>Para Birimi:</strong> {detail.currency ?? 'TRY'}
              </div>
            </div>
            <table className="items-table" style={{ marginTop: '1rem' }}>
              <thead>
                <tr>
                  <th>Urun</th>
                  <th>Miktar</th>
                  <th>Birim Fiyat</th>
                  <th>KDV %</th>
                  <th>Tutar</th>
                </tr>
              </thead>
              <tbody>
                {detail.items.map((item, idx) => (
                  <tr key={idx}>
                    <td>#{item.productId}</td>
                    <td>{item.quantity}</td>
                    <td>{money(item.unitPrice)}</td>
                    <td>{item.vatRate}</td>
                    <td>{money(item.lineTotal)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div style={{ textAlign: 'right', marginTop: '0.75rem' }}>
              <div>Ara Toplam: {money(detail.netTotal)}</div>
              <div>KDV: {money(detail.vatTotal)}</div>
              <div style={{ fontWeight: 700 }}>Genel Toplam: {money(detail.grandTotal)} {detail.currency ?? 'TRY'}</div>
            </div>
            {detail.notes && (
              <div style={{ marginTop: '0.75rem' }}>
                <strong>Not / Aciklama:</strong> {detail.notes}
              </div>
            )}
          </div>
        </Modal>
      )}
    </div>
  )
}
