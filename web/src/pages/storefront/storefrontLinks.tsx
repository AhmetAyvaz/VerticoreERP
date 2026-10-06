import { useEffect, useState } from 'react'
import { ExternalLink } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { StorefrontOption } from './StorefrontPicker'

/** bkz. PROGRESS Faz T / T8 - vitrin adresine ERP'den erişim. Adres sunucuda üretilir (alan adı varsa https, yoksa geçici IP:port); burada yalnız yol eklenir. */
export function storefrontUrl(base: string | null | undefined, path = '/'): string | null {
  return base ? base.replace(/\/+$/, '') + path : null
}

/** Vitrini (ya da vitrindeki bir sayfayı) yeni sekmede açan simge düğmesi; adres tanımsızsa görünmez. */
export function VisitButton({ base, path = '/', title = 'Vitrini aç' }: { base?: string | null; path?: string; title?: string }) {
  const url = storefrontUrl(base, path)
  if (!url) return null
  return <a className="icon-btn" href={url} target="_blank" rel="noreferrer" title={title}><ExternalLink size={16} /></a>
}

/** Şirketin ilk B2B vitrini (bayi giriş/başvuru bağlantısı için). */
export function useB2bStorefront(): StorefrontOption | null {
  const [b2b, setB2b] = useState<StorefrontOption | null>(null)
  useEffect(() => {
    apiClient.get<StorefrontOption[]>('/api/storefront/storefronts').then((r) => setB2b(r.data.find((s) => s.storefrontType === 'B2B') ?? null)).catch(() => undefined)
  }, [])
  return b2b
}
