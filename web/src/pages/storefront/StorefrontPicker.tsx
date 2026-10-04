import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'

export interface StorefrontOption {
  id: number
  code: string
  name: string
  storefrontType: 'B2B' | 'B2C'
}

/** bkz. Faz S / S2c - E-Ticaret ekranlarında çalışılan vitrini seçer (tek vitrin varsa otomatik seçilir). */
export function StorefrontPicker({ value, onChange }: { value: number | null; onChange: (id: number | null) => void }) {
  const [options, setOptions] = useState<StorefrontOption[]>([])
  useEffect(() => {
    apiClient.get<StorefrontOption[]>('/api/storefront/storefronts').then((r) => {
      setOptions(r.data)
      if (value == null && r.data.length === 1) onChange(r.data[0].id)
    })
  }, [])
  return (
    <label>
      Vitrin
      <select value={value ?? ''} onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}>
        <option value="">Vitrin seçin…</option>
        {options.map((o) => <option key={o.id} value={o.id}>{o.name} ({o.storefrontType})</option>)}
      </select>
    </label>
  )
}
