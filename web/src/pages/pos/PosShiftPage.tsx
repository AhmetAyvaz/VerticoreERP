import { useEffect, useState } from 'react'
import { Clock, Lock, Repeat, Unlock } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Shift {
  id: number
  registerId?: number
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
interface Register {
  id: number
  code: string
  name: string
  isActive: boolean
  openShiftId?: number
}

/** bkz. PROGRESS madde 135 ([TC-POS-008]) + madde 136 MODÜL 1 - POS Vardiya & Çoklu Kasa Yönetimi.
 * `embedded` prop true iken POS Operasyon Konsolu sekmesi olarak render edilir (PageHeader gizli). */
export function PosShiftPage({ embedded = false }: { embedded?: boolean }) {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Shift[]>([])
  const [registers, setRegisters] = useState<Register[]>([])
  const [selectedRegister, setSelectedRegister] = useState<number | ''>('')
  const [openFloat, setOpenFloat] = useState('')
  const [close, setClose] = useState({ countedCash: '', refundTotal: '0', carriedToNext: '0', differenceOwner: 'SIRKET', notes: '' })
  const [regForm, setRegForm] = useState({ code: '', name: '' })

  const load = () => {
    apiClient.get<Shift[]>('/api/pos/shifts').then((r) => setRows(r.data))
    apiClient.get<Register[]>('/api/pos/registers').then((r) => setRegisters(r.data))
  }
  useEffect(() => { load() }, [])

  const currentFor = (registerId: number | '') =>
    registerId === '' ? null : rows.find((s) => s.registerId === registerId && s.status === 'OPEN') ?? null
  const current = currentFor(selectedRegister)

  const openShift = async () => {
    if (selectedRegister === '') { showNotification({ type: 'warning', title: 'Kasa Seçin', message: 'Önce bir kasa seçin.' }); return }
    try {
      await apiClient.post('/api/pos/shifts/open', { registerId: selectedRegister, openingFloat: Number(openFloat) || 0 })
      showNotification({ type: 'success', title: 'Vardiya Açıldı', message: 'Vardiya başlatıldı.' })
      setOpenFloat(''); load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Açılamadı' })
    }
  }
  const closeShift = async (carry: boolean) => {
    if (!current) return
    try {
      const body = {
        countedCash: Number(close.countedCash) || 0, refundTotal: Number(close.refundTotal) || 0,
        carriedToNext: Number(close.carriedToNext) || 0, differenceOwner: close.differenceOwner, notes: close.notes || undefined,
      }
      const r = await apiClient.post<Shift>(`/api/pos/shifts/${current.id}/${carry ? 'carry' : 'close'}`, body)
      showNotification({ type: 'success', title: carry ? 'Kasa Devredildi' : 'Vardiya Kapandı', message: `Fark: ${formatMoney((carry ? current.difference : r.data.difference) ?? 0)} TL` })
      setClose({ countedCash: '', refundTotal: '0', carriedToNext: '0', differenceOwner: 'SIRKET', notes: '' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kapatılamadı' })
    }
  }
  const saveRegister = async () => {
    if (!regForm.code.trim() || !regForm.name.trim()) { showNotification({ type: 'error', title: 'Eksik', message: 'Kod ve ad zorunludur.' }); return }
    try { await apiClient.post('/api/pos/registers', regForm); setRegForm({ code: '', name: '' }); load() }
    catch (err) { const e = err as { response?: { data?: { message?: string } } }; showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kasa eklenemedi' }) }
  }
  const toggleRegister = async (r: Register) => {
    try { await apiClient.put(`/api/pos/registers/${r.id}`, { isActive: !r.isActive }); load() }
    catch { showNotification({ type: 'error', title: 'Hata', message: 'Güncellenemedi' }) }
  }
  const regName = (id?: number) => registers.find((r) => r.id === id)?.name ?? (id ? `Kasa #${id}` : '-')

  return (
    <div>
      {!embedded && (
        <PageHeader breadcrumb={['Satış Yönetimi', 'İşlemler', 'Vardiya Yönetimi']} title="POS Vardiya / Z Raporu / Kasa Devri" badge={{ icon: Clock, text: 'Açılış → Satış → Z Raporu' }} />
      )}

      <div className="card">
        <h4>Kasa Tanımları</h4>
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Kod</th><th>Ad</th><th style={{ textAlign: 'center' }}>Durum</th><th style={{ textAlign: 'center' }}>Açık Vardiya</th><th className="no-print" /></tr></thead>
            <tbody>
              {registers.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Kasa yok.</td></tr>}
              {registers.map((r) => (
                <tr key={r.id}>
                  <td>{r.code}</td><td>{r.name}</td>
                  <td style={{ textAlign: 'center' }}><span className={`status-badge ${r.isActive ? 'status-badge-green' : 'status-badge-gray'}`}>{r.isActive ? 'Aktif' : 'Pasif'}</span></td>
                  <td style={{ textAlign: 'center' }}>{r.openShiftId ? <span className="status-badge status-badge-blue">Açık</span> : '—'}</td>
                  <td className="no-print" style={{ textAlign: 'center' }}><button className="btn btn-ghost btn-sm" onClick={() => toggleRegister(r)}>{r.isActive ? 'Pasifleştir' : 'Aktifleştir'}</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="form-grid-3" style={{ marginTop: '0.5rem' }}>
          <label>Yeni Kasa Kodu<input value={regForm.code} onChange={(e) => setRegForm({ ...regForm, code: e.target.value })} /></label>
          <label>Yeni Kasa Adı<input value={regForm.name} onChange={(e) => setRegForm({ ...regForm, name: e.target.value })} /></label>
          <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-secondary" onClick={saveRegister}>+ Kasa Ekle</button></div>
        </div>
      </div>

      <div className="card">
        <h4>Vardiya İşlemleri</h4>
        <label style={{ maxWidth: '20rem', display: 'block' }}>Kasa Seç
          <select value={selectedRegister} onChange={(e) => setSelectedRegister(e.target.value ? Number(e.target.value) : '')}>
            <option value="">Seç…</option>
            {registers.filter((r) => r.isActive).map((r) => <option key={r.id} value={r.id}>{r.name} ({r.code})</option>)}
          </select>
        </label>
        {selectedRegister !== '' && !current && (
          <div className="report-toolbar" style={{ marginTop: '0.5rem' }}>
            <label>Açılış Kasası (bozuk para)<input type="number" value={openFloat} onChange={(e) => setOpenFloat(e.target.value)} /></label>
            <button className="btn btn-primary" onClick={openShift}><Unlock size={14} /> Vardiya Başlat</button>
          </div>
        )}
        {current && (
          <>
            <p className="form-hint">Açık vardiya #{current.id} — {new Date(current.openedAt).toLocaleString('tr-TR')} · Açılış kasası {formatMoney(current.openingFloat)} TL</p>
            <div className="form-grid-3">
              <label>Sayılan Nakit<input type="number" value={close.countedCash} onChange={(e) => setClose({ ...close, countedCash: e.target.value })} /></label>
              <label>İade Toplamı<input type="number" value={close.refundTotal} onChange={(e) => setClose({ ...close, refundTotal: e.target.value })} /></label>
              <label>Sonraki Vardiyaya Devir<input type="number" value={close.carriedToNext} onChange={(e) => setClose({ ...close, carriedToNext: e.target.value })} /></label>
              <label>Fark Sorumlusu<select value={close.differenceOwner} onChange={(e) => setClose({ ...close, differenceOwner: e.target.value })}><option value="SIRKET">Şirket</option><option value="KASIYER">Kasiyer</option></select></label>
              <label>Not<input value={close.notes} onChange={(e) => setClose({ ...close, notes: e.target.value })} /></label>
              <div style={{ display: 'flex', alignItems: 'flex-end', gap: '0.5rem' }}>
                <button className="btn btn-primary" onClick={() => closeShift(false)}><Lock size={14} /> Kapat & Kasa Sayımı</button>
                <button className="btn btn-secondary" onClick={() => closeShift(true)}><Repeat size={14} /> Kasa Devir</button>
              </div>
            </div>
          </>
        )}
      </div>

      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Kasa</th><th>Açılış</th><th>Kapanış</th><th style={{ textAlign: 'right' }}>Açılış Kasa</th><th style={{ textAlign: 'right' }}>Beklenen Nakit</th><th style={{ textAlign: 'right' }}>Sayılan</th><th style={{ textAlign: 'right' }}>Kart</th><th style={{ textAlign: 'right' }}>Fark</th><th>Sorumlu</th></tr></thead>
            <tbody>
              {rows.length === 0 && <tr><td colSpan={9} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Vardiya yok.</td></tr>}
              {rows.map((s) => (
                <tr key={s.id} className={s.difference != null && Math.abs(s.difference) > 0.01 ? 'row-danger' : undefined}>
                  <td>{regName(s.registerId)}</td>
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
