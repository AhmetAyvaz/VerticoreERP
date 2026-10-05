import { TokenForm } from '@/components/Forms'

export const metadata = { title: 'Daveti Kabul Et' }

export default async function InvitePage({ searchParams }: { searchParams: Promise<{ token?: string }> }) {
  const token = (await searchParams).token ?? ''
  return <><h1>Hesabınızı Etkinleştirin</h1><p>Parolanızı belirleyerek davetinizi kabul edin.</p><TokenForm path="auth/accept-invite" token={token} label="Hesabı etkinleştir" passwordField /></>
}
