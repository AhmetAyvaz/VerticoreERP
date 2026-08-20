import { useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { SystemParameter } from '../../api/types'

const DATA_TYPES: SystemParameter['dataType'][] = ['BOOLEAN', 'STRING', 'INTEGER', 'DECIMAL', 'ENUM']

function enumOptions(description?: string): string[] | null {
  if (!description) return null
  const idx = description.lastIndexOf(':')
  if (idx === -1) return null
  const tail = description.slice(idx + 1).trim()
  if (!/^[A-Z0-9_]+(,\s*[A-Z0-9_]+)+$/.test(tail)) return null
  return tail.split(',').map((s) => s.trim())
}

/**
 * bkz. docs/ui-patterns.md SS1 (Tek Form Kaynagi). Kurulum ekranlarindaki
 * (SS4) tek kanonik form - `existing` verilmezse yeni (ozel/ek) parametre
 * tanimlar, verilirse yalnizca Deger alanini duzenler (Parametre adi/Tip/
 * Aciklama spesifikasyonda tanimli oldugu icin duzenlemede sabit kalir).
 */
export function SettingsParameterForm({
  module,
  existing,
  onSaved,
}: {
  module: string
  existing?: SystemParameter
  onSaved: () => void
}) {
  const [paramKey, setParamKey] = useState(existing?.paramKey ?? '')
  const [description, setDescription] = useState(existing?.description ?? '')
  const [dataType, setDataType] = useState<SystemParameter['dataType']>(existing?.dataType ?? 'STRING')
  const [value, setValue] = useState(existing?.paramValue ?? '')
  const [error, setError] = useState<string | null>(null)

  const options = dataType === 'ENUM' ? enumOptions(description) : null

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      if (existing) {
        await apiClient.put(`/api/settings/parameters/${existing.paramKey}`, { value })
      } else {
        await apiClient.post(
          '/api/settings/parameters',
          { paramKey, description, dataType, value },
          { params: { module } },
        )
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Parametre kaydedilemedi')
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      {error && <p className="form-error">{error}</p>}
      <label>
        Parametre Adi
        <input value={paramKey} onChange={(e) => setParamKey(e.target.value.toUpperCase())} disabled={!!existing} required />
      </label>
      <label>
        Aciklama
        <input
          value={description}
          onChange={(e) => setDescription(e.target.value)}
          disabled={!!existing}
          placeholder="Enum ise sonuna ': DEGER1, DEGER2' ekleyerek secenek listesi tanimlayabilirsin"
        />
      </label>
      <label>
        Tip
        <select value={dataType} onChange={(e) => setDataType(e.target.value as SystemParameter['dataType'])} disabled={!!existing}>
          {DATA_TYPES.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
      </label>
      <label>
        Deger
        {dataType === 'BOOLEAN' ? (
          <select value={value} onChange={(e) => setValue(e.target.value)}>
            <option value="true">true</option>
            <option value="false">false</option>
          </select>
        ) : options ? (
          <select value={value} onChange={(e) => setValue(e.target.value)}>
            <option value="">Seciniz</option>
            {options.map((o) => (
              <option key={o} value={o}>
                {o}
              </option>
            ))}
          </select>
        ) : (
          <input
            type={dataType === 'INTEGER' || dataType === 'DECIMAL' ? 'number' : 'text'}
            value={value}
            onChange={(e) => setValue(e.target.value)}
          />
        )}
      </label>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary">
          Kaydet
        </button>
      </div>
    </form>
  )
}
