import { ApplicationForm } from '@/components/Forms'

export const metadata = { title: 'Bayi Başvurusu' }

export default function ApplicationPage() {
  return <><h1>Bayi Başvurusu</h1><p>Başvurunuz kurum tarafından değerlendirilir; onaylandığında yetkili e-posta adresinize davet gönderilir.</p><ApplicationForm /></>
}
