import { redirect } from 'next/navigation'
import { TotpSetup } from '@/components/Forms'
import { sessionToken } from '@/lib/api'

export const metadata = { title: 'Hesap güvenliği', robots: { index: false } }

export default async function SecurityPage() {
  if (!(await sessionToken())) redirect('/giris')
  return (<><h1>İki adımlı doğrulama</h1><TotpSetup /></>)
}
