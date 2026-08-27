import { useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { SystemParameter } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'

const DATA_TYPES: SystemParameter['dataType'][] = ['BOOLEAN', 'STRING', 'INTEGER', 'DECIMAL', 'ENUM']

/**
 * bkz. "SİSTEM KONTROL PANELİ" master promptu - eski `SettingsParameterForm.tsx`nin YERİNİ
 * alır (o dosya SİLİNDİ) - V55 migration'ın YENİ `display_title`/`enum_options`/`unit_label`
 * alanlarını da toplar (eskiden enum seçenekleri `description`nin sonuna gömülü metinden
 * regex ile PARSE ediliyordu - artık kendi, açık alanı var).
 */
export function ParameterCreateForm({ module, onSaved }: { module: string; onSaved: () => void }) {
  const [paramKey, setParamKey] = useState('')
  const [displayTitle, setDisplayTitle] = useState('')
  const [description, setDescription] = useState('')
  const [dataType, setDataType] = useState<SystemParameter['dataType']>('BOOLEAN')
  const [enumOptions, setEnumOptions] = useState('')
  const [unitLabel, setUnitLabel] = useState('')
  const [value, setValue] = useState('false')
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      await apiClient.post(
        '/api/settings/parameters',
        { paramKey: paramKey.trim().toUpperCase(), displayTitle, description, dataType, enumOptions, unitLabel, value },
        { params: { module } },
      )
      showNotification({ type: 'success', title: 'Parametre Kaydedildi', message: `${displayTitle || paramKey} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Parametre Kaydedilemedi', message: err.response?.data?.message ?? 'Parametre kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className="invoice-form-header" onSubmit={onSubmit} style={{ flexDirection: 'column' }}>
      <label>
        Teknik Anahtar (Parametre Adı) <span style={{ color: 'var(--color-danger)' }}>*</span>
        <input value={paramKey} onChange={(e) => setParamKey(e.target.value.toUpperCase())} placeholder="ORN_YENI_KURAL" required />
      </label>
      <label>
        Kural Başlığı <span style={{ color: 'var(--color-danger)' }}>*</span>
        <input value={displayTitle} onChange={(e) => setDisplayTitle(e.target.value)} placeholder="Örn. Yeni İş Kuralı" required />
      </label>
      <label>
        Açıklama
        <input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Bu kural ne yapar, son kullanıcıya açık Türkçe anlat" />
      </label>
      <label>
        Tip
        <select value={dataType} onChange={(e) => setDataType(e.target.value as SystemParameter['dataType'])}>
          {DATA_TYPES.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
      </label>
      {dataType === 'ENUM' && (
        <label>
          Seçenekler (virgülle ayrılmış)
          <input value={enumOptions} onChange={(e) => setEnumOptions(e.target.value)} placeholder="ALLOW,WARN_AND_ALLOW,BLOCK" />
        </label>
      )}
      {(dataType === 'INTEGER' || dataType === 'DECIMAL') && (
        <label>
          Birim (opsiyonel)
          <input value={unitLabel} onChange={(e) => setUnitLabel(e.target.value)} placeholder="%, Gün, TL" />
        </label>
      )}
      <label>
        Başlangıç Değeri
        {dataType === 'BOOLEAN' ? (
          <select value={value} onChange={(e) => setValue(e.target.value)}>
            <option value="true">true</option>
            <option value="false">false</option>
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
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
