import { Building2, Copy, Plus } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CompanyProfile } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

interface ProvisionResult {
  company: CompanyProfile
  adminUser: { id: number; username: string; fullName?: string }
  inviteToken?: string | null
}

/**
 * bkz. madde 159 (kullanıcı direktifi) — Çoklu Şirket FAZ 2: "Şirketler" (platform-geneli).
 * Kasıtlı olarak sidebar menüsünde/MenuService.java'da DEĞİL (normal company_id bazlı RBAC'ın
 * tamamen dışında) - yalnızca `users.is_platform_admin=true` işaretli kullanıcılar bu sayfaya
 * Şirket Profili ekranındaki koşullu bağlantıdan ulaşır (bkz. CompanyProfilePage.tsx). Backend
 * `/api/platform/companies` zaten bağımsız olarak PermissionService#requirePlatformAdmin ile
 * korunuyor - bu sayfa yalnızca UI erişimidir, gerçek güvenlik sınırı backend'dedir.
 */
export function CompaniesPage() {
  const { showNotification } = useNotification()
  const [companies, setCompanies] = useState<CompanyProfile[]>([])
  const [loading, setLoading] = useState(true)
  const [modalOpen, setModalOpen] = useState(false)
  const [saving, setSaving] = useState(false)
  const [lastResult, setLastResult] = useState<ProvisionResult | null>(null)
  const [form, setForm] = useState({ name: '', taxNumber: '', taxOffice: '', city: '', adminFullName: '', adminUsername: '' })

  const load = () => {
    setLoading(true)
    apiClient
      .get<CompanyProfile[]>('/api/platform/companies')
      .then((res) => setCompanies(res.data))
      .catch((err) =>
        showNotification({ type: 'error', title: 'Yüklenemedi', message: err.response?.data?.message ?? 'Şirketler yüklenemedi.' }),
      )
      .finally(() => setLoading(false))
  }
  useEffect(load, []) // eslint-disable-line react-hooks/exhaustive-deps

  const onCreate = async () => {
    if (!form.name.trim() || !form.adminUsername.trim()) {
      showNotification({ type: 'error', title: 'Eksik Bilgi', message: 'Şirket unvanı ve ilk yönetici kullanıcı adı zorunludur.' })
      return
    }
    setSaving(true)
    try {
      const res = await apiClient.post<ProvisionResult>('/api/platform/companies', {
        company: { name: form.name, taxNumber: form.taxNumber || undefined, taxOffice: form.taxOffice || undefined, city: form.city || undefined },
        adminFullName: form.adminFullName || undefined,
        adminUsername: form.adminUsername,
      })
      setLastResult(res.data)
      setModalOpen(false)
      setForm({ name: '', taxNumber: '', taxOffice: '', city: '', adminFullName: '', adminUsername: '' })
      load()
      showNotification({ type: 'success', title: 'Şirket Oluşturuldu', message: `${res.data.company.name} oluşturuldu.` })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Oluşturulamadı', message: err.response?.data?.message ?? 'Şirket oluşturulamadı.' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'Şirketler']}
        title="Şirketler"
        subtitle="Platform genelindeki tüm şirketler. Yeni bir şirket, mevcut şirketin (roller, hesap planı, parametreler, numaratörler) şablonundan otomatik kurulur."
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setModalOpen(true)}>
            <Plus size={14} /> Yeni Şirket
          </button>
        }
      />

      {lastResult && (
        <div className="card" style={{ marginBottom: '1rem', display: 'flex', flexDirection: 'column', gap: '0.4rem' }}>
          <strong>✅ {lastResult.company.name} oluşturuldu — ilk yönetici davet edildi</strong>
          <p className="form-hint" style={{ margin: 0 }}>
            Kullanıcı adı: <strong>{lastResult.adminUser.username}</strong>. Şifre belirleme daveti gönderildi (bkz. Kullanıcı
            Listesi &gt; {lastResult.adminUser.username} - davet linki oradan tekrar görüntülenebilir/kopyalanabilir).
          </p>
        </div>
      )}

      {loading ? (
        <div>Yükleniyor...</div>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: '0.75rem' }}>
          {companies.map((c) => (
            <div key={c.id} className="card" style={{ display: 'flex', flexDirection: 'column', gap: '0.35rem' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                <Building2 size={16} style={{ color: 'var(--color-text-muted)' }} />
                <strong>{c.name}</strong>
              </div>
              <div className="form-hint">VKN: {c.taxNumber || '-'}</div>
              <div className="form-hint">{[c.city, c.country].filter(Boolean).join(' / ') || '-'}</div>
              <div className="form-hint" style={{ display: 'flex', alignItems: 'center', gap: '0.25rem' }}>
                ID: {c.id}
                <button
                  type="button"
                  title="ID'yi kopyala"
                  style={{ border: 0, background: 'none', cursor: 'pointer', padding: 0, color: 'var(--color-text-muted)' }}
                  onClick={() => navigator.clipboard?.writeText(String(c.id))}
                >
                  <Copy size={12} />
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {modalOpen && (
        <Modal title="🏢 Yeni Şirket Oluştur" onClose={() => setModalOpen(false)}>
          <div className="form-grid-2">
            <label className="form-col-span-2">
              Unvan <span style={{ color: 'var(--color-danger)' }}>*</span>
              <input value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} />
            </label>
            <label>
              VKN
              <input value={form.taxNumber} onChange={(e) => setForm((f) => ({ ...f, taxNumber: e.target.value }))} maxLength={10} />
            </label>
            <label>
              Vergi Dairesi
              <input value={form.taxOffice} onChange={(e) => setForm((f) => ({ ...f, taxOffice: e.target.value }))} />
            </label>
            <label className="form-col-span-2">
              İl
              <input value={form.city} onChange={(e) => setForm((f) => ({ ...f, city: e.target.value }))} />
            </label>
            <label className="form-col-span-2">
              İlk Yönetici — Ad Soyad
              <input value={form.adminFullName} onChange={(e) => setForm((f) => ({ ...f, adminFullName: e.target.value }))} />
            </label>
            <label className="form-col-span-2">
              İlk Yönetici — Kullanıcı Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
              <input value={form.adminUsername} onChange={(e) => setForm((f) => ({ ...f, adminUsername: e.target.value }))} />
              <span className="form-hint">Şifre belirleme daveti bu kullanıcıya gönderilir (davet linki Kullanıcı Listesi'nde görünür).</span>
            </label>
          </div>
          <div className="card-actions" style={{ marginTop: '0.75rem', justifyContent: 'flex-end' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setModalOpen(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={onCreate} disabled={saving}>
              {saving ? 'Oluşturuluyor...' : 'Oluştur'}
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
