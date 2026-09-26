import { Ban, CheckCircle2, RefreshCw, RotateCcw, Send } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { confirmDialog } from '../../components/ConfirmDialog'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface CreditNote {
  id: number
  creditNoteNumber: string
  creditNoteDate: string
  status: string
  grandTotal: number
  currency?: string
  efaturaStatus?: string
  gibInvoiceNumber?: string
  efaturaSendError?: string
}

const STATUS: Record<string, string> = { DRAFT: 'Taslak', APPROVED: 'Onaylandı', CANCELLED: 'İptal' }
const GIB: Record<string, string> = { NONE: 'Gönderilmedi', PENDING: 'Cevap Bekleniyor', CONFIRMED: 'GİB Onaylı', REJECTED: 'Reddedildi' }

/** İadeler merkezi: onay + (alıştan iadede) IADE tipli e-fatura gönderimi/sorgusu. Yeni iade, ilgili faturadaki "İade Et" ile açılır. */
export function ReturnListPage({ direction }: { direction: 'SALES' | 'PURCHASE' }) {
  const purchase = direction === 'PURCHASE'
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<CreditNote[]>([])

  const load = () => apiClient.get<CreditNote[]>('/api/returns', { params: { direction } }).then((r) => setRows(r.data))
  useEffect(() => {
    void load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [direction])

  const act = async (id: number, verb: 'approve' | 'send-to-gib' | 'sorgula' | 'cancel', confirmMsg?: string) => {
    if (confirmMsg && !(await confirmDialog(confirmMsg))) return
    try {
      await apiClient.post(`/api/returns/${id}/${verb}`)
      await load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İşlem Başarısız', message: e.response?.data?.message ?? 'İşlem tamamlanamadı.' })
    }
  }

  const columns: ColumnDef<CreditNote>[] = [
    {
      key: 'creditNoteNumber',
      header: 'İade No',
      accessor: (r) => r.creditNoteNumber,
      filterType: 'text',
      render: (r) => <span className="doc-number-badge">{r.creditNoteNumber}</span>,
    },
    { key: 'creditNoteDate', header: 'Tarih', accessor: (r) => r.creditNoteDate, filterType: 'dateRange' },
    {
      key: 'grandTotal',
      header: 'Tutar',
      accessor: (r) => r.grandTotal,
      filterType: 'numberRange',
      render: (r) => `${formatMoney(r.grandTotal)} ${r.currency ?? 'TRY'}`,
    },
    {
      key: 'status',
      header: 'Durum',
      accessor: (r) => STATUS[r.status] ?? r.status,
      filterType: 'enum',
      enumOptions: Object.values(STATUS),
      render: (r) => (
        <span className={`status-badge ${r.status === 'APPROVED' ? 'status-approved' : r.status === 'CANCELLED' ? 'status-cancelled' : 'status-draft'}`}>
          {STATUS[r.status] ?? r.status}
        </span>
      ),
    },
    ...(purchase
      ? [
          {
            key: 'efaturaStatus',
            header: 'GİB Durumu',
            accessor: (r: CreditNote) => GIB[r.efaturaStatus ?? 'NONE'] ?? r.efaturaStatus ?? '',
            filterType: 'enum' as const,
            enumOptions: Object.values(GIB),
            render: (r: CreditNote) => (
              <span title={r.efaturaSendError ?? ''}>
                {GIB[r.efaturaStatus ?? 'NONE'] ?? r.efaturaStatus}
                {r.efaturaSendError ? ' ⚠' : ''}
              </span>
            ),
          },
        ]
      : []),
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={[purchase ? 'Satın Alma Yönetimi' : 'Satış Yönetimi', 'İşlemler', purchase ? 'Alış İadeleri' : 'Satış İadeleri']}
        title={purchase ? 'Alış İadeleri' : 'Satış İadeleri'}
        badge={{ icon: RotateCcw, text: `${rows.filter((r) => r.status === 'DRAFT').length} Taslak / ${rows.filter((r) => r.status === 'APPROVED').length} Onaylı` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => navigate(purchase ? '/purchases/invoices' : '/sales/invoices')}>
            Faturalara Git (İade Et)
          </button>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id}
        searchPlaceholder="İade ara..."
        storageKey={`table_returns_${direction}_v1`}
        actionsWidth="140px"
        emptyMessage="Kayıtlı iade yok."
        renderRowActions={(r) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            {r.status === 'DRAFT' && (
              <button
                type="button"
                title="Onayla (Muhasebe Kaydı Oluştur)"
                onClick={() => act(r.id, 'approve', `${r.creditNoteNumber} onaylanacak: stok ve cari/yevmiye kaydı işlenir. Devam edilsin mi?`)}
              >
                <CheckCircle2 size={16} />
              </button>
            )}
            {purchase && r.status === 'APPROVED' && (r.efaturaStatus === 'NONE' || r.efaturaStatus === 'REJECTED') && (
              <button type="button" title="GİB'e Gönder" onClick={() => act(r.id, 'send-to-gib')}>
                <Send size={16} />
              </button>
            )}
            {purchase && r.efaturaStatus === 'PENDING' && (
              <button type="button" title="Sorgula (GİB)" onClick={() => act(r.id, 'sorgula')}>
                <RefreshCw size={16} />
              </button>
            )}
            {r.status === 'APPROVED' && r.efaturaStatus !== 'PENDING' && r.efaturaStatus !== 'CONFIRMED' && (
              <button
                type="button"
                title="İptal Et"
                onClick={() => act(r.id, 'cancel', `${r.creditNoteNumber} iptal edilecek: stok, cari bakiye ve yevmiye kaydı geri alınır. Devam edilsin mi?`)}
              >
                <Ban size={16} />
              </button>
            )}
          </div>
        )}
      />
    </div>
  )
}
