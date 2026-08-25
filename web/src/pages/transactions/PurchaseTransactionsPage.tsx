import { CheckCircle2, Download, Hourglass, Link2, PackageCheck, TrendingUp, Undo2, XCircle } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CreditNote, DeliveryNote, PurchaseInvoice, Supplier, Warehouse } from '../../api/types'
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
  status: string
  statusLabel: string
  statusColorClass: string
  netAmount: number | null
  grandAmount: number | null
  party: string
  warehouseName: string
  raw: PurchaseInvoice | DeliveryNote | CreditNote
}

/** bkz. GÖREV bölüm 2.B "Durum Badgeleri" (REQUEST-Gri/ORDERED-Sarı/RECEIVED-Mavi/INVOICED-Yeşil/
 * CANCELLED-Kırmızı). Bu projede GERÇEK bir Satınalma Siparişi (PO) modülü/durum makinesi YOK
 * (serp-spec.md'de Sipariş kavramı hiç geçmiyor - bkz. PROGRESS.md madde 89), o yüzden bu 5
 * rozet UYDURULMADI - GERÇEKTEN VAR OLAN DocumentStatus/DeliveryNoteStatus değerlerine, GÖREV'in
 * renk PALETİNİ olabildiğince koruyarak dürüstçe eşlendi: DRAFT (henüz taahhüt edilmemiş fatura
 * taslağı) -> REQUEST'in "Talep" ruhuyla Gri; PENDING_APPROVAL (onay sürecinde) -> ORDERED'ın
 * "sürüyor/bekliyor" ruhuyla Sarı; DeliveryNoteStatus.OPEN (Gelen İrsaliye - mal FİİLEN depoya
 * girmiş ama henüz faturalanmamış) -> RECEIVED ile TAM ÖRTÜŞÜR (Mavi); APPROVED/INVOICED ->
 * INVOICED (Yeşil, GÖREV'in kendi rengiyle BİREBİR); CANCELLED -> CANCELLED (Kırmızı, BİREBİR). */
function classifyPurchaseInvoiceStatus(status: string): { label: string; colorClass: string } {
  switch (status) {
    case 'APPROVED':
      return { label: 'Faturalandı', colorClass: 'status-badge-green' }
    case 'CANCELLED':
      return { label: 'İptal', colorClass: 'status-badge-red' }
    case 'PENDING_APPROVAL':
      return { label: 'Onay Bekliyor', colorClass: 'status-badge-amber' }
    default:
      return { label: 'Talep (Taslak)', colorClass: 'status-badge-gray' }
  }
}
function classifyDeliveryNoteStatus(status: string): { label: string; colorClass: string } {
  switch (status) {
    case 'INVOICED':
      return { label: 'Faturalandı', colorClass: 'status-badge-green' }
    case 'CANCELLED':
      return { label: 'İptal', colorClass: 'status-badge-red' }
    default:
      return { label: 'Teslim Alındı', colorClass: 'status-badge-blue' }
  }
}

function money(n: number | null): string {
  return n == null ? '-' : `${formatMoney(n)} TRY`
}

function buildTraceSteps(row: Row, invoiceById: Map<number, PurchaseInvoice>): TraceStep[] {
  if (row.type === 'Irsaliye') {
    const dn = row.raw as DeliveryNote
    const steps: TraceStep[] = [
      { key: 'dn', icon: PackageCheck, colorClass: 'kpi-card-icon-orange', typeLabel: 'Gelen İrsaliye', number: dn.deliveryNoteNumber ?? '-', current: true },
    ]
    if (dn.linkedInvoiceId) {
      steps.push({
        key: 'inv',
        icon: Download,
        colorClass: 'kpi-card-icon-green',
        typeLabel: 'Gelen Fatura',
        number: dn.linkedInvoiceNumber ?? `#${dn.linkedInvoiceId}`,
      })
    }
    return steps
  }
  if (row.type === 'Fatura') {
    const inv = row.raw as PurchaseInvoice
    const dnNumbers = inv.linkedDeliveryNoteNumbers?.length
      ? inv.linkedDeliveryNoteNumbers
      : inv.linkedDeliveryNoteId
        ? [inv.linkedDeliveryNoteNumber ?? `#${inv.linkedDeliveryNoteId}`]
        : []
    const steps: TraceStep[] = dnNumbers.map((num, i) => ({
      key: `dn-${i}`,
      icon: PackageCheck,
      colorClass: 'kpi-card-icon-orange',
      typeLabel: 'Gelen İrsaliye',
      number: num,
    }))
    steps.push({ key: 'inv', icon: Download, colorClass: 'kpi-card-icon-green', typeLabel: 'Gelen Fatura', number: inv.invoiceNumber ?? '-', current: true })
    return steps
  }
  const cn = row.raw as CreditNote
  const steps: TraceStep[] = []
  if (cn.originalInvoiceId) {
    const orig = invoiceById.get(cn.originalInvoiceId)
    steps.push({
      key: 'orig',
      icon: Download,
      colorClass: 'kpi-card-icon-green',
      typeLabel: 'Gelen Fatura',
      number: orig?.invoiceNumber ?? `#${cn.originalInvoiceId}`,
    })
  }
  steps.push({ key: 'cn', icon: Undo2, colorClass: 'kpi-card-icon-purple', typeLabel: 'İade', number: cn.creditNoteNumber ?? '-', current: true })
  return steps
}

/** bkz. serp-spec.md SS2.4 (Satin Alma Hareketleri). "KONSOLİDE HAREKET MODÜLLERİ REFACTORING"
 * master prompt bölüm 1/2.B - KPI Header Grid + Filtreleme Barı + "Bağlı Evraklar" traceability
 * modalı eklendi (bkz. SalesTransactionsPage'in AYNI mimarisi - kod yorumları orada, mükerrer
 * anlatılmadı). Durum rozetlerinin GÖREV'in uydurma PO-lifecycle'ından bu projenin GERÇEK durum
 * makinesine uyarlanma gerekçesi yukarıdaki classifyPurchaseInvoiceStatus/
 * classifyDeliveryNoteStatus yorumlarında.
 *
 * Fatura satirlarindaki Onayla aksiyonu, docs/ui-patterns.md "Kaldirilacak - gomulu hareketler
 * tablosu" karari geregi PurchaseInvoiceFormPage'den buraya tasindi (ayni kosul/API cagrisi,
 * mantik degismedi). */
export function PurchaseTransactionsPage() {
  const [invoices, setInvoices] = useState<PurchaseInvoice[]>([])
  const [deliveryNotes, setDeliveryNotes] = useState<DeliveryNote[]>([])
  const [creditNotes, setCreditNotes] = useState<CreditNote[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [traceRow, setTraceRow] = useState<Row | null>(null)

  const load = () => {
    Promise.all([
      apiClient.get<PurchaseInvoice[]>('/api/purchases/invoices'),
      apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction: 'PURCHASE' } }),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'PURCHASE' } }),
      apiClient.get<Supplier[]>('/api/purchases/suppliers'),
      apiClient.get<Warehouse[]>('/api/inventory/warehouses'),
    ]).then(([inv, dn, cn, sup, wh]) => {
      setInvoices(inv.data)
      setDeliveryNotes(dn.data)
      setCreditNotes(cn.data)
      setSuppliers(sup.data)
      setWarehouses(wh.data)
    })
  }

  useEffect(load, [])

  const invoiceById = useMemo(() => new Map(invoices.filter((i) => i.id != null).map((i) => [i.id as number, i])), [invoices])
  const supplierById = useMemo(() => new Map(suppliers.map((s) => [s.id, s])), [suppliers])
  const warehouseById = useMemo(() => new Map(warehouses.map((w) => [w.id, w])), [warehouses])
  const partyName = (id?: number) => (id != null ? (supplierById.get(id)?.companyName ?? `#${id}`) : '-')
  const warehouseName = (id?: number) => (id != null ? (warehouseById.get(id)?.warehouseName ?? `#${id}`) : '-')

  const deliveryNoteReferenceNet = (dn: DeliveryNote): number => dn.items.reduce((sum, it) => sum + it.quantity * it.unitPrice, 0)

  const rows: Row[] = useMemo(() => {
    const fromInvoices: Row[] = invoices.map((i) => {
      const s = classifyPurchaseInvoiceStatus(i.status ?? 'DRAFT')
      return {
        type: 'Fatura',
        id: i.id,
        number: i.invoiceNumber ?? '-',
        date: i.invoiceDate,
        status: i.status ?? 'DRAFT',
        statusLabel: s.label,
        statusColorClass: s.colorClass,
        netAmount: i.netTotal ?? null,
        grandAmount: i.grandTotal ?? null,
        party: partyName(i.supplierId),
        warehouseName: warehouseName(i.warehouseId),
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
        warehouseName: warehouseName(d.warehouseId),
        raw: d,
      }
    })
    const fromCreditNotes: Row[] = creditNotes.map((r) => {
      const s = classifyPurchaseInvoiceStatus(r.status ?? 'DRAFT')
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
        warehouseName: warehouseName(r.warehouseId),
        raw: r,
      }
    })
    const combined = [...fromInvoices, ...fromDeliveryNotes, ...fromCreditNotes]
    combined.sort((a, b) => (a.date < b.date ? 1 : -1))
    return combined
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [invoices, deliveryNotes, creditNotes, suppliers, warehouses])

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
      await apiClient.post(`/api/purchases/invoices/${id}/approve`)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Fatura onaylanamadi')
    }
  }

  const columns: ColumnDef<Row>[] = [
    { key: 'type', header: 'Tip', accessor: (r) => r.type, filterType: 'enum', enumOptions: ['Fatura', 'Irsaliye', 'Iade'], width: '110px' },
    { key: 'number', header: 'Belge No / Fis No', accessor: (r) => r.number, filterType: 'text' },
    { key: 'party', header: 'Tedarikci', accessor: (r) => r.party, filterType: 'text' },
    { key: 'date', header: 'Islem Tarihi', accessor: (r) => r.date, filterType: 'dateRange', render: (r) => formatDateTR(r.date) },
    { key: 'warehouseName', header: 'Hedef Depo', accessor: (r) => r.warehouseName, filterType: 'text', width: '140px' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => r.statusLabel,
      filterType: 'enum',
      enumOptions: ['Talep (Taslak)', 'Onay Bekliyor', 'Teslim Alındı', 'Faturalandı', 'İptal'],
      render: (r) => <span className={`status-badge ${r.statusColorClass}`}>{r.statusLabel}</span>,
    },
    { key: 'grandAmount', header: 'Toplam Tutar', accessor: (r) => r.grandAmount ?? r.netAmount ?? 0, filterType: 'numberRange', render: (r) => money(r.grandAmount ?? r.netAmount) },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satin Alma Yonetimi', 'Islemler', 'Satin Alma Hareketleri']}
        title="Satin Alma Hareketleri"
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
