import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'E-posta Doğrulama' }

export default async function VerifyPage({ searchParams }: { searchParams: Promise<{ token?: string }> }) {
  const token = (await searchParams).token ?? ''
  let message = 'E-posta adresiniz doğrulandı. Giriş yapabilirsiniz.'
  let ok = true
  try {
    await storeFetch('/auth/verify-email', { method: 'POST', body: JSON.stringify({ token }) })
  } catch (e) {
    ok = false
    message = e instanceof StoreApiError ? e.message : 'Doğrulama yapılamadı.'
  }
  return <><h1>E-posta Doğrulama</h1><p className={ok ? 'ok' : 'error'}>{message}</p>{ok && <a href="/giris">Giriş yap</a>}</>
}
