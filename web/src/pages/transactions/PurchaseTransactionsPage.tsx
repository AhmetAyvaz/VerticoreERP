import { CheckCircle2, Download, Hourglass, Link2, NotebookPen, PackageCheck, TrendingUp, Undo2, XCircle } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { CreditNote, DeliveryNote, JournalEntry, PurchaseInvoice, Supplier, Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { LinkedDocumentsModal, type TraceStep } from '../../components/LinkedDocumentsModal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatDateTR, formatMoney } from '../../utils/reportExport'

type RowType = 'Fatura' | 'Irsaliye' | 'Iade'

interface Row {
  type: RowType
  id?: number
  number: string
  date: string
  status: string
  netAmount: number | null
  grandAmount: number | null
  party: string
  partyId?: number
  warehouseName: string
  raw: PurchaseInvoice | DeliveryNote | CreditNote
}

const PURCHASE_INVOICE_APPROVED = 'PURCHASE_INVOICE_APPROVED'
const PURCHASE_RETURN_APPROVED = 'PURCHASE_RETURN_APPROVED'

/** bkz. SalesTransactionsPage.tsx'in AYNI adlı fonksiyonlarının yorumları - Satın Alma tarafı
 * mantık olarak BİREBİR aynıdır (`PurchaseInvoice`nin de kendi `paymentStatus`/`efaturaStatus`
 * alanları var), yalnızca tip isimleri farklıdır. */
function evrakDurumu(paymentStatus?: 'ACIK' | 'KAPALI'): { label: string; colorClass: string } | null {
  if (!paymentStatus) return null
  return paymentStatus === 'KAPALI' ? { label: 'Kapalı', colorClass: 'status-payment-closed' } : { label: 'Açık', colorClass: 'status-payment-open' }
}
function faturaDurum(status: string | undefined, efaturaStatus: string | undefined): { label: string; colorClass: string } {
  if (status === 'CANCELLED') return { label: 'İptal', colorClass: 'status-badge-red' }
  switch (efaturaStatus) {
    case 'CONFIRMED':
      return { label: 'GİB Onayladı', colorClass: 'status-badge-green' }
    case 'REJECTED':
      return { label: 'GİB Reddetti', colorClass: 'status-badge-red' }
    case 'PENDING':
      return { label: 'Cevap Bekleniyor', colorClass: 'status-badge-amber' }
    default:
      return { label: 'Taslak', colorClass: 'status-badge-amber' }
  }
}
function irsaliyeDurum(status: string | undefined, state: string | undefined): { label: string; colorClass: string } {
  if (status === 'CANCELLED') return { label: 'İptal', colorClass: 'status-badge-red' }
  if (status === 'INVOICED') return { label: 'Faturalaştı', colorClass: 'status-badge-blue' }
  switch (state) {
    case 'GIB_ONAYLANDI':
      return { label: 'GİB Onayladı', colorClass: 'status-badge-green' }
    case 'KISMI_ONAYLANDI':
      return { label: 'Kısmi Onaylandı', colorClass: 'status-badge-green' }
    case 'HATA_ALINDI':
      return { label: 'Hata Alındı', colorClass: 'status-badge-red' }
    case 'GIB_REDDEDILDI':
      return { label: 'GİB Reddetti', colorClass: 'status-badge-red' }
    case 'ONAYLANDI':
      return { label: 'Onaylandı', colorClass: 'status-badge-amber' }
    case 'KAYDEDILDI':
      return { label: 'Kaydedildi', colorClass: 'status-badge-amber' }
    default:
      return { label: 'Taslak', colorClass: 'status-badge-amber' }
  }
}
function iadeDurum(status: string | undefined): { label: string; colorClass: string } {
  if (status === 'CANCELLED') return { label: 'İptal', colorClass: 'status-badge-red' }
  if (status === 'APPROVED') return { label: 'Onaylandı', colorClass: 'status-badge-green' }
  if (status === 'PENDING_APPROVAL') return { label: 'Onay Bekliyor', colorClass: 'status-badge-amber' }
  return { label: 'Taslak', colorClass: 'status-badge-amber' }
}

function money(n: number | null): string {
  return n == null ? '-' : `${formatMoney(n)} TRY`
}

function openInNewTab(route: string) {
  window.open(route, '_blank', 'noopener')
}

/** bkz. SalesTransactionsPage.tsx'in AYNI adlı fonksiyonunun yorumu - İade için burada da hiçbir
 * görüntüleme/düzenleme ekranı yok, bilinçli olarak tıklanamaz. */
function belgeNoTarget(row: Row): string | null {
  if (row.type === 'Fatura') return `/purchases/invoices/form?editId=${row.id}`
  if (row.type === 'Irsaliye') return `/purchases/delivery-notes/form?editId=${row.id}`
  return null
}

function buildTraceSteps(
  row: Row,
  invoiceById: Map<number, PurchaseInvoice>,
  deliveryNoteById: Map<number, DeliveryNote>,
  journalEntries: JournalEntry[],
): TraceStep[] {
  const findJe = (sourceEvent: string, sourceDocumentId?: number) =>
    sourceDocumentId == null ? undefined : journalEntries.find((je) => je.sourceEvent === sourceEvent && je.sourceDocumentId === sourceDocumentId)
  const yevmiyeStep = (je: JournalEntry | undefined): TraceStep | null =>
    je
      ? {
          key: 'je',
          icon: NotebookPen,
          colorClass: 'kpi-card-icon-purple',
          typeLabel: 'Yevmiye Fişi',
          number: je.entryNumber ?? '-',
          date: je.entryDate,
          amount: je.totalAmount,
          onOpen: () => openInNewTab(`/accounting/journal-entries/view/${je.id}`),
        }
      : null

  if (row.type === 'Irsaliye') {
    const dn = row.raw as DeliveryNote
    const steps: TraceStep[] = [
      {
        key: 'dn',
        icon: PackageCheck,
        colorClass: 'kpi-card-icon-orange',
        typeLabel: 'Gelen İrsaliye',
        number: dn.deliveryNoteNumber ?? '-',
        date: dn.deliveryDate,
        current: true,
        onOpen: () => openInNewTab(`/purchases/delivery-notes/form?editId=${dn.id}`),
      },
    ]
    if (dn.linkedInvoiceId) {
      const inv = invoiceById.get(dn.linkedInvoiceId)
      steps.push({
        key: 'inv',
        icon: Download,
        colorClass: 'kpi-card-icon-green',
        typeLabel: 'Gelen Fatura',
        number: dn.linkedInvoiceNumber ?? inv?.invoiceNumber ?? `#${dn.linkedInvoiceId}`,
        date: inv?.invoiceDate,
        amount: inv?.grandTotal,
        onOpen: () => openInNewTab(`/purchases/invoices/form?editId=${dn.linkedInvoiceId}`),
      })
      const je = yevmiyeStep(findJe(PURCHASE_INVOICE_APPROVED, dn.linkedInvoiceId))
      if (je) steps.push(je)
    }
    return steps
  }
  if (row.type === 'Fatura') {
    const inv = row.raw as PurchaseInvoice
    const dnEntries: { id?: number; number: string }[] = inv.linkedDeliveryNoteIds?.length
      ? inv.linkedDeliveryNoteIds.map((id, i) => ({ id, number: inv.linkedDeliveryNoteNumbers?.[i] ?? `#${id}` }))
      : inv.linkedDeliveryNoteId
        ? [{ id: inv.linkedDeliveryNoteId, number: inv.linkedDeliveryNoteNumber ?? `#${inv.linkedDeliveryNoteId}` }]
        : []
    const steps: TraceStep[] = dnEntries.map((e, i) => {
      const dn = e.id != null ? deliveryNoteById.get(e.id) : undefined
      return {
        key: `dn-${i}`,
        icon: PackageCheck,
        colorClass: 'kpi-card-icon-orange',
        typeLabel: 'Gelen İrsaliye',
        number: e.number,
        date: dn?.deliveryDate,
        onOpen: e.id != null ? () => openInNewTab(`/purchases/delivery-notes/form?editId=${e.id}`) : undefined,
      }
    })
    steps.push({
      key: 'inv',
      icon: Download,
      colorClass: 'kpi-card-icon-green',
      typeLabel: 'Gelen Fatura',
      number: inv.invoiceNumber ?? '-',
      date: inv.invoiceDate,
      amount: inv.grandTotal,
      current: true,
      onOpen: () => openInNewTab(`/purchases/invoices/form?editId=${inv.id}`),
    })
    const je = yevmiyeStep(findJe(PURCHASE_INVOICE_APPROVED, inv.id))
    if (je) steps.push(je)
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
      date: orig?.invoiceDate,
      amount: orig?.grandTotal,
      onOpen: () => openInNewTab(`/purchases/invoices/form?editId=${cn.originalInvoiceId}`),
    })
  }
  steps.push({
    key: 'cn',
    icon: Undo2,
    colorClass: 'kpi-card-icon-purple',
    typeLabel: 'İade',
    number: cn.creditNoteNumber ?? '-',
    date: cn.creditNoteDate,
    amount: cn.grandTotal,
    current: true,
  })
  const je = yevmiyeStep(findJe(PURCHASE_RETURN_APPROVED, cn.id))
  if (je) steps.push(je)
  return steps
}

/** bkz. serp-spec.md SS2.4 (Satin Alma Hareketleri). "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET
 * RAPORLARI REFACTORING" master prompt - bkz. SalesTransactionsPage.tsx'in AYNI mimarisi (kod
 * yorumları orada, mükerrer anlatılmadı); rota `/purchases/reports/movements`.
 *
 * Fatura satirlarindaki Onayla aksiyonu, docs/ui-patterns.md "Kaldirilacak - gomulu hareketler
 * tablosu" karari geregi PurchaseInvoiceFormPage'den buraya tasindi (ayni kosul/API cagrisi,
 * mantik degismedi). */
export function PurchaseTransactionsPage() {
  const navigate = useNavigate()
  const [invoices, setInvoices] = useState<PurchaseInvoice[]>([])
  const [deliveryNotes, setDeliveryNotes] = useState<DeliveryNote[]>([])
  const [creditNotes, setCreditNotes] = useState<CreditNote[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [journalEntries, setJournalEntries] = useState<JournalEntry[]>([])
  const { showNotification } = useNotification()
  const [traceRow, setTraceRow] = useState<Row | null>(null)

  const load = () => {
    Promise.all([
      apiClient.get<PurchaseInvoice[]>('/api/purchases/invoices'),
      apiClient.get<DeliveryNote[]>('/api/delivery-notes', { params: { direction: 'PURCHASE' } }),
      apiClient.get<CreditNote[]>('/api/returns', { params: { direction: 'PURCHASE' } }),
      apiClient.get<Supplier[]>('/api/purchases/suppliers'),
      apiClient.get<Warehouse[]>('/api/inventory/warehouses'),
      apiClient.get<JournalEntry[]>('/api/accounting/journal-entries'),
    ]).then(([inv, dn, cn, sup, wh, je]) => {
      setInvoices(inv.data)
      setDeliveryNotes(dn.data)
      setCreditNotes(cn.data)
      setSuppliers(sup.data)
      setWarehouses(wh.data)
      setJournalEntries(je.data)
    })
  }

  useEffect(load, [])

  const invoiceById = useMemo(() => new Map(invoices.filter((i) => i.id != null).map((i) => [i.id as number, i])), [invoices])
  const deliveryNoteById = useMemo(() => new Map(deliveryNotes.filter((d) => d.id != null).map((d) => [d.id as number, d])), [deliveryNotes])
  const supplierById = useMemo(() => new Map(suppliers.map((s) => [s.id, s])), [suppliers])
  const warehouseById = useMemo(() => new Map(warehouses.map((w) => [w.id, w])), [warehouses])
  const partyName = (id?: number) => (id != null ? (supplierById.get(id)?.companyName ?? `#${id}`) : '-')
  const warehouseName = (id?: number) => (id != null ? (warehouseById.get(id)?.warehouseName ?? `#${id}`) : '-')

  const deliveryNoteReferenceNet = (dn: DeliveryNote): number => dn.items.reduce((sum, it) => sum + it.quantity * it.unitPrice, 0)

  const rows: Row[] = useMemo(() => {
    const fromInvoices: Row[] = invoices.map((i) => ({
      type: 'Fatura',
      id: i.id,
      number: i.invoiceNumber ?? '-',
      date: i.invoiceDate,
      status: i.status ?? 'DRAFT',
      netAmount: i.netTotal ?? null,
      grandAmount: i.grandTotal ?? null,
      party: partyName(i.supplierId),
      partyId: i.supplierId,
      warehouseName: warehouseName(i.warehouseId),
      raw: i,
    }))
    const fromDeliveryNotes: Row[] = deliveryNotes.map((d) => ({
      type: 'Irsaliye',
      id: d.id,
      number: d.deliveryNoteNumber ?? '-',
      date: d.deliveryDate,
      status: d.status ?? 'OPEN',
      netAmount: deliveryNoteReferenceNet(d),
      grandAmount: null,
      party: partyName(d.partyId),
      partyId: d.partyId,
      warehouseName: warehouseName(d.warehouseId),
      raw: d,
    }))
    const fromCreditNotes: Row[] = creditNotes.map((r) => ({
      type: 'Iade',
      id: r.id,
      number: r.creditNoteNumber ?? '-',
      date: r.creditNoteDate,
      status: r.status ?? 'DRAFT',
      netAmount: r.netTotal ?? null,
      grandAmount: r.grandTotal ?? null,
      party: partyName(r.partyId),
      partyId: r.partyId,
      warehouseName: warehouseName(r.warehouseId),
      raw: r,
    }))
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
    try {
      await apiClient.post(`/api/purchases/invoices/${id}/approve`)
      showNotification({ type: 'success', title: 'Fatura Onaylandı', message: 'Fatura başarıyla onaylandı.' })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Fatura Onaylanamadı', message: err.response?.data?.message ?? 'Fatura onaylanamadi' })
    }
  }

  const columns: ColumnDef<Row>[] = [
    {
      key: 'number',
      header: 'Belge No',
      accessor: (r) => r.number,
      filterType: 'text',
      // bkz. PROGRESS madde 119 bölüm 1 - belge numarası ortak MAVİ `.doc-number-badge`.
      render: (r) => {
        const target = belgeNoTarget(r)
        return target ? (
          <button type="button" className="doc-number-badge" onClick={() => navigate(target)}>
            {r.number}
          </button>
        ) : (
          <span>{r.number}</span>
        )
      },
    },
    {
      key: 'type',
      header: 'Tip',
      accessor: (r) => r.type,
      filterType: 'enum',
      enumOptions: ['Fatura', 'Irsaliye', 'Iade'],
      width: '110px',
      render: (r) => {
        const cls = r.type === 'Irsaliye' ? 'doc-type-badge-despatch' : r.type === 'Fatura' ? 'doc-type-badge-invoice' : 'doc-type-badge-return'
        return <span className={`doc-type-badge ${cls}`}>{r.type === 'Irsaliye' ? 'İrsaliye' : r.type === 'Fatura' ? 'Fatura' : 'İade'}</span>
      },
    },
    {
      // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
      // bölüm 3 - unvan/isim linki KALDIRILDI, düz metin.
      key: 'party',
      header: 'Tedarikci',
      accessor: (r) => r.party,
      filterType: 'text',
    },
    {
      key: 'evrakTipi',
      header: 'Evrak Tipi',
      accessor: (r) => (r.type === 'Fatura' ? ((r.raw as PurchaseInvoice).invoiceType ?? '-') : r.type === 'Iade' ? 'İade' : '-'),
      filterType: 'text',
      width: '110px',
    },
    {
      key: 'evrakDurumu',
      header: 'Evrak Durumu',
      accessor: (r) => (r.type === 'Fatura' ? ((r.raw as PurchaseInvoice).paymentStatus ?? '-') : '-'),
      filterType: 'enum',
      enumOptions: ['Açık', 'Kapalı'],
      width: '110px',
      render: (r) => {
        if (r.type !== 'Fatura') return <span>-</span>
        const badge = evrakDurumu((r.raw as PurchaseInvoice).paymentStatus)
        return badge ? <span className={`status-badge ${badge.colorClass}`}>{badge.label}</span> : <span>-</span>
      },
    },
    {
      key: 'durum',
      header: 'Durum',
      accessor: (r) => {
        if (r.type === 'Fatura') return faturaDurum(r.status, (r.raw as PurchaseInvoice).efaturaStatus).label
        if (r.type === 'Irsaliye') return irsaliyeDurum(r.status, (r.raw as DeliveryNote).state).label
        return iadeDurum(r.status).label
      },
      filterType: 'enum',
      enumOptions: ['Taslak', 'Gönderime Hazır', 'Kesinleşti', 'Reddedildi', 'Hata Alındı', 'Faturalaştı', 'Onay Bekliyor', 'Onaylandı', 'İptal'],
      render: (r) => {
        const badge =
          r.type === 'Fatura'
            ? faturaDurum(r.status, (r.raw as PurchaseInvoice).efaturaStatus)
            : r.type === 'Irsaliye'
              ? irsaliyeDurum(r.status, (r.raw as DeliveryNote).state)
              : iadeDurum(r.status)
        return <span className={`status-badge ${badge.colorClass}`}>{badge.label}</span>
      },
    },
    { key: 'date', header: 'Islem Tarihi', accessor: (r) => r.date, filterType: 'dateRange', render: (r) => formatDateTR(r.date) },
    { key: 'warehouseName', header: 'Hedef Depo', accessor: (r) => r.warehouseName, filterType: 'text', width: '140px' },
    {
      key: 'grandAmount',
      header: 'Toplam Tutar',
      accessor: (r) => r.grandAmount ?? r.netAmount ?? 0,
      filterType: 'numberRange',
      render: (r) => money(r.grandAmount ?? r.netAmount),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satin Alma Yonetimi', 'Raporlar', 'Satin Alma Hareketleri']}
        title="Satin Alma Hareketleri"
        badge={{ icon: TrendingUp, text: `Toplam: ${rows.length} Hareket` }}
      />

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

      {traceRow && (
        <LinkedDocumentsModal steps={buildTraceSteps(traceRow, invoiceById, deliveryNoteById, journalEntries)} onClose={() => setTraceRow(null)} />
      )}
    </div>
  )
}
