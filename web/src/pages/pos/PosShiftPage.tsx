import { useEffect, useState } from 'react'
import { Clock, Lock, Unlock } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Shift {
  id: number
  openedAt: string
  openingFloat: number
  closedAt?: string
  expectedCash?: number
  countedCash?: number
  cardTotal: number
  checkTotal: number
  refundTotal: number
  difference?: number
  differenceOwner?: string
  carriedToNext: number
  status: 'OPEN' | 'CLOSED'
}

/** bkz. PROGRESS madde 135 ([TC-POS-008]) - POS Vardiya / Z Raporu / Kasa Devri. */
export function PosShiftPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Shift[]>([])
  const [current, setCurrent] = useState<Shift | null>(null)
  const [openFloat, setOpenFloat] = useState('')
  const [close, setClose] = useState({ countedCash: '', refundTotal: '0', carriedToNext: '0', differenceOwner: 'SIRKET', notes: '' })

  const load = () => {
    apiClient.get<Shift[]>('/api/pos/shifts').then((r) => setRows(r.data))
    apiClient.get<Shift | null>('/api/pos/shifts/current').then((r) => setCurrent(r.data))
  }
  useEffect(() => { load() }, [])

  const open = async () => {
    try {
      await apiClient.post('/api/pos/shifts/open', { openingFloat: Number(openFloat) || 0 })
      showNotification({ type: 'success', title: 'Vardiya Açıldı', message: 'Vardiya başlatıldı.' })
      setOpenFloat(''); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Açılamadı' })
    }
  }
  const doClose = async () => {
    if (!current) return
    try {
      const r = await apiClient.post<Shift>(`/api/pos/shifts/${current.id}/close`, {
        countedCash: Number(close.countedCash) || 0, refundTotal: Number(close.refundTotal) || 0,
        carriedToNext: Number(close.carriedToNext) || 0, differenceOwner: close.differenceOwner, notes: close.notes || undefined,
      })
      showNotification({ type: 'success', title: 'Vardiya Kapandı', message: `Fark: ${formatMoney(r.data.difference ?? 0)} TL` })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kapatılamadı' })
    }
  }

  return (
    <div>
      <PageHeader breadcrumb={['POS', 'Vardiya Yönetimi']} title="POS Vardiya / Z Raporu / Kasa Devri" badge={{ icon: Clock, text: 'Açılış → Satış → Z Raporu' }} />
      <div className="card">
        {!current ? (
          <div className="report-toolbar">
            <label>Açılış Kasası (float)<input type="number" value={openFloat} onChange={(e) => setOpenFloat(e.target.value)} /></label>
            <button className="btn btn-primary" onClick={open}><Unlock size={14} /> Vardiya Aç</button>
          </div>
        ) : (
          <>
            <p>Açık vardiya — {new Date(current.openedAt).toLocaleString('tr-TR')} · Açılış kasası {formatMoney(current.openingFloat)} TL</p>
            <div className="form-grid-3">
              <label>Sayılan Nakit<input type="number" value={close.countedCash} onChange={(e) => setClose({ ...close, countedCash: e.target.value })} /></label>
              <label>İade Toplamı<input type="number" value={close.refundTotal} onChange={(e) => setClose({ ...close, refundTotal: e.target.value })} /></label>
              <label>Sonraki Vardiyaya Devir<input type="number" value={close.carriedToNext} onChange={(e) => setClose({ ...close, carriedToNext: e.target.value })} /></label>
              <label>Fark Sorumlusu<select value={close.differenceOwner} onChange={(e) => setClose({ ...close, differenceOwner: e.target.value })}><option value="SIRKET">Şirket</option><option value="KASIYER">Kasiyer</option></select></label>
              <label>Not<input value={close.notes} onChange={(e) => setClose({ ...close, notes: e.target.value })} /></label>
              <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={doClose}><Lock size={14} /> Vardiyayı Kapat (Z Raporu)</button></div>
            </div>
          </>
        )}
      </div>
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Açılış</th><th>Kapanış</th><th style={{ textAlign: 'right' }}>Açılış Kasa</th><th style={{ textAlign: 'right' }}>Beklenen Nakit</th><th style={{ textAlign: 'right' }}>Sayılan</th><th style={{ textAlign: 'right' }}>Kart</th><th style={{ textAlign: 'right' }}>Fark</th><th>Sorumlu</th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={8} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Vardiya yok.</td></tr>}
              {rows.map((s) => (
                <tr key={s.id} className={s.difference != null && Math.abs(s.difference) > 0.01 ? 'row-danger' : undefined}>
                  <td>{new Date(s.openedAt).toLocaleString('tr-TR')}</td>
                  <td>{s.closedAt ? new Date(s.closedAt).toLocaleString('tr-TR') : '—'}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(s.openingFloat)}</td>
                  <td style={{ textAlign: 'right' }}>{s.expectedCash != null ? formatMoney(s.expectedCash) : '-'}</td>
                  <td style={{ textAlign: 'right' }}>{s.countedCash != null ? formatMoney(s.countedCash) : '-'}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(s.cardTotal)}</td>
                  <td style={{ textAlign: 'right' }}>{s.difference != null ? formatMoney(s.difference) : '-'}</td>
                  <td>{s.differenceOwner ?? '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
