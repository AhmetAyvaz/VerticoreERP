import { useEffect, useState } from 'react'
import { Store } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { VisitButton } from './storefrontLinks'
import { useNotification } from '../../layout/NotificationContext'

/** bkz. Faz S / S2b - vitrin kaydı/ayarları. */
interface Storefront {
  id?: number
  code: string
  name: string
  storefrontType: 'B2B' | 'B2C'
  status?: 'DRAFT' | 'TEST' | 'LIVE' | 'SUSPENDED'
  domain?: string | null
  tempAddress?: string | null
  returnWarehouseId?: number | null
  publicUrl?: string | null
  warehouseId?: number | null
  paymentIntegrationId?: number | null
  customerGroupId?: number | null
  priceListId?: number | null
  paymentTermId?: number | null
  defaultRiskLimit?: number
  showPrices?: boolean
  stockDisplay?: 'NONE' | 'STATUS' | 'QUANTITY'
  outOfStockAction?: 'CLOSE_SALE' | 'HIDE' | 'PREORDER'
  preorderLeadDays?: number | null
  vatDisplay?: 'INCLUDED' | 'EXCLUDED'
  orderApproval?: 'AUTO' | 'MANUAL'
  checkoutMode?: 'ORDER' | 'QUOTE'
  cartRetentionDays?: number
  freeShippingThreshold?: number | null
  shippingRates?: { city?: string | null; maxDesi: number; fee: number }[]
  requireDealerTotp?: boolean
  invoiceMoment?: 'NONE' | 'ON_SHIPMENT'
  transferAccountIds?: number[]
  ga4Id?: string | null
  gtmId?: string | null
  pixelId?: string | null
  logoDataUri?: string | null
  primaryColor?: string | null
  secondaryColor?: string | null
  fontKey?: string | null
  googleClientId?: string | null
  version?: number
}

type Option = { id: number; label: string }

const STATUS_LABELS: Record<string, string> = { DRAFT: 'Taslak', TEST: 'Test', LIVE: 'Yayında', SUSPENDED: 'Askıda' }
const FONTS = ['INTER', 'ROBOTO', 'OPEN_SANS', 'LATO', 'POPPINS', 'NUNITO', 'MONTSERRAT', 'SOURCE_SANS']
const MAX_LOGO_BYTES = 400 * 1024

const empty: Storefront = { code: '', name: '', storefrontType: 'B2C', status: 'DRAFT' }

function Select({ value, onChange, options, blank }: { value?: number | null; onChange: (v: number | null) => void; options: Option[]; blank?: string }) {
  return (
    <select value={value ?? ''} onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}>
      <option value="">{blank ?? '—'}</option>
      {options.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
    </select>
  )
}

export function StorefrontsPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Storefront[]>([])
  const [form, setForm] = useState<Storefront>(empty)
  const [showForm, setShowForm] = useState(false)
  const [warehouses, setWarehouses] = useState<Option[]>([])
  const [priceLists, setPriceLists] = useState<Option[]>([])
  const [terms, setTerms] = useState<Option[]>([])
  const [groups, setGroups] = useState<Option[]>([])
  const [gateways, setGateways] = useState<Option[]>([])
  const [bankAccounts, setBankAccounts] = useState<Option[]>([])
  /** Şirketin açabileceği vitrin tipleri (platform yetkisi); boşken yükleniyor sayılır ve iki tip de gösterilir. */
  const [allowedTypes, setAllowedTypes] = useState<string[] | null>(null)

  const load = () => apiClient.get<Storefront[]>('/api/storefront/storefronts').then((r) => setRows(r.data))
  useEffect(() => {
    load()
    apiClient.get<string[]>('/api/storefront/storefronts/allowed-types').then((r) => setAllowedTypes(r.data)).catch(() => {})
    const opt = <T,>(url: string, map: (x: T) => Option, set: (o: Option[]) => void, filter?: (x: T) => boolean) =>
      apiClient.get<T[]>(url).then((r) => set(r.data.filter(filter ?? (() => true)).map(map))).catch(() => {})
    opt<{ id: number; warehouseName: string }>('/api/inventory/warehouses', (x) => ({ id: x.id, label: x.warehouseName }), setWarehouses)
    opt<{ id: number; name: string }>('/api/v1/pricing/price-lists', (x) => ({ id: x.id, label: x.name }), setPriceLists)
    opt<{ id: number; name: string }>('/api/settings/payment-terms', (x) => ({ id: x.id, label: x.name }), setTerms)
    opt<{ id: number; name: string }>('/api/customer-groups', (x) => ({ id: x.id, label: x.name }), setGroups)
    opt<{ id: number; accountName: string; iban?: string; accountType: string }>('/api/finance/accounts', (x) => ({ id: x.id, label: `${x.accountName} (${x.iban})` }), setBankAccounts, (x) => x.accountType === 'BANKA' && !!x.iban)
    opt<{ id: number; name: string; category: string }>('/api/settings/integrations', (x) => ({ id: x.id, label: x.name }), setGateways, (x) => x.category === 'PAYMENT_GATEWAY')
  }, [])

  const fail = (err: unknown) => {
    const e = err as { response?: { data?: { message?: string } } }
    showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Hata' })
  }

  const save = async () => {
    try {
      if (form.id) await apiClient.put(`/api/storefront/storefronts/${form.id}`, form)
      else await apiClient.post('/api/storefront/storefronts', form)
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Vitrin kaydedildi.' })
      setShowForm(false)
      load()
    } catch (err) {
      fail(err)
    }
  }

  const onLogo = (file?: File) => {
    if (!file) return
    if (!file.type.startsWith('image/') || file.size > MAX_LOGO_BYTES) {
      showNotification({ type: 'error', title: 'Logo', message: 'Görsel olmalı ve en fazla 400 KB olabilir.' })
      return
    }
    const reader = new FileReader()
    reader.onload = () => setForm((f) => ({ ...f, logoDataUri: String(reader.result) }))
    reader.readAsDataURL(file)
  }

  const set = <K extends keyof Storefront>(k: K, v: Storefront[K]) => setForm((f) => ({ ...f, [k]: v }))
  const isB2B = form.storefrontType === 'B2B'
  const locked = form.status === 'LIVE' || form.status === 'SUSPENDED'
  const draftOnly = !!form.id && form.status !== 'DRAFT'

  const columns: ColumnDef<Storefront>[] = [
    { key: 'code', header: 'Kod', accessor: (r) => r.code, filterType: 'text' },
    { key: 'name', header: 'Ad', accessor: (r) => r.name, filterType: 'text' },
    { key: 'storefrontType', header: 'Tip', accessor: (r) => r.storefrontType === 'B2B' ? 'B2B Bayi Portalı' : 'B2C Mağaza', filterType: 'text' },
    { key: 'status', header: 'Durum', accessor: (r) => STATUS_LABELS[r.status ?? 'DRAFT'], filterType: 'text' },
    { key: 'domain', header: 'Alan Adı', accessor: (r) => r.domain ?? '', filterType: 'text' },
    { key: 'publicUrl', header: 'Açılış Adresi', accessor: (r) => r.publicUrl ?? '', filterType: 'text', render: (r) => r.publicUrl ? <a href={r.publicUrl} target="_blank" rel="noreferrer">{r.publicUrl}</a> : '—' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['E-Ticaret', 'Vitrinler']}
        title="Vitrinler"
        badge={{ icon: Store, text: 'B2B Portal / B2C Mağaza' }}
        actions={<button type="button" className="btn btn-primary" onClick={() => { setForm(empty); setShowForm(true) }}>+ Yeni Vitrin</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id ?? r.code}
        renderRowActions={(r) => <VisitButton base={r.publicUrl} title="Vitrini aç" />}
        onEdit={(r) => { setForm(r); setShowForm(true) }}
        onDelete={(r) => deleteWithConfirm(async () => { await apiClient.delete(`/api/storefront/storefronts/${r.id}`); load() })}
        searchPlaceholder="Vitrin ara..."
        storageKey="table_storefronts_v1"
        emptyMessage="Henüz vitrin yok."
      />
      {showForm && (
        <Modal title={form.id ? 'Vitrin' : 'Yeni Vitrin'} onClose={() => setShowForm(false)}>
          <div className="form-grid-2">
            <label>Kod *<input value={form.code} maxLength={30} onChange={(e) => set('code', e.target.value)} /></label>
            <label>Ad *<input value={form.name} maxLength={150} onChange={(e) => set('name', e.target.value)} /></label>
            <label>Tip *
              <select value={form.storefrontType} disabled={draftOnly} onChange={(e) => set('storefrontType', e.target.value as Storefront['storefrontType'])}>
                {(allowedTypes == null || allowedTypes.includes('B2C') || form.storefrontType === 'B2C') && <option value="B2C">B2C Mağaza</option>}
                {(allowedTypes == null || allowedTypes.includes('B2B') || form.storefrontType === 'B2B') && <option value="B2B">B2B Bayi Portalı</option>}
              </select>
            </label>
            <label>Durum {(form.status ?? 'DRAFT') === 'DRAFT' && <span className="form-hint">(Taslak vitrin adresten açılmaz; denemek için Test seçin)</span>}
              <select value={form.status ?? 'DRAFT'} disabled={locked} onChange={(e) => set('status', e.target.value as Storefront['status'])}>
                <option value="DRAFT">Taslak</option>
                <option value="TEST">Test (sandbox ödeme, siparişler TEST etiketli)</option>
                {locked && <option value={form.status}>{STATUS_LABELS[form.status!]} (platform ekibi yönetir)</option>}
              </select>
            </label>
            <label>Alan Adı <span className="form-hint">(örn. magaza.firma.com.tr)</span><input value={form.domain ?? ''} onChange={(e) => set('domain', e.target.value)} /></label>
            <label>Geçici Adres <span className="form-hint">(IP:port, örn. 130.61.11.155:3100)</span><input value={form.tempAddress ?? ''} maxLength={60} onChange={(e) => set('tempAddress', e.target.value)} /></label>
            <label>Stok Kaynağı Deposu<Select value={form.warehouseId} onChange={(v) => set('warehouseId', v)} options={warehouses} /></label>
            <label>İade Deposu <span className="form-hint">(iade edilen ürün önce buraya girer; boş = stok hareketi yok)</span><Select value={form.returnWarehouseId} onChange={(v) => set('returnWarehouseId', v)} options={warehouses} /></label>
            {form.storefrontType === 'B2C' && (
              <label>Google İstemci Kimliği <span className="form-hint">(boş = Google ile giriş kapalı)</span>
                <input value={form.googleClientId ?? ''} maxLength={150} placeholder="123456789-abc.apps.googleusercontent.com" onChange={(e) => set('googleClientId', e.target.value)} />
              </label>
            )}
            <label>Ödeme Entegrasyonu (iyzico)<Select value={form.paymentIntegrationId} onChange={(v) => set('paymentIntegrationId', v)} options={gateways} blank="Seçilmedi" /></label>
          </div>

          <h4>Cari Şablonu <span className="form-hint">(bu vitrinden doğan cariler için)</span></h4>
          <div className="form-grid-2">
            <label>Müşteri Grubu<Select value={form.customerGroupId} onChange={(v) => set('customerGroupId', v)} options={groups} /></label>
            <label>Fiyat Listesi<Select value={form.priceListId} onChange={(v) => set('priceListId', v)} options={priceLists} /></label>
            <label>Ödeme Koşulu<Select value={form.paymentTermId} onChange={(v) => set('paymentTermId', v)} options={terms} /></label>
            <label>Varsayılan Risk Limiti<input type="number" min={0} step="0.01" value={form.defaultRiskLimit ?? 0} onChange={(e) => set('defaultRiskLimit', Number(e.target.value))} /></label>
          </div>

          <h4>Görünüm ve Davranış</h4>
          <div className="form-grid-2">
            <label className="field-checkbox"><input type="checkbox" checked={form.showPrices ?? true} onChange={(e) => set('showPrices', e.target.checked)} /> Fiyatları göster</label>
            <label>Stok Gösterimi
              <select value={form.stockDisplay ?? (isB2B ? 'QUANTITY' : 'STATUS')} onChange={(e) => set('stockDisplay', e.target.value as Storefront['stockDisplay'])}>
                <option value="NONE">Gösterme</option>
                <option value="STATUS">Var / Yok</option>
                <option value="QUANTITY">Adet</option>
              </select>
            </label>
            <label>Stok Bitince
              <select value={form.outOfStockAction ?? 'CLOSE_SALE'} onChange={(e) => set('outOfStockAction', e.target.value as Storefront['outOfStockAction'])}>
                <option value="CLOSE_SALE">Satışı kapat</option>
                <option value="HIDE">Ürünü gizle</option>
                <option value="PREORDER">Ön siparişe aç</option>
              </select>
            </label>
            {form.outOfStockAction === 'PREORDER' && (
              <label>Ön Sipariş Teslim Süresi (gün)<input type="number" min={1} max={365} value={form.preorderLeadDays ?? ''} onChange={(e) => set('preorderLeadDays', e.target.value === '' ? null : Number(e.target.value))} /></label>
            )}
            <label>KDV Gösterimi
              <select value={form.vatDisplay ?? (isB2B ? 'EXCLUDED' : 'INCLUDED')} onChange={(e) => set('vatDisplay', e.target.value as Storefront['vatDisplay'])}>
                <option value="INCLUDED">KDV dahil</option>
                <option value="EXCLUDED">KDV hariç</option>
              </select>
            </label>
            <label>Sepet Saklama Süresi (gün)<input type="number" min={1} max={365} value={form.cartRetentionDays ?? 30} onChange={(e) => set('cartRetentionDays', Number(e.target.value))} /></label>
            <label>Havale/EFT banka hesapları (müşteriye gösterilir)
              <select multiple value={(form.transferAccountIds ?? []).map(String)} onChange={(e) => set('transferAccountIds', Array.from(e.target.selectedOptions).map((o) => Number(o.value)))}>
                {bankAccounts.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
              </select>
            </label>
            <label>GA4 Ölçüm Kimliği (G-XXXXXXX; çerez onayından sonra yüklenir)<input value={form.ga4Id ?? ''} maxLength={20} onChange={(e) => set('ga4Id', e.target.value || null)} /></label>
            <label>GTM Kimliği (GTM-XXXXXX)<input value={form.gtmId ?? ''} maxLength={20} onChange={(e) => set('gtmId', e.target.value || null)} /></label>
            <label>Meta Pixel Kimliği<input value={form.pixelId ?? ''} maxLength={20} onChange={(e) => set('pixelId', e.target.value || null)} /></label>
            <label>Fatura zamanı
              <select value={form.invoiceMoment ?? 'NONE'} onChange={(e) => set('invoiceMoment', e.target.value as 'NONE' | 'ON_SHIPMENT')}>
                <option value="NONE">Otomatik fatura yok (mevcut ERP akışı)</option>
                <option value="ON_SHIPMENT">Kargoya verilince TASLAK fatura üret (onay Faturalar ekranında)</option>
              </select>
            </label>
            <label>Ücretsiz Kargo Eşiği (KDV dahil sepet tutarı, boş = yok)<input type="number" min={0} step="0.01" value={form.freeShippingThreshold ?? ''} onChange={(e) => set('freeShippingThreshold', e.target.value === '' ? null : Number(e.target.value))} /></label>
            <div>
              <strong>Kargo Ücret Tablosu</strong> <small>(KDV dahil ücret; il boşsa tüm iller; basamak yoksa kargo ücretsizdir)</small>
              {(form.shippingRates ?? []).map((r, i) => (
                <div key={i} style={{ display: 'flex', gap: 8, marginTop: 6 }}>
                  <input placeholder="İl (boş = tümü)" value={r.city ?? ''} onChange={(e) => set('shippingRates', (form.shippingRates ?? []).map((x, j) => (j === i ? { ...x, city: e.target.value } : x)))} />
                  <input type="number" min={0} step="0.01" placeholder="Desi üst sınırı" value={r.maxDesi} onChange={(e) => set('shippingRates', (form.shippingRates ?? []).map((x, j) => (j === i ? { ...x, maxDesi: Number(e.target.value) } : x)))} />
                  <input type="number" min={0} step="0.01" placeholder="Ücret" value={r.fee} onChange={(e) => set('shippingRates', (form.shippingRates ?? []).map((x, j) => (j === i ? { ...x, fee: Number(e.target.value) } : x)))} />
                  <button type="button" className="btn btn-secondary btn-sm" onClick={() => set('shippingRates', (form.shippingRates ?? []).filter((_, j) => j !== i))}>Sil</button>
                </div>
              ))}
              <button type="button" className="btn btn-secondary btn-sm" style={{ marginTop: 6 }} onClick={() => set('shippingRates', [...(form.shippingRates ?? []), { city: '', maxDesi: 10, fee: 0 }])}>Basamak Ekle</button>
            </div>
            {isB2B && (
              <>
                <label>Sipariş Onayı
                  <select value={form.orderApproval ?? 'AUTO'} onChange={(e) => set('orderApproval', e.target.value as Storefront['orderApproval'])}>
                    <option value="AUTO">Otomatik (limit ve stok uygunsa)</option>
                    <option value="MANUAL">Elle onay</option>
                  </select>
                </label>
                <label className="field-checkbox"><input type="checkbox" checked={!!form.requireDealerTotp} onChange={(e) => set('requireDealerTotp', e.target.checked)} /> Bayi yöneticileri için iki adımlı doğrulama (TOTP) zorunlu</label>
                <label>Sepet
                  <select value={form.checkoutMode ?? 'ORDER'} onChange={(e) => set('checkoutMode', e.target.value as Storefront['checkoutMode'])}>
                    <option value="ORDER">Doğrudan sipariş</option>
                    <option value="QUOTE">Teklif talebi</option>
                  </select>
                </label>
              </>
            )}
          </div>

          <h4>Tema</h4>
          <div className="form-grid-2">
            <label>Ana Renk<input type="color" value={form.primaryColor ?? '#1f6feb'} onChange={(e) => set('primaryColor', e.target.value)} /></label>
            <label>İkincil Renk<input type="color" value={form.secondaryColor ?? '#6e7781'} onChange={(e) => set('secondaryColor', e.target.value)} /></label>
            <label>Yazı Tipi
              <select value={form.fontKey ?? ''} onChange={(e) => set('fontKey', e.target.value || null)}>
                <option value="">Varsayılan</option>
                {FONTS.map((f) => <option key={f} value={f}>{f.replace('_', ' ')}</option>)}
              </select>
            </label>
            <label>Logo <span className="form-hint">(en fazla 400 KB)</span>
              <input type="file" accept="image/*" onChange={(e) => onLogo(e.target.files?.[0])} />
              {form.logoDataUri && <img src={form.logoDataUri} alt="Logo" style={{ maxHeight: 48, marginTop: 6 }} />}
            </label>
          </div>

          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setShowForm(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" onClick={save}>Kaydet</button>
          </div>
        </Modal>
      )}
    </div>
  )
}
