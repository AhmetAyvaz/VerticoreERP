import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { SystemParameter } from '../../api/types'

/**
 * bkz. serp-spec.md SS4 (Modul Kurulum Ekranlari - Genel Kural) ve SS15
 * ek gorev 16. Tum 6 Kurulum ekrani (Satis/Satin Alma/Stok/Finans/
 * Muhasebe/Sistem) ayni parametre semasini (system_parameters) module
 * bazli okuyup yazdigi icin tek bir genel bilesen kullanilir.
 */
export function SettingsPage({ module, title }: { module: string; title: string }) {
  const [params, setParams] = useState<SystemParameter[]>([])
  const [drafts, setDrafts] = useState<Record<string, string>>({})
  const [savedKey, setSavedKey] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = () => {
    apiClient.get<SystemParameter[]>('/api/settings/parameters', { params: { module } }).then((res) => {
      setParams(res.data)
      setDrafts(Object.fromEntries(res.data.map((p) => [p.paramKey, p.paramValue])))
    })
  }

  useEffect(load, [module])

  const enumOptions = (description?: string): string[] | null => {
    if (!description) return null
    const idx = description.lastIndexOf(':')
    if (idx === -1) return null
    const tail = description.slice(idx + 1).trim()
    if (!/^[A-Z0-9_]+(,\s*[A-Z0-9_]+)+$/.test(tail)) return null
    return tail.split(',').map((s) => s.trim())
  }

  const flash = (key: string) => {
    setSavedKey(key)
    setTimeout(() => setSavedKey((k) => (k === key ? null : k)), 1200)
  }

  const saveImmediate = async (key: string, value: string) => {
    setError(null)
    setDrafts((d) => ({ ...d, [key]: value }))
    try {
      await apiClient.put(`/api/settings/parameters/${key}`, { value })
      flash(key)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Parametre guncellenemedi')
    }
  }

  const saveDraft = async (key: string) => {
    setError(null)
    try {
      await apiClient.put(`/api/settings/parameters/${key}`, { value: drafts[key] ?? '' })
      flash(key)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Parametre guncellenemedi')
    }
  }

  return (
    <div>
      <h2>{title}</h2>
      {error && <p className="form-error">{error}</p>}
      <table>
        <thead>
          <tr>
            <th>Parametre</th>
            <th>Aciklama</th>
            <th>Deger</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {params.map((p) => {
            const options = p.dataType === 'ENUM' ? enumOptions(p.description) : null
            const passive = p.isActiveLogic === false
            return (
              <tr key={p.paramKey} style={passive ? { opacity: 0.55 } : undefined}>
                <td>
                  <code>{p.paramKey}</code>
                </td>
                <td>
                  {p.description}
                  {passive && ' (placeholder - is mantigina henuz baglanmadi)'}
                </td>
                <td>
                  {p.dataType === 'BOOLEAN' ? (
                    <input
                      type="checkbox"
                      checked={drafts[p.paramKey] === 'true'}
                      disabled={passive}
                      onChange={(e) => saveImmediate(p.paramKey, String(e.target.checked))}
                    />
                  ) : options ? (
                    <select
                      value={drafts[p.paramKey] ?? ''}
                      disabled={passive}
                      onChange={(e) => saveImmediate(p.paramKey, e.target.value)}
                    >
                      {options.map((o) => (
                        <option key={o} value={o}>
                          {o}
                        </option>
                      ))}
                    </select>
                  ) : (
                    <input
                      type={p.dataType === 'INTEGER' || p.dataType === 'DECIMAL' ? 'number' : 'text'}
                      disabled={passive}
                      value={drafts[p.paramKey] ?? ''}
                      onChange={(e) => setDrafts((d) => ({ ...d, [p.paramKey]: e.target.value }))}
                    />
                  )}
                </td>
                <td>
                  {(p.dataType === 'STRING' || p.dataType === 'INTEGER' || p.dataType === 'DECIMAL') && !passive && (
                    <button onClick={() => saveDraft(p.paramKey)}>Kaydet</button>
                  )}
                  {savedKey === p.paramKey && <span className="saved-hint">Kaydedildi</span>}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
