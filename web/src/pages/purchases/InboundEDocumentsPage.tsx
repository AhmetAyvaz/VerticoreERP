import { useCallback, useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product, Supplier, Warehouse } from '../../api/types'
import {
  Ban,
  CheckCircle2,
  Download,
  FileScan,
  FileText,
  Link2,
  Loader2,
  RefreshCw,
  Truck,
  XCircle,
} from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { useNotification } from '../../layout/NotificationContext'

interface InboundLine {
  index: number
  name: string
  sellerItemCode?: string | null
  buyerItemCode?: string | null
  gtin?: string | null
  quantity?: number | null
  unitCode?: string | null
  unitPrice?: number | null
  lineExtensionAmount?: number | null
  vatRate?: number | null
  vatAmount?: number | null
  matchedProductId?: number | null
  matchedProductName?: string | null
}

interface InboundEDocument {
  id: number
  documentKind: 'INVOICE' | 'DESPATCH'
  status: 'NEW' | 'MATCHED' | 'AUTO_DRAFTED' | 'IMPORTED' | 'REJECTED' | 'IGNORED' | 'ERROR'
  integratorUuid: string
  providerCode?: string | null
  profile?: string | null
  senderVkn?: string | null
  senderTitle?: string | null
  senderTaxOffice?: string | null
  documentNumber?: string | null
  issueDate?: string | null
  currency?: string | null
  payableAmount?: number | null
  taxTotal?: number | null
  lineExtensionAmount?: number | null
  matchedSupplierId?: number | null
  matchedSupplierName?: string | null
  allLinesMatched: boolean
  createdPurchaseInvoiceId?: number | null
  createdDeliveryNoteId?: number | null
  parseError?: string | null
  errorMessage?: string | null
  rejectReason?: string | null
  fetchedAt?: string | null
  importedAt?: string | null
  lines: InboundLine[]
}

const STATUS_LABEL: Record<InboundEDocument['status'], string> = {
  NEW: 'Yeni',
  MATCHED: 'Eşleşti',
  AUTO_DRAFTED: 'Otomatik Taslak',
  IMPORTED: 'İçe Aktarıldı',
  REJECTED: 'Reddedildi',
  IGNORED: 'İşleme Alınmadı',
  ERROR: 'Hata',
}

const STATUS_COLOR: Record<InboundEDocument['status'], string> = {
  NEW: '#2563eb',
  MATCHED: '#0891b2',
  AUTO_DRAFTED: '#7c3aed',
  IMPORTED: '#16a34a',
  REJECTED: '#dc2626',
  IGNORED: '#6b7280',
  ERROR: '#dc2626',
}

const nf = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export function InboundEDocumentsPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<InboundEDocument[]>([])
  const [loading, setLoading] = useState(true)
  const [polling, setPolling] = useState(false)
  const [importTarget, setImportTarget] = useState<InboundEDocument | null>(null)
  const [xmlView, setXmlView] = useState<{ number: string; xml: string } | null>(null)

  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [products, setProducts] = useState<Product[]>([])

  const load = useCallback(() => {
    setLoading(true)
    apiClient
      .get<InboundEDocument[]>('/api/purchases/inbound-edocuments')
      .then((res) => setRows(res.data))
      .catch(() => showNotification({ type: 'error', title: 'Yüklenemedi', message: 'Gelen e-Belgeler alınamadı' }))
      .finally(() => setLoading(false))
  }, [showNotification])

  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((r) => setSuppliers(r.data)).catch(() => {})
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data)).catch(() => {})
    apiClient
      .get<Product[]>('/api/inventory/products', { params: { activeCategoryOnly: true } })
      .then((r) => setProducts(r.data))
      .catch(() => {})
  }, [load])

  const doPoll = async () => {
    setPolling(true)
    try {
      const res = await apiClient.post<{ scanned: number; staged: number; autoDrafted: number; errors: number; pending: number }>(
        '/api/purchases/inbound-edocuments/poll',
      )
      const d = res.data
      showNotification({
        type: d.errors > 0 ? 'warning' : 'success',
        title: 'Gelen kutusu tarandı',
        message:
          `Entegratörde ${d.scanned} belge tarandı · ${d.staged} yeni eklendi` +
          (d.autoDrafted > 0 ? ` (${d.autoDrafted} otomatik taslak)` : '') +
          (d.errors > 0 ? ` · ${d.errors} hata` : '') +
          ` · ${d.pending} belge işlem bekliyor`,
      })
      load()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Çekilemedi', message: err.response?.data?.message ?? 'Entegratör gelen kutusu çekilemedi' })
    } finally {
      setPolling(false)
    }
  }

  const openXml = async (row: InboundEDocument) => {
    try {
      const res = await apiClient.get<{ xml: string }>(`/api/purchases/inbound-edocuments/${row.id}/xml`)
      setXmlView({ number: row.documentNumber ?? row.integratorUuid, xml: res.data.xml })
    } catch {
      showNotification({ type: 'error', title: 'Hata', message: 'Ham XML alınamadı' })
    }
  }

  const doReject = async (row: InboundEDocument) => {
    const reason = window.prompt('Red gerekçesi (opsiyonel):') ?? undefined
    try {
      await apiClient.post(`/api/purchases/inbound-edocuments/${row.id}/reject`, { reason })
      showNotification({ type: 'success', title: 'Reddedildi', message: row.documentNumber ?? '' })
      load()
    } catch {
      showNotification({ type: 'error', title: 'Hata', message: 'İşlem başarısız' })
    }
  }

  const doIgnore = async (row: InboundEDocument) => {
    try {
      await apiClient.post(`/api/purchases/inbound-edocuments/${row.id}/ignore`)
      load()
    } catch {
      showNotification({ type: 'error', title: 'Hata', message: 'İşlem başarısız' })
    }
  }

  const pendingCount = useMemo(() => rows.filter((r) => r.status === 'NEW' || r.status === 'MATCHED').length, [rows])

  const columns: ColumnDef<InboundEDocument>[] = [
    {
      key: 'kind',
      header: 'Tür',
      accessor: (r) => (r.documentKind === 'INVOICE' ? 'Fatura' : 'İrsaliye'),
      width: '110px',
      filterType: 'enum',
      enumOptions: ['Fatura', 'İrsaliye'],
      render: (r) => (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
          {r.documentKind === 'INVOICE' ? <FileText size={14} /> : <Truck size={14} />}
          {r.documentKind === 'INVOICE' ? 'Fatura' : 'İrsaliye'}
        </span>
      ),
    },
    { key: 'documentNumber', header: 'Belge No', accessor: (r) => r.documentNumber ?? '-' },
    { key: 'issueDate', header: 'Tarih', accessor: (r) => r.issueDate ?? '-', filterType: 'dateRange', width: '130px' },
    {
      key: 'sender',
      header: 'Gönderen',
      accessor: (r) => r.senderTitle ?? r.senderVkn ?? '-',
      render: (r) => (
        <div>
          <div>{r.senderTitle ?? '-'}</div>
          <div style={{ fontSize: 11, color: 'var(--color-text-muted)' }}>VKN: {r.senderVkn ?? '-'}</div>
        </div>
      ),
    },
    {
      key: 'supplier',
      header: 'Eşleşen Tedarikçi',
      accessor: (r) => r.matchedSupplierName ?? '',
      render: (r) =>
        r.matchedSupplierName ? (
          <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4, color: '#16a34a' }}>
            <Link2 size={13} /> {r.matchedSupplierName}
          </span>
        ) : (
          <span style={{ color: '#dc2626' }}>Eşleşmedi</span>
        ),
    },
    {
      key: 'payableAmount',
      header: 'Tutar',
      accessor: (r) => Number(r.payableAmount ?? 0),
      width: '130px',
      render: (r) => `${nf.format(Number(r.payableAmount ?? 0))} ${r.currency ?? 'TRY'}`,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => STATUS_LABEL[r.status],
      width: '150px',
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      render: (r) => (
        <span
          style={{
            padding: '2px 8px',
            borderRadius: 999,
            fontSize: 12,
            color: '#fff',
            background: STATUS_COLOR[r.status],
          }}
        >
          {STATUS_LABEL[r.status]}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Satın Alma Yönetimi', 'İşlemler', 'Gelen e-Belgeler']}
        title="Gelen e-Belgeler"
        subtitle="Entegratör gelen kutusundan çekilen e-Fatura / e-Arşiv / e-İrsaliye belgelerini gözden geçirip içe aktarın."
        badge={{ icon: FileScan, text: `${pendingCount} bekleyen / ${rows.length} toplam` }}
        actions={
          <button type="button" className="btn-primary" onClick={doPoll} disabled={polling}>
            {polling ? <Loader2 size={16} className="spin" /> : <RefreshCw size={16} />} Gelen Kutusunu Çek
          </button>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        emptyMessage={loading ? 'Yükleniyor…' : 'Gelen e-Belge yok. "Gelen Kutusunu Çek" ile entegratörden çekin.'}
        renderRowActions={(r) => (
          <div style={{ display: 'flex', gap: 4 }}>
            <button type="button" title="Ham XML" onClick={() => openXml(r)}>
              <Download size={15} />
            </button>
            {r.createdPurchaseInvoiceId && (
              <button
                type="button"
                title="Oluşan Faturayı Aç"
                onClick={() => navigate(`/purchases/invoices/form?editId=${r.createdPurchaseInvoiceId}`)}
              >
                <FileText size={15} />
              </button>
            )}
            {r.createdDeliveryNoteId && (
              <button
                type="button"
                title="Oluşan İrsaliyeyi Aç"
                onClick={() => navigate(`/purchases/delivery-notes/form?editId=${r.createdDeliveryNoteId}`)}
              >
                <Truck size={15} />
              </button>
            )}
            {(r.status === 'NEW' || r.status === 'MATCHED') && (
              <>
                <button type="button" title="İçe Aktar" onClick={() => setImportTarget(r)}>
                  <CheckCircle2 size={15} />
                </button>
                <button type="button" title="Reddet" onClick={() => doReject(r)}>
                  <XCircle size={15} />
                </button>
                <button type="button" title="İşleme Alma" onClick={() => doIgnore(r)}>
                  <Ban size={15} />
                </button>
              </>
            )}
          </div>
        )}
      />

      {importTarget && (
        <ImportModal
          doc={importTarget}
          suppliers={suppliers}
          warehouses={warehouses}
          products={products}
          onClose={() => setImportTarget(null)}
          onDone={() => {
            setImportTarget(null)
            load()
          }}
        />
      )}

      {xmlView && (
        <Modal title={`Ham UBL — ${xmlView.number}`} onClose={() => setXmlView(null)} wide>
          <pre style={{ maxHeight: '70vh', overflow: 'auto', fontSize: 12, whiteSpace: 'pre-wrap' }}>{xmlView.xml}</pre>
        </Modal>
      )}
    </div>
  )
}

function ImportModal({
  doc,
  suppliers,
  warehouses,
  products,
  onClose,
  onDone,
}: {
  doc: InboundEDocument
  suppliers: Supplier[]
  warehouses: Warehouse[]
  products: Product[]
  onClose: () => void
  onDone: () => void
}) {
  const { showNotification } = useNotification()
  const [supplierId, setSupplierId] = useState<number | ''>(doc.matchedSupplierId ?? '')
  const [warehouseId, setWarehouseId] = useState<number | ''>('')
  const [dueDate, setDueDate] = useState('')
  const [lineProducts, setLineProducts] = useState<Record<number, number>>(() => {
    const m: Record<number, number> = {}
    doc.lines.forEach((l) => {
      if (l.matchedProductId) m[l.index] = l.matchedProductId
    })
    return m
  })
  const [busy, setBusy] = useState(false)

  const isInvoice = doc.documentKind === 'INVOICE'
  const allProductsMapped = doc.lines.every((l) => lineProducts[l.index])

  const submit = async () => {
    if (!supplierId) {
      showNotification({ type: 'error', title: 'Eksik', message: 'Tedarikçi seçin' })
      return
    }
    setBusy(true)
    try {
      await apiClient.post(`/api/purchases/inbound-edocuments/${doc.id}/import`, {
        supplierId,
        warehouseId: warehouseId || undefined,
        dueDate: dueDate || undefined,
        productIdByLine: lineProducts,
      })
      showNotification({
        type: 'success',
        title: 'İçe aktarıldı',
        message: `${isInvoice ? 'Taslak Alış Faturası' : 'Taslak Alış İrsaliyesi'} oluşturuldu`,
      })
      onDone()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İçe aktarılamadı', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={`İçe Aktar — ${doc.documentNumber ?? doc.integratorUuid}`} onClose={onClose} wide>
      <div style={{ display: 'grid', gap: 12 }}>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: 12 }}>
          <label>
            Tedarikçi *
            <SearchableSelect
              options={suppliers}
              getId={(s) => s.id!}
              getLabel={(s) => `${s.companyName}${s.taxNumber ? ` (${s.taxNumber})` : ''}`}
              value={supplierId}
              onChange={(id) => setSupplierId(id)}
              placeholder="Tedarikçi seç"
            />
            {!doc.matchedSupplierId && (
              <span style={{ fontSize: 11, color: '#dc2626' }}>
                VKN {doc.senderVkn} ile eşleşen tedarikçi yok — seçin veya Tedarikçi Listesi'nden oluşturun.
              </span>
            )}
          </label>
          <label>
            Hedef Depo
            <SearchableSelect
              options={warehouses}
              getId={(w) => w.id!}
              getLabel={(w) => w.warehouseName}
              value={warehouseId}
              onChange={(id) => setWarehouseId(id)}
              placeholder="(opsiyonel)"
            />
          </label>
          {isInvoice && (
            <label>
              Vade Tarihi
              <input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
            </label>
          )}
        </div>

        <div style={{ overflowX: 'auto' }}>
          <table className="items-table">
            <thead>
              <tr>
                <th>Gelen Kalem</th>
                <th>Kod / GTIN</th>
                <th style={{ textAlign: 'right' }}>Miktar</th>
                <th style={{ textAlign: 'right' }}>B.Fiyat</th>
                <th style={{ textAlign: 'right' }}>KDV %</th>
                <th style={{ minWidth: 240 }}>Eşleşen Ürün *</th>
              </tr>
            </thead>
            <tbody>
              {doc.lines.map((l) => (
                <tr key={l.index}>
                  <td>{l.name}</td>
                  <td style={{ fontSize: 11 }}>{l.gtin ?? l.sellerItemCode ?? l.buyerItemCode ?? '-'}</td>
                  <td style={{ textAlign: 'right' }}>
                    {l.quantity ?? '-'} {l.unitCode ?? ''}
                  </td>
                  <td style={{ textAlign: 'right' }}>{l.unitPrice != null ? nf.format(l.unitPrice) : '-'}</td>
                  <td style={{ textAlign: 'right' }}>{l.vatRate ?? '-'}</td>
                  <td>
                    <SearchableSelect
                      options={products}
                      getId={(p) => p.id!}
                      getLabel={(p) => `${p.stockCode} — ${p.productName}`}
                      value={lineProducts[l.index] ?? ''}
                      onChange={(id) => setLineProducts((prev) => ({ ...prev, [l.index]: id }))}
                      placeholder="Ürün eşle"
                      tableCell
                    />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {!allProductsMapped && (
          <p style={{ fontSize: 12, color: '#b45309' }}>
            Not: Eşlenmemiş kalemler faturaya ürünsüz eklenir; onaylamadan önce ürünü seçmeniz gerekir.
          </p>
        )}

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <button type="button" onClick={onClose}>
            Vazgeç
          </button>
          <button type="button" className="btn-primary" onClick={submit} disabled={busy}>
            {busy ? <Loader2 size={16} className="spin" /> : <CheckCircle2 size={16} />} Taslak Oluştur
          </button>
        </div>
      </div>
    </Modal>
  )
}
