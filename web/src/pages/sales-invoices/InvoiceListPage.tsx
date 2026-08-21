import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, Invoice } from '../../api/types'
import { FileText } from 'lucide-react'
import { ActionsMenu } from '../../components/ActionsMenu'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'

/**
 * bkz. PROGRESS.md madde 39 - "Fatura Listesi" (Sistem geneli Sidebar Menu
 * Temizligi kapsaminda `/sales/invoices/form` sidebar'dan kaldirildi, tum
 * olusturma islemleri buradaki "+ Fatura Olustur" butonu uzerinden yapilir).
 * `SalesTransactionsPage` (Satis Hareketleri, Fatura/Irsaliye/Iade KARISIK
 * tek dokum) ile KARISTIRILMASIN - o ekran BILINCLI olarak degistirilmedi
 * (capraz-belge tarihce/audit gorunumu), bu ekran ise SADECE faturaya ozel,
 * zengin Akilli Islemler menusune sahip YENI bir liste.
 */
export function InvoiceListPage() {
  const navigate = useNavigate()
  const [invoices, setInvoices] = useState<Invoice[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [error, setError] = useState<string | null>(null)
  const [detail, setDetail] = useState<Invoice | null>(null)
  const [printMode, setPrintMode] = useState(false)

  const load = () => {
    apiClient.get<Invoice[]>('/api/sales/invoices').then((res) => setInvoices(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
  }, [])

  const customerName = (id?: number) => customers.find((c) => c.id === id)?.companyName ?? (id ? `#${id}` : 'Nihai Tuketici')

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

  const onSendToGib = (invoice: Invoice) =>
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/approve`)
    }, 'Fatura onaylanamadi / GiB\'e gonderilemedi')

  const onCancel = (invoice: Invoice) => {
    if (!window.confirm(`${invoice.invoiceNumber} numarali fatura iptal edilsin mi? Stok ve cari bakiye otomatik ters kayitla duzeltilecek.`)) return
    withError(async () => {
      await apiClient.post(`/api/sales/invoices/${invoice.id}/cancel`)
    }, 'Fatura iptal edilemedi')
  }

  const onDelete = (invoice: Invoice) => {
    if (!window.confirm(`${invoice.invoiceNumber} numarali taslak fatura silinsin mi?`)) return
    withError(async () => {
      await apiClient.delete(`/api/sales/invoices/${invoice.id}`)
    }, 'Fatura silinemedi')
  }

  const onDuplicate = (invoice: Invoice) =>
    withError(async () => {
      const full = (await apiClient.get<Invoice>(`/api/sales/invoices/${invoice.id}`)).data
      await apiClient.post('/api/sales/invoices', {
        customerId: full.customerId,
        billingAddressId: full.billingAddressId,
        invoiceDate: new Date().toISOString().slice(0, 10),
        paymentType: full.paymentType,
        source: 'STANDARD',
        invoiceProfile: full.invoiceProfile,
        invoiceType: full.invoiceType,
        currency: full.currency,
        notes: full.notes,
        items: full.items.map((it) => ({ ...it, lineTotal: undefined })),
      })
    }, 'Fatura kopyalanamadi')

  const openDetail = async (invoice: Invoice) => {
    const full = (await apiClient.get<Invoice>(`/api/sales/invoices/${invoice.id}`)).data
    setDetail(full)
  }

  const onPrint = async (invoice: Invoice) => {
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

  const columns: ColumnDef<Invoice>[] = [
    { key: 'invoiceNumber', header: 'Fatura No', accessor: (i) => i.invoiceNumber, filterType: 'text' },
    { key: 'customer', header: 'Cari', accessor: (i) => customerName(i.customerId), filterType: 'text' },
    { key: 'invoiceDate', header: 'Tarih', accessor: (i) => i.invoiceDate, filterType: 'text' },
    { key: 'dueDate', header: 'Vade', accessor: (i) => i.dueDate ?? '-', filterType: 'text' },
    { key: 'invoiceProfile', header: 'Profil', accessor: (i) => i.invoiceProfile ?? '-', filterType: 'text' },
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
        breadcrumb={['Satis Yonetimi', 'Islemler', 'Fatura Listesi']}
        title="Fatura Listesi"
        badge={{
          icon: FileText,
          text: `${invoices.filter((i) => i.status === 'DRAFT').length} Taslak / ${invoices.filter((i) => i.status === 'APPROVED').length} Onayli`,
        }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => navigate('/sales/invoices/form')}>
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
        actionsWidth="240px"
        selectable
        renderRowActions={(invoice) => {
          // bkz. GÖREV bölüm 7 (madde 46) - "Düzenle"/"Sil" artık `isDraft`in yanı sıra otomatik
          // olarak doğru davranır: efaturaStatus REJECTED -> status DRAFT (yeniden düzenlenebilir),
          // PENDING/CONFIRMED -> status APPROVED (kilitli) - bkz. SalesInvoiceService.
          const isDraft = invoice.status === 'DRAFT'
          const isApproved = invoice.status === 'APPROVED'
          const isConfirmed = invoice.efaturaStatus === 'CONFIRMED'
          return (
            <ActionsMenu
              primaryAction={isDraft ? { label: "Onayla & GİB'e Gönder", onClick: () => onSendToGib(invoice) } : undefined}
              items={[
                { key: 'view', label: 'Goruntule / Detay', onClick: () => openDetail(invoice) },
                { key: 'print', label: 'Yazdir / Indir (PDF)', onClick: () => onPrint(invoice) },
                { key: 'copy', label: 'Kopyala / Yinele', onClick: () => onDuplicate(invoice) },
                { key: 'edit', label: 'Duzenle', onClick: () => navigate(`/sales/invoices/form?editId=${invoice.id}`), hidden: !isDraft },
                { key: 'delete', label: 'Sil', danger: true, onClick: () => onDelete(invoice), hidden: !isDraft },
                {
                  key: 'return',
                  label: 'Iade Et',
                  onClick: () => navigate(`/sales/returns/form?originalInvoiceId=${invoice.id}`),
                  hidden: !isApproved,
                },
                {
                  key: 'payment',
                  label: 'Tahsilat Ekle',
                  onClick: () =>
                    navigate(
                      `/finance/transactions/form?partyType=CUSTOMER&partyId=${invoice.customerId}&invoiceId=${invoice.id}&amount=${invoice.grandTotal}`,
                    ),
                  hidden: !isApproved,
                },
                {
                  key: 'cancel',
                  label: 'GiB Iptal/Itiraz Isle',
                  danger: true,
                  onClick: () => onCancel(invoice),
                  // bkz. GÖREV bölüm 7.B.3 - yalnizca GİB Onaylandi (CONFIRMED, gercek bir Yevmiye
                  // Fisi kesilmis) faturalar icin izinlidir; PENDING olanlar Giden e-Faturalar
                  // ekranindan (bkz. EInvoiceOutboxPage.tsx) Reddedildi ile geri alinir.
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
                <strong>Cari:</strong> {customerName(detail.customerId)}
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
