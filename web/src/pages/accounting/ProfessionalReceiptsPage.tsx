import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { ReceiptText } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { ProfessionalReceipt } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

const STATUS_LABEL: Record<string, string> = { DRAFT: 'TASLAK', POSTED: 'ONAYLANDI', CANCELLED: 'İPTAL' }
const STATUS_BADGE: Record<string, string> = { DRAFT: 'status-badge-amber', POSTED: 'status-approved', CANCELLED: 'status-badge-gray' }

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-Serbest Meslek Makbuzu + e-Müstahsil Makbuzu.
 * bkz. PROGRESS madde 140 - oluşturma artık MODAL/INLINE FORM DEĞİL, Yevmiye Fişi/Stok Fişi
 * standardında tam-sayfa (`ProfessionalReceiptFormPage.tsx`); bu sayfa yalnızca liste + durum
 * bazlı aksiyonlar. TASLAK→ONAY yaşam döngüsü: DRAFT (etkisi yok) → POSTED (yevmiye + kasa/banka
 * bakiye düşer) → CANCELLED (ters kayıt).
 */
export function ProfessionalReceiptsPage() {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ProfessionalReceipt[]>([])
  const [busyId, setBusyId] = useState<number | null>(null)

  const load = () => apiClient.get<ProfessionalReceipt[]>('/api/accounting/professional-receipts').then((r) => setRows(r.data))
  useEffect(() => {
    load()
  }, [])

  const approve = async (id: number) => {
    setBusyId(id)
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/approve`)
      showNotification({ type: 'success', title: 'Onaylandı', message: 'Makbuz onaylandı: yevmiye + stopaj işlendi.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Onaylanamadı', message: e.response?.data?.message ?? 'Makbuz onaylanamadı' })
    } finally {
      setBusyId(null)
    }
  }

  const cancel = async (id: number) => {
    if (!window.confirm('Bu makbuz ters kayıtla iptal edilsin mi?')) return
    setBusyId(id)
    try {
      await apiClient.post(`/api/accounting/professional-receipts/${id}/cancel`)
      showNotification({ type: 'success', title: 'İptal Edildi', message: 'Ters yevmiye oluşturuldu.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'İptal Edilemedi', message: e.response?.data?.message ?? 'İptal edilemedi' })
    } finally {
      setBusyId(null)
    }
  }

  const linkBtn = { background: 'none', border: 'none', color: 'var(--color-primary, #7C3AED)', cursor: 'pointer', padding: '0 0.35rem', fontSize: '0.82rem' } as const

  return (
    <div>
      <PageHeader
        breadcrumb={['Genel Muhasebe', 'İşlemler', 'e-SMM / e-Müstahsil Makbuzu']}
        title="e-SMM / e-Müstahsil Makbuzu"
        badge={{ icon: ReceiptText, text: 'GVK 94 Stopajı' }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => navigate('/accounting/operations/professional-receipts/new')}>
            + Yeni Makbuz
          </button>
        }
      />

      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Makbuz Türü</th><th>Belge No</th><th>Tarih</th><th>Taraf</th>
                <th style={{ textAlign: 'right' }}>Brüt Tutar</th>
                <th style={{ textAlign: 'right' }}>Stopaj</th>
                <th style={{ textAlign: 'right' }}>KDV</th>
                <th style={{ textAlign: 'right' }}>Net Ödenen</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
                <th className="no-print"></th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={10} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Henüz makbuz yok.</td></tr>}
              {rows.map((r) => (
                <tr key={r.id}>
                  <td>{r.receiptType === 'SMM' ? 'e-SMM' : 'e-Müstahsil'}</td>
                  <td>
                    <button type="button" className="doc-number-badge" onClick={() => navigate(`/accounting/operations/professional-receipts/edit/${r.id}`)}>
                      {r.receiptNumber}
                    </button>
                  </td>
                  <td>{r.receiptDate}</td>
                  <td>{r.partyName}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.grossAmount)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.withholdingAmount ?? 0)} (%{r.withholdingRate})</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.vatAmount ?? 0)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.netPayable ?? 0)}</td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${STATUS_BADGE[r.status ?? 'DRAFT']}`}>{STATUS_LABEL[r.status ?? 'DRAFT']}</span>
                  </td>
                  <td className="no-print" style={{ textAlign: 'center' }}>
                    {r.status === 'DRAFT' && (
                      <>
                        <button type="button" style={linkBtn} onClick={() => navigate(`/accounting/operations/professional-receipts/edit/${r.id}`)}>
                          Düzenle
                        </button>
                        <button type="button" style={linkBtn} disabled={busyId === r.id} onClick={() => approve(r.id!)}>
                          Onayla
                        </button>
                      </>
                    )}
                    {r.status === 'POSTED' && (
                      <button type="button" style={{ ...linkBtn, color: 'var(--color-danger)' }} disabled={busyId === r.id} onClick={() => cancel(r.id!)}>
                        İptal
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
