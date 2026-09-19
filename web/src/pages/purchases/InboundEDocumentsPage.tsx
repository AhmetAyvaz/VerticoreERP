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
  Lock,
  RefreshCw,
  Truck,
  XCircle,
} from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { LookupField } from '../../components/LookupField'
import { supplierLookupColumns, partyDisplayLabel, partySearchText, productLookupColumns, productDisplayLabel, productSearchText, warehouseLookupColumns, warehouseDisplayLabel, warehouseSearchText } from '../../components/lookupColumns'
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
  status: 'NEW' | 'MATCHED' | 'MATCH_CANDIDATE' | 'AUTO_DRAFTED' | 'SEALED' | 'IMPORTED' | 'REJECTED' | 'IGNORED' | 'ERROR'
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
  // bkz. PROGRESS madde 162 FAZ 6 - "Taslak Fatura Mühürleme" adayı (status=MATCH_CANDIDATE iken dolu).
  matchedManualInvoiceId?: number | null
  matchedManualInvoiceNumber?: string | null
  matchedManualInvoiceDate?: string | null
  matchedManualInvoiceGrandTotal?: number | null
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
  MATCH_CANDIDATE: 'Olası Eşleşme Bulundu',
  AUTO_DRAFTED: 'Otomatik Taslak',
  SEALED: 'Mühürlendi',
  IMPORTED: 'İçe Aktarıldı',
  REJECTED: 'Reddedildi',
  IGNORED: 'İşleme Alınmadı',
  ERROR: 'Hata',
}

const STATUS_COLOR: Record<InboundEDocument['status'], string> = {
  NEW: '#2563eb',
  MATCHED: '#0891b2',
  MATCH_CANDIDATE: '#0ea5e9',
  AUTO_DRAFTED: '#1e3a8a',
  SEALED: '#0d9488',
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

  const pendingCount = useMemo(
    () => rows.filter((r) => r.status === 'NEW' || r.status === 'MATCHED' || r.status === 'MATCH_CANDIDATE').length,
    [rows],
  )
  const [sealTarget, setSealTarget] = useState<InboundEDocument | null>(null)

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
            {r.status === 'MATCH_CANDIDATE' && (
              <button type="button" title="🔗 Mühürle" onClick={() => setSealTarget(r)} style={{ color: '#0ea5e9' }}>
                <Lock size={15} />
              </button>
            )}
            {(r.status === 'NEW' || r.status === 'MATCHED' || r.status === 'MATCH_CANDIDATE') && (
              <>
                {r.status !== 'MATCH_CANDIDATE' && (
                  <button type="button" title="İçe Aktar" onClick={() => setImportTarget(r)}>
                    <CheckCircle2 size={15} />
                  </button>
                )}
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
          forceCreateNew={importTarget.status === 'MATCH_CANDIDATE'}
          onClose={() => setImportTarget(null)}
          onDone={() => {
            setImportTarget(null)
            load()
          }}
        />
      )}

      {sealTarget && (
        <SealCandidateModal
          doc={sealTarget}
          onClose={() => setSealTarget(null)}
          onSealed={() => {
            setSealTarget(null)
            load()
          }}
          onNotAMatch={() => {
            setSealTarget(null)
            setImportTarget(sealTarget)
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
  forceCreateNew,
  onClose,
  onDone,
}: {
  doc: InboundEDocument
  suppliers: Supplier[]
  warehouses: Warehouse[]
  products: Product[]
  /** bkz. PROGRESS madde 162 FAZ 6 - SealCandidateModal'ın "Bu bir eşleşme değil, yeni fatura
   * oluştur" kaçış yolundan geldiğinde true: bir sonraki aday araması ATLANIR, her zaman yeni
   * bağımsız bir PurchaseInvoice oluşturulur. */
  forceCreateNew?: boolean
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
      const res = await apiClient.post<InboundEDocument>(`/api/purchases/inbound-edocuments/${doc.id}/import`, {
        supplierId,
        warehouseId: warehouseId || undefined,
        dueDate: dueDate || undefined,
        productIdByLine: lineProducts,
        createNew: forceCreateNew ?? false,
      })
      // bkz. PROGRESS madde 162 FAZ 6 - kullanıcı burada FARKLI bir tedarikçi seçmiş olabilir;
      // bu durumda backend aday aramasını O tedarikçiyle TEKRARLAR - yeni bir aday bulunursa
      // (forceCreateNew olmadığı sürece) taslak oluşturmaz, MATCH_CANDIDATE döner.
      if (res.data.status === 'MATCH_CANDIDATE') {
        showNotification({
          type: 'warning',
          title: 'Olası Eşleşme Bulundu',
          message: 'Bu tedarikçi için elle girilmiş bir taslak fatura bulundu - listeden "🔗 Mühürle" ile devam edin.',
        })
        onDone()
        return
      }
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
            <LookupField
              options={suppliers}
              getId={(s) => s.id!}
              columns={supplierLookupColumns}
              getDisplayLabel={partyDisplayLabel}
              searchText={partySearchText}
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
            <LookupField
              options={warehouses}
              getId={(w) => w.id!}
              columns={warehouseLookupColumns}
              getDisplayLabel={warehouseDisplayLabel}
              searchText={warehouseSearchText}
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
                    <LookupField
                      options={products}
                      getId={(p) => p.id!}
                      columns={productLookupColumns}
                      getDisplayLabel={productDisplayLabel}
                      searchText={productSearchText}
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

/**
 * bkz. PROGRESS madde 162 FAZ 6/7 - "Taslak Fatura Mühürleme" onay ekranı: elle girilmiş bir
 * taslak fatura ile gelen e-Fatura'yı YAN YANA gösterir, kullanıcı açıkça onaylamadan HİÇBİR
 * birleştirme yapılmaz (Karar 3'ün "asla sessiz/otomatik değil" şartı). Onaylanırsa taslak AYNI
 * satır/id üzerinde e-Fatura verisiyle üzerine yazılır (bkz. InboundEDocumentService#seal).
 */
function SealCandidateModal({
  doc,
  onClose,
  onSealed,
  onNotAMatch,
}: {
  doc: InboundEDocument
  onClose: () => void
  onSealed: () => void
  onNotAMatch: () => void
}) {
  const { showNotification } = useNotification()
  const [busy, setBusy] = useState(false)

  const confirmSeal = async () => {
    if (!doc.matchedManualInvoiceId) return
    setBusy(true)
    try {
      await apiClient.post(`/api/purchases/inbound-edocuments/${doc.id}/seal`, {
        purchaseInvoiceId: doc.matchedManualInvoiceId,
      })
      showNotification({
        type: 'success',
        title: 'Mühürlendi',
        message: `Taslak fatura #${doc.matchedManualInvoiceId} gelen e-Fatura verisiyle mühürlendi.`,
      })
      onSealed()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Mühürlenemedi', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setBusy(false)
    }
  }

  const Card = ({ title, number, date, amount, currency }: { title: string; number?: string | null; date?: string | null; amount?: number | null; currency?: string | null }) => (
    <div style={{ border: '1px solid var(--color-border, #e5e7eb)', borderRadius: 8, padding: 16, flex: 1 }}>
      <div style={{ fontWeight: 600, marginBottom: 8, color: 'var(--color-text-muted)' }}>{title}</div>
      <div style={{ fontSize: 13, display: 'grid', gap: 4 }}>
        <div>
          <strong>No:</strong> {number ?? '-'}
        </div>
        <div>
          <strong>Tarih:</strong> {date ?? '-'}
        </div>
        <div>
          <strong>Tutar:</strong> {amount != null ? nf.format(amount) : '-'} {currency ?? 'TRY'}
        </div>
      </div>
    </div>
  )

  return (
    <Modal title={`Olası Eşleşme — ${doc.documentNumber ?? doc.integratorUuid}`} onClose={onClose} wide>
      <div style={{ display: 'grid', gap: 16 }}>
        <p style={{ fontSize: 13, color: 'var(--color-text-muted)' }}>
          Bu tedarikçiden ({doc.matchedSupplierName ?? doc.senderTitle}) daha önce elle girilmiş bir taslak fatura,
          gelen e-Fatura ile tarih/tutar açısından örtüşüyor. Onaylarsanız taslak faturanın kalemleri ve tutarları
          gerçek e-Fatura verisiyle (aynı kayıt üzerinde) üzerine yazılır — bu işlem geri alınamaz.
        </p>
        <div style={{ display: 'flex', gap: 16, flexWrap: 'wrap' }}>
          <Card title="📥 Gelen e-Fatura" number={doc.documentNumber} date={doc.issueDate} amount={doc.payableAmount} currency={doc.currency} />
          <Card
            title="📝 Elle Girilmiş Taslak (Aday)"
            number={doc.matchedManualInvoiceNumber}
            date={doc.matchedManualInvoiceDate}
            amount={doc.matchedManualInvoiceGrandTotal}
            currency={doc.currency}
          />
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <button type="button" onClick={onNotAMatch}>
            Bu bir eşleşme değil, yeni fatura oluştur
          </button>
          <div style={{ display: 'flex', gap: 8 }}>
            <button type="button" onClick={onClose}>
              Vazgeç
            </button>
            <button type="button" className="btn-primary" onClick={confirmSeal} disabled={busy}>
              {busy ? <Loader2 size={16} className="spin" /> : <Lock size={16} />} Mühürle
            </button>
          </div>
        </div>
      </div>
    </Modal>
  )
}
