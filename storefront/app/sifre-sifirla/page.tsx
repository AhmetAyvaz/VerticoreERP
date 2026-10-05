import { TokenForm } from '@/components/Forms'

export const metadata = { title: 'Şifre Sıfırla' }

export default async function ResetPage({ searchParams }: { searchParams: Promise<{ token?: string }> }) {
  const token = (await searchParams).token ?? ''
  return <><h1>Yeni Şifre Belirle</h1><TokenForm path="auth/reset-password" token={token} label="Şifreyi değiştir" passwordField /></>
}
