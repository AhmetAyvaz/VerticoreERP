import { useEffect, useState } from 'react'
import { UserCheck } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { VisitButton, useB2bStorefront } from './storefrontLinks'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. Faz S / S3b - Bayi Başvuruları: incele, belge indir, onayla (cari açar/bağlar), reddet. */
interface Doc { id: number; fileName: string; contentType: string; sizeBytes: number }
interface Application {
  id: number
  storefrontId: number
  status: 'SUBMITTED' | 'APPROVED' | 'REJECTED'
  companyName: string
  taxNumber: string
  taxOffice?: string | null
  address?: string | null
  city?: string | null
  district?: string | null
  phone?: string | null
  contactName: string
  contactEmail: string
  contactPhone?: string | null
  bankReference?: string | null
  tradeReference?: string | null
  rejectReason?: string | null
  customerId?: number | null
  linkedExistingCustomer?: boolean
  createdAt: string
  kvkkAcceptedAt?: string | null
  documents: Doc[]
}
interface Option { id: number; label: string }
interface ApprovalResult { customerId: number; linkedExistingCustomer: boolean; inviteToken: string; inviteExpiresAt: string }

const STATUS_LABELS = { SUBMITTED: 'Bekliyor', APPROVED: 'Onaylandı', REJECTED: 'Reddedildi' }

export function DealerApplicationsPage() {
  const { showNotification } = useNotification()
  const b2b = useB2bStorefront()
  const [rows, setRows] = useState<Application[]>([])
  const [status, setStatus] = useState('SUBMITTED')
  const [detail, setDetail] = useState<Application | null>(null)
  const [groups, setGroups] = useState<Option[]>([])
  const [priceLists, setPriceLists] = useState<Option[]>([])
  const [terms, setTerms] = useState<Option[]>([])
  const [offices, setOffices] = useState<Option[]>([])
  const [opt, setOpt] = useState<{ customerGroupId: number | null; priceListId: number | null; paymentTermId: number | null; riskLimit: string; salesmanCode: string; taxOfficeId: number | null }>(
    { customerGroupId: null, priceListId: null, paymentTermId: null, riskLimit: '', salesmanCode: '', taxOfficeId: null })
  const [reason, setReason] = useState('')
  const [result, setResult] = useState<ApprovalResult | null>(null)
  const [domains, setDomains] = useState<Record<number, string>>({})

  const load = () => apiClient.get<Application[]>('/api/storefront/applications', { params: status ? { status } : {} }).then((r) => setRows(r.data))
  useEffect(() => { load() }, [status])
  useEffect(() => {
    const pick = <T extends { id: number; name: string }>(url: string, set: (o: Option[]) => void) =>
      apiClient.get<T[]>(url).then((r) => set(r.data.map((x) => ({ id: x.id, label: x.name })))).catch(() => {})
    pick('/api/customer-groups', setGroups)
    pick('/api/v1/pricing/price-lists', setPriceLists)
    pick('/api/settings/payment-terms', setTerms)
    apiClient.get<{ id: number; name: string }[]>('/api/master-data', { params: { category: 'TAX_OFFICE' } })
      .then((r) => setOffices(r.data.map((x) => ({ id: x.id, label: x.name })))).catch(() => {})
    apiClient.get<{ id: number; domain?: string | null }[]>('/api/storefront/storefronts')
      .then((r) => setDomains(Object.fromEntries(r.data.filter((s) => s.domain).map((s) => [s.id, s.domain as string])))).catch(() => {})
  }, [])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'İşlem başarısız', message: e.response?.data?.message ?? 'Hata' })
  }

  const open = (a: Application) => { setDetail(a); setResult(null); setReason('') }

  const approve = async () => {
    if (!detail) return
    try {
      const r = await apiClient.post<ApprovalResult>(`/api/storefront/applications/${detail.id}/approve`, {
        customerGroupId: opt.customerGroupId, priceListId: opt.priceListId, paymentTermId: opt.paymentTermId,
        riskLimit: opt.riskLimit === '' ? null : Number(opt.riskLimit), salesmanCode: opt.salesmanCode || null, taxOfficeId: opt.taxOfficeId,
      })
      setResult(r.data)
      load()
    } catch (err) { fail(err) }
  }

  const reject = async () => {
    if (!detail) return
    try {
      await apiClient.post(`/api/storefront/applications/${detail.id}/reject`, { reason })
      setDetail(null)
      load()
    } catch (err) { fail(err) }
  }

  const download = async (d: Doc) => {
    const r = await apiClient.get(`/api/storefront/applications/${detail!.id}/documents/${d.id}`, { responseType: 'blob' })
    const url = URL.createObjectURL(r.data as Blob)
    const a = document.createElement('a')
    a.href = url
    a.download = d.fileName
    a.click()
    URL.revokeObjectURL(url)
  }

  const columns: ColumnDef<Application>[] = [
    { key: 'companyName', header: 'Unvan', accessor: (r) => r.companyName, filterType: 'text' },
    { key: 'taxNumber', header: 'VKN/TCKN', accessor: (r) => r.taxNumber, filterType: 'text' },
    { key: 'contactName', header: 'Yetkili', accessor: (r) => `${r.contactName} (${r.contactEmail})`, filterType: 'text' },
    { key: 'status', header: 'Durum', accessor: (r) => STATUS_LABELS[r.status], filterType: 'text' },
    { key: 'createdAt', header: 'Başvuru', accessor: (r) => r.createdAt.replace('T', ' ').slice(0, 16), filterType: 'text' },
  ]
  const inviteLink = result && detail && domains[detail.storefrontId] ? `https://${domains[detail.storefrontId]}/hesap/davet/${result.inviteToken}` : null

  return (
    <div>
      <PageHeader breadcrumb={['E-Ticaret', 'Bayi Başvuruları']} title="Bayi Başvuruları" badge={{ icon: UserCheck, text: 'B2B Portal' }} actions={<VisitButton base={b2b?.publicUrl} path="/giris" title="Bayi giriş sayfasını aç" />} />
      <div className="page-filter-row">
        <label>Durum
          <select value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">Tümü</option>
            {Object.entries(STATUS_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
        </label>
      </div>
      <DataTable rows={rows} columns={columns} getRowId={(r) => r.id} onEdit={open} searchPlaceholder="Başvuru ara..."
        storageKey="table_dealer_applications_v1" emptyMessage="Başvuru yok." />
      {detail && (
        <Modal title={`${detail.companyName} — ${STATUS_LABELS[detail.status]}`} onClose={() => setDetail(null)}>
          <div className="form-grid-2">
            <label>VKN/TCKN<input disabled value={detail.taxNumber} /></label>
            <label>Vergi Dairesi<input disabled value={detail.taxOffice ?? ''} /></label>
            <label className="doc-col-2">Adres<input disabled value={[detail.address, detail.district, detail.city].filter(Boolean).join(', ')} /></label>
            <label>Telefon<input disabled value={detail.phone ?? ''} /></label>
            <label>Yetkili<input disabled value={`${detail.contactName} · ${detail.contactPhone ?? ''}`} /></label>
            <label className="doc-col-2">Yetkili E-posta<input disabled value={detail.contactEmail} /></label>
            {detail.bankReference && <label className="doc-col-2">Banka Referansı<textarea disabled rows={2} value={detail.bankReference} /></label>}
            {detail.tradeReference && <label className="doc-col-2">Ticari Referans<textarea disabled rows={2} value={detail.tradeReference} /></label>}
            <label className="doc-col-2">KVKK aydınlatma onayı<input disabled value={detail.kvkkAcceptedAt ? detail.kvkkAcceptedAt.replace('T', ' ').slice(0, 16) : 'Kayıt yok (eski başvuru)'} /></label>
          </div>
          {detail.documents.length > 0 && (
            <>
              <h4>Belgeler</h4>
              <ul>{detail.documents.map((d) => (
                <li key={d.id}><button type="button" className="btn btn-secondary btn-sm" onClick={() => download(d)}>{d.fileName}</button> <span className="form-hint">{Math.round(d.sizeBytes / 1024)} KB</span></li>
              ))}</ul>
            </>
          )}
          {detail.status === 'REJECTED' && <p>Ret nedeni: {detail.rejectReason}</p>}
          {detail.status === 'APPROVED' && <p>Cari #{detail.customerId} {detail.linkedExistingCustomer ? '(mevcut cariye bağlandı)' : '(yeni cari açıldı)'}</p>}

          {result && (
            <div className="card" style={{ padding: '0.75rem', margin: '0.75rem 0' }}>
              <strong>Onaylandı.</strong> Cari #{result.customerId} {result.linkedExistingCustomer ? 'mevcut cariye bağlandı.' : 'açıldı.'}
              <p className="form-hint">Davet bağlantısını bayi yetkilisine iletin (e-posta bildirimi vitrin bildirim altyapısıyla gelecek). Bağlantı yalnızca burada bir kez gösterilir.</p>
              <input readOnly value={inviteLink ?? result.inviteToken} aria-label="Davet bağlantısı" style={{ width: '100%' }} />
            </div>
          )}

          {detail.status === 'SUBMITTED' && !result && (
            <>
              <h4>Onay ayarları <span className="form-hint">(boş = vitrin cari şablonu; mevcut cariye bağlanırsa uygulanmaz)</span></h4>
              <div className="form-grid-2">
                <label>Müşteri Grubu
                  <select value={opt.customerGroupId ?? ''} onChange={(e) => setOpt({ ...opt, customerGroupId: e.target.value ? Number(e.target.value) : null })}>
                    <option value="">Şablon</option>{groups.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
                  </select>
                </label>
                <label>Fiyat Listesi
                  <select value={opt.priceListId ?? ''} onChange={(e) => setOpt({ ...opt, priceListId: e.target.value ? Number(e.target.value) : null })}>
                    <option value="">Şablon</option>{priceLists.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
                  </select>
                </label>
                <label>Ödeme Koşulu
                  <select value={opt.paymentTermId ?? ''} onChange={(e) => setOpt({ ...opt, paymentTermId: e.target.value ? Number(e.target.value) : null })}>
                    <option value="">Şablon</option>{terms.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
                  </select>
                </label>
                <label>Vergi Dairesi <span className="form-hint">(başvurudaki metin eşleşmezse seçin)</span>
                  <select value={opt.taxOfficeId ?? ''} onChange={(e) => setOpt({ ...opt, taxOfficeId: e.target.value ? Number(e.target.value) : null })}>
                    <option value="">Başvuruya göre</option>{offices.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
                  </select>
                </label>
                <label>Risk Limiti<input type="number" min={0} step="0.01" value={opt.riskLimit} onChange={(e) => setOpt({ ...opt, riskLimit: e.target.value })} /></label>
                <label>Plasiyer Kodu<input value={opt.salesmanCode} onChange={(e) => setOpt({ ...opt, salesmanCode: e.target.value })} /></label>
              </div>
              <label>Ret nedeni <span className="form-hint">(yalnız reddederken)</span><input value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} /></label>
            </>
          )}
          <div className="card-actions">
            {detail.status === 'SUBMITTED' && !result && <button type="button" className="btn btn-primary" onClick={approve}>Onayla ve Cari Aç</button>}
            {detail.status === 'SUBMITTED' && !result && <button type="button" className="btn btn-danger" disabled={!reason.trim()} onClick={reject}>Reddet</button>}
            <button type="button" className="btn btn-secondary" onClick={() => setDetail(null)}>Kapat</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
