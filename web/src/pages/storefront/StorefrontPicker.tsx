import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'

export interface StorefrontOption {
  id: number
  code: string
  name: string
  storefrontType: 'B2B' | 'B2C'
  /** Vitrinin açılış adresi (alan adı → https, yoksa geçici IP:port → http); yoksa null. */
  publicUrl?: string | null
}

/** bkz. PROGRESS Faz T / T21 - son seçilen vitrin tarayıcıda hatırlanır (ekranlar arası geçişte aynı vitrin açık gelir). */
const LAST_KEY = 'storefront_picker_last'
const readLast = (): number | null => {
  try { const v = Number(localStorage.getItem(LAST_KEY)); return Number.isFinite(v) && v > 0 ? v : null } catch { return null }
}
const writeLast = (id: number | null) => {
  try { if (id == null) localStorage.removeItem(LAST_KEY); else localStorage.setItem(LAST_KEY, String(id)) } catch { /* depolama kapalıysa hatırlama yok */ }
}

/** bkz. Faz S / S2c - E-Ticaret ekranlarında çalışılan vitrini seçer (tek vitrin varsa otomatik; çoksa son seçilen, yoksa ipucu). */
export function StorefrontPicker({ value, onChange, onOption }: { value: number | null; onChange: (id: number | null) => void; onOption?: (o: StorefrontOption | null) => void }) {
  const [options, setOptions] = useState<StorefrontOption[]>([])
  useEffect(() => {
    apiClient.get<StorefrontOption[]>('/api/storefront/storefronts').then((r) => {
      setOptions(r.data)
      if (value != null) return
      const last = readLast()
      if (last != null && r.data.some((o) => o.id === last)) onChange(last)
      else if (r.data.length === 1) onChange(r.data[0].id)
    })
  }, [])
  useEffect(() => { onOption?.(options.find((o) => o.id === value) ?? null) }, [value, options])
  return (
    <label>
      Vitrin
      <select value={value ?? ''} onChange={(e) => { const id = e.target.value === '' ? null : Number(e.target.value); writeLast(id); onChange(id) }}>
        <option value="">Vitrin seçin…</option>
        {options.map((o) => <option key={o.id} value={o.id}>{o.name} ({o.storefrontType})</option>)}
      </select>
      {value == null && options.length > 1 && <span className="form-hint">Bir vitrin seçin</span>}
    </label>
  )
}
