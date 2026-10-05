import { LoginForm } from '@/components/Forms'
import { StoreConfig, storeFetch } from '@/lib/api'

export const metadata = { title: 'Giriş' }

export default async function LoginPage() {
  const c = await storeFetch<StoreConfig>('/config')
  return <><h1>Giriş</h1><LoginForm googleEnabled={Boolean(c.googleClientId)} /></>
}
