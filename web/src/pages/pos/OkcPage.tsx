import { useEffect, useState } from 'react'
import { Printer, Plus, RefreshCw } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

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

/** bkz. PROGRESS madde 135 ([TC-POS-009]) + madde 136 MODÜL 1 - ÖKC & Yazarkasa Mutabakatı.
 * Mod A (Entegre): cihaz + tarih → otomatik kıyas. Mod B (Harici): manuel Z-raporu girişi. */
export function OkcPage({ embedded = false }: { embedded?: boolean }) {
  const { showNotification } = useNotification()
  const [mode, setMode] = useState<'A' | 'B'>('A')
  const [devices, setDevices] = useState<Device[]>([])
  const [reports, setReports] = useState<ZReport[]>([])
  const [dev, setDev] = useState({ deviceSerial: '', deviceLabel: '' })
  const [z, setZ] = useState({ deviceSerial: '', reportNo: '', reportDate: new Date().toISOString().slice(0, 10), grossSales: '', vatTotal: '', cashTotal: '', cardTotal: '' })
  const [reconDate, setReconDate] = useState(new Date().toISOString().slice(0, 10))
  const [recon, setRecon] = useState<{ zReportTotal: number; posTotal: number; difference: number } | null>(null)

  const load = () => {
    apiClient.get<Device[]>('/api/pos/okc/devices').then((r) => setDevices(r.data))
    apiClient.get<ZReport[]>('/api/pos/okc/z-reports').then((r) => setReports(r.data))
  }
  useEffect(() => { load() }, [])

  const runRecon = () => {
    apiClient.get<{ zReportTotal: number; posTotal: number; difference: number }>('/api/pos/okc/reconciliation', { params: { date: reconDate } })
      .then((r) => setRecon(r.data))
      .catch(() => showNotification({ type: 'error', title: 'Hata', message: 'Mutabakat alınamadı' }))
  }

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
      {!embedded && (
        <PageHeader breadcrumb={['Satış Yönetimi', 'İşlemler', 'ÖKC / Yazarkasa']} title="ÖKC Entegrasyonu (Z Raporu Mutabakatı)" badge={{ icon: Printer, text: 'GMP-3 canlı protokol Faz 2' }} />
      )}

      <div className="card">
        <div style={{ display: 'flex', gap: '0.5rem', marginBottom: 'var(--space-3)' }}>
          <button className={`btn btn-sm ${mode === 'A' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setMode('A')}>Mod A — Anlık Entegre Cihaz</button>
          <button className={`btn btn-sm ${mode === 'B' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setMode('B')}>Mod B — Harici / Manuel</button>
        </div>

        {mode === 'A' ? (
          <div>
            <div className="report-toolbar">
              <label>Mutabakat Tarihi<DateField value={reconDate} onChange={(e) => setReconDate(e.target.value)} /></label>
              <button className="btn btn-primary" onClick={runRecon}><RefreshCw size={14} /> Z-Raporu ile Kıyasla</button>
            </div>
            {recon && (
              <div className="kpi-grid">
                <div className="kpi-card"><div className="kpi-card-label">ÖKC Z-Raporu Toplamı</div><div className="kpi-card-value">{formatMoney(recon.zReportTotal)} TL</div></div>
                <div className="kpi-card"><div className="kpi-card-label">ERP POS Satış Toplamı</div><div className="kpi-card-value">{formatMoney(recon.posTotal)} TL</div></div>
                <div className="kpi-card">
                  <div className="kpi-card-label">Fark</div>
                  <div className="kpi-card-value">
                    <span className={`status-badge ${Math.abs(recon.difference) <= 1 ? 'status-badge-green' : 'status-badge-red'}`}>
                      {Math.abs(recon.difference) <= 1 ? 'MUTABIK' : `${formatMoney(recon.difference)} TL FARK`}
                    </span>
                  </div>
                </div>
              </div>
            )}
          </div>
        ) : (
          <div>
            <h4>Cihazlar</h4>
            <div className="form-grid-3">
              <label>Cihaz Seri No<input value={dev.deviceSerial} onChange={(e) => setDev({ ...dev, deviceSerial: e.target.value })} /></label>
              <label>Etiket<input value={dev.deviceLabel} onChange={(e) => setDev({ ...dev, deviceLabel: e.target.value })} /></label>
              <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-secondary" onClick={saveDevice}><Plus size={14} /> Cihaz Ekle</button></div>
            </div>
            <ul>{devices.map((d) => <li key={d.id}>{d.deviceSerial}{d.deviceLabel ? ` — ${d.deviceLabel}` : ''}</li>)}</ul>
            <h4>Z Raporu İçe Aktar (Manuel)</h4>
            <div className="form-grid-4">
              <label>Cihaz<select value={z.deviceSerial} onChange={(e) => setZ({ ...z, deviceSerial: e.target.value })}><option value="">Seç…</option>{devices.map((d) => <option key={d.id} value={d.deviceSerial}>{d.deviceSerial}</option>)}</select></label>
              <label>Z No<input type="number" value={z.reportNo} onChange={(e) => setZ({ ...z, reportNo: e.target.value })} /></label>
              <label>Tarih<DateField value={z.reportDate} onChange={(e) => setZ({ ...z, reportDate: e.target.value })} /></label>
              <label>Brüt Satış<input type="number" value={z.grossSales} onChange={(e) => setZ({ ...z, grossSales: e.target.value })} /></label>
              <label>KDV<input type="number" value={z.vatTotal} onChange={(e) => setZ({ ...z, vatTotal: e.target.value })} /></label>
              <label>Nakit<input type="number" value={z.cashTotal} onChange={(e) => setZ({ ...z, cashTotal: e.target.value })} /></label>
              <label>Kart<input type="number" value={z.cardTotal} onChange={(e) => setZ({ ...z, cardTotal: e.target.value })} /></label>
              <div style={{ display: 'flex', alignItems: 'flex-end' }}><button className="btn btn-primary" onClick={importZ}>İçe Aktar</button></div>
            </div>
            <button className="btn btn-ghost btn-sm" disabled title="XML/Excel dosya yükleme bu sürümde yapılandırılmadı (Faz 2) - manuel form kullanın.">
              XML / Excel Dosyası Yükle (Faz 2)
            </button>
          </div>
        )}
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
                  <td style={{ textAlign: 'center' }}><span className={`status-badge ${r.reconciled ? 'status-approved' : 'status-rejected'}`}>{r.reconciled ? 'MUTABIK' : 'FARK VAR'}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  )
}
