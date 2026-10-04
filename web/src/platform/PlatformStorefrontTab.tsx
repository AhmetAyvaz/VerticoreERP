import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'

/** bkz. Faz S / S2e - Şirket Yönetimi > Vitrin: modül + satılan vitrin tipleri, yayına alma kontrol listesi, durum ve bakım modu. */
interface Settings { enabled: boolean; allowB2b: boolean; allowB2c: boolean }
interface Check { key: string; label: string; ok: boolean; blocking: boolean; detail?: string | null }
interface PlatformStorefront {
  storefront: { id: number; code: string; name: string; storefrontType: 'B2B' | 'B2C'; status: string; domain?: string | null }
  maintenanceMode: boolean
  readiness: Check[]
}

const STATUS_LABELS: Record<string, string> = { DRAFT: 'Taslak', TEST: 'Test', LIVE: 'Yayında', SUSPENDED: 'Askıda' }

export function PlatformStorefrontTab({ companyId }: { companyId: number }) {
  const { showNotification } = useNotification()
  const base = `/api/platform/companies/${companyId}`
  const [settings, setSettings] = useState<Settings | null>(null)
  const [list, setList] = useState<PlatformStorefront[]>([])

  const load = () => {
    apiClient.get<Settings>(`${base}/storefront-settings`).then((r) => setSettings(r.data))
    apiClient.get<PlatformStorefront[]>(`${base}/storefronts`).then((r) => setList(r.data))
  }
  useEffect(load, [companyId])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
  }

  const saveSettings = async (force = false) => {
    if (!settings) return
    try {
      await apiClient.put(`${base}/storefront-settings?force=${force}`, settings)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'E-Ticaret ayarları güncellendi.' })
      load()
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      const msg = e.response?.data?.message ?? ''
      if (!force && msg.includes('onaylayın') && window.confirm(`${msg}\n\nYine de devam edilsin mi?`)) {
        saveSettings(true)
        return
      }
      fail(err)
    }
  }

  const setStatus = (id: number, status: string) =>
    apiClient.put(`${base}/storefronts/${id}/status`, { status }).then(load).catch(fail)
  const setMaintenance = (id: number, on: boolean) =>
    apiClient.put(`${base}/storefronts/${id}/maintenance`, { on }).then(load).catch(fail)

  if (!settings) return <p style={{ color: 'var(--color-text-muted)' }}>Yükleniyor…</p>

  return (
    <div>
      <h3>E-Ticaret Paketi</h3>
      <p className="form-hint">Vitrin ayrıca satılan bir modüldür; paket ve “tüm modüller” seçimiyle kendiliğinden açılmaz. Açık olan modülde yalnızca satılan vitrin tipleri oluşturulabilir.</p>
      <div className="form-grid-2">
        <label className="field-checkbox"><input type="checkbox" checked={settings.enabled} onChange={(e) => setSettings({ ...settings, enabled: e.target.checked })} /> E-Ticaret modülü açık</label>
        <label className="field-checkbox"><input type="checkbox" checked={settings.allowB2b} onChange={(e) => setSettings({ ...settings, allowB2b: e.target.checked })} /> B2B bayi portalı</label>
        <label className="field-checkbox"><input type="checkbox" checked={settings.allowB2c} onChange={(e) => setSettings({ ...settings, allowB2c: e.target.checked })} /> B2C mağaza</label>
      </div>
      <div style={{ margin: '0.75rem 0' }}>
        <button type="button" className="btn btn-primary" onClick={() => saveSettings(false)}>Kaydet</button>
      </div>

      <h3>Vitrinler</h3>
      {list.length === 0 && <p className="form-hint">Bu şirketin henüz vitrini yok.</p>}
      {list.map((p) => {
        const s = p.storefront
        const blockers = p.readiness.filter((c) => c.blocking && !c.ok)
        return (
          <div key={s.id} className="card" style={{ marginBottom: '1rem', padding: '0.75rem' }}>
            <strong>{s.name}</strong> ({s.code}) — {s.storefrontType} · {STATUS_LABELS[s.status] ?? s.status}{p.maintenanceMode ? ' · BAKIMDA' : ''}
            {s.domain ? ` · ${s.domain}` : ''}
            <h4 style={{ marginBottom: 4 }}>Yayına Alma Kontrol Listesi</h4>
            <ul style={{ margin: 0 }}>
              {p.readiness.map((c) => (
                <li key={c.key}>
                  {c.ok ? '✓' : c.blocking ? '✗' : '○'} {c.label}
                  {c.detail ? <span className="form-hint"> — {c.detail}</span> : null}
                  {!c.blocking && !c.ok ? <span className="form-hint"> (henüz engelleyici değil)</span> : null}
                </li>
              ))}
            </ul>
            <div style={{ display: 'flex', gap: 8, marginTop: 8, flexWrap: 'wrap' }}>
              <button type="button" className="btn btn-primary btn-sm" disabled={s.status === 'LIVE' || blockers.length > 0} title={blockers.length ? `${blockers.length} engelleyici madde var` : ''} onClick={() => setStatus(s.id, 'LIVE')}>Yayına Al</button>
              <button type="button" className="btn btn-danger btn-sm" disabled={s.status !== 'LIVE'} onClick={() => setStatus(s.id, 'SUSPENDED')}>Askıya Al (kill switch)</button>
              <button type="button" className="btn btn-secondary btn-sm" disabled={s.status === 'DRAFT' || s.status === 'TEST'} onClick={() => setStatus(s.id, 'TEST')}>Test Moduna Çek</button>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setMaintenance(s.id, !p.maintenanceMode)}>{p.maintenanceMode ? 'Bakım Modunu Kapat' : 'Bakım Modunu Aç'}</button>
            </div>
          </div>
        )
      })}
    </div>
  )
}
