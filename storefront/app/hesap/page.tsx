import { redirect } from 'next/navigation'
import { LogoutButton } from '@/components/Forms'
import { StoreApiError, storeFetch } from '@/lib/api'

export const metadata = { title: 'Hesabım' }

type Me = { email: string; fullName?: string; accountType: string; dealerRole?: string; impersonated: boolean; totpSetupRequired?: boolean }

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
      <p><a href="/hesap/guvenlik">İki adımlı doğrulama</a></p>
      <p className="badge">{me.accountType === 'B2B_USER' ? `Bayi kullanıcısı (${me.dealerRole})` : 'Üye'}</p>
      <p><a href="/siparislerim">Siparişlerim</a> · <a href="/hizli-siparis">Hızlı sipariş</a> · <a href="/favoriler">Favorilerim</a>{me.accountType === 'B2B_USER' && <> · <a href="/tekliflerim">Tekliflerim</a> · <a href="/onaylar">Onaylar</a></>}{me.dealerRole === 'ADMIN' && <> · <a href="/hesap/kullanicilar">Kullanıcılar</a></>}{me.dealerRole === 'ADMIN' && <> · <a href="/finans">Finans</a></>}</p>
      <LogoutButton />
    </>
  )
}
