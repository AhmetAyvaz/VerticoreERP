import { GitBranch, Layers, Package, Search, Sliders } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../api/client'
import { FormPageHeader } from '../components/FormPageHeader'
import { FormSectionCard } from '../components/FormSectionCard'
import { useNotification } from '../layout/NotificationContext'
import { errMsg, type Plan, type WorkflowOverride } from './PlatformPlansPage'
import { MODULE_LABEL } from './platformLabels'

const edgeKey = (e: { documentType: string; fromState: string; toState: string }) => `${e.documentType}|${e.fromState}|${e.toState}`

type ParamRow = { key: string; value: string }
interface CatalogParam { key: string; displayTitle: string; module: string; dataType: string; enumOptions: string | null; defaultValue: string | null }
interface WorkflowCatalogEdge { id: number; fromState: string; toState: string }
interface WorkflowCatalogEntry { documentType: string; label: string; transitions: WorkflowCatalogEdge[] }

/**
 * Paket oluşturma/düzenleme: uzun sürebilecek bir işlem (modül seçimi + çok sayıda parametre varsayılanı
 * girilebilir) olduğu için tam sayfa formdur (bkz. GÖREV "Tam Sayfa Form Dönüşümü" - liste ekranıyla aynı
 * sayfada duran/modal form yerine `/platform/plans/new` ve `/platform/plans/:code/edit`).
 *
 * <p>Varsayılan parametreler artık serbest metinle YAZILMAZ - gerçek Kontrol Paneli kataloğundan (denetim
 * bulgusu: platform yöneticisi anahtarı ezberden yazmak zorundaydı, yazım hatası sessizce hiçbir şey yapmıyordu)
 * arama kutusuyla SEÇİLİR; değer alanı parametrenin veri tipine göre doğru bileşeni (onay kutusu/açılır liste/
 * sayı) gösterir.
 */
export function PlatformPlanFormPage() {
  const { code: codeParam } = useParams()
  const editing = Boolean(codeParam)
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [loading, setLoading] = useState(editing)
  const [saving, setSaving] = useState(false)
  const [code, setCode] = useState('')
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [modules, setModules] = useState<string[]>([])
  const [parameters, setParameters] = useState<ParamRow[]>([])
  const [catalog, setCatalog] = useState<CatalogParam[]>([])
  const [paramSearch, setParamSearch] = useState('')
  // bkz. "Paket + İş Akışı" kullanıcı direktifi - hangi geçiş kenarının bu pakette AÇIK olacağı
  // (yalnızca burada AÇIKÇA kapatılanlar bir "kapat" delta'sı olarak kaydedilir - varsayılan hepsi açık).
  const [workflowCatalog, setWorkflowCatalog] = useState<WorkflowCatalogEntry[]>([])
  const [disabledEdges, setDisabledEdges] = useState<Set<string>>(new Set())

  useEffect(() => {
    apiClient.get<CatalogParam[]>('/api/platform/parameter-catalog').then((r) => setCatalog(r.data))
    apiClient.get<WorkflowCatalogEntry[]>('/api/platform/workflow-catalog').then((r) => setWorkflowCatalog(r.data))
  }, [])
  useEffect(() => {
    if (!codeParam) return
    apiClient
      .get<Plan[]>('/api/platform/plans')
      .then((r) => {
        const p = r.data.find((x) => x.code === codeParam)
        if (!p) {
          showNotification({ type: 'error', title: 'Bulunamadı', message: 'Paket bulunamadı.' })
          navigate('/platform/plans')
          return
        }
        setCode(p.code)
        setName(p.name)
        setDescription(p.description ?? '')
        setModules(p.modules)
        setParameters(Object.entries(p.parameters).map(([key, value]) => ({ key, value })))
        setDisabledEdges(new Set(p.workflowOverrides.filter((o) => !o.active).map(edgeKey)))
      })
      .finally(() => setLoading(false))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [codeParam])

  const toggleModule = (m: string) => setModules((ms) => (ms.includes(m) ? ms.filter((x) => x !== m) : [...ms, m]))
  const toggleEdge = (key: string) =>
    setDisabledEdges((prev) => {
      const next = new Set(prev)
      if (next.has(key)) next.delete(key)
      else next.add(key)
      return next
    })
  const catalogByKey = useMemo(() => new Map(catalog.map((c) => [c.key, c])), [catalog])
  const availableParams = useMemo(() => {
    const used = new Set(parameters.map((p) => p.key))
    const q = paramSearch.trim().toLowerCase()
    return catalog
      .filter((c) => !used.has(c.key))
      .filter((c) => !q || c.displayTitle.toLowerCase().includes(q) || c.key.toLowerCase().includes(q) || c.module.toLowerCase().includes(q))
      .slice(0, 30)
  }, [catalog, parameters, paramSearch])

  const addParam = (c: CatalogParam) => {
    setParameters([...parameters, { key: c.key, value: c.defaultValue ?? '' }])
    setParamSearch('')
  }
  const setParamValue = (key: string, value: string) => setParameters(parameters.map((p) => (p.key === key ? { ...p, value } : p)))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    // bkz. "Paket + İş Akışı" kullanıcı direktifi - yalnızca AÇIKÇA kapatılan kenarlar delta olarak
    // gönderilir; işaretli (varsayılan) kenarlar hiç gönderilmez, Şablon Şirket'ten geldiği hâliyle kalır.
    const workflowOverrides: WorkflowOverride[] = []
    workflowCatalog.forEach((entry) =>
      entry.transitions.forEach((t) => {
        if (disabledEdges.has(edgeKey({ documentType: entry.documentType, fromState: t.fromState, toState: t.toState }))) {
          workflowOverrides.push({ documentType: entry.documentType, fromState: t.fromState, toState: t.toState, active: false })
        }
      }),
    )
    const payload = {
      code: code.trim().toUpperCase(),
      name: name.trim(),
      description: description.trim() || null,
      modules,
      parameters: Object.fromEntries(parameters.filter((p) => p.key.trim()).map((p) => [p.key.trim(), p.value])),
      workflowOverrides,
    }
    setSaving(true)
    try {
      if (editing) {
        await apiClient.put(`/api/platform/plans/${codeParam}`, payload)
      } else {
        await apiClient.post('/api/platform/plans', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${payload.name} paketi kaydedildi.` })
      navigate('/platform/plans')
    } catch (err) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: errMsg(err, 'Paket kaydedilemedi.') })
    } finally {
      setSaving(false)
    }
  }

  if (loading) return <div>Yükleniyor...</div>

  return (
    <div>
      <FormPageHeader backRoute="/platform/plans" title={editing ? `Paketi Düzenle — ${name}` : 'Yeni Paket Oluştur'} formId="plan-form" saving={saving} />
      <form id="plan-form" onSubmit={onSubmit} className="form-page-body">
        <FormSectionCard icon={Package} title="Genel Bilgiler">
          <div className="form-grid-2">
            <label>
              Paket Kodu {editing && <span className="form-hint">(değiştirilemez)</span>}
              <input
                value={code}
                disabled={editing}
                required
                onChange={(e) => setCode(e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, ''))}
                placeholder="ör. KOBI_PLUS"
              />
            </label>
            <label>
              Paket Adı
              <input value={name} required onChange={(e) => setName(e.target.value)} placeholder="ör. KOBİ Plus" />
            </label>
            <label className="form-col-span-2">
              Açıklama
              <input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Ekibe gösterilecek kısa açıklama" />
            </label>
          </div>
        </FormSectionCard>

        <FormSectionCard icon={Layers} title="Modüller">
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(180px, 1fr))', gap: '0.5rem' }}>
            {Object.entries(MODULE_LABEL).map(([key, label]) => (
              <label key={key} className="field-checkbox">
                <input type="checkbox" checked={modules.includes(key)} onChange={() => toggleModule(key)} />
                {label}
              </label>
            ))}
          </div>
        </FormSectionCard>

        <FormSectionCard icon={Sliders} title="Varsayılan Parametreler (isteğe bağlı)">
          <p className="form-hint" style={{ marginTop: 0 }}>
            Paket uygulandığında bu değerler şirkete yazılır (Kontrol Paneli'ndeki gerçek parametre kataloğundan seçilir - şifre/API anahtarı gibi
            sırlar listede yer almaz, hiçbir zaman bir pakete gömülemez).
          </p>

          {parameters.length > 0 && (
            <table className="items-table" style={{ marginBottom: '0.75rem' }}>
              <thead><tr><th>Parametre</th><th>Modül</th><th style={{ width: 220 }}>Varsayılan Değer</th><th /></tr></thead>
              <tbody>
                {parameters.map((p) => {
                  const c = catalogByKey.get(p.key)
                  const enumOpts = c?.enumOptions ? c.enumOptions.split(',').map((s) => s.trim()).filter(Boolean) : []
                  return (
                    <tr key={p.key}>
                      <td>
                        <div>{c?.displayTitle ?? p.key}</div>
                        <code style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)' }}>{p.key}</code>
                      </td>
                      <td>{MODULE_LABEL[c?.module ?? ''] ?? c?.module ?? '—'}</td>
                      <td>
                        {c?.dataType === 'BOOLEAN' ? (
                          <select value={p.value} onChange={(e) => setParamValue(p.key, e.target.value)}>
                            <option value="true">Evet</option>
                            <option value="false">Hayır</option>
                          </select>
                        ) : c?.dataType === 'ENUM' && enumOpts.length > 0 ? (
                          <select value={p.value} onChange={(e) => setParamValue(p.key, e.target.value)}>
                            {enumOpts.map((o) => <option key={o} value={o}>{o}</option>)}
                          </select>
                        ) : c?.dataType === 'INTEGER' || c?.dataType === 'DECIMAL' ? (
                          <input type="number" value={p.value} onChange={(e) => setParamValue(p.key, e.target.value)} />
                        ) : (
                          <input value={p.value} onChange={(e) => setParamValue(p.key, e.target.value)} />
                        )}
                      </td>
                      <td>
                        <button type="button" title="Kaldır" onClick={() => setParameters(parameters.filter((x) => x.key !== p.key))}>
                          ✕
                        </button>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}

          <div style={{ position: 'relative', maxWidth: 420 }}>
            <Search size={14} style={{ position: 'absolute', left: 8, top: 12, color: 'var(--color-text-muted)' }} />
            <input
              value={paramSearch}
              onChange={(e) => setParamSearch(e.target.value)}
              placeholder="Kontrol Panelinden parametre ara ve ekle..."
              style={{ paddingLeft: 28, width: '100%' }}
            />
            {paramSearch && (
              <div className="card" style={{ position: 'absolute', top: '100%', left: 0, right: 0, zIndex: 5, maxHeight: 260, overflowY: 'auto', padding: '0.3rem' }}>
                {availableParams.length === 0 && <div className="form-hint" style={{ padding: '0.4rem' }}>Sonuç yok.</div>}
                {availableParams.map((c) => (
                  <button
                    key={c.key}
                    type="button"
                    className="btn btn-ghost btn-sm"
                    style={{ display: 'block', width: '100%', textAlign: 'left' }}
                    onClick={() => addParam(c)}
                  >
                    {c.displayTitle} <span className="form-hint">({MODULE_LABEL[c.module] ?? c.module})</span>
                  </button>
                ))}
              </div>
            )}
          </div>
        </FormSectionCard>

        <FormSectionCard icon={GitBranch} title="İş Akışı (isteğe bağlı)">
          <p className="form-hint" style={{ marginTop: 0 }}>
            Bu paket uygulandığında hangi durum geçişlerinin açık olacağı - varsayılan olarak Şablon Şirket'teki tüm
            geçişler AÇIKTIR; bu paket için kısıtlamak istediğiniz geçişlerin işaretini kaldırın. Yeni geçiş türü
            burada oluşturulamaz (İş Akışı Yapılandırması ekranından yapılır) - yalnızca var olan geçişler aç/kapa edilir.
          </p>
          {workflowCatalog.map((entry) => (
            <div key={entry.documentType} style={{ marginBottom: '0.75rem' }}>
              <div style={{ fontWeight: 600, marginBottom: '0.3rem' }}>{entry.label}</div>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(220px, 1fr))', gap: '0.4rem' }}>
                {entry.transitions.map((t) => {
                  const key = edgeKey({ documentType: entry.documentType, fromState: t.fromState, toState: t.toState })
                  return (
                    <label key={key} className="field-checkbox">
                      <input type="checkbox" checked={!disabledEdges.has(key)} onChange={() => toggleEdge(key)} />
                      {t.fromState} → {t.toState}
                    </label>
                  )
                })}
              </div>
            </div>
          ))}
        </FormSectionCard>
      </form>
    </div>
  )
}
