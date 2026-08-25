import { RotateCcw, Undo2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Customer, CreditNote, Invoice, PurchaseInvoice, Supplier } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'

const STATUS_LABELS: Record<string, string> = { DRAFT: 'Taslak', APPROVED: 'Onaylandı', CANCELLED: 'İptal' }
const STATUS_BADGE_CLASS: Record<string, string> = { DRAFT: 'status-draft', APPROVED: 'status-approved', CANCELLED: 'status-cancelled' }

/**
 * bkz. "İADE FATURALARI STOK HAREKETLERİ, CARİ BAKİYE, OTOMATİK YEVMİYE KAYDI VE İADE
 * EKRANLARI REFACTORING" master prompt bölüm 1 "Fatura Listesi ve İade Entegrasyonu" - İade
 * belgeleri (`credit_notes`) bu ERP'de BİLİNÇLİ olarak (madde 61, `SALES_RETURN_DOCUMENT_MODE`=
 * `CREDIT_NOTE`) faturalardan AYRI bir belge/numaralandırma taşır - GÖREV'in "hem Fatura
 * Listesi tablosuna düşecek" isteği, bu ayrı mimariyi BOZMADAN, Fatura Listesi'yle AYNI
 * navigasyon alanında (Satış/Satın Alma menüsü) gerçek, browsable bir "İadeler" listesi (bu
 * sayfa, YENİ) + ilgili faturadaki "İade Durumu" rozeti (bkz. InvoiceListPage/
 * PurchaseInvoiceListPage `returnStatus` sütunu) ile karşılanır. Orijinal Fatura No sütunu
 * doğrudan Fatura Listesi'ne çapraz-navigasyon sağlar.
 */
export function ReturnListPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const navigate = useNavigate()
  const [returns, setReturns] = useState<CreditNote[]>([])
  const [parties, setParties] = useState<(Customer | Supplier)[]>([])
  const [invoices, setInvoices] = useState<(Invoice | PurchaseInvoice)[]>([])
  const [error, setError] = useState<string | null>(null)

  const partyEndpoint = direction === 'SALES' ? '/api/sales/customers' : '/api/purchases/suppliers'
  const invoiceEndpoint = direction === 'SALES' ? '/api/sales/invoices' : '/api/purchases/invoices'
  const invoiceListRoute = direction === 'SALES' ? '/sales/invoices' : '/purchases/invoices'
  const invoiceNumberOf = (inv: Invoice | PurchaseInvoice) => inv.invoiceNumber

  const load = () => {
    apiClient.get<CreditNote[]>('/api/returns', { params: { direction } }).then((res) => setReturns(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<(Customer | Supplier)[]>(partyEndpoint).then((res) => setParties(res.data))
    apiClient.get<(Invoice | PurchaseInvoice)[]>(invoiceEndpoint).then((res) => setInvoices(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [direction])

  const partyName = (id: number) => parties.find((p) => p.id === id)?.companyName ?? `#${id}`
  const originalInvoice = (originalInvoiceId?: number) => (originalInvoiceId ? invoices.find((i) => i.id === originalInvoiceId) : undefined)

  const onApprove = async (cn: CreditNote) => {
    if (!window.confirm(`${cn.creditNoteNumber} numaralı iade onaylansın mı? Stok, cari bakiye ve muhasebe kaydı otomatik oluşturulacak.`)) return
    setError(null)
    try {
      await apiClient.post(`/api/returns/${cn.id}/approve`)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'İade onaylanamadı')
    }
  }

  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const columns: ColumnDef<CreditNote>[] = [
    { key: 'creditNoteNumber', header: 'İade No', accessor: (cn) => cn.creditNoteNumber ?? '-', filterType: 'text' },
    {
      key: 'originalInvoiceNumber',
      header: 'Orijinal Fatura No',
      accessor: (cn) => originalInvoice(cn.originalInvoiceId)?.invoiceNumber ?? '-',
      filterType: 'text',
      render: (cn) => {
        const inv = originalInvoice(cn.originalInvoiceId)
        if (!inv) return '-'
        return (
          <a
            href="#"
            className="table-link"
            onClick={(e) => {
              e.preventDefault()
              navigate(`${invoiceListRoute}/form?editId=${inv.id}`)
            }}
          >
            {invoiceNumberOf(inv)}
          </a>
        )
      },
    },
    { key: 'party', header: 'Cari', accessor: (cn) => partyName(cn.partyId), filterType: 'text' },
    { key: 'creditNoteDate', header: 'Tarih', accessor: (cn) => cn.creditNoteDate, filterType: 'text' },
    { key: 'reason', header: 'Neden', accessor: (cn) => cn.reason ?? '-', filterType: 'text' },
    { key: 'grandTotal', header: 'İade Tutarı', accessor: (cn) => cn.grandTotal ?? 0, filterType: 'numberRange', render: (cn) => money(cn.grandTotal) },
    {
      key: 'status',
      header: 'Durum',
      accessor: (cn) => STATUS_LABELS[cn.status ?? ''] ?? cn.status ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABELS),
      render: (cn) => <span className={`status-badge ${STATUS_BADGE_CLASS[cn.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[cn.status ?? ''] ?? cn.status}</span>,
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={[direction === 'SALES' ? 'Satis Yonetimi' : 'Satin Alma Yonetimi', 'Islemler', 'Iadeler']}
        title={direction === 'SALES' ? 'İadeler (Satış)' : 'İadeler (Satın Alma)'}
        badge={{ icon: Undo2, text: `${returns.filter((r) => r.status === 'DRAFT').length} Onay Bekliyor / ${returns.length} Toplam` }}
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={returns}
        columns={columns}
        getRowId={(cn) => cn.id!}
        searchPlaceholder="İade ara..."
        storageKey={`table_returns_${direction}_v1`}
        renderRowActions={(cn) =>
          cn.status === 'DRAFT' ? (
            <button type="button" title="Onayla (Muhasebe Kaydı Oluştur)" onClick={() => onApprove(cn)}>
              <RotateCcw size={16} />
            </button>
          ) : null
        }
      />
    </div>
  )
}
