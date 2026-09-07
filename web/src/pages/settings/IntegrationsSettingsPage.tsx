import { Fragment, useEffect, useMemo, useState } from 'react'
import { Activity, Link2, Plus, ScrollText, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { Modal } from '../../components/Modal'
import { Drawer } from '../../components/Drawer'
import { XmlView } from '../../components/XmlView'
import { useNotification } from '../../layout/NotificationContext'
import type {
  IntegrationConfig,
  IntegrationLogsResponse,
  IntegrationProvider,
} from '../../api/types'

/**
 * bkz. "Integration Hub" talimatı - polimorfik entegrasyon yönetimi. Kategori sekmeleri +
 * sağlayıcı kartları + durum rozetleri + dinamik form modalı + bağlantı testi (health-check) +
 * execution log / KPI drawer'ı. e-Dönüşüm gerçek downstream'e bağlıdır; diğer kategoriler
 * yapılandırılabilir ve test edilebilir ancak downstream iş mantığı henüz bağlı değildir.
 */
const CATEGORIES: { code: string; label: string }[] = [
  { code: 'E_TRANSFORMATION', label: 'e-Dönüşüm' },
  { code: 'PAYMENT_GATEWAY', label: 'Sanal POS & Ödeme' },
  { code: 'BANK_STATEMENT', label: 'Banka Entegrasyonları' },
  { code: 'POS_DEVICE', label: 'POS / ÖKC' },
  { code: 'MARKETPLACE', label: 'Pazaryerleri' },
]

function healthBadge(status?: string | null): { cls: string; text: string } {
  switch (status) {
    case 'HEALTHY':
    case 'SUCCESS':
      return { cls: 'status-approved', text: '🟢 Sağlıklı' }
    case 'AUTH_ERROR':
      return { cls: 'status-rejected', text: '⚠️ Kimlik Hatası' }
    case 'UNREACHABLE':
    case 'TIMEOUT':
    case 'FAILED':
      return { cls: 'status-rejected', text: '🔴 Erişilemiyor' }
    case 'NOT_CONFIGURED':
      return { cls: 'status-default', text: '⚙️ Yapılandırılmadı' }
    default:
      return { cls: 'status-default', text: '⚪ Bilinmiyor' }
  }
}

export function IntegrationsSettingsPage() {
  const { showNotification } = useNotification()
  const [providers, setProviders] = useState<IntegrationProvider[]>([])
  const [configs, setConfigs] = useState<IntegrationConfig[]>([])
  const [activeCat, setActiveCat] = useState('E_TRANSFORMATION')
  const [formState, setFormState] = useState<{ provider: IntegrationProvider; config?: IntegrationConfig } | null>(null)
  const [pickerOpen, setPickerOpen] = useState(false)
  const [logsFor, setLogsFor] = useState<IntegrationConfig | null>(null)
  const [pinging, setPinging] = useState<number | null>(null)

  const load = () =>
    Promise.all([
      apiClient.get<IntegrationProvider[]>('/api/settings/integrations/providers'),
      apiClient.get<IntegrationConfig[]>('/api/settings/integrations'),
    ]).then(([p, c]) => {
      setProviders(p.data)
      setConfigs(c.data)
    })

  useEffect(() => {
    load()
  }, [])

  const catConfigs = useMemo(() => configs.filter((c) => c.category === activeCat), [configs, activeCat])
  const catProviders = useMemo(() => providers.filter((p) => p.category === activeCat), [providers, activeCat])

  const healthCheck = async (c: IntegrationConfig) => {
    setPinging(c.id)
    try {
      const res = await apiClient.post<{ status: string; message?: string }>(
        `/api/settings/integrations/${c.id}/health-check`,
      )
      const s = res.data.status
      showNotification({
        type: s === 'HEALTHY' || s === 'SUCCESS' ? 'success' : 'warning',
        title: `Bağlantı Testi: ${s}`,
        message: res.data.message ?? 'Bağlantı başarılı.',
      })
      load()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Test Başarısız', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setPinging(null)
    }
  }

  const remove = async (c: IntegrationConfig) => {
    try {
      await apiClient.delete(`/api/settings/integrations/${c.id}`)
      showNotification({ type: 'success', title: 'Silindi', message: `${c.name} kaldırıldı.` })
      load()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Silinemedi', message: err.response?.data?.message ?? 'Hata' })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'Entegrasyonlar']}
        title="Entegrasyon Merkezi"
        badge={{ icon: Link2, text: `${configs.length} yapılandırma` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setPickerOpen(true)} disabled={catProviders.length === 0}>
            <Plus size={14} /> Yeni Entegrasyon
          </button>
        }
      />

      <div className="tab-bar" style={{ display: 'flex', gap: 4, flexWrap: 'wrap', marginBottom: 'var(--space-3)' }}>
        {CATEGORIES.map((cat) => {
          const n = configs.filter((c) => c.category === cat.code).length
          return (
            <button
              key={cat.code}
              type="button"
              className={`btn btn-sm ${cat.code === activeCat ? 'btn-primary' : 'btn-ghost'}`}
              onClick={() => setActiveCat(cat.code)}
            >
              {cat.label}
              {n > 0 && <span style={{ marginLeft: 6, opacity: 0.7 }}>({n})</span>}
            </button>
          )
        })}
      </div>

      {activeCat !== 'E_TRANSFORMATION' && (
        <p className="form-hint" style={{ marginBottom: 'var(--space-3)' }}>
          Bu kategorideki sağlayıcılar yapılandırılabilir ve bağlantıları test edilebilir; ancak
          <strong> downstream iş mantığı (ödeme çekme, hesap hareketi senkronu, sipariş aktarımı) henüz bağlı değildir</strong>.
          Gerçek adaptörler sonraki fazlarda eklenecektir.
        </p>
      )}

      {catConfigs.length === 0 && (
        <div className="card" style={{ textAlign: 'center', color: 'var(--color-text-muted)', padding: 'var(--space-6)' }}>
          Bu kategoride yapılandırma yok. "Yeni Entegrasyon" ile ekleyin.
        </div>
      )}

      <div style={{ display: 'grid', gap: 'var(--space-3)', gridTemplateColumns: 'repeat(auto-fill, minmax(320px, 1fr))' }}>
        {catConfigs.map((c) => {
          const badge = healthBadge(c.lastHealthStatus)
          const provider = providers.find((p) => p.providerCode === c.providerCode)
          return (
            <div key={c.id} className="card" style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-2)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 }}>
                <div>
                  <div style={{ fontWeight: 600 }}>{c.name}</div>
                  <div style={{ fontSize: '.8rem', color: 'var(--color-text-muted)' }}>{c.providerDisplayName}</div>
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 4, alignItems: 'flex-end' }}>
                  <span className={`status-badge ${c.active ? 'status-approved' : 'status-default'}`}>
                    {c.active ? 'Aktif' : 'Pasif'}
                  </span>
                  {c.testMode && <span className="status-badge status-default">TEST</span>}
                </div>
              </div>

              <div style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: '.85rem' }}>
                <span className={`status-badge ${badge.cls}`}>{badge.text}</span>
                {c.lastHealthCheckAt && (
                  <span style={{ color: 'var(--color-text-muted)' }}>
                    {new Date(c.lastHealthCheckAt).toLocaleString('tr-TR')}
                  </span>
                )}
                {!c.wired && <span className="parameter-card-placeholder-tag">Downstream bağlı değil</span>}
              </div>

              <div style={{ display: 'flex', gap: 6, marginTop: 'auto', flexWrap: 'wrap' }}>
                {provider?.supportsHealthCheck && (
                  <button
                    type="button"
                    className="btn btn-sm btn-ghost"
                    disabled={pinging === c.id}
                    onClick={() => healthCheck(c)}
                  >
                    <Activity size={13} /> {pinging === c.id ? 'Test ediliyor…' : 'Bağlantıyı Test Et'}
                  </button>
                )}
                <button
                  type="button"
                  className="btn btn-sm btn-ghost"
                  onClick={() => provider && setFormState({ provider, config: c })}
                >
                  Düzenle
                </button>
                <button type="button" className="btn btn-sm btn-ghost" onClick={() => setLogsFor(c)}>
                  <ScrollText size={13} /> Loglar
                </button>
                <button type="button" className="btn btn-sm btn-ghost" onClick={() => remove(c)}>
                  <Trash2 size={13} />
                </button>
              </div>
            </div>
          )
        })}
      </div>

      {pickerOpen && (
        <Modal title="Sağlayıcı Seç" onClose={() => setPickerOpen(false)}>
          <div style={{ display: 'grid', gap: 8 }}>
            {catProviders.map((p) => (
              <button
                key={p.providerCode}
                type="button"
                className="btn btn-ghost"
                style={{ textAlign: 'left', display: 'block', padding: 'var(--space-2) var(--space-3)' }}
                onClick={() => {
                  setFormState({ provider: p })
                  setPickerOpen(false)
                }}
              >
                <div style={{ fontWeight: 600 }}>
                  {p.displayName} {!p.wired && <span className="parameter-card-placeholder-tag">yakında</span>}
                </div>
                <div style={{ fontSize: '.8rem', color: 'var(--color-text-muted)' }}>{p.description}</div>
              </button>
            ))}
          </div>
        </Modal>
      )}

      {formState && (
        <Modal
          title={formState.config ? `${formState.config.name} — Düzenle` : `Yeni: ${formState.provider.displayName}`}
          onClose={() => setFormState(null)}
        >
          <IntegrationForm
            provider={formState.provider}
            config={formState.config}
            onSaved={() => {
              setFormState(null)
              load()
            }}
          />
        </Modal>
      )}

      {logsFor && <IntegrationLogsDrawer config={logsFor} onClose={() => setLogsFor(null)} />}
    </div>
  )
}

function IntegrationForm({
  provider,
  config,
  onSaved,
}: {
  provider: IntegrationProvider
  config?: IntegrationConfig
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [name, setName] = useState(config?.name ?? provider.displayName)
  const [active, setActive] = useState(config?.active ?? true)
  const [testMode, setTestMode] = useState(config?.testMode ?? true)
  const [values, setValues] = useState<Record<string, string>>(() => {
    const v: Record<string, string> = {}
    for (const f of provider.fields) v[f.key] = config?.values?.[f.key] ?? f.defaultValue ?? ''
    return v
  })
  const [saving, setSaving] = useState(false)

  const submit = async () => {
    const missing = provider.fields.filter((f) => f.required && !values[f.key]?.trim() && !(f.secret && config))
    if (missing.length > 0) {
      showNotification({ type: 'error', title: 'Eksik alan', message: missing.map((f) => f.label).join(', ') })
      return
    }
    setSaving(true)
    try {
      const payload = {
        providerCode: provider.providerCode,
        name: name.trim(),
        active,
        testMode,
        values,
        version: config?.version ?? null,
      }
      if (config) {
        await apiClient.put(`/api/settings/integrations/${config.id}`, payload)
      } else {
        await apiClient.post('/api/settings/integrations', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Entegrasyon yapılandırması kaydedildi.' })
      onSaved()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <p className="form-hint">{provider.description}</p>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Tanım Adı
          <input value={name} onChange={(e) => setName(e.target.value)} />
        </label>
        {provider.fields.map((f) => (
          <label key={f.key} className="form-col-span-2">
            {f.label} {f.required && <span style={{ color: 'var(--color-danger)' }}>*</span>}
            <input
              type={f.type === 'password' ? 'password' : f.type === 'number' ? 'number' : 'text'}
              autoComplete="off"
              placeholder={f.secret && config ? '•••••• (değiştirmek için yeni değer girin)' : f.placeholder ?? ''}
              value={values[f.key] === '***' ? '' : values[f.key] ?? ''}
              onChange={(e) => setValues((v) => ({ ...v, [f.key]: e.target.value }))}
            />
          </label>
        ))}
        <label className="field-checkbox">
          <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} /> Aktif
        </label>
        <label className="field-checkbox">
          <input type="checkbox" checked={testMode} onChange={(e) => setTestMode(e.target.checked)} /> Test Modu
        </label>
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={submit} disabled={saving}>
          Kaydet
        </button>
      </div>
    </div>
  )
}

function IntegrationLogsDrawer({ config, onClose }: { config: IntegrationConfig; onClose: () => void }) {
  const [data, setData] = useState<IntegrationLogsResponse | null>(null)
  const [selected, setSelected] = useState<number | null>(null)

  useEffect(() => {
    apiClient.get<IntegrationLogsResponse>(`/api/settings/integrations/${config.id}/logs?limit=100`).then((r) => setData(r.data))
  }, [config.id])

  return (
    <Drawer title={`${config.name} — Entegrasyon Logları`} onClose={onClose} width="900px">
      {!data ? (
        <div>Yükleniyor…</div>
      ) : (
        <>
          <div style={{ display: 'flex', gap: 'var(--space-4)', marginBottom: 'var(--space-4)', flexWrap: 'wrap' }}>
            <Kpi label="Toplam (30g)" value={String(data.kpi.total30d)} />
            <Kpi label="Başarı Oranı" value={data.kpi.successRate != null ? `%${data.kpi.successRate}` : '—'} />
            <Kpi label="Ort. Yanıt" value={data.kpi.avgResponseMs != null ? `${data.kpi.avgResponseMs} ms` : '—'} />
          </div>

          <div className="report-table-scroll">
            <table className="items-table">
              <thead>
                <tr>
                  <th>Zaman</th>
                  <th>Aksiyon</th>
                  <th>Durum</th>
                  <th>HTTP</th>
                  <th>Süre</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {data.rows.length === 0 && (
                  <tr>
                    <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                      Henüz çağrı kaydı yok.
                    </td>
                  </tr>
                )}
                {data.rows.map((r) => (
                  <Fragment key={r.id}>
                    <tr onClick={() => setSelected(selected === r.id ? null : r.id)} style={{ cursor: 'pointer' }}>
                      <td>{new Date(r.createdAt).toLocaleString('tr-TR')}</td>
                      <td>{r.actionName}</td>
                      <td>
                        <span className={`status-badge ${healthBadge(r.status).cls}`}>{r.status}</span>
                      </td>
                      <td>{r.httpStatusCode ?? '—'}</td>
                      <td>{r.executionTimeMs} ms</td>
                      <td style={{ color: 'var(--color-text-muted)' }}>{selected === r.id ? '▲' : '▼'}</td>
                    </tr>
                    {selected === r.id && (
                      <tr>
                        <td colSpan={6} style={{ background: 'var(--color-bg-subtle, #f6f7f9)' }}>
                          {r.errorMessage && (
                            <div style={{ color: 'var(--color-danger)', marginBottom: 6 }}>{r.errorMessage}</div>
                          )}
                          <PayloadBlock title="İstek" body={r.requestPayload} />
                          <PayloadBlock title="Yanıt" body={r.responsePayload} />
                        </td>
                      </tr>
                    )}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </Drawer>
  )
}

function Kpi({ label, value }: { label: string; value: string }) {
  return (
    <div style={{ minWidth: 120 }}>
      <div style={{ fontSize: '.75rem', color: 'var(--color-text-muted)' }}>{label}</div>
      <div style={{ fontSize: '1.4rem', fontWeight: 700 }}>{value}</div>
    </div>
  )
}

function PayloadBlock({ title, body }: { title: string; body?: string | null }) {
  const [raw, setRaw] = useState(false)
  if (!body) return null
  const looksXml = /^\s*<[?a-zA-Z]/.test(body)
  return (
    <div style={{ marginTop: 6 }}>
      <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
        <span style={{ fontSize: '.75rem', fontWeight: 600, color: 'var(--color-text-muted)' }}>{title}</span>
        {looksXml && (
          <button type="button" className="btn btn-link" style={{ padding: 0, fontSize: '.7rem' }} onClick={() => setRaw((v) => !v)}>
            {raw ? 'UBL XML görünümü' : 'ham metin'}
          </button>
        )}
      </div>
      {looksXml && !raw ? (
        <XmlView xml={body} maxHeight={260} />
      ) : (
        <pre style={{ margin: 0, fontSize: '.75rem', whiteSpace: 'pre-wrap', wordBreak: 'break-all', maxHeight: 220, overflow: 'auto' }}>
          {body}
        </pre>
      )}
    </div>
  )
}
