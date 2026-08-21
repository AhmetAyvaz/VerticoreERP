import { Inbox } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { PurchaseInvoice, Supplier, Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'

const STATUS_LABELS: Record<string, string> = {
  PENDING: 'Onay Bekliyor / GİB Sırasında',
  CONFIRMED: 'Onaylandı',
  REJECTED: 'Reddedildi',
}
const STATUS_BADGE_CLASS: Record<string, string> = {
  PENDING: 'status-draft',
  CONFIRMED: 'status-approved',
  REJECTED: 'status-cancelled',
}

/**
 * bkz. GÖREV bölüm 7.A (madde 46) - "E-Dönüşüm / E-Fatura Yönetimi > Gelen e-Faturalar".
 * `EInvoiceOutboxPage.tsx` (Giden e-Faturalar) ile AYNI GİB simülasyon deseni - tek fark:
 * Satın Alma faturasında GİB "Onaylandı" olduğu AN hem stok artışı HEM Yevmiye Fişi işlenir
 * (bkz. GÖREV bölüm 7.B.3 - satış tarafından KASITLI OLARAK farklı zamanlama,
 * `PurchaseInvoiceService` sınıf yorumuna bkz.) - bu nedenle "Onaylandı" PRD'nin "kullanıcının
 * satırda seçeceği Hedef Depo" ifadesi gereği küçük bir Modal açar (fatura zaten bir depoya
 * bağlıysa o depo ön-seçili gelir, yine de değiştirilebilir - PRD'nin literal isteği).
 */
export function EInvoiceInboxPage() {
  const [invoices, setInvoices] = useState<PurchaseInvoice[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [confirmTarget, setConfirmTarget] = useState<PurchaseInvoice | null>(null)
  const [targetWarehouseId, setTargetWarehouseId] = useState('')

  const load = () => {
    apiClient
      .get<PurchaseInvoice[]>('/api/purchases/invoices')
      .then((res) => setInvoices(res.data.filter((i) => i.efaturaStatus && i.efaturaStatus !== 'NONE')))
  }

  useEffect(() => {
    load()
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((res) => setWarehouses(res.data))
  }, [])

  const supplierName = (id?: number) => suppliers.find((s) => s.id === id)?.companyName ?? (id ? `#${id}` : '-')
  const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  const withAction = async (id: number, action: () => Promise<void>, fallback: string) => {
    setError(null)
    setBusyId(id)
    try {
      await action()
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? fallback)
    } finally {
      setBusyId(null)
    }
  }

  const openConfirmModal = (invoice: PurchaseInvoice) => {
    setConfirmTarget(invoice)
    setTargetWarehouseId(invoice.warehouseId ? String(invoice.warehouseId) : '')
  }

  const onConfirm = () => {
    if (!confirmTarget) return
    if (!confirmTarget.warehouseId && !targetWarehouseId) {
      setError('Hedef Depo secilmeden GİB onayi islenemez.')
      return
    }
    withAction(
      confirmTarget.id!,
      async () => {
        await apiClient.post(`/api/purchases/invoices/${confirmTarget.id}/efatura/confirm`, {
          targetWarehouseId: targetWarehouseId ? Number(targetWarehouseId) : undefined,
        })
        setConfirmTarget(null)
      },
      'GİB onayı işlenemedi',
    )
  }

  const onReject = (invoice: PurchaseInvoice) => {
    if (!window.confirm(`${invoice.invoiceNumber} numaralı fatura GİB tarafından reddedilsin mi? Fatura Taslak durumuna dönecek.`)) return
    withAction(invoice.id!, async () => {
      await apiClient.post(`/api/purchases/invoices/${invoice.id}/efatura/reject`)
    }, 'GİB reddi işlenemedi')
  }

  const columns: ColumnDef<PurchaseInvoice>[] = [
    { key: 'invoiceNumber', header: 'Fatura No', accessor: (i) => i.invoiceNumber, filterType: 'text' },
    { key: 'supplier', header: 'Cari', accessor: (i) => supplierName(i.supplierId), filterType: 'text' },
    { key: 'invoiceDate', header: 'Tarih', accessor: (i) => i.invoiceDate, filterType: 'text' },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (i) => i.grandTotal ?? 0,
      filterType: 'numberRange',
      render: (i) => `${money(i.grandTotal)} ${i.currency ?? 'TRY'}`,
    },
    {
      key: 'efaturaStatus',
      header: 'GİB Durumu',
      accessor: (i) => i.efaturaStatus ?? '-',
      filterType: 'enum',
      enumOptions: ['PENDING', 'CONFIRMED', 'REJECTED'],
      render: (i) => (
        <span className={`status-badge ${STATUS_BADGE_CLASS[i.efaturaStatus ?? ''] ?? 'status-default'}`}>
          {STATUS_LABELS[i.efaturaStatus ?? ''] ?? i.efaturaStatus}
        </span>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['E-Dönüşüm', 'E-Fatura Yönetimi', 'Gelen e-Faturalar']}
        title="Gelen e-Faturalar"
        badge={{ icon: Inbox, text: `${invoices.filter((i) => i.efaturaStatus === 'PENDING').length} Onay Bekliyor` }}
      />
      {error && <p className="form-error">{error}</p>}
      <DataTable
        rows={invoices}
        columns={columns}
        getRowId={(i) => i.id!}
        searchPlaceholder="Fatura ara..."
        actionsWidth="260px"
        renderRowActions={(invoice) =>
          invoice.efaturaStatus === 'PENDING' ? (
            <div style={{ display: 'flex', gap: '0.4rem', justifyContent: 'flex-end' }}>
              <button
                type="button"
                className="btn btn-primary btn-sm"
                disabled={busyId === invoice.id}
                onClick={() => openConfirmModal(invoice)}
              >
                Onaylandı
              </button>
              <button
                type="button"
                className="btn btn-danger btn-sm"
                disabled={busyId === invoice.id}
                onClick={() => onReject(invoice)}
              >
                Reddedildi
              </button>
            </div>
          ) : null
        }
      />
      {confirmTarget && (
        <Modal title={`${confirmTarget.invoiceNumber} - GİB Onayı`} onClose={() => setConfirmTarget(null)}>
          <p className="form-hint">
            Bu fatura onaylandığında seçilen depoya stok girişi yapılacak ve otomatik bir Yevmiye Fişi kesilecektir.
          </p>
          <label>
            Hedef Depo <span style={{ color: 'var(--color-danger)' }}>*</span>
            <select value={targetWarehouseId} onChange={(e) => setTargetWarehouseId(e.target.value)} required>
              <option value="">Seciniz</option>
              {warehouses.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.warehouseName}
                </option>
              ))}
            </select>
          </label>
          {error && <p className="form-error">{error}</p>}
          <div className="card-actions">
            <button type="button" className="btn btn-primary" disabled={busyId === confirmTarget.id} onClick={onConfirm}>
              Onayla
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
