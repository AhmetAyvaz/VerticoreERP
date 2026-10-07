'use client'

import Script from 'next/script'
import { useEffect, useState } from 'react'
import { formatMoney } from '@/lib/format'

/** bkz. Faz S / S4c - kimlik formları. Hepsi aynı kaynaktaki /api/... geçidine POST eder; jeton çerezde (httpOnly) kalır, burada görünmez. */
async function post(path: string, body: unknown): Promise<{ ok: boolean; data: Record<string, unknown> }> {
  const res = await fetch(`/api/${path}`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
  return { ok: res.ok, data: await res.json().catch(() => ({})) }
}

function useForm(path: string, onOk?: (data: Record<string, unknown>) => void) {
  const [error, setError] = useState<string | null>(null)
  const [info, setInfo] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [code, setCode] = useState<string | null>(null)
  async function submit(body: unknown, okMessage?: string) {
    setBusy(true); setError(null); setInfo(null)
    const r = await post(path, body)
    setBusy(false)
    if (!r.ok) {
      setCode(String(r.data.errorCode ?? ''))
      setError(String(r.data.message ?? 'İşlem başarısız.'))
      return false
    }
    setCode(null)
    if (okMessage) setInfo(okMessage)
    onOk?.(r.data)
    return true
  }
  return { error, info, busy, code, submit, fail: (m: string) => setError(m) }
}

const val = (fd: FormData, k: string) => String(fd.get(k) ?? '')

/** bkz. Faz S / S11 - Turnstile bot koruması: site anahtarı yoksa (koruma kapalı) hiçbir şey çizilmez; widget formun içine `cf-turnstile-response` alanını kendisi ekler. */
function TurnstileField() {
  const [key, setKey] = useState('')
  useEffect(() => { setKey(document.getElementById('ts-config')?.getAttribute('data-key') ?? '') }, [])
  if (!/^[0-9A-Za-z_-]{10,60}$/.test(key)) return null
  return (
    <>
      <Script src="https://challenges.cloudflare.com/turnstile/v0/api.js" strategy="afterInteractive" />
      <div className="cf-turnstile" data-sitekey={key} />
    </>
  )
}

export function LoginForm({ googleEnabled }: { googleEnabled: boolean }) {
  const f = useForm('auth/login', () => { window.location.href = '/' })
  const [totp, setTotp] = useState(false)
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      await f.submit({ email: val(fd, 'email'), password: val(fd, 'password'), totpCode: val(fd, 'totpCode'), captcha: val(fd, 'cf-turnstile-response') })
    }}>
      <label>E-posta<input name="email" type="email" required autoComplete="username" /></label>
      <label>Parola<input name="password" type="password" required autoComplete="current-password" /></label>
      {(totp || f.code === 'TOTP_REQUIRED') && <label>Doğrulama kodu<input name="totpCode" inputMode="numeric" pattern="\d{6}" maxLength={6} autoFocus /></label>}
      {f.error && <p className="error" role="alert">{f.code === 'TOTP_REQUIRED' ? 'İki adımlı doğrulama kodunu girin.' : f.error}</p>}
      <TurnstileField />
      <button type="submit" disabled={f.busy} onClick={() => setTotp(false)}>Giriş yap</button>
      <a href="/sifre-unuttum">Şifremi unuttum</a>
      {googleEnabled && <p className="badge">Google ile giriş yakında bu sayfada.</p>}
    </form>
  )
}

export function RegisterForm() {
  const f = useForm('auth/register')
  const [devToken, setDevToken] = useState<string | null>(null)
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      const r = await post('auth/register', {
        email: val(fd, 'email'), password: val(fd, 'password'), fullName: val(fd, 'fullName'), phone: val(fd, 'phone'),
        membershipTerms: fd.get('membershipTerms') === 'on', kvkkNotice: fd.get('kvkkNotice') === 'on',
        commercialEmail: fd.get('commercialEmail') === 'on', commercialSms: fd.get('commercialSms') === 'on', commercialCall: fd.get('commercialCall') === 'on', captcha: val(fd, 'cf-turnstile-response'),
      })
      if (r.ok) setDevToken((r.data.devVerificationToken as string) ?? '')
      else f.fail(String(r.data.message ?? 'İşlem başarısız.'))
    }}>
      {devToken === null ? (
        <>
          <label>Ad Soyad<input name="fullName" required autoComplete="name" /></label>
          <label>E-posta<input name="email" type="email" required autoComplete="email" /></label>
          <label>Parola (en az 8 karakter)<input name="password" type="password" minLength={8} required autoComplete="new-password" /></label>
          <label>Cep telefonu (isteğe bağlı)<input name="phone" type="tel" autoComplete="tel" /></label>
          <label className="check"><input type="checkbox" name="membershipTerms" required /><span><a href="/sayfa/kullanim-kosullari" target="_blank">Üyelik koşullarını</a> okudum, kabul ediyorum.</span></label>
          <label className="check"><input type="checkbox" name="kvkkNotice" required /><span><a href="/sayfa/gizlilik-ve-kvkk" target="_blank">KVKK aydınlatma metnini</a> okudum.</span></label>
          <p className="badge">Ticari elektronik ileti izinleri isteğe bağlıdır; üyeliğin koşulu değildir.</p>
          <label className="check"><input type="checkbox" name="commercialEmail" /><span>Kampanya ve duyuruları e-posta ile almak istiyorum.</span></label>
          <label className="check"><input type="checkbox" name="commercialSms" /><span>Kampanya ve duyuruları SMS ile almak istiyorum.</span></label>
          <label className="check"><input type="checkbox" name="commercialCall" /><span>Kampanya ve duyuruları telefonla aranarak almak istiyorum.</span></label>
          {f.error && <p className="error" role="alert">{f.error}</p>}
          <TurnstileField />
          <button type="submit">Üye ol</button>
        </>
      ) : (
        <>
          <p className="ok">Üyeliğiniz oluşturuldu. E-posta adresinize doğrulama bağlantısı gönderilecektir.</p>
          {devToken && <p className="badge">TEST MODU: <a href={`/dogrula?token=${encodeURIComponent(devToken)}`}>doğrulama bağlantısı</a></p>}
        </>
      )}
    </form>
  )
}

export function TokenForm({ path, token, label, passwordField }: { path: string; token: string; label: string; passwordField: boolean }) {
  const f = useForm(path)
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      await f.submit({ token, password: val(fd, 'password') }, 'Tamamlandı. Giriş yapabilirsiniz.')
    }}>
      {passwordField && <label>Yeni parola (en az 8 karakter)<input name="password" type="password" minLength={8} required autoComplete="new-password" /></label>}
      {f.error && <p className="error" role="alert">{f.error}</p>}
      {f.info && <p className="ok">{f.info} <a href="/giris">Giriş</a></p>}
      <button type="submit" disabled={f.busy}>{label}</button>
    </form>
  )
}

export function ForgotForm() {
  const f = useForm('auth/forgot-password')
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      await f.submit({ email: val(fd, 'email'), captcha: val(fd, 'cf-turnstile-response') }, 'Bu e-posta ile kayıtlı bir hesap varsa şifre sıfırlama bağlantısı gönderildi.')
    }}>
      <label>E-posta<input name="email" type="email" required /></label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      {f.info && <p className="ok">{f.info}</p>}
      <TurnstileField />
      <button type="submit" disabled={f.busy}>Bağlantı gönder</button>
    </form>
  )
}

export function ApplicationForm() {
  const f = useForm('applications')
  return (
    <form className="form" style={{ maxWidth: 560 }} onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      await f.submit({
        companyName: val(fd, 'companyName'), taxNumber: val(fd, 'taxNumber'), taxOffice: val(fd, 'taxOffice'), address: val(fd, 'address'), city: val(fd, 'city'),
        district: val(fd, 'district'), phone: val(fd, 'phone'), contactName: val(fd, 'contactName'), contactEmail: val(fd, 'contactEmail'),
        contactPhone: val(fd, 'contactPhone'), bankReference: val(fd, 'bankReference'), tradeReference: val(fd, 'tradeReference'),
        kvkkNotice: fd.get('kvkkNotice') === 'on',
      }, 'Başvurunuz alındı. Değerlendirildikten sonra yetkili e-posta adresinize davet gönderilecektir.')
    }}>
      <label>Unvan<input name="companyName" required /></label>
      <label>Vergi No / TCKN<input name="taxNumber" required pattern="\d{10,11}" inputMode="numeric" /></label>
      <label>Vergi Dairesi<input name="taxOffice" /></label>
      <label>Adres<input name="address" /></label>
      <label>İl<input name="city" /></label>
      <label>İlçe<input name="district" /></label>
      <label>Firma Telefonu<input name="phone" type="tel" /></label>
      <label>Yetkili Ad Soyad<input name="contactName" required /></label>
      <label>Yetkili E-posta<input name="contactEmail" type="email" required /></label>
      <label>Yetkili Telefon<input name="contactPhone" type="tel" /></label>
      <label>Banka referansı<textarea name="bankReference" rows={2} /></label>
      <label>Ticari referans<textarea name="tradeReference" rows={2} /></label>
      <label className="check"><input type="checkbox" name="kvkkNotice" required /><span><a href="/sayfa/gizlilik-ve-kvkk" target="_blank">KVKK aydınlatma metnini</a> okudum.</span></label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      {f.info && <p className="ok">{f.info}</p>}
      <button type="submit" disabled={f.busy}>Başvur</button>
    </form>
  )
}

export function LogoutButton() {
  return <button className="secondary" onClick={async () => { await post('auth/logout', {}); window.location.href = '/' }}>Çıkış yap</button>
}

/** bkz. Faz S / S5a - sepet satırı işlemleri ve "Sepete ekle". Tutarlar sunucuda hesaplanır; burada yalnız ürün + miktar gönderilir. */
export function AddToCartButton({ slug, step = 1, min = 1 }: { slug: string; step?: number; min?: number }) {
  const f = useForm('cart/add', () => { window.location.href = '/sepet' })
  return (
    <>
      <button type="button" disabled={f.busy} onClick={() => f.submit({ slug, quantity: Math.max(step, min) })}>Sepete ekle</button>
      {f.error && <p className="error" role="alert">{f.error}</p>}
    </>
  )
}

export function CartLineControls({ slug, quantity, step = 1 }: { slug: string; quantity: number; step?: number }) {
  const upd = useForm('cart/update', () => window.location.reload())
  const rem = useForm('cart/remove', () => window.location.reload())
  return (
    <span>
      <input type="number" aria-label="Miktar" defaultValue={quantity} min={0} step={step} style={{ width: 80 }}
        onBlur={(e) => Number(e.target.value) !== quantity && upd.submit({ slug, quantity: Number(e.target.value) })} />
      <button type="button" disabled={rem.busy} onClick={() => rem.submit({ slug })}>Sil</button>
      {(upd.error || rem.error) && <span className="error" role="alert"> {upd.error ?? rem.error}</span>}
    </span>
  )
}

/** bkz. PROGRESS Faz T / T6a - bayi çek/senet bildirimi: birden çok evrak, her biri için ön + arka fotoğraf (yüklenince kimlik alınır). */
type ChequeRow = { type: string; number: string; bankName: string; branchName: string; accountNo: string; drawerName: string; drawerTaxNo: string; issueDate: string; issuePlace: string;
  guarantorName: string; dueDate: string; amount: string; frontId?: number; backId?: number }
const emptyCheque = (): ChequeRow => ({ type: 'CEK', number: '', bankName: '', branchName: '', accountNo: '', drawerName: '', drawerTaxNo: '', issueDate: '', issuePlace: '', guarantorName: '', dueDate: '', amount: '' })

function ChequeFields({ rows, setRows, orderTotal }: { rows: ChequeRow[]; setRows: (r: ChequeRow[]) => void; orderTotal: number | null }) {
  const [uploadError, setUploadError] = useState<string | null>(null)
  const set = (i: number, patch: Partial<ChequeRow>) => setRows(rows.map((r, k) => (k === i ? { ...r, ...patch } : r)))
  async function upload(i: number, side: 'FRONT' | 'BACK', file: File | undefined) {
    if (!file) return
    setUploadError(null)
    const fd = new FormData()
    fd.append('side', side)
    fd.append('file', file)
    const res = await fetch('/api/cheque-image', { method: 'POST', body: fd })
    const data = await res.json().catch(() => ({}))
    if (!res.ok) { setUploadError(String(data.message ?? 'Fotoğraf yüklenemedi.')); return }
    set(i, side === 'FRONT' ? { frontId: Number(data.id) } : { backId: Number(data.id) })
  }
  const sum = rows.reduce((a, r) => a + (Number(r.amount.replace(',', '.')) || 0), 0)
  return (
    <>
      {rows.map((r, i) => (
        <fieldset key={i}>
          <legend>{i + 1}. evrak</legend>
          <label>Tür<select value={r.type} onChange={(e) => set(i, { type: e.target.value })}><option value="CEK">Çek</option><option value="SENET">Senet</option></select></label>
          <label>Çek/senet no<input required maxLength={50} value={r.number} onChange={(e) => set(i, { number: e.target.value })} /></label>
          <label>Banka{r.type === 'CEK' ? '' : ' (varsa)'}<input required={r.type === 'CEK'} maxLength={100} value={r.bankName} onChange={(e) => set(i, { bankName: e.target.value })} /></label>
          <label>Şube<input maxLength={100} value={r.branchName} onChange={(e) => set(i, { branchName: e.target.value })} /></label>
          <label>Hesap no<input maxLength={40} value={r.accountNo} onChange={(e) => set(i, { accountNo: e.target.value })} /></label>
          <label>Keşideci / borçlu unvanı<input required maxLength={200} value={r.drawerName} onChange={(e) => set(i, { drawerName: e.target.value })} /></label>
          <label>Keşideci VKN/TCKN<input maxLength={20} value={r.drawerTaxNo} onChange={(e) => set(i, { drawerTaxNo: e.target.value })} /></label>
          <label>Keşide tarihi<input type="date" value={r.issueDate} onChange={(e) => set(i, { issueDate: e.target.value })} /></label>
          <label>Keşide yeri<input maxLength={100} value={r.issuePlace} onChange={(e) => set(i, { issuePlace: e.target.value })} /></label>
          {r.type === 'SENET' && <label>Kefil (varsa)<input maxLength={200} value={r.guarantorName} onChange={(e) => set(i, { guarantorName: e.target.value })} /></label>}
          <label>Vade tarihi<input type="date" required value={r.dueDate} onChange={(e) => set(i, { dueDate: e.target.value })} /></label>
          <label>Tutar<input inputMode="decimal" required value={r.amount} onChange={(e) => set(i, { amount: e.target.value })} /></label>
          <label>Ön yüz fotoğrafı {r.frontId ? '✓ yüklendi' : ''}<input type="file" accept="image/jpeg,image/png,image/webp" onChange={(e) => upload(i, 'FRONT', e.target.files?.[0])} /></label>
          <label>Arka yüz fotoğrafı {r.backId ? '✓ yüklendi' : ''}<input type="file" accept="image/jpeg,image/png,image/webp" onChange={(e) => upload(i, 'BACK', e.target.files?.[0])} /></label>
          {rows.length > 1 && <button type="button" onClick={() => setRows(rows.filter((_, k) => k !== i))}>Bu evrakı kaldır</button>}
        </fieldset>
      ))}
      {rows.length < 10 && <button type="button" onClick={() => setRows([...rows, emptyCheque()])}>+ Evrak ekle</button>}
      {uploadError && <p className="error" role="alert">{uploadError}</p>}
      <p><small>Çek/senet tutarları toplamı sipariş tutarına eşit olmalıdır{orderTotal != null ? ` (${orderTotal.toLocaleString('tr-TR', { minimumFractionDigits: 2 })})` : ''}; girilen toplam: {sum.toLocaleString('tr-TR', { minimumFractionDigits: 2 })}.
        Evraklar finans ekibimizce fotoğraflarla kontrol edilir; onaylanınca siparişiniz oluşur, sevkiyat evrakların fiziksel tesliminden sonra yapılır.</small></p>
    </>
  )
}

/** bkz. Faz S / S5b - ödeme adımı. Tutar gönderilmez; sunucu güncel sepeti fiyatlar. İşlem anahtarı aynı istek tekrarında çift sipariş oluşmasını önler. */
export type SavedAddress = { id: number; title: string; fullName: string; city: string; district: string; addressLine: string }

export function CheckoutForm({ addresses, methods }: { addresses: SavedAddress[]; methods: { value: string; label: string }[] }) {
  const [key] = useState(() => crypto.randomUUID())
  const [delivery, setDelivery] = useState('SHIPMENT')
  const [awaitingApproval, setAwaitingApproval] = useState(false)
  const addr = useForm('addresses')
  // alındı onayı + havale bilgileri sipariş sayfasında; yalnız bayi onayı bekleyen sipariş burada kalır
  const f = useForm('checkout', (d) => {
    if (String(d.status) === 'APPROVAL_REQUIRED') setAwaitingApproval(true)
    else window.location.href = `/siparislerim/${encodeURIComponent(String(d.orderNo))}`
  })
  const card = useForm('checkout/card', (d) => { window.location.href = String(d.paymentPageUrl) })
  const [method, setMethod] = useState(methods[0]?.value ?? '')
  const [addressId, setAddressId] = useState<number | null>(addresses[0]?.id ?? null)
  const [cheques, setCheques] = useState<ChequeRow[]>([emptyCheque()])
  const [totals, setTotals] = useState<{ shippingFee: number; total: number } | null>(null)
  // kargo ücreti sunucuda hesaplanır; seçim değişince yeniden sorulur
  useEffect(() => {
    if (delivery === 'SHIPMENT' && !addressId) { setTotals(null); return }
    post('checkout/quote', { deliveryMethod: delivery, addressId: delivery === 'SHIPMENT' ? addressId : null, paymentMethod: method })
      .then((r) => setTotals(r.ok ? (r.data as { shippingFee: number; total: number }) : null))
  }, [delivery, addressId, method])
  if (awaitingApproval) {
    return <p role="status">Siparişiniz limitinizi aştığı için bayi yöneticinizin onayına gönderildi. Durumu <a href="/onaylar">Onaylar</a> sayfasından izleyebilirsiniz.</p>
  }
  const addressForm = delivery === 'SHIPMENT' && (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      await addr.submit({ title: val(fd, 'title'), fullName: val(fd, 'fullName'), phone: val(fd, 'phone'), city: val(fd, 'city'), district: val(fd, 'district'), neighborhood: val(fd, 'neighborhood'), addressLine: val(fd, 'addressLine'), postalCode: val(fd, 'postalCode') })
      window.location.reload()
    }}>
      <label>Başlık<input name="title" required /></label>
      <label>Ad soyad<input name="fullName" required /></label>
      <label>Telefon (kargo firması alıcıya ulaşmak için ister)<input name="phone" type="tel" required /></label>
      <label>İl<input name="city" required /></label>
      <label>İlçe<input name="district" required /></label>
      <label>Mahalle<input name="neighborhood" /></label>
      <label>Açık adres<input name="addressLine" required /></label>
      <label>Posta kodu<input name="postalCode" /></label>
      {addr.error && <p className="error" role="alert">{addr.error}</p>}
      <button type="submit" disabled={addr.busy}>Adresi kaydet</button>
    </form>
  )
  return (
    <>
      {/* kargo için kayıtlı adres yoksa önce adres alınır; varsa yeni adres formu açılır bölümde kalır */}
      {delivery === 'SHIPMENT' && addresses.length === 0 && (
        <>
          <h2>Teslimat adresi</h2>
          <p>Kargo ile teslimat için önce bir adres ekleyin ya da "Mağazadan teslim"i seçin.</p>
          {addressForm}
          <button type="button" className="secondary" onClick={() => setDelivery('PICKUP')}>Mağazadan teslim alacağım</button>
        </>
      )}
      {(delivery !== 'SHIPMENT' || addresses.length > 0) && <form className="form" onSubmit={async (e) => {
        e.preventDefault()
        const fd = new FormData(e.currentTarget)
        const addressId = delivery === 'SHIPMENT' ? Number(val(fd, 'addressId')) || null : null
        if (method === 'CREDIT_CARD') await card.submit({ idempotencyKey: key, deliveryMethod: delivery, addressId, identityNumber: val(fd, 'identityNumber') })
        else await f.submit({ idempotencyKey: key, deliveryMethod: delivery, addressId, paymentMethod: method, cheques: method === 'CHEQUE_NOTE' ? cheques.map((c) => ({ type: c.type, number: c.number, bankName: c.bankName, branchName: c.branchName, accountNo: c.accountNo, drawerName: c.drawerName, drawerTaxNo: c.drawerTaxNo,
          issueDate: c.issueDate || null, issuePlace: c.issuePlace, guarantorName: c.guarantorName, dueDate: c.dueDate, amount: Number(c.amount.replace(',', '.')) || 0, imageIds: [c.frontId, c.backId].filter((x): x is number => !!x) })) : null })
      }}>
        <fieldset>
          <legend>Teslimat</legend>
          <label><input type="radio" name="d" checked={delivery === 'SHIPMENT'} onChange={() => setDelivery('SHIPMENT')} /> Kargo</label>
          <label><input type="radio" name="d" checked={delivery === 'PICKUP'} onChange={() => setDelivery('PICKUP')} /> Mağazadan teslim</label>
          {delivery === 'SHIPMENT' && (
            <label>Adres
              <select name="addressId" required value={addressId ?? ''} onChange={(e) => setAddressId(Number(e.target.value))}>
                {addresses.map((a) => <option key={a.id} value={a.id}>{a.title} — {a.addressLine}, {a.district}/{a.city}</option>)}
              </select>
            </label>
          )}
        </fieldset>
        <fieldset>
          <legend>Ödeme</legend>
          {methods.map((m) => <label key={m.value}><input type="radio" name="paymentMethod" value={m.value} checked={method === m.value} onChange={() => setMethod(m.value)} /> {m.label}</label>)}
          {method === 'CHEQUE_NOTE' && (
            <ChequeFields rows={cheques} setRows={setCheques} orderTotal={totals?.total ?? null} />
          )}
          {method === 'CREDIT_CARD' && (
            <label>T.C. kimlik no (kartlı ödemede yasal olarak istenir; yalnızca ödeme kuruluşuna iletilir, saklanmaz)
              <input name="identityNumber" inputMode="numeric" pattern="\d{11}" maxLength={11} required autoComplete="off" />
            </label>
          )}
        </fieldset>
        {totals && <p>Kargo / hizmet bedeli: {formatMoney(totals.shippingFee)} · <strong>Ödenecek toplam: {formatMoney(totals.total)}</strong></p>}
        {(f.error || card.error) && <p className="error" role="alert">{f.error ?? card.error}</p>}
        <button type="submit" disabled={f.busy || card.busy}>{method === 'CREDIT_CARD' ? 'Ödemeye geç' : 'Siparişi onayla'}</button>
      </form>}
      {delivery === 'SHIPMENT' && addresses.length > 0 && <details><summary>Yeni adres ekle</summary>{addressForm}</details>}
    </>
  )
}

/** bkz. PROGRESS Faz T / T16 - Hesabım: ticari elektronik ileti izinleri (kanal bazlı, istenen an açılıp kapatılır; her değişim sunucuda ispat defterine eklenir). */
const CONSENT_CHANNELS = [['EMAIL', 'E-posta'], ['SMS', 'SMS'], ['CALL', 'Telefon araması']] as const

export function ConsentSettings({ initial }: { initial: Record<string, boolean> }) {
  const [state, setState] = useState(initial)
  const f = useForm('account/consents')
  return (
    <section>
      <h2>İletişim izinlerim</h2>
      <p>Kampanya ve duyuru iletileri almak zorunlu değildir; izni istediğiniz an kapatabilirsiniz. Sipariş ve hesap bildirimleri bu izne bağlı değildir.</p>
      <div className="form">
        {CONSENT_CHANNELS.map(([channel, label]) => (
          <label key={channel}>
            <input type="checkbox" checked={!!state[channel]} disabled={f.busy} onChange={async (e) => {
              const granted = e.target.checked
              setState((p) => ({ ...p, [channel]: granted }))
              const ok = await f.submit({ channel, granted }, 'İzin tercihiniz kaydedildi.')
              if (!ok) setState((p) => ({ ...p, [channel]: !granted }))
            }} />
            <span>{label} ile kampanya ve duyuru almak istiyorum</span>
          </label>
        ))}
      </div>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      {f.info && <p className="ok" role="status">{f.info}</p>}
    </section>
  )
}

/** bkz. Faz S / S7a - kargoya verilmeden sipariş iptali. */
export function CancelOrderButton({ orderNo }: { orderNo: string }) {
  const f = useForm('orders/cancel', () => window.location.reload())
  const [open, setOpen] = useState(false)
  if (!open) return <button type="button" className="secondary" onClick={() => setOpen(true)}>Siparişi iptal et</button>
  return (
    <form className="form" onSubmit={async (e) => { e.preventDefault(); await f.submit({ orderNo, reason: val(new FormData(e.currentTarget), 'reason') }) }}>
      <label>İptal nedeni (isteğe bağlı)<input name="reason" maxLength={200} autoFocus /></label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      <div className="actions">
        <button type="submit" disabled={f.busy}>Siparişi iptal et</button>
        <button type="button" className="secondary" onClick={() => setOpen(false)}>Vazgeç</button>
      </div>
    </form>
  )
}

/** bkz. Faz S / S7b - kargoya verilmeden adres seçimi (il değişemez) ve teslim sonrası cayma/iade talebi. */
export function ChangeAddressForm({ orderNo, addresses }: { orderNo: string; addresses: SavedAddress[] }) {
  const f = useForm('orders/address', () => window.location.reload())
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      await f.submit({ orderNo, addressId: Number(val(new FormData(e.currentTarget), 'addressId')) })
    }}>
      <label>Teslimat adresini değiştir (il aynı kalmalı)
        <select name="addressId">{addresses.map((a) => <option key={a.id} value={a.id}>{a.title} — {a.addressLine}, {a.district}/{a.city}</option>)}</select>
      </label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      <button type="submit" disabled={f.busy}>Adresi güncelle</button>
    </form>
  )
}

export function ReturnRequestForm({ orderNo }: { orderNo: string }) {
  const f = useForm('orders/return', () => window.location.reload())
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      await f.submit({ orderNo, reason: val(new FormData(e.currentTarget), 'reason') })
    }}>
      <label>İade / cayma nedeni<input name="reason" required maxLength={500} /></label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      <button type="submit" disabled={f.busy}>İade talebi oluştur</button>
    </form>
  )
}

/** bkz. Faz S / S8a - hızlı sipariş (her satır: stok kodu + adet), tekrar sipariş, favori. Satır satır sonuç gösterilir; fiyat/stok kuralları sepetle aynıdır. */
type LineResult = { sku: string; ok: boolean; message?: string | null }

function Results({ rows }: { rows: LineResult[] }) {
  const ok = rows.filter((r) => r.ok).length
  return (
    <div role="status">
      <p>{ok} satır sepete eklendi{rows.length - ok > 0 ? `, ${rows.length - ok} satır eklenemedi` : ''}. <a href="/sepet">Sepete git</a></p>
      <ul>{rows.filter((r) => !r.ok).map((r, i) => <li key={i} className="error">{r.sku}: {r.message}</li>)}</ul>
    </div>
  )
}

export function QuickOrderForm() {
  const [rows, setRows] = useState<LineResult[] | null>(null)
  const f = useForm('cart/bulk', (d) => setRows(d as unknown as LineResult[]))
  return (
    <>
      <form className="form" onSubmit={async (e) => {
        e.preventDefault()
        const lines = val(new FormData(e.currentTarget), 'lines').split('\n').map((l) => l.trim()).filter(Boolean).map((l) => {
          const parts = l.split(/[;,\t ]+/)
          return { sku: parts[0], quantity: Number((parts[1] ?? '1').replace(',', '.')) }
        })
        await f.submit({ lines })
      }}>
        <label>Her satıra bir ürün: stok kodu ve adet (örn. <code>ABC-100;24</code>); Excel/CSV'den yapıştırabilirsiniz
          <textarea name="lines" rows={10} required />
        </label>
        {f.error && <p className="error" role="alert">{f.error}</p>}
        <button type="submit" disabled={f.busy}>Sepete ekle</button>
      </form>
      {rows && <Results rows={rows} />}
    </>
  )
}

export function ReorderButton({ orderNo }: { orderNo: string }) {
  const [rows, setRows] = useState<LineResult[] | null>(null)
  const f = useForm('cart/reorder', (d) => setRows(d as unknown as LineResult[]))
  return (
    <>
      <button type="button" disabled={f.busy} onClick={() => f.submit({ orderNo })}>Tekrar sipariş ver</button>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      {rows && <Results rows={rows} />}
    </>
  )
}

export function FavoriteButton({ slug, initial }: { slug: string; initial: boolean }) {
  const [on, setOn] = useState(initial)
  const f = useForm('cart/favorite', () => setOn((v) => !v))
  return <button type="button" className="secondary" disabled={f.busy} aria-pressed={on} onClick={() => f.submit({ slug, on: !on })}>{on ? '★ Favorilerde' : '☆ Favorilere ekle'}</button>
}

/** bkz. Faz S / S8c - bayi teklif talebi ve pazarlık. */
export function RequestQuoteForm() {
  const f = useForm('quotes', () => { window.location.href = '/tekliflerim' })
  return (
    <form className="form" onSubmit={async (e) => { e.preventDefault(); await f.submit({ note: val(new FormData(e.currentTarget), 'note') }) }}>
      <label>Teklif notu (isteğe bağlı)<input name="note" maxLength={1000} /></label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      <button type="submit" disabled={f.busy}>Sepetimle teklif iste</button>
    </form>
  )
}

export function QuoteActions({ id, canAnswer }: { id: number; canAnswer: boolean }) {
  const accept = useForm('quotes/accept', () => window.location.reload())
  const reject = useForm('quotes/reject', () => window.location.reload())
  const counter = useForm('quotes/counter', () => window.location.reload())
  const err = accept.error ?? reject.error ?? counter.error
  return (
    <div>
      {canAnswer && (
        <p>
          <button type="button" disabled={accept.busy} onClick={() => accept.submit({ id })}>Teklifi kabul et</button>{' '}
          <button type="button" disabled={reject.busy} onClick={() => reject.submit({ id })}>Reddet</button>
        </p>
      )}
      <form className="form" onSubmit={async (e) => { e.preventDefault(); await counter.submit({ id, message: val(new FormData(e.currentTarget), 'message') }) }}>
        <label>Karşı teklif / mesaj<input name="message" required maxLength={1000} /></label>
        <button type="submit" disabled={counter.busy}>Gönder</button>
      </form>
      {err && <p className="error" role="alert">{err}</p>}
    </div>
  )
}

/** bkz. Faz S / S8d - iki adımlı doğrulama kurulumu (anahtar elle girilir; QR kütüphanesi eklenmedi). */
export function TotpSetup() {
  const [secret, setSecret] = useState<string | null>(null)
  const begin = useForm('account/totp/begin', (d) => setSecret(String(d.secret)))
  const confirm = useForm('account/totp/confirm', () => { window.location.href = '/hesap' })
  return (
    <>
      {!secret ? (
        <>
          <button type="button" disabled={begin.busy} onClick={() => begin.submit({})}>Kurulumu başlat</button>
          {begin.error && <p className="error" role="alert">{begin.error}</p>}
        </>
      ) : (
        <form className="form" onSubmit={async (e) => { e.preventDefault(); await confirm.submit({ code: val(new FormData(e.currentTarget), 'code') }) }}>
          <p>Doğrulayıcı uygulamanıza (Google Authenticator, Microsoft Authenticator vb.) şu anahtarı elle ekleyin: <code>{secret}</code></p>
          <label>Uygulamadaki 6 haneli kod<input name="code" inputMode="numeric" pattern="\d{6}" maxLength={6} required autoComplete="one-time-code" /></label>
          {confirm.error && <p className="error" role="alert">{confirm.error}</p>}
          <button type="submit" disabled={confirm.busy}>Doğrula ve etkinleştir</button>
        </form>
      )}
    </>
  )
}

/** bkz. Faz S / S9a - ürün yorumu (yalnız satın alan; onaydan sonra yayınlanır). */
export function ReviewForm({ slug }: { slug: string }) {
  const f = useForm('reviews', () => undefined)
  return (
    <form className="form" onSubmit={async (e) => {
      e.preventDefault()
      const fd = new FormData(e.currentTarget)
      await f.submit({ slug, rating: Number(val(fd, 'rating')), title: val(fd, 'title'), body: val(fd, 'body') }, 'Yorumunuz alındı; onaylandıktan sonra yayınlanacaktır.')
    }}>
      <label>Puan
        <select name="rating" defaultValue="5">{[5, 4, 3, 2, 1].map((n) => <option key={n} value={n}>{n} yıldız</option>)}</select>
      </label>
      <label>Başlık<input name="title" maxLength={100} /></label>
      <label>Yorumunuz<textarea name="body" required maxLength={2000} rows={4} /></label>
      {f.error && <p className="error" role="alert">{f.error}</p>}
      {f.info && <p role="status">{f.info}</p>}
      <button type="submit" disabled={f.busy}>Yorum gönder</button>
    </form>
  )
}

/** bkz. Faz S / S9b - tükenen üründe "stok gelince haber ver". */
export function StockAlertButton({ slug }: { slug: string }) {
  const [on, setOn] = useState(false)
  const f = useForm('stock-alert', () => setOn((v) => !v))
  return (
    <>
      <button type="button" disabled={f.busy} onClick={() => f.submit({ slug, on: !on })}>{on ? 'Haber verilecek (iptal et)' : 'Stok gelince haber ver'}</button>
      {f.error && <p className="error" role="alert">{f.error}</p>}
    </>
  )
}

/** bkz. Faz S / S8f - bayi içi sipariş onayı ve kullanıcı yönetimi (yalnız bayi yöneticisi). */
export function ApprovalActions({ id }: { id: number }) {
  const approve = useForm('approvals/approve', () => window.location.reload())
  const reject = useForm('approvals/reject', () => window.location.reload())
  return (
    <span>
      <button type="button" disabled={approve.busy} onClick={() => approve.submit({ id })}>Onayla ve sipariş ver</button>{' '}
      <button type="button" disabled={reject.busy} onClick={() => { const note = window.prompt('Ret nedeni?'); if (note) reject.submit({ id, note }) }}>Reddet</button>
      {(approve.error || reject.error) && <span className="error" role="alert"> {approve.error ?? reject.error}</span>}
    </span>
  )
}

export function UserLimitForm({ id, limit }: { id: number; limit?: number | null }) {
  const f = useForm('account/users/limit', () => window.location.reload())
  return (
    <form onSubmit={async (e) => { e.preventDefault(); const v = val(new FormData(e.currentTarget), 'limit'); await f.submit({ id, limit: v === '' ? null : Number(v) }) }}>
      <input name="limit" type="number" min={1} step="0.01" defaultValue={limit ?? ''} placeholder="Limitsiz" aria-label="Sipariş limiti" style={{ width: 120 }} />{' '}
      <button type="submit" disabled={f.busy}>Kaydet</button>
      {f.error && <span className="error" role="alert"> {f.error}</span>}
    </form>
  )
}
