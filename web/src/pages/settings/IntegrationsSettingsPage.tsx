import { Fragment, useEffect, useMemo, useState } from 'react'
import { Activity, Link2, Pencil, Plus, ScrollText, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { Modal } from '../../components/Modal'
import { Drawer } from '../../components/Drawer'
import { XmlView } from '../../components/XmlView'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'
import type {
  IntegrationConfig,
  IntegrationLogsResponse,
  IntegrationProvider,
} from '../../api/types'

/**
 * bkz. "Integration Hub" talimatı - polimorfik entegrasyon yönetimi. Uygulamadaki diğer liste
 * ekranlarıyla (Muhasebe Hesap Tanımları, Kasa/Banka Kartları...) BİREBİR aynı `DataTable`
 * deseni: arama + kolon filtreleri (Kategori artık eski sekmeler yerine bir filtre kolonu) +
 * sıralama + satır aksiyonları (Bağlantıyı Test Et / Düzenle / Loglar / Sil). Dinamik form
 * modalı + bağlantı testi (health-check) + execution log / KPI drawer'ı KORUNDU. e-Dönüşüm
 * gerçek downstream'e bağlıdır; diğer kategoriler yapılandırılabilir ve test edilebilir ancak
 * downstream iş mantığı henüz bağlı değildir (satır bazlı "Downstream bağlı değil" etiketiyle
 * gösterilir - bkz. `wired` alanı).
 */
const CATEGORIES: { code: string; label: string }[] = [
  { code: 'E_TRANSFORMATION', label: 'e-Dönüşüm' },
  // bkz. kullanıcı talebi ("e-imza entegrasyonunu Entegrasyonlar sayfasından yönetelim") -
  // e-Defter imza/GİB gönderim entegratörü BİLEREK ayrı bir kategori (e-Dönüşüm'e karıştırılmadı
  // - e-Fatura'nın "aktif tek yapılandırma" varsayımını bozmasın diye, bkz. IntegrationCategory).
  { code: 'EDEFTER', label: 'e-Defter (İmza + Gönderim)' },
  { code: 'PAYMENT_GATEWAY', label: 'Sanal POS & Ödeme' },
  { code: 'BANK_STATEMENT', label: 'Banka Entegrasyonları' },
  { code: 'POS_DEVICE', label: 'POS / ÖKC' },
  { code: 'KARGO', label: 'Kargo' },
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

function categoryLabel(code: string): string {
  return CATEGORIES.find((c) => c.code === code)?.label ?? code
}

export function IntegrationsSettingsPage() {
  return <IntegrationsManager apiBase="/api/settings/integrations" providersApiBase="/api/settings/integrations/providers" />
}

/** bkz. kullanıcı direktifi - "Sistem" modülü şirket tarafından kaldırılır, Entegrasyonlar da
 * dahil bu ekran yalnızca platform panelinden yönetilir. AYNI bileşen `apiBase`/`providersApiBase`'e
 * göre hem eski şirket rotasında (kaldırılacak) hem platformda çalışır - mantık tekrar edilmez. */
export function IntegrationsManager({ apiBase, providersApiBase, embedded }: { apiBase: string; providersApiBase: string; embedded?: boolean }) {
  const { showNotification } = useNotification()
  const [providers, setProviders] = useState<IntegrationProvider[]>([])
  const [configs, setConfigs] = useState<IntegrationConfig[]>([])
  const [formState, setFormState] = useState<{ provider: IntegrationProvider; config?: IntegrationConfig } | null>(null)
  const [pickerOpen, setPickerOpen] = useState(false)
  const [logsFor, setLogsFor] = useState<IntegrationConfig | null>(null)
  const [pinging, setPinging] = useState<number | null>(null)
  const [loaded, setLoaded] = useState(false) // ilk yüklemede boş liste/soluk düğme yerine "Yükleniyor" gösterilir

  const load = () =>
    Promise.all([
      apiClient.get<IntegrationProvider[]>(providersApiBase),
      apiClient.get<IntegrationConfig[]>(apiBase),
    ]).then(([p, c]) => {
      setProviders(p.data)
      setConfigs(c.data)
      setLoaded(true)
    })

  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [apiBase, providersApiBase])

  // bkz. kullanıcı bulgusu - V147 (eski E_INTEGRATION_* migration) hiçbir zaman gerçekten
  // doldurulmamış GENERIC satırları da oluşturmuştu (bkz. V232 temizlik migration'ı - VAR OLAN
  // hayalet kayıtlar silindi). Bu filtre, aynı durumun (hangi sağlayıcı/nedenle olursa olsun)
  // ileride TEKRARLANMASINA karşı savunma: zorunlu alanı boş olan bir yapılandırma UI'dan ASLA
  // kaydedilemez (bkz. IntegrationForm.submit), yani böyle bir satır varsa gerçek bir kullanıcı
  // eylemiyle oluşmamış demektir - listede/sayaçta hiç gösterilmez.
  const isReallyConfigured = (c: IntegrationConfig): boolean => {
    const provider = providers.find((p) => p.providerCode === c.providerCode)
    const requiredFields = provider?.fields.filter((f) => f.required) ?? []
    if (requiredFields.length === 0) return true
    return requiredFields.some((f) => (c.values?.[f.key] ?? '').trim() !== '')
  }
  const realConfigs = useMemo(
    () => configs.filter(isReallyConfigured),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [configs, providers],
  )

  const providersByCategory = useMemo(() => {
    const map = new Map<string, IntegrationProvider[]>()
    for (const p of providers) {
      const list = map.get(p.category) ?? []
      list.push(p)
      map.set(p.category, list)
    }
    return map
  }, [providers])

  const healthCheck = async (c: IntegrationConfig) => {
    setPinging(c.id)
    try {
      const res = await apiClient.post<{ status: string; message?: string }>(
        `${apiBase}/${c.id}/health-check`,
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
      await apiClient.delete(`${apiBase}/${c.id}`)
      showNotification({ type: 'success', title: 'Silindi', message: `${c.name} kaldırıldı.` })
      load()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Silinemedi', message: err.response?.data?.message ?? 'Hata' })
    }
  }

  const columns: ColumnDef<IntegrationConfig>[] = [
    {
      key: 'category',
      header: 'Kategori',
      accessor: (c) => categoryLabel(c.category),
      filterType: 'enum',
      enumOptions: CATEGORIES.map((cat) => cat.label),
      width: '150px',
    },
    { key: 'name', header: 'Tanım Adı', accessor: (c) => c.name, filterType: 'text' },
    { key: 'provider', header: 'Sağlayıcı', accessor: (c) => c.providerDisplayName, filterType: 'text' },
    {
      key: 'status',
      header: 'Durum',
      accessor: (c) => (c.active ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '110px',
      render: (c) => (
        <span style={{ display: 'flex', gap: 4, flexWrap: 'wrap' }}>
          <span className={`status-badge ${c.active ? 'status-approved' : 'status-default'}`}>
            {c.active ? 'Aktif' : 'Pasif'}
          </span>
          {c.testMode && <span className="status-badge status-default">TEST</span>}
        </span>
      ),
    },
    {
      key: 'health',
      header: 'Sağlık',
      accessor: (c) => healthBadge(c.lastHealthStatus).text,
      filterType: 'enum',
      enumOptions: ['🟢 Sağlıklı', '⚠️ Kimlik Hatası', '🔴 Erişilemiyor', '⚙️ Yapılandırılmadı', '⚪ Bilinmiyor'],
      width: '260px',
      render: (c) => {
        const badge = healthBadge(c.lastHealthStatus)
        return (
          <span style={{ display: 'flex', gap: 6, alignItems: 'center', flexWrap: 'wrap' }}>
            <span className={`status-badge ${badge.cls}`}>{badge.text}</span>
            {c.lastHealthCheckAt && (
              <span style={{ fontSize: '.75rem', color: 'var(--color-text-muted)' }}>
                {new Date(c.lastHealthCheckAt).toLocaleString('tr-TR')}
              </span>
            )}
            {!c.wired && <span className="parameter-card-placeholder-tag">Downstream bağlı değil</span>}
          </span>
        )
      },
    },
  ]

  const newButton = (
    <button type="button" className="btn btn-primary" onClick={() => setPickerOpen(true)} disabled={providers.length === 0}>
      <Plus size={14} /> Yeni Entegrasyon
    </button>
  )

  return (
    <div>
      {embedded ? (
        <div className="card-actions" style={{ justifyContent: 'space-between' }}>
          <p className="form-hint" style={{ margin: 0 }}>{realConfigs.length} yapılandırma.</p>
          {newButton}
        </div>
      ) : (
        <PageHeader
          breadcrumb={['Sistem', 'Kurulum', 'Entegrasyonlar']}
          title="Entegrasyon Merkezi"
          badge={{ icon: Link2, text: `${realConfigs.length} yapılandırma` }}
          actions={<IfPageAction action="CREATE">{newButton}</IfPageAction>}
        />
      )}

      <p className="form-hint" style={{ marginTop: 0, marginBottom: 'var(--space-3)' }}>
        e-Dönüşüm gerçek downstream'e bağlıdır; diğer kategorilerdeki sağlayıcılar yapılandırılabilir ve
        bağlantıları test edilebilir, ancak <strong>downstream iş mantığı (ödeme çekme, hesap hareketi senkronu,
        sipariş aktarımı) henüz bağlı değildir</strong> - bu satırlar "Downstream bağlı değil" etiketiyle işaretlenir.
      </p>

      <DataTable
        rows={realConfigs}
        columns={columns}
        getRowId={(c) => c.id}
        searchPlaceholder="Tanım adı / sağlayıcı ara..."
        storageKey={embedded ? undefined : 'table_integrations_v1'}
        emptyMessage={loaded ? 'Henüz yapılandırılmış entegrasyon yok. "Yeni Entegrasyon" ile ekleyin.' : 'Yükleniyor...'}
        actionsWidth="170px"
        renderRowActions={(c) => {
          const provider = providers.find((p) => p.providerCode === c.providerCode)
          return (
            <>
              {provider?.supportsHealthCheck && (
                <button
                  type="button"
                  className="icon-btn"
                  title={pinging === c.id ? 'Test ediliyor…' : 'Bağlantıyı Test Et'}
                  disabled={pinging === c.id}
                  onClick={() => healthCheck(c)}
                >
                  <Activity size={15} />
                </button>
              )}
              <button
                type="button"
                className="icon-btn icon-btn-edit"
                title="Düzenle"
                onClick={() => provider && setFormState({ provider, config: c })}
              >
                <Pencil size={15} />
              </button>
              <button type="button" className="icon-btn" title="Loglar" onClick={() => setLogsFor(c)}>
                <ScrollText size={15} />
              </button>
              <button type="button" className="icon-btn icon-btn-danger" title="Sil" onClick={() => remove(c)}>
                <Trash2 size={15} />
              </button>
            </>
          )
        }}
      />

      {pickerOpen && (
        <Modal title="Sağlayıcı Seç" onClose={() => setPickerOpen(false)}>
          <div style={{ display: 'grid', gap: 'var(--space-4)' }}>
            {CATEGORIES.map((cat) => {
              const catProviders = providersByCategory.get(cat.code) ?? []
              if (catProviders.length === 0) return null
              return (
                <div key={cat.code}>
                  <div style={{ fontSize: '.75rem', fontWeight: 600, color: 'var(--color-text-muted)', marginBottom: 6 }}>
                    {cat.label.toUpperCase()}
                  </div>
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
                </div>
              )
            })}
          </div>
        </Modal>
      )}

      {formState && (
        <Modal
          title={formState.config ? `${formState.config.name} — Düzenle` : `Yeni: ${formState.provider.displayName}`}
          onClose={() => setFormState(null)}
        >
          <IntegrationForm
            apiBase={apiBase}
            provider={formState.provider}
            config={formState.config}
            revealSecrets={embedded}
            onSaved={() => {
              setFormState(null)
              load()
            }}
          />
        </Modal>
      )}

      {logsFor && <IntegrationLogsDrawer apiBase={apiBase} config={logsFor} onClose={() => setLogsFor(null)} />}
    </div>
  )
}

function IntegrationForm({
  apiBase,
  provider,
  config,
  onSaved,
  revealSecrets,
}: {
  apiBase: string
  provider: IntegrationProvider
  config?: IntegrationConfig
  onSaved: () => void
  /** bkz. kullanıcı direktifi - platform panelinden sırlar DÜZ METİN gösterilir (backend zaten
   * düz metin döner) - şirket tarafında bu prop hiç geçilmez (varsayılan false → maskeli). */
  revealSecrets?: boolean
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
        await apiClient.put(`${apiBase}/${config.id}`, payload)
      } else {
        await apiClient.post(apiBase, payload)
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
              type={f.type === 'password' && !revealSecrets ? 'password' : f.type === 'number' ? 'number' : 'text'}
              autoComplete="off"
              placeholder={f.secret && config && !revealSecrets ? '•••••• (değiştirmek için yeni değer girin)' : f.placeholder ?? ''}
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

function IntegrationLogsDrawer({ apiBase, config, onClose }: { apiBase: string; config: IntegrationConfig; onClose: () => void }) {
  const [data, setData] = useState<IntegrationLogsResponse | null>(null)
  const [selected, setSelected] = useState<number | null>(null)

  useEffect(() => {
    apiClient.get<IntegrationLogsResponse>(`${apiBase}/${config.id}/logs?limit=100`).then((r) => setData(r.data))
  }, [apiBase, config.id])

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
