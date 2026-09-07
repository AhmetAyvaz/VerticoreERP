import { useState } from 'react'
import type { SystemParameter } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 3.B "Görsel Parametre Kartı Bileşeni".
 * Sol: başlık + Türkçe açıklama + teknik anahtar rozeti. Sağ: dataType'a göre dinamik input
 * (BOOLEAN->mor toggle, ENUM->dropdown, INTEGER/DECIMAL->sayısal input+birim rozeti,
 * STRING->düz input). Ayrık alanlar (BOOLEAN/ENUM) değişir değişmez, serbest metin/sayı
 * alanları (STRING/INTEGER/DECIMAL) `onBlur`da kaydedilir - her tuş vuruşunda istek
 * atmamak için BİLİNÇLİ bir ayrım (established pattern - bkz. çoğu form alanı bu projede
 * "Kaydet" butonuna kadar bekler, burada ise GÖREV'in "günceldiğinde anında uygulanır"
 * isteğiyle tutarlı kalmak için discrete alanlar ANINDA, serbest metin alanlar odak
 * kaybında kaydedilir).
 */
export function ParameterCard({ param, onSave }: { param: SystemParameter; onSave: (paramKey: string, value: string) => Promise<void> }) {
  const [value, setValue] = useState(param.paramValue)
  const [saving, setSaving] = useState(false)
  const { showNotification } = useNotification()

  const title = param.displayTitle || prettifyKey(param.paramKey)
  const enumOptions = param.enumOptions ? param.enumOptions.split(',').map((o) => o.trim()).filter(Boolean) : []

  const save = async (next: string) => {
    setValue(next)
    setSaving(true)
    try {
      await onSave(param.paramKey, next)
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Parametre Kaydedilemedi', message: err.response?.data?.message ?? 'Kaydedilemedi' })
      setValue(param.paramValue)
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="parameter-card">
      <div className="parameter-card-left">
        <div className="parameter-card-title">
          {title}
          {param.isActiveLogic === false && <span className="parameter-card-placeholder-tag">Henüz Aktif Değil</span>}
        </div>
        {param.description && <div className="parameter-card-description">{param.description}</div>}
        <code className="parameter-card-key">{param.paramKey}</code>
      </div>
      <div className="parameter-card-right">
        {param.dataType === 'BOOLEAN' ? (
          <label className="switch switch-purple">
            <input type="checkbox" checked={value === 'true'} disabled={saving} onChange={(e) => save(e.target.checked ? 'true' : 'false')} />
            <span className="switch-slider" />
          </label>
        ) : param.dataType === 'ENUM' && enumOptions.length > 0 ? (
          <select className="parameter-card-select" value={value} disabled={saving} onChange={(e) => save(e.target.value)}>
            {enumOptions.map((opt) => (
              <option key={opt} value={opt}>
                {opt}
              </option>
            ))}
          </select>
        ) : param.dataType === 'INTEGER' || param.dataType === 'DECIMAL' ? (
          <div className="parameter-card-number-wrap">
            <input
              type="number"
              className="parameter-card-number"
              value={value}
              disabled={saving}
              onChange={(e) => setValue(e.target.value)}
              onBlur={(e) => {
                if (e.target.value !== param.paramValue) save(e.target.value)
              }}
              step={param.dataType === 'DECIMAL' ? '0.01' : '1'}
            />
            {param.unitLabel && <span className="parameter-card-unit">{param.unitLabel}</span>}
          </div>
        ) : param.secretMasked ? (
          <input
            type="password"
            className="parameter-card-text"
            value={value}
            disabled={saving}
            autoComplete="off"
            title="Kayıtlı — değiştirmek için yeni değer girin"
            onFocus={(e) => e.currentTarget.select()}
            onChange={(e) => setValue(e.target.value)}
            onBlur={(e) => {
              if (e.target.value !== param.paramValue) save(e.target.value)
            }}
          />
        ) : (
          <input
            type="text"
            className="parameter-card-text"
            value={value}
            disabled={saving}
            onChange={(e) => setValue(e.target.value)}
            onBlur={(e) => {
              if (e.target.value !== param.paramValue) save(e.target.value)
            }}
          />
        )}
      </div>
    </div>
  )
}

/** bkz. sınıf yorumu - `displayTitle` boşsa (V55 öncesi eklenmiş özel/ek bir parametre için
 * olabilir) paramKey'den okunabilir bir varsayılan başlık türetir: modül öneki atılır,
 * alt çizgiler boşluğa çevrilir, ilk harfler büyütülür. */
function prettifyKey(key: string): string {
  const withoutPrefix = key.replace(/^[A-Z]+_/, '')
  return withoutPrefix
    .split('_')
    .map((w) => w.charAt(0) + w.slice(1).toLowerCase())
    .join(' ')
}
