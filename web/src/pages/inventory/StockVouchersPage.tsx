import { confirmDialog } from '../../components/ConfirmDialog'
import { Ban, CheckCircle2, Eye, Pencil, Trash2, ClipboardList } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { Product, StockVoucher, StockVoucherType, Warehouse } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { PermissionGuard } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

/**
 * bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine): dağınık Fire/Zayi +
 * Konsinye + Transfer + Sayım Farkı + Açılış akışları TEK tabloda.
 * bkz. PROGRESS madde 138 - fiş girişi/düzenleme artık MODAL DEĞİL, tam-sayfa
 * (`/inventory/vouchers/new` + `/inventory/vouchers/edit/:id`). İkon/emoji YOKTUR.
 *
 * <p>Yaşam döngüsü: TASLAK → (Onayla) → ONAYLANDI → (İptal) → İPTAL. TASLAK dışında stok/muhasebe
 * etkisi yoktur; onay anında stok hareketi + parametrik yevmiye + (konsinyede) resmi irsaliye
 * tek atomik işlemde çalışır.
 */

const TYPE_LABEL: Record<StockVoucherType, string> = {
  CONSIGNMENT: 'Konsinye',
  SCRAP: 'Fire / Zayi / İmha',
  TRANSFER: 'Depolar Arası Transfer',
  LOCATION_TRANSFER: 'Depo İçi Lokasyon Transferi',
  COUNT_DIFF: 'Sayım Farkı',
  OPENING: 'Stok Açılış / Düzeltme',
}

const STATUS_BADGE: Record<string, string> = {
  DRAFT: 'status-badge-amber',
  APPROVED: 'status-badge-green',
  CANCELLED: 'status-badge-gray',
}
const STATUS_LABEL: Record<string, string> = { DRAFT: 'TASLAK', APPROVED: 'ONAYLANDI', CANCELLED: 'İPTAL' }

export function StockVouchersPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<StockVoucher[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [warehouses, setWarehouses] = useState<Warehouse[]>([])
  const [detail, setDetail] = useState<StockVoucher | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  const load = () => apiClient.get<StockVoucher[]>('/api/inventory/vouchers').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data))
    apiClient.get<Warehouse[]>('/api/inventory/warehouses').then((r) => setWarehouses(r.data))
  }, [])

  const productName = (id?: number) => {
    const p = products.find((x) => x.id === id)
    return p ? `${p.stockCode ?? ''} — ${p.productName ?? ''}` : `#${id}`
  }
  const warehouseName = (id?: number) => warehouses.find((w) => w.id === id)?.warehouseName ?? (id ? `#${id}` : '-')

  const act = async (v: StockVoucher, action: 'approve' | 'cancel' | 'delete') => {
    if (!v.id) return
    if (action === 'cancel' && !await confirmDialog(`${v.voucherNo} iptal edilsin mi? Ters stok hareketi ve ters yevmiye oluşturulur.`)) return
    if (action === 'delete' && !await confirmDialog(`${v.voucherNo} TASLAK fişi silinsin mi?`)) return
    setBusyId(v.id)
    try {
      if (action === 'delete') await apiClient.delete(`/api/inventory/vouchers/${v.id}`)
      else await apiClient.post(`/api/inventory/vouchers/${v.id}/${action}`)
      const msg =
        action === 'approve'
          ? 'Fiş onaylandı: stok + muhasebe işlendi.'
          : action === 'cancel'
            ? 'Fiş iptal edildi (ters kayıtlar oluştu).'
            : 'TASLAK fiş silindi.'
      showNotification({ type: 'success', title: 'Tamam', message: msg })
      load()
      setDetail(null)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'İşlem başarısız' })
    } finally {
      setBusyId(null)
    }
  }

  const openDetail = async (v: StockVoucher) => {
    const r = await apiClient.get<StockVoucher>(`/api/inventory/vouchers/${v.id}`)
    setDetail(r.data)
  }

  const counts = useMemo(
    () => ({
      draft: rows.filter((r) => r.status === 'DRAFT').length,
      approved: rows.filter((r) => r.status === 'APPROVED').length,
    }),
    [rows],
  )

  const scopeText = (v: StockVoucher) => {
    if (v.voucherType === 'TRANSFER') return `${warehouseName(v.sourceWarehouseId)} → ${warehouseName(v.targetWarehouseId)}`
    if (v.voucherType === 'LOCATION_TRANSFER') return `${warehouseName(v.warehouseId)} (depo içi)`
    return `${warehouseName(v.warehouseId)}${v.direction ? ` (${v.direction === 'IN' ? 'Giriş' : 'Çıkış'})` : ''}`
  }

  const columns: ColumnDef<StockVoucher>[] = [
    {
      key: 'voucherNo',
      header: 'Fiş No',
      accessor: (v) => v.voucherNo ?? '',
      filterType: 'text',
      width: '160px',
      render: (v) => (
        <button type="button" className="doc-number-badge" onClick={() => openDetail(v)}>
          {v.voucherNo}
        </button>
      ),
    },
    {
      key: 'voucherType',
      header: 'Tür',
      accessor: (v) => TYPE_LABEL[v.voucherType],
      filterType: 'enum',
      enumOptions: Object.values(TYPE_LABEL),
      width: '200px',
    },
    { key: 'voucherDate', header: 'Tarih', accessor: (v) => v.voucherDate ?? '', filterType: 'dateRange', width: '120px' },
    { key: 'scope', header: 'Depo / Yön', accessor: scopeText, filterType: 'text' },
    { key: 'itemCount', header: 'Kalem', accessor: (v) => v.items?.length ?? 0, width: '80px' },
    {
      key: 'totalCost',
      header: 'Maliyet',
      accessor: (v) => v.totalCost ?? 0,
      filterType: 'numberRange',
      width: '130px',
      render: (v) => <span style={{ textAlign: 'right', display: 'block' }}>{formatMoney(v.totalCost ?? 0)}</span>,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (v) => STATUS_LABEL[v.status ?? 'DRAFT'],
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABEL),
      width: '120px',
      render: (v) => <span className={`status-badge ${STATUS_BADGE[v.status ?? 'DRAFT']}`}>{STATUS_LABEL[v.status ?? 'DRAFT']}</span>,
    },
  ]


  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'İşlemler', 'Stok Fişleri']}
        title="Stok Fişleri Konsolu"
        badge={{ icon: ClipboardList, text: `${counts.draft} Taslak / ${counts.approved} Onaylı` }}
        actions={
          <>
            {/* bkz. PROGRESS madde 173 - konsinye ile sevk edilen malın faturalaşması buradan
                başlar (depo stoğunu ikinci kez düşürmeden, konsinye bakiyesini kapatarak). */}
            <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/consignment-settlement')}>
              Konsinye Sat
            </button>
            {/* bkz. PROGRESS madde 194 - simetriği: tedarikçi konsinyesinin (CONSIGNMENT/Giriş ile
                fiilen depoya alınmış mal) faturalaşması. */}
            <button type="button" className="btn btn-secondary" onClick={() => navigate('/inventory/consignment-settlement-purchase')}>
              Konsinye Al
            </button>
            <PermissionGuard permission="INVENTORY.PRODUCTS.CREATE">
              <button type="button" className="btn btn-primary" onClick={() => navigate('/inventory/vouchers/new')}>
                Yeni Fiş Ekle
              </button>
            </PermissionGuard>
          </>
        }
      />

      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(v) => v.id!}
        searchPlaceholder="Fiş ara..."
        storageKey="table_stock_vouchers_v1"
        emptyMessage="Henüz stok fişi yok."
        renderRowActions={(v) => (
          /* bkz. PROGRESS madde 144/6 - metin butonları ikon aksiyonlara dönüştürüldü. */
          <div style={{ display: 'flex', gap: '0.15rem', alignItems: 'center', justifyContent: 'flex-end' }}>
            <button type="button" className="icon-btn" title="Detay" onClick={() => openDetail(v)}>
              <Eye size={15} />
            </button>
            {v.status === 'DRAFT' && (
              <>
                <PermissionGuard permission="INVENTORY.PRODUCTS.UPDATE">
                  <button type="button" className="icon-btn icon-btn-edit" title="Düzenle" onClick={() => navigate(`/inventory/vouchers/edit/${v.id}`)}>
                    <Pencil size={15} />
                  </button>
                </PermissionGuard>
                <PermissionGuard permission="INVENTORY.PRODUCTS.UPDATE">
                  <button type="button" className="icon-btn icon-btn-success" title="Onayla" disabled={busyId === v.id} onClick={() => act(v, 'approve')}>
                    <CheckCircle2 size={15} />
                  </button>
                </PermissionGuard>
                <PermissionGuard permission="INVENTORY.PRODUCTS.DELETE">
                  <button type="button" className="icon-btn icon-btn-danger" title="Sil" disabled={busyId === v.id} onClick={() => act(v, 'delete')}>
                    <Trash2 size={15} />
                  </button>
                </PermissionGuard>
              </>
            )}
            {v.status === 'APPROVED' && (
              <PermissionGuard permission="INVENTORY.PRODUCTS.UPDATE">
                <button type="button" className="icon-btn icon-btn-danger" title="İptal" disabled={busyId === v.id} onClick={() => act(v, 'cancel')}>
                  <Ban size={15} />
                </button>
              </PermissionGuard>
            )}
          </div>
        )}
        actionsWidth="240px"
      />

      {detail && (
        <Modal title={`${TYPE_LABEL[detail.voucherType]} · ${detail.voucherNo}`} onClose={() => setDetail(null)} wide>
          <div className="form-grid-3" style={{ marginBottom: 'var(--space-3)' }}>
            <div>
              <strong>Durum:</strong>{' '}
              <span className={`status-badge ${STATUS_BADGE[detail.status ?? 'DRAFT']}`}>{STATUS_LABEL[detail.status ?? 'DRAFT']}</span>
            </div>
            <div>
              <strong>Tarih:</strong> {detail.voucherDate}
            </div>
            <div>
              <strong>Kapsam:</strong> {scopeText(detail)}
            </div>
            {detail.reasonCode && (
              <div>
                <strong>Neden:</strong> {detail.reasonCode}
              </div>
            )}
            {detail.referenceNo && (
              <div>
                <strong>Referans Belge:</strong> {detail.referenceNo}
              </div>
            )}
            {detail.voucherType === 'SCRAP' && (
              <div>
                <strong>KDV 30/c:</strong> {detail.vatAdjustment ? 'Evet' : 'Hayır'}
              </div>
            )}
            {detail.partyId && (
              <div>
                <strong>Cari:</strong> {detail.partyType} #{detail.partyId}
              </div>
            )}
            {detail.inventoryCountId && (
              <div>
                <strong>Sayım Fiş No:</strong> #{detail.inventoryCountId}
              </div>
            )}
            {detail.deliveryNoteId && (
              <div>
                <strong>İrsaliye:</strong> #{detail.deliveryNoteId}
              </div>
            )}
            {detail.journalEntryId && (
              <div>
                <strong>Yevmiye Fişi:</strong> #{detail.journalEntryId}
              </div>
            )}
            {detail.reversalJournalEntryId && (
              <div>
                <strong>Ters Yevmiye:</strong> #{detail.reversalJournalEntryId}
              </div>
            )}
          </div>
          <table className="items-table">
            <thead>
              <tr>
                <th>Ürün</th>
                <th style={{ textAlign: 'right' }}>Miktar</th>
                <th style={{ textAlign: 'right' }}>Birim Maliyet</th>
                <th style={{ textAlign: 'right' }}>KDV %</th>
                <th>Not</th>
              </tr>
            </thead>
            <tbody>
              {detail.items.map((it) => (
                <tr key={it.id}>
                  <td>{productName(it.productId)}</td>
                  <td style={{ textAlign: 'right' }}>{it.quantity}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(it.unitCost ?? 0)}</td>
                  <td style={{ textAlign: 'right' }}>{it.vatRate ? `%${it.vatRate}` : '-'}</td>
                  <td>{it.lineNote ?? ''}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr>
                <td colSpan={2}>
                  <strong>Toplam Maliyet</strong>
                </td>
                <td style={{ textAlign: 'right' }}>
                  <strong>{formatMoney(detail.totalCost ?? 0)}</strong>
                </td>
                <td style={{ textAlign: 'right' }}>{detail.totalVatAdjustment ? formatMoney(detail.totalVatAdjustment) : ''}</td>
                <td />
              </tr>
            </tfoot>
          </table>
          {detail.notes && (
            <p style={{ marginTop: 'var(--space-3)' }}>
              <strong>Not:</strong> {detail.notes}
            </p>
          )}
          {detail.status === 'DRAFT' && (
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 'var(--space-2)', marginTop: 'var(--space-4)' }}>
              <button type="button" className="btn btn-secondary" onClick={() => navigate(`/inventory/vouchers/edit/${detail.id}`)}>
                Düzenle
              </button>
              <button type="button" className="btn btn-primary" disabled={busyId === detail.id} onClick={() => act(detail, 'approve')}>
                Onayla
              </button>
            </div>
          )}
        </Modal>
      )}
    </div>
  )
}
