import { useEffect, useState } from 'react'
import { Printer, Plus } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

interface Device { id: number; deviceSerial: string; deviceLabel?: string; isActive: boolean }
interface ZReport {
  id: number
  deviceSerial: string
  reportNo: number
  reportDate: string
  grossSales: number
  vatTotal: number
  cashTotal: number
  cardTotal: number
  matchedPosAmount?: number
  reconciled: boolean
}

/** bkz. PROGRESS madde 135 ([TC-POS-009]) - ÖKC cihaz kaydı + Z raporu içe aktarma + POS mutabakatı. */
export function OkcPage() {
  const { showNotification } = useNotification()
  const [devices, setDevices] = useState<Device[]>([])
  const [reports, setReports] = useState<ZReport[]>([])
  const [dev, setDev] = useState({ deviceSerial: '', deviceLabel: '' })
  const [z, setZ] = useState({ deviceSerial: '', reportNo: '', reportDate: new Date().toISOString().slice(0, 10), grossSales: '', vatTotal: '', cashTotal: '', cardTotal: '' })

  const load = () => {
    apiClient.get<Device[]>('/api/pos/okc/devices').then((r) => setDevices(r.data))
    apiClient.get<ZReport[]>('/api/pos/okc/z-reports').then((r) => setReports(r.data))
  }
  useEffect(() => { load() }, [])

  const saveDevice = async () => {
    try { await apiClient.post('/api/pos/okc/devices', dev); setDev({ deviceSerial: '', deviceLabel: '' }); load() }
    catch (err) { const e = err as { response?: { data?: { message?: string } } }; showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'Kaydedilemedi' }) }
  }
  const importZ = async () => {
    try {
      await apiClient.post('/api/pos/okc/z-reports', {
        deviceSerial: z.deviceSerial, reportNo: Number(z.reportNo), reportDate: z.reportDate,
        grossSales: Number(z.grossSales) || 0, vatTotal: Number(z.vatTotal) || 0,
        cashTotal: Number(z.cashTotal) || 0, cardTotal: Number(z.cardTotal) || 0,
      })
      showNotification({ type: 'success', title: 'İçe Aktarıldı', message: 'Z raporu POS satışlarıyla eşleştirildi.' })
      setZ({ ...z, reportNo: '', grossSales: '', vatTotal: '', cashTotal: '', cardTotal: '' }); load()
    } catch (err) { const e = err as { response?: { data?: { message?: string } } }; showNotification({ type: 'error', title: 'Hata', message: e.response?.data?.message ?? 'İçe aktarılamadı' }) }
  }

  return (
    <div>
      <PageHeader breadcrumb={['POS', 'ÖKC / Yazarkasa']} title="ÖKC Entegrasyonu (Z Raporu Mutabakatı)" badge={{ icon: Printer, text: 'GMP-3 canlı protokol Faz 2' }} />
      <div className="card">
        <h4>Cihazlar</h4>
        <div className="form-grid-3">
          <label>Cihaz Seri No<input value={dev.deviceSerial} onChange={(e) => setDev({ ...dev, deviceSerial: e.target.value })} /></label>
          <label>Etiket<input value={dev.deviceLabel} onChange={(e) => setDev({ ...dev, deviceLabel: e.target.value })} /></label>
          <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-secondary" onClick={saveDevice}><Plus size={14} /> Cihaz Ekle</button></div>
        </div>
        <ul>{devices.map((d) => <li key={d.id}>{d.deviceSerial}{d.deviceLabel ? ` — ${d.deviceLabel}` : ''}</li>)}</ul>
      </div>
      <div className="card">
        <h4>Z Raporu İçe Aktar</h4>
        <div className="form-grid-4">
          <label>Cihaz<select value={z.deviceSerial} onChange={(e) => setZ({ ...z, deviceSerial: e.target.value })}><option value="">Seç…</option>{devices.map((d) => <option key={d.id} value={d.deviceSerial}>{d.deviceSerial}</option>)}</select></label>
          <label>Z No<input type="number" value={z.reportNo} onChange={(e) => setZ({ ...z, reportNo: e.target.value })} /></label>
          <label>Tarih<input type="date" value={z.reportDate} onChange={(e) => setZ({ ...z, reportDate: e.target.value })} /></label>
          <label>Brüt Satış<input type="number" value={z.grossSales} onChange={(e) => setZ({ ...z, grossSales: e.target.value })} /></label>
          <label>KDV<input type="number" value={z.vatTotal} onChange={(e) => setZ({ ...z, vatTotal: e.target.value })} /></label>
          <label>Nakit<input type="number" value={z.cashTotal} onChange={(e) => setZ({ ...z, cashTotal: e.target.value })} /></label>
          <label>Kart<input type="number" value={z.cardTotal} onChange={(e) => setZ({ ...z, cardTotal: e.target.value })} /></label>
          <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={importZ}>İçe Aktar</button></div>
        </div>
      </div>
      <div className="card">
        <div className="report-table-scroll">
          <table className="items-table">
            <thead><tr><th>Tarih</th><th>Cihaz</th><th>Z No</th><th style={{ textAlign: 'right' }}>Brüt Satış</th><th style={{ textAlign: 'right' }}>POS Toplamı</th><th style={{ textAlign: 'center' }}>Mutabık</th></tr></thead>
            <tbody>
              {reports.length === 0 && <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Z raporu yok.</td></tr>}
              {reports.map((r) => (
                <tr key={r.id} className={r.reconciled ? undefined : 'row-danger'}>
                  <td>{r.reportDate}</td><td>{r.deviceSerial}</td><td>{r.reportNo}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.grossSales)}</td>
                  <td style={{ textAlign: 'right' }}>{r.matchedPosAmount != null ? formatMoney(r.matchedPosAmount) : '-'}</td>
                  <td style={{ textAlign: 'center' }}><span className={`status-badge ${r.reconciled ? 'status-approved' : 'status-rejected'}`}>{r.reconciled ? 'EVET' : 'FARK VAR'}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
