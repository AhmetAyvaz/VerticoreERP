import { Layers, Package, Sliders } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../api/client'
import { FormPageHeader } from '../components/FormPageHeader'
import { FormSectionCard } from '../components/FormSectionCard'
import { useNotification } from '../layout/NotificationContext'
import { errMsg, type Plan } from './PlatformPlansPage'
import { MODULE_LABEL } from './platformLabels'

type ParamRow = { key: string; value: string }

/**
 * Paket oluşturma/düzenleme: uzun sürebilecek bir işlem (modül seçimi + çok sayıda parametre varsayılanı
 * girilebilir) olduğu için tam sayfa formdur (bkz. GÖREV "Tam Sayfa Form Dönüşümü" - liste ekranıyla aynı
 * sayfada duran/modal form yerine `/platform/plans/new` ve `/platform/plans/:code/edit`).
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
      })
      .finally(() => setLoading(false))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [codeParam])

  const toggleModule = (m: string) => setModules((ms) => (ms.includes(m) ? ms.filter((x) => x !== m) : [...ms, m]))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const payload = {
      code: code.trim().toUpperCase(),
      name: name.trim(),
      description: description.trim() || null,
      modules,
      parameters: Object.fromEntries(parameters.filter((p) => p.key.trim()).map((p) => [p.key.trim(), p.value])),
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
            Paket uygulandığında bu değerler şirkete yazılır. Anahtar, ilgili şirket ekranındaki (ör. Stok/Satış Ayarları) sistem parametresi koduyla aynı olmalıdır.
          </p>
          {parameters.map((p, i) => (
            <div key={i} style={{ display: 'flex', gap: '0.5rem', marginBottom: '0.5rem' }}>
              <input
                placeholder="Parametre anahtarı (ör. SALES_INV_DEFAULT_DUE_DAYS)"
                value={p.key}
                onChange={(e) => setParameters(parameters.map((x, j) => (j === i ? { ...x, key: e.target.value } : x)))}
                style={{ flex: 2 }}
              />
              <input
                placeholder="Değer"
                value={p.value}
                onChange={(e) => setParameters(parameters.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))}
                style={{ flex: 1 }}
              />
              <button type="button" className="btn btn-secondary" onClick={() => setParameters(parameters.filter((_, j) => j !== i))}>
                Kaldır
              </button>
            </div>
          ))}
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setParameters([...parameters, { key: '', value: '' }])}>
            + Parametre Ekle
          </button>
        </FormSectionCard>
      </form>
    </div>
  )
}
