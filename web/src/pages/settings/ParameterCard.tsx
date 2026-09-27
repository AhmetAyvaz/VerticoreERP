import { parameterEnumLabel } from '../../utils/parameterEnumLabels'
import { useState } from 'react'
import { Info, Layers } from 'lucide-react'
import type { ParameterCatalogEntry } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'
import { ParameterOverridesDrawer } from './ParameterOverridesDrawer'

/**
 * bkz. test.md FP-01 - Kontrol Paneli parametre kartı artık KATALOG güdümlüdür:
 * başlık/açıklama/birim/enum/varsayılan/scope/consumed_by hepsi koddaki katalogtan gelir.
 * Kullanıcı serbest parametre yaratamaz; yalnız katalogdaki bir key'e değer atar.
 *
 * <p>Kaydetme deseni korundu: BOOLEAN/ENUM anında, INTEGER/DECIMAL/STRING odak kaybında.
 * Sırlar (secret) password-input + "kayıtlı" ipucu (SEC-01). Min/max/regex istemci tarafında
 * da ön-kontrol edilir (sunucu yine son sözü söyler).
 */
export function ParameterCard({
  entry,
  showKey,
  onSave,
  onOverridesChanged,
  revealSecrets,
  disableScopeOverrides,
}: {
  entry: ParameterCatalogEntry
  /** Teknik ayar anahtarını (SALES_...) gösterir; yalnızca gelişmiş görünümde. */
  showKey?: boolean
  onSave: (paramKey: string, value: string) => Promise<void>
  onOverridesChanged?: () => void
  /** bkz. kullanıcı direktifi - platform panelinden sırlar DÜZ METİN gösterilir (backend zaten
   * düz metin döner); şirket tarafında bu prop hiç geçilmez (varsayılan false → maskeli password input). */
  revealSecrets?: boolean
  /** Kapsam Bazlı Ayarlar (scope override) sürgüsü platform paneline henüz taşınmadı. */
  disableScopeOverrides?: boolean
}) {
  const effective = entry.currentCompanyValue ?? entry.defaultValue ?? ''
  const [value, setValue] = useState(effective)
  const [saving, setSaving] = useState(false)
  const [localError, setLocalError] = useState<string | null>(null)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const { showNotification } = useNotification()
  const scopeCapable = entry.scopeLevels.some((s) => s !== 'GLOBAL' && s !== 'COMPANY')

  const title = entry.displayTitle || prettifyKey(entry.paramKey)
  const enumOptions = entry.enumOptions ? entry.enumOptions.split(',').map((o) => o.trim()).filter(Boolean) : []
  const customized = entry.currentCompanyValue != null
  const isSecret = entry.secret

  const clientValidate = (v: string): string | null => {
    if (v === '') return null
    if (entry.dataType === 'INTEGER' || entry.dataType === 'DECIMAL') {
      const n = Number(v)
      if (Number.isNaN(n)) return 'Sayısal bir değer girin.'
      if (entry.min != null && n < Number(entry.min)) return `En az ${entry.min} olmalı.`
      if (entry.max != null && n > Number(entry.max)) return `En fazla ${entry.max} olmalı.`
    }
    if (entry.dataType === 'STRING' && entry.regex) {
      try {
        if (!new RegExp(entry.regex).test(v)) return 'Geçerli bir biçimde değil.'
      } catch {
        /* katalog regex bozuksa istemcide atla */
      }
    }
    return null
  }

  const save = async (next: string) => {
    const err = clientValidate(next)
    setLocalError(err)
    if (err) {
      setValue(next)
      return
    }
    setValue(next)
    setSaving(true)
    try {
      await onSave(entry.paramKey, next)
    } catch (e: unknown) {
      const err2 = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Parametre Kaydedilemedi', message: err2.response?.data?.message ?? 'Kaydedilemedi' })
      setValue(effective)
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="parameter-card">
      <div className="parameter-card-left">
        <div className="parameter-card-title">
          {title}
          {entry.known && !entry.bound && <span className="parameter-card-placeholder-tag">Bağlanmamış</span>}
          {!entry.known && <span className="parameter-card-placeholder-tag">Bilinmeyen (eski)</span>}
          {customized && entry.bound && (
            <span className="parameter-card-placeholder-tag" style={{ background: 'var(--color-primary-soft, #eef)', color: 'var(--color-primary, #2563eb)' }}>
              Özelleştirildi
            </span>
          )}
          {entry.consumedBy.length > 0 && (
            <span
              className="parameter-card-info"
              title={'Bu parametreyi kullanan:\n' + entry.consumedBy.join('\n')}
              style={{ display: 'inline-flex', marginLeft: 6, color: 'var(--color-text-muted, #888)', cursor: 'help' }}
            >
              <Info size={13} />
            </span>
          )}
        </div>
        {entry.description && <div className="parameter-card-description">{entry.description}</div>}
        {entry.rules && entry.rules.length > 0 && (
          <ul className="parameter-card-description" style={{ margin: '2px 0 0', paddingLeft: 16, color: 'var(--color-text-muted, #888)' }}>
            {entry.rules.map((r, i) => (
              <li key={i}>
                <Info size={11} style={{ verticalAlign: -1, marginRight: 3 }} />
                {r.message}
              </li>
            ))}
          </ul>
        )}
        {showKey && <code className="parameter-card-key">{entry.paramKey}</code>}
        {localError && <div className="parameter-card-description" style={{ color: 'var(--color-danger, #dc2626)' }}>{localError}</div>}
        {scopeCapable && !disableScopeOverrides && (
          <button
            type="button"
            className="btn btn-link"
            style={{ padding: 0, marginTop: 4, fontSize: '.8rem', display: 'inline-flex', alignItems: 'center', gap: 4 }}
            onClick={() => setDrawerOpen(true)}
          >
            <Layers size={12} /> Kapsam Bazlı Ayarlar
          </button>
        )}
      </div>
      <div className="parameter-card-right">
        {entry.dataType === 'BOOLEAN' ? (
          <label className="switch switch-purple">
            <input type="checkbox" checked={value === 'true'} disabled={saving} onChange={(e) => save(e.target.checked ? 'true' : 'false')} />
            <span className="switch-slider" />
          </label>
        ) : entry.dataType === 'ENUM' && enumOptions.length > 0 ? (
          <select className="parameter-card-select" value={value} disabled={saving} onChange={(e) => save(e.target.value)}>
            {enumOptions.map((opt) => (
              <option key={opt} value={opt}>
                {parameterEnumLabel(opt)}
              </option>
            ))}
          </select>
        ) : entry.dataType === 'INTEGER' || entry.dataType === 'DECIMAL' ? (
          <div className="parameter-card-number-wrap">
            <input
              type="number"
              className="parameter-card-number"
              value={value}
              disabled={saving}
              onChange={(e) => setValue(e.target.value)}
              onBlur={(e) => {
                if (e.target.value !== effective) save(e.target.value)
              }}
              step={entry.dataType === 'DECIMAL' ? '0.01' : '1'}
              min={entry.min ?? undefined}
              max={entry.max ?? undefined}
            />
            {entry.unitLabel && <span className="parameter-card-unit">{entry.unitLabel}</span>}
          </div>
        ) : isSecret ? (
          <input
            type={revealSecrets ? 'text' : 'password'}
            className="parameter-card-text"
            value={value}
            disabled={saving}
            autoComplete="off"
            title={revealSecrets ? 'Platform paneli - gerçek değer görünür' : 'Kayıtlı — değiştirmek için yeni değer girin'}
            onFocus={(e) => !revealSecrets && e.currentTarget.select()}
            onChange={(e) => setValue(e.target.value)}
            onBlur={(e) => {
              if (e.target.value !== effective) save(e.target.value)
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
              if (e.target.value !== effective) save(e.target.value)
            }}
          />
        )}
      </div>
      {drawerOpen && (
        <ParameterOverridesDrawer
          entry={entry}
          onClose={() => setDrawerOpen(false)}
          onChanged={() => onOverridesChanged?.()}
        />
      )}
    </div>
  )
}

function prettifyKey(key: string): string {
  const withoutPrefix = key.replace(/^[A-Z]+_/, '')
  return withoutPrefix
    .split('_')
    .map((w) => w.charAt(0) + w.slice(1).toLowerCase())
    .join(' ')
}
