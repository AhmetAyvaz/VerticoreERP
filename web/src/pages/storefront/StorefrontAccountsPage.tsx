import { useEffect, useState } from 'react'
import { Users } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { StorefrontPicker, type StorefrontOption } from './StorefrontPicker'
import { VisitButton } from './storefrontLinks'

/** bkz. Faz S / S3f - Vitrin Hesapları: B2C üyeler ve B2B bayi kullanıcıları (devre dışı, 2FA sıfırla, bayi adına giriş, rıza geçmişi). */
interface Account {
  id: number
  storefrontId: number
  accountType: 'B2C_MEMBER' | 'B2B_USER'
  email: string
  fullName?: string | null
  phone?: string | null
  dealerRole?: string | null
  status: 'PENDING' | 'ACTIVE' | 'DISABLED' | 'DELETED'
  emailVerified: boolean
  phoneVerified: boolean
  totpEnabled: boolean
  customerId?: number | null
  lastLoginAt?: string | null
}
interface Consent { consentType: string; channel?: string | null; granted: boolean; source: string; createdAt: string }

const STATUS = { PENDING: 'Davet/Doğrulama Bekliyor', ACTIVE: 'Etkin', DISABLED: 'Devre Dışı', DELETED: 'Silindi (anonim)' }
const ROLE = { ADMIN: 'Yönetici', ORDERER: 'Sipariş Veren', VIEWER: 'Görüntüleyen' }
const CONSENT = { MEMBERSHIP_TERMS: 'Üyelik Koşulları', KVKK_NOTICE: 'KVKK Aydınlatma', COMMERCIAL_MESSAGE: 'Ticari İleti' }

export function StorefrontAccountsPage() {
  const { showNotification } = useNotification()
  const [storefrontId, setStorefrontId] = useState<number | null>(null)
  const [type, setType] = useState('')
  const [rows, setRows] = useState<Account[]>([])
  const [detail, setDetail] = useState<Account | null>(null)
  const [consents, setConsents] = useState<Consent[]>([])
  const [reason, setReason] = useState('')
  const [store, setStore] = useState<StorefrontOption | null>(null)

  const load = () => {
    if (storefrontId == null) { setRows([]); return }
    apiClient.get<Account[]>('/api/storefront/accounts', { params: { storefrontId, ...(type ? { accountType: type } : {}) } }).then((r) => setRows(r.data))
  }
  useEffect(load, [storefrontId, type])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
  }
  const open = (a: Account) => {
    setDetail(a); setReason('')
    apiClient.get<Consent[]>(`/api/storefront/accounts/${a.id}/consents`).then((r) => setConsents(r.data)).catch(() => setConsents([]))
  }
  const toggle = async () => {
    if (!detail) return
    try {
      const r = await apiClient.put<Account>(`/api/storefront/accounts/${detail.id}/status`, { enabled: detail.status !== 'ACTIVE' })
      setDetail(r.data); load()
    } catch (err) { fail(err) }
  }
  const resetTotp = async () => {
    if (!detail) return
    try {
      const r = await apiClient.post<Account>(`/api/storefront/accounts/${detail.id}/reset-totp`)
      setDetail(r.data); load()
      showNotification({ type: 'success', title: 'Sıfırlandı', message: 'İki adımlı doğrulama kapatıldı; kullanıcı yeniden kurabilir.' })
    } catch (err) { fail(err) }
  }
  const impersonate = async () => {
    if (!detail) return
    try {
      const r = await apiClient.post<{ session: { rawToken: string }; publicUrl?: string | null }>(`/api/storefront/accounts/${detail.id}/impersonate`, { reason })
      const base = r.data.publicUrl ?? store?.publicUrl
      if (!base) { showNotification({ type: 'error', title: 'Adres yok', message: 'Vitrine alan adı ya da geçici adres tanımlanmadığı için adres oluşturulamadı.' }); return }
      // anahtar adres PARÇASINDA taşınır: sunucu günlüklerine ve Referer başlığına girmez
      window.open(`${base.replace(/\/+$/, '')}/hesap/destek#t=${encodeURIComponent(r.data.session.rawToken)}`, '_blank', 'noopener,noreferrer')
      setReason('')
    } catch (err) { fail(err) }
  }

  const columns: ColumnDef<Account>[] = [
    { key: 'email', header: 'E-posta', accessor: (r) => r.email, filterType: 'text' },
    { key: 'fullName', header: 'Ad', accessor: (r) => r.fullName ?? '', filterType: 'text' },
    { key: 'accountType', header: 'Tür', accessor: (r) => (r.accountType === 'B2B_USER' ? `Bayi · ${ROLE[(r.dealerRole ?? 'VIEWER') as keyof typeof ROLE]}` : 'B2C Üye'), filterType: 'text' },
    { key: 'status', header: 'Durum', accessor: (r) => STATUS[r.status], filterType: 'text' },
    { key: 'totp', header: '2FA', accessor: (r) => (r.totpEnabled ? 'Açık' : '—'), filterType: 'text' },
    { key: 'lastLoginAt', header: 'Son Giriş', accessor: (r) => (r.lastLoginAt ?? '').replace('T', ' ').slice(0, 16), filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader breadcrumb={['E-Ticaret', 'Vitrin Hesapları']} title="Vitrin Hesapları" badge={{ icon: Users, text: 'Üyeler / Bayi Kullanıcıları' }} actions={<VisitButton base={store?.publicUrl} path="/giris" title="Giriş sayfasını aç" />} />
      <div className="page-filter-row">
        <StorefrontPicker value={storefrontId} onChange={setStorefrontId} onOption={setStore} />
        <label>Tür
          <select value={type} onChange={(e) => setType(e.target.value)}>
            <option value="">Tümü</option><option value="B2C_MEMBER">B2C Üye</option><option value="B2B_USER">Bayi Kullanıcısı</option>
          </select>
        </label>
      </div>
      {storefrontId != null && <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} onEdit={open} searchPlaceholder="Hesap ara..." storageKey="table_storefront_accounts_v1" emptyMessage="Hesap yok." />}
      {detail && (
        <Modal title={`${detail.email} — ${STATUS[detail.status]}`} onClose={() => setDetail(null)}>
          <div className="form-grid-2">
            <label>Ad<input disabled value={detail.fullName ?? ''} /></label>
            <label>Telefon<input disabled value={`${detail.phone ?? ''}${detail.phoneVerified ? ' ✓' : ''}`} /></label>
            <label>E-posta Doğrulama<input disabled value={detail.emailVerified ? 'Doğrulandı' : 'Doğrulanmadı'} /></label>
            <label>İki Adımlı Doğrulama<input disabled value={detail.totpEnabled ? 'Açık' : 'Kapalı'} /></label>
            {detail.customerId && <label>ERP Cari<input disabled value={`#${detail.customerId}`} /></label>}
          </div>
          <h4>Rıza Geçmişi</h4>
          {consents.length === 0 ? <p className="form-hint">Kayıt yok.</p> : (
            <ul>{consents.map((c, i) => (
              <li key={i}>{c.createdAt.replace('T', ' ').slice(0, 16)} — {CONSENT[c.consentType as keyof typeof CONSENT] ?? c.consentType}{c.channel ? ` (${c.channel})` : ''}: {c.granted ? 'verildi' : 'geri alındı'} <span className="form-hint">[{c.source}]</span></li>
            ))}</ul>
          )}
          {detail.accountType === 'B2B_USER' && detail.status === 'ACTIVE' && (
            <label>Bayi adına giriş gerekçesi <span className="form-hint">(zorunlu, denetim izine yazılır; oturum 4 saat sürer)</span>
              <input value={reason} maxLength={300} onChange={(e) => setReason(e.target.value)} placeholder="örn. müşteri telefonla sipariş verdi" />
            </label>
          )}
          <div className="card-actions">
            {detail.accountType === 'B2B_USER' && detail.status === 'ACTIVE' && <button type="button" className="btn btn-primary" disabled={reason.trim().length < 5} onClick={impersonate}>Bayi Adına Gir</button>}
            {['ACTIVE', 'DISABLED'].includes(detail.status) && <button type="button" className="btn btn-secondary" onClick={toggle}>{detail.status === 'ACTIVE' ? 'Devre Dışı Bırak' : 'Yeniden Etkinleştir'}</button>}
            {detail.totpEnabled && <button type="button" className="btn btn-secondary" onClick={resetTotp}>2FA Sıfırla</button>}
            <button type="button" className="btn btn-secondary" onClick={() => setDetail(null)}>Kapat</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
