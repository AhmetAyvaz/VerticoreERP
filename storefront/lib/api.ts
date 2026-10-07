import { cookies, headers } from 'next/headers'
import { formatMoney } from './format'

/** bkz. Faz S / S4c - Store API istemcisi (YALNIZ sunucu tarafı). Vitrin, istekteki alan adından çözülür; oturum jetonu httpOnly çerezdedir. */
export const API_URL = process.env.STORE_API_URL ?? 'http://localhost:8080'
export const SESSION_COOKIE = 'vs_session'

export type StoreConfig = {
  name: string
  type: 'B2B' | 'B2C'
  test: boolean
  maintenance: boolean
  loginRequired: boolean
  showPrices: boolean
  vatDisplay: 'INCLUDED' | 'EXCLUDED'
  googleClientId?: string | null
  turnstileSiteKey?: string
  analytics?: { ga4?: string | null; gtm?: string | null; pixel?: string | null }
  theme: { logo?: string | null; primaryColor?: string | null; secondaryColor?: string | null; font?: string | null }
  pages: { type: string; slug: string; title: string; footer: boolean }[]
}

export type Product = {
  slug: string
  name: string
  shortDescription?: string
  sku?: string
  hasImage: boolean
  purchasable: boolean
  price?: number
  currency?: string
  vatIncluded?: boolean
  stock?: 'IN_STOCK' | 'LOW' | 'OUT_OF_STOCK'
  stockQuantity?: string
  minQuantity?: number
  quantityStep?: number
  preorderLeadDays?: number
  description?: string
  attributes?: { name: string; value: string }[]
  variants?: Product[]
  related?: Product[]
  imageCount?: number
  unit?: string
  weightKg?: string
  dimensionsCm?: string
  leadTimeDays?: number
  originCountry?: string
  category?: { name: string; slug: string }
  alsoBought?: Product[]
  reviews?: { count: number; average: number; items: { rating: number; title?: string | null; body: string; author: string; createdAt: string }[] }
}

export type Sitemap = { indexable: boolean; products: string[]; categories: string[]; pages: string[] }
export type Category = { name: string; slug: string; children: Category[] }
export type ProductPage = { items: Product[]; page: number; size: number; total: number; facets: Record<string, Record<string, number>> }

export class StoreApiError extends Error {
  constructor(public status: number, public code: string, message: string) {
    super(message)
  }
}

export async function storeHost(): Promise<string> {
  const h = await headers()
  return process.env.STORE_HOST_OVERRIDE ?? h.get('x-forwarded-host') ?? h.get('host') ?? ''
}

export async function sessionToken(): Promise<string | undefined> {
  return (await cookies()).get(SESSION_COOKIE)?.value
}

/** Store API çağrısı; Host, istemci IP'si ve (varsa) oturum jetonu eklenir. Hata gövdesi {message, errorCode} StoreApiError olur. */
export async function storeFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const h = await headers()
  const token = await sessionToken()
  const res = await fetch(`${API_URL}/api/store${path}`, {
    ...init,
    cache: 'no-store',
    headers: {
      'Content-Type': 'application/json',
      'X-Store-Host': await storeHost(),
      'X-Store-Client-IP': h.get('x-forwarded-for')?.split(',')[0]?.trim() ?? '',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(init.headers as Record<string, string> | undefined),
    },
  })
  if (!res.ok) {
    const body = await res.json().catch(() => ({}))
    throw new StoreApiError(res.status, body.errorCode ?? 'ERROR', body.message ?? 'İşlem başarısız.')
  }
  return (await res.json().catch(() => ({}))) as T
}

export function money(p: Product): string {
  if (p.price == null || p.price <= 0) return 'Fiyat için iletişime geçin'
  return `${formatMoney(p.price, p.currency)}${p.vatIncluded === false ? ' + KDV' : ''}`
}

export function imageUrl(slug: string, index = 0): string {
  return `/gorsel/${encodeURIComponent(slug)}/${index}`
}
