import { redirect } from 'next/navigation'
import { QuickOrderForm } from '@/components/Forms'
import { sessionToken } from '@/lib/api'

export const metadata = { title: 'Hızlı sipariş', robots: { index: false } }

export default async function QuickOrderPage() {
  if (!(await sessionToken())) redirect('/giris')
  return (<><h1>Hızlı sipariş</h1><QuickOrderForm /></>)
}
