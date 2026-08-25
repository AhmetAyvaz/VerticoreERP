import { CheckCircle2, FileText, Hourglass, Link2, TrendingUp, Truck, Undo2, XCircle } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, Customer, DeliveryNote, Invoice } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { LinkedDocumentsModal, type TraceStep } from '../../components/LinkedDocumentsModal'
import { PageHeader } from '../../components/PageHeader'
import { formatDateTR, formatMoney } from '../../utils/reportExport'

type RowType = 'Fatura' | 'Irsaliye' | 'Iade'

interface Row {
  type: RowType
  id?: number
  number: string
  date: string
  dueDate?: string
  status: string
  statusLabel: string
  statusColorClass: string
  netAmount: number | null
  grandAmount: number | null
  party: string
  salesmanCode: string
  raw: Invoice | DeliveryNote | CreditNote
}

/** bkz. GÖREV bölüm 2.A "Durum Badgeleri" - Fatura/İade DocumentStatus (DRAFT/PENDING_APPROVAL/
 * APPROVED/CANCELLED) taşır, İrsaliye kendi DeliveryNoteStatus'unu (OPEN/INVOICED/CANCELLED)
 * taşır - GÖREV'in 4 rozetiyle (OPEN/INVOICED/APPROVED/CANCELLED) BİREBİR eşleşecek şekilde
 * DRAFT+PENDING_APPROVAL "OPEN" (Sarı) kovasına toplandı. */
function classifyDocumentStatus(status: string): { label: string; colorClass: string } {
  switch (status) {
    case 'APPROVED':
      return { label: 'Onaylandı', colorClass: 'status-badge-green' }
    case 'CANCELLED':
      return { label: 'İptal', colorClass: 'status-badge-red' }
    case 'PENDING_APPROVAL':
      return { label: 'Onay Bekliyor', colorClass: 'status-badge-amber' }
    default:
      return { label: 'Taslak', colorClass: 'status-badge-amber' }
  }
}
function classifyDeliveryNoteStatus(status: string): { label: string; colorClass: string } {
  switch (status) {
    case 'INVOICED':
      return { label: 'Faturalandı', colorClass: 'status-badge-blue' }
    case 'CANCELLED':
      return { label: 'İptal', colorClass: 'status-badge-red' }
    default:
      return { label: 'Açık', colorClass: 'status-badge-amber' }
  }
}

/** bkz. GÖREV bölüm 1 "Formatlama" - Tutarlar sağa hizalı, `Intl.NumberFormat('tr-TR', {style:
 * 'currency', currency: 'TRY'})` istendi ama uygulamanın KENDİ, önceden kurulu para birimi
 * formatlama konvansiyonu (`formatMoney(x) + ' TRY'`, madde 87/88'den beri tutarlı) korundu -
 * görsel tutarlılık için bkz. PROGRESS.md madde 89. */
function money(n: number | null): string {
  return n == null ? '-' : `${formatMoney(n)} TRY`
}

/** bkz. GÖREV bölüm 1 "İlişkili Evrak Modalı (Traceability)" ve LinkedDocumentsModal'ın kendi
 * sınıf yorumu - Teklif/Sipariş bu projede YOK, zincir İrsaliye<->Fatura ve İade->Orijinal Fatura
 * bağlantılarına uyarlandı. */
function buildTraceSteps(row: Row, invoiceById: Map<number, Invoice>): TraceStep[] {
  if (row.type === 'Irsaliye') {
    const dn = row.raw as DeliveryNote
    const steps: TraceStep[] = [
      { key: 'dn', icon: Truck, colorClass: 'kpi-card-icon-orange', typeLabel: 'İrsaliye', number: dn.deliveryNoteNumber ?? '-', current: true },
    ]
    if (dn.linkedInvoiceId) {
      steps.push({
        key: 'inv',
        icon: FileText,
        colorClass: 'kpi-card-icon-blue',
        typeLabel: 'Fatura',
        number: dn.linkedInvoiceNumber ?? `#${dn.linkedInvoiceId}`,
      })
    }
    return steps
  }
  if (row.type === 'Fatura') {
    const inv = row.raw as Invoice
    const dnNumbers = inv.linkedDeliveryNoteNumbers?.length
      ? inv.linkedDeliveryNoteNumbers
      : inv.linkedDeliveryNoteId
        ? [inv.linkedDeliveryNoteNumber ?? `#${inv.linkedDeliveryNoteId}`]
        : []
    const steps: TraceStep[] = dnNumbers.map((num, i) => ({
      key: `dn-${i}`,
      icon: Truck,
      colorClass: 'kpi-card-icon-orange',
      typeLabel: 'İrsaliye',
      number: num,
    }))
    steps.push({ key: 'inv', icon: FileText, colorClass: 'kpi-card-icon-blue', typeLabel: 'Fatura', number: inv.invoiceNumber ?? '-', current: true })
    return steps
  }
  const cn = row.raw as CreditNote
  const steps: TraceStep[] = []
  if (cn.originalInvoiceId) {
    const orig = invoiceById.get(cn.originalInvoiceId)
    steps.push({
      key: 'orig',
      icon: FileText,
      colorClass: 'kpi-card-icon-blue',
      typeLabel: 'Fatura',
      number: orig?.invoiceNumber ?? `#${cn.originalInvoiceId}`,
    })
  }
  steps.push({ key: 'cn', icon: Undo2, colorClass: 'kpi-card-icon-purple', typeLabel: 'İade', number: cn.creditNoteNumber ?? '-', current: true })
  return steps
}

/** bkz. serp-spec.md SS1.5 (Satis Hareketleri) ve docs/ui-patterns.md SS3/SS4. "KONSOLİDE HAREKET
 * MODÜLLERİ REFACTORING" master prompt bölüm 1/2.A - KPI Header Grid + Filtreleme Barı (arama +
 * Tarih Aralığı + Tip/Durum dropdown'ları, hepsi paylaşılan DataTable'ın kendi mekanizmasıyla) +
 * "Bağlı Evraklar" traceability modalı eklendi. GÖREV'in "Sipariş" satırı bu projede YOK (bkz.
 * PROGRESS.md madde 89), yerine gerçek 3. tip olan "İade" kullanıldı. "Plasiyer" kolonu
 * `Customer.salesmanCode`den (serp-spec.md §1.3, halihazırda CustomerListPage'de "Satış
 * Temsilcisi" adıyla kullanılan CANLI bir alan) çözülür.
 *
 * Fatura satirlarindaki Onayla aksiyonu, docs/ui-patterns.md "Kaldirilacak - gomulu hareketler
 * tablosu" karari geregi SalesInvoiceFormPage'den buraya tasindi (ayni kosul/API cagrisi, mantik
 * degismedi). */
export function SalesTransactionsPage() {
  const [invoices, setInvoices] = useState<Invoice[]>([])
  const [deliveryNotes, setDeliveryNotes] = useState<DeliveryNote[]>([])
  const [creditNotes, setCreditNotes] = useState<CreditNote[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [error, setError] = useState<string | null>(null)
  const [traceRow, setTraceRow] = useState<Row | null>(null)

  const load = () => {
    Promise.all([
      apiClient.get<Invoice[]>('/api/sales/invoices'),
      apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction: 'SALES' } }),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'SALES' } }),
      apiClient.get<Customer[]>('/api/sales/customers'),
    ]).then(([inv, dn, cn, cust]) => {
      setInvoices(inv.data)
      setDeliveryNotes(dn.data)
      setCreditNotes(cn.data)
      setCustomers(cust.data)
    })
  }

  useEffect(load, [])

  const invoiceById = useMemo(() => new Map(invoices.filter((i) => i.id != null).map((i) => [i.id as number, i])), [invoices])
  const customerById = useMemo(() => new Map(customers.map((c) => [c.id, c])), [customers])
  const partyName = (id?: number) => (id != null ? (customerById.get(id)?.companyName ?? `#${id}`) : '-')
  const salesmanOf = (id?: number) => (id != null ? (customerById.get(id)?.salesmanCode ?? '-') : '-')

  /** bkz. GÖREV bölüm 2.A "Net Tutar"/"Genel Toplam" kolonlari - İrsaliye'nin bu projede resmi bir
   * parasal toplami YOK (kalemlerde `unitPrice` var ama başlıkta netTotal/vatTotal/grandTotal
   * kaydedilmiyor, Türk ticari pratiğinde irsaliye fiyat taşımaz) - satır kalemlerinden türetilen,
   * KDV'siz bir REFERANS Net Tutar hesaplanır, Genel Toplam ise '-' kalır. */
  const deliveryNoteReferenceNet = (dn: DeliveryNote): number => dn.items.reduce((sum, it) => sum + it.quantity * it.unitPrice, 0)

  const rows: Row[] = useMemo(() => {
    const fromInvoices: Row[] = invoices.map((i) => {
      const s = classifyDocumentStatus(i.status ?? 'DRAFT')
      return {
        type: 'Fatura',
        id: i.id,
        number: i.invoiceNumber ?? '-',
        date: i.invoiceDate,
        dueDate: i.dueDate,
        status: i.status ?? 'DRAFT',
        statusLabel: s.label,
        statusColorClass: s.colorClass,
        netAmount: i.netTotal ?? null,
        grandAmount: i.grandTotal ?? null,
        party: partyName(i.customerId),
        salesmanCode: salesmanOf(i.customerId),
        raw: i,
      }
    })
    const fromDeliveryNotes: Row[] = deliveryNotes.map((d) => {
      const s = classifyDeliveryNoteStatus(d.status ?? 'OPEN')
      return {
        type: 'Irsaliye',
        number: d.deliveryNoteNumber ?? '-',
        date: d.deliveryDate,
        status: d.status ?? 'OPEN',
        statusLabel: s.label,
        statusColorClass: s.colorClass,
        netAmount: deliveryNoteReferenceNet(d),
        grandAmount: null,
        party: partyName(d.partyId),
        salesmanCode: salesmanOf(d.partyId),
        raw: d,
      }
    })
    const fromCreditNotes: Row[] = creditNotes.map((r) => {
      const s = classifyDocumentStatus(r.status ?? 'DRAFT')
      return {
        type: 'Iade',
        number: r.creditNoteNumber ?? '-',
        date: r.creditNoteDate,
        status: r.status ?? 'DRAFT',
        statusLabel: s.label,
        statusColorClass: s.colorClass,
        netAmount: r.netTotal ?? null,
        grandAmount: r.grandTotal ?? null,
        party: partyName(r.partyId),
        salesmanCode: salesmanOf(r.partyId),
        raw: r,
      }
    })
    const combined = [...fromInvoices, ...fromDeliveryNotes, ...fromCreditNotes]
    combined.sort((a, b) => (a.date < b.date ? 1 : -1))
    return combined
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [invoices, deliveryNotes, creditNotes, customers])

  /** bkz. GÖREV bölüm 1 "KPI Header Grid". "Toplam İşlem Hacmi" ve "Tamamlanan/Faturalanan
   * Tutar" mükerrer sayımı önlemek için yalnızca Fatura+İade'nin parasal alanlarını toplar -
   * İrsaliye faturalaştığında zaten kendi Fatura satırı ayrıca sayıldığından İrsaliye'nin
   * referans tutarı bu iki KPI'a DAHİL EDİLMEZ (bkz. yukarıdaki deliveryNoteReferenceNet
   * yorumu). */
  const kpi = useMemo(() => {
    const invoiceLike = rows.filter((r) => r.type === 'Fatura' || r.type === 'Iade')
    const totalVolume = invoiceLike.filter((r) => r.status !== 'CANCELLED').reduce((sum, r) => sum + (r.grandAmount ?? 0), 0)
    const openCount = rows.filter((r) => (r.type === 'Irsaliye' ? r.status === 'OPEN' : r.status === 'DRAFT' || r.status === 'PENDING_APPROVAL')).length
    const completedAmount = invoiceLike.filter((r) => r.status === 'APPROVED').reduce((sum, r) => sum + (r.grandAmount ?? 0), 0)
    const cancelledCount = rows.filter((r) => r.status === 'CANCELLED').length
    return { totalVolume, openCount, completedAmount, cancelledCount }
  }, [rows])

  const onApprove = async (id?: number) => {
    if (!id) return
    setError(null)
    try {
      await apiClient.post(`/api/sales/invoices/${id}/approve`)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura onaylanamadi')
    }
  }

  const columns: ColumnDef<Row>[] = [
    { key: 'type', header: 'Tip', accessor: (r) => r.type, filterType: 'enum', enumOptions: ['Fatura', 'Irsaliye', 'Iade'], width: '110px' },
    { key: 'number', header: 'Evrak No', accessor: (r) => r.number, filterType: 'text' },
    { key: 'party', header: 'Musteri (Cari)', accessor: (r) => r.party, filterType: 'text' },
    {
      key: 'date',
      header: 'Tarih & Vade',
      accessor: (r) => r.date,
      filterType: 'dateRange',
      render: (r) => (
        <span>
          {formatDateTR(r.date)}
          {r.dueDate && <span className="form-hint"> (Vade: {formatDateTR(r.dueDate)})</span>}
        </span>
      ),
    },
    { key: 'salesmanCode', header: 'Plasiyer', accessor: (r) => r.salesmanCode, filterType: 'text', width: '110px' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => r.statusLabel,
      filterType: 'enum',
      enumOptions: ['Taslak', 'Onay Bekliyor', 'Onaylandı', 'Açık', 'Faturalandı', 'İptal'],
      render: (r) => <span className={`status-badge ${r.statusColorClass}`}>{r.statusLabel}</span>,
    },
    { key: 'netAmount', header: 'Net Tutar', accessor: (r) => r.netAmount ?? 0, filterType: 'numberRange', render: (r) => money(r.netAmount) },
    { key: 'grandAmount', header: 'Genel Toplam', accessor: (r) => r.grandAmount ?? 0, filterType: 'numberRange', render: (r) => money(r.grandAmount) },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satis Yonetimi', 'Islemler', 'Satis Hareketleri']}
        title="Satis Hareketleri"
        badge={{ icon: TrendingUp, text: `Toplam: ${rows.length} Hareket` }}
      />
      {error && <p className="form-error">{error}</p>}

      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-blue">
              <TrendingUp size={18} />
            </span>
            Toplam Islem Hacmi
          </div>
          <div className="kpi-card-value">{money(kpi.totalVolume)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-yellow">
              <Hourglass size={18} />
            </span>
            Aktif/Acik Islem Sayisi
          </div>
          <div className="kpi-card-value">{kpi.openCount}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-green">
              <CheckCircle2 size={18} />
            </span>
            Tamamlanan/Faturalanan Tutar
          </div>
          <div className="kpi-card-value">{money(kpi.completedAmount)}</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-red">
              <XCircle size={18} />
            </span>
            Iptal/Red Sayisi
          </div>
          <div className="kpi-card-value">{kpi.cancelledCount}</div>
        </div>
      </div>

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => `${r.type}-${r.number}`}
        searchPlaceholder="Evrak No, Urun Adi veya Cari Unvani ile ara..."
        renderRowActions={(r) => (
          <>
            {r.type === 'Fatura' && r.status === 'DRAFT' && r.id != null && (
              <button type="button" className="btn btn-primary btn-sm" onClick={() => onApprove(r.id)}>
                Onayla
              </button>
            )}
            <button type="button" className="icon-btn" title="Bagli Evraklar" onClick={() => setTraceRow(r)}>
              <Link2 size={15} />
            </button>
          </>
        )}
      />

      {traceRow && <LinkedDocumentsModal steps={buildTraceSteps(traceRow, invoiceById)} onClose={() => setTraceRow(null)} />}
    </div>
  )
}
