import { redirect } from 'next/navigation'
import { ConsentSettings, LogoutButton } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Hesabım' }

type Me = { email: string; fullName?: string; accountType: string; dealerRole?: string; impersonated: boolean; totpSetupRequired?: boolean; consents?: { consentType: string; channel: string | null; granted: boolean }[] }

export default async function AccountPage() {
  let me: Me
  try {
    me = await storeFetch<Me>('/account/me')
  } catch (e) {
    if (e instanceof StoreApiError && e.status === 401) redirect('/giris')
    throw e
  }
  return (
    <>
      <h1>Hesabım</h1>
      {me.impersonated && <p className="badge">Bu oturum bir plasiyer tarafından sizin adınıza açılmıştır.</p>}
      <p>{me.fullName} · {me.email}</p>
      {me.totpSetupRequired && <p className="error" role="alert">Firmanız iki adımlı doğrulamayı zorunlu kıldı. <a href="/hesap/guvenlik">Şimdi kurun</a>; kurulana kadar diğer işlemler kapalıdır.</p>}
      {me.accountType === 'B2B_USER' && <p className="badge">Bayi kullanıcısı ({me.dealerRole})</p>}
      <div className="actions">
        <a className="btn secondary" href="/siparislerim">Siparişlerim</a>
        <a className="btn secondary" href="/favoriler">Favorilerim</a>
        {me.accountType === 'B2B_USER' && <>
          <a className="btn secondary" href="/hizli-siparis">Hızlı sipariş</a>
          <a className="btn secondary" href="/tekliflerim">Tekliflerim</a>
          <a className="btn secondary" href="/onaylar">Onaylar</a>
        </>}
        {me.dealerRole === 'ADMIN' && <>
          <a className="btn secondary" href="/hesap/kullanicilar">Kullanıcılar</a>
          <a className="btn secondary" href="/finans">Finans</a>
        </>}
        <a className="btn secondary" href="/hesap/guvenlik">İki adımlı doğrulama</a>
      </div>
      <ConsentSettings initial={Object.fromEntries((me.consents ?? []).filter((c) => c.consentType === 'COMMERCIAL_MESSAGE' && c.channel).map((c) => [c.channel, c.granted]))} />
      <LogoutButton />
    </>
  )
}
