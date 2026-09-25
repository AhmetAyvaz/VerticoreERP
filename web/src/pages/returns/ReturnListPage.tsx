import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import { confirmDialog } from '../../components/ConfirmDialog'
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

  return (
    <div className="card">
      <PageHeader
        breadcrumb={[purchase ? 'Satın Alma' : 'Satış', 'İadeler']}
        title={purchase ? 'Alış İadeleri' : 'Satış İadeleri'}
        actions={
          <button type="button" className="btn btn-secondary" onClick={() => navigate(purchase ? '/purchases/invoices' : '/sales/invoices')}>
            Faturalara Git (İade Et)
          </button>
        }
      />
      <div className="report-table-scroll">
        <table className="items-table">
          <thead>
            <tr>
              <th>İade No</th><th>Tarih</th><th style={{ textAlign: 'right' }}>Tutar</th><th>Durum</th>
              {purchase && <th>GİB Durumu</th>}
              <th className="no-print"></th>
            </tr>
          </thead>
          <tbody>
            {rows.length === 0 && (
              <tr><td colSpan={purchase ? 6 : 5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kayıtlı iade yok.</td></tr>
            )}
            {rows.map((r) => (
              <tr key={r.id}>
                <td>{r.creditNoteNumber}</td>
                <td>{r.creditNoteDate}</td>
                <td style={{ textAlign: 'right' }}>{formatMoney(r.grandTotal)} {r.currency ?? 'TRY'}</td>
                <td>{STATUS[r.status] ?? r.status}</td>
                {purchase && (
                  <td title={r.efaturaSendError ?? ''}>
                    {GIB[r.efaturaStatus ?? 'NONE'] ?? r.efaturaStatus}
                    {r.efaturaSendError ? ' ⚠' : ''}
                  </td>
                )}
                <td className="no-print">
                  {r.status === 'DRAFT' && (
                    <button type="button" className="btn btn-primary btn-sm" onClick={() => act(r.id, 'approve', `${r.creditNoteNumber} onaylanacak: stok ve cari/yevmiye kaydı işlenir. Devam edilsin mi?`)}>
                      Onayla
                    </button>
                  )}
                  {purchase && r.status === 'APPROVED' && (r.efaturaStatus === 'NONE' || r.efaturaStatus === 'REJECTED') && (
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => act(r.id, 'send-to-gib')}>GİB'e Gönder</button>
                  )}
                  {r.status === 'APPROVED' && r.efaturaStatus !== 'PENDING' && r.efaturaStatus !== 'CONFIRMED' && (
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => act(r.id, 'cancel', `${r.creditNoteNumber} iptal edilecek: stok, cari bakiye ve yevmiye kaydı geri alınır. Devam edilsin mi?`)}>
                      İptal Et
                    </button>
                  )}
                  {purchase && r.efaturaStatus === 'PENDING' && (
                    <button type="button" className="btn btn-secondary btn-sm" onClick={() => act(r.id, 'sorgula')}>Sorgula</button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
