import { Link2 } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Category, ChartOfAccount, Product, ProductAccountMapping } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { SearchableSelect } from '../../components/SearchableSelect'
import { LookupField } from '../../components/LookupField'
import { productLookupColumns, productDisplayLabel, productSearchText } from '../../components/lookupColumns'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

const DIMENSION_TYPE_LABEL: Record<string, string> = { URUN: 'Ürün', URUN_KATEGORISI: 'Ürün Kategorisi' }
const BASE_CODE_LABEL: Record<string, string> = { '600': 'Satış Geliri (600)', '621': 'STMM/Gider (621)', '153': 'Stok (153)' }

/**
 * bkz. PROGRESS madde 235 - "Stok Hesap Bağlantısı" (Muhasebe > Kurulum). {@link
 * AccountMappingRuleListPage} İLE AYNI desen - Cari/Cari Grubu yerine Ürün/Ürün Kategorisi,
 * hedef hesap rolü olarak 600 (Satış Geliri) / 621 (STMM Gider) / 153 (Stok) seçilebilir. Hiçbir
 * eşleştirme tanımlanmazsa davranış bugünküyle (KDV oranına göre otomatik) aynı kalır.
 */
export function ProductAccountMappingsPage() {
  const [rows, setRows] = useState<ProductAccountMapping[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<ProductAccountMapping | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<ProductAccountMapping[]>('/api/accounting/product-account-mappings').then((res) => setRows(res.data))
  }

  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (r: ProductAccountMapping) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const toggleStatus = async (r: ProductAccountMapping) => {
    await apiClient.put(`/api/accounting/product-account-mappings/${r.id}/status`, { isActive: !r.isActive })
    load()
  }

  const onDelete = async (r: ProductAccountMapping) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/accounting/product-account-mappings/${r.id}`))
    if (ok) load()
  }

  const columns: ColumnDef<ProductAccountMapping>[] = [
    {
      key: 'dimensionType',
      header: 'Boyut Tipi',
      accessor: (r) => DIMENSION_TYPE_LABEL[r.dimensionType] ?? r.dimensionType,
      filterType: 'enum',
      enumOptions: Object.values(DIMENSION_TYPE_LABEL),
      width: '140px',
    },
    { key: 'dimensionValueLabel', header: 'Ürün / Kategori', accessor: (r) => r.dimensionValueLabel ?? `#${r.dimensionValueId}`, filterType: 'text' },
    {
      key: 'baseCode',
      header: 'Hesap Rolü',
      accessor: (r) => BASE_CODE_LABEL[r.baseCode] ?? r.baseCode,
      filterType: 'enum',
      enumOptions: Object.values(BASE_CODE_LABEL),
      width: '170px',
    },
    {
      key: 'targetAccountCode',
      header: 'Hedef Hesap',
      accessor: (r) => `${r.targetAccountCode}${r.targetAccountName ? ' — ' + r.targetAccountName : ''}`,
      filterType: 'text',
      width: '260px',
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (r) => (r.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '120px',
      render: (r) => (
        <button
          type="button"
          className={`status-badge ${r.isActive ? 'status-approved' : 'status-cancelled'}`}
          onClick={() => toggleStatus(r)}
          title="Durumu değiştir"
        >
          {r.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Stok Hesap Bağlantısı']}
        title="Stok Hesap Bağlantısı"
        badge={{ icon: Link2, text: `Toplam: ${rows.length} Eşleştirme` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Yeni Eşleştirme
            </button>
          </IfPageAction>
        }
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Belirli bir ürün ya da ürün kategorisi için satış/alış yevmiye kayıtlarında kullanılacak
        600 (Satış Geliri) / 621 (STMM Gider) / 153 (Stok) hesabını override eder - tanımlamazsanız
        hiçbir şey değişmez (bugünkü gibi ürünün KDV oranına göre otomatik hesaba düşer).
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Ürün / kategori / hesap kodu ara..."
        storageKey="table_product_account_mappings_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Hesap Eşleştirmesi Düzenle' : 'Yeni Hesap Eşleştirmesi'} onClose={() => setModalOpen(false)}>
          <ProductAccountMappingForm mapping={editing} accounts={accounts} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function ProductAccountMappingForm({
  mapping,
  accounts,
  onSaved,
}: {
  mapping?: ProductAccountMapping
  accounts: ChartOfAccount[]
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [dimensionType, setDimensionType] = useState<'URUN' | 'URUN_KATEGORISI'>(mapping?.dimensionType ?? 'URUN')
  const [baseCode, setBaseCode] = useState<'600' | '621' | '153'>(mapping?.baseCode ?? '600')
  const [dimensionValueId, setDimensionValueId] = useState<number | ''>(mapping?.dimensionValueId ?? '')
  const [targetAccountCode, setTargetAccountCode] = useState(mapping?.targetAccountCode ?? '')
  const [isActive, setIsActive] = useState(mapping?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  const [products, setProducts] = useState<Product[]>([])
  const [categories, setCategories] = useState<Category[]>([])
  useEffect(() => {
    apiClient.get<Product[]>('/api/inventory/products').then((r) => setProducts(r.data)).catch(() => {})
    apiClient.get<Category[]>('/api/inventory/categories').then((r) => setCategories(r.data)).catch(() => {})
  }, [])

  // bkz. AccountMappingRuleListPage İLE AYNI ilke - Boyut Tipi değişince önceki seçim geçersiz kalır.
  const resetDimension = (nextDimensionType: 'URUN' | 'URUN_KATEGORISI') => {
    setDimensionType(nextDimensionType)
    setDimensionValueId('')
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!dimensionValueId || !targetAccountCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Ürün/Kategori ve Hedef Hesap zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = { dimensionType, baseCode, dimensionValueId, targetAccountCode: targetAccountCode.trim(), isActive }
      if (mapping?.id) {
        await apiClient.put(`/api/accounting/product-account-mappings/${mapping.id}`, payload)
      } else {
        await apiClient.post('/api/accounting/product-account-mappings', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Hesap eşleştirmesi başarıyla kaydedildi.' })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap eşleştirmesi kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Boyut Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
            <button type="button" className={`btn btn-sm ${dimensionType === 'URUN' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => resetDimension('URUN')}>
              Ürün
            </button>
            <button type="button" className={`btn btn-sm ${dimensionType === 'URUN_KATEGORISI' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => resetDimension('URUN_KATEGORISI')}>
              Ürün Kategorisi
            </button>
          </div>
        </label>
        <label>
          Hesap Rolü <span style={{ color: 'var(--color-danger)' }}>*</span>
          <div style={{ display: 'flex', gap: '0.4rem', marginTop: '0.3rem' }}>
            <button type="button" className={`btn btn-sm ${baseCode === '600' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => setBaseCode('600')}>
              Satış Geliri (600)
            </button>
            <button type="button" className={`btn btn-sm ${baseCode === '621' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => setBaseCode('621')}>
              STMM Gider (621)
            </button>
            <button type="button" className={`btn btn-sm ${baseCode === '153' ? 'btn-primary' : 'btn-secondary'}`}
              disabled={!!mapping} onClick={() => setBaseCode('153')}>
              Stok (153)
            </button>
          </div>
        </label>
        <label className="form-col-span-2">
          {dimensionType === 'URUN' ? 'Ürün' : 'Ürün Kategorisi'} <span style={{ color: 'var(--color-danger)' }}>*</span>
          {dimensionType === 'URUN' ? (
            <LookupField
              options={products}
              getId={(p) => p.id!}
              columns={productLookupColumns}
              getDisplayLabel={productDisplayLabel}
              searchText={productSearchText}
              value={dimensionValueId}
              onChange={(id) => setDimensionValueId(id)}
              placeholder="Ürün seçin..."
              disabled={!!mapping}
            />
          ) : (
            <SearchableSelect
              options={categories}
              getId={(c) => c.id!}
              getLabel={(c) => c.pathLabel || c.name}
              value={dimensionValueId}
              onChange={(id) => setDimensionValueId(id)}
              placeholder="Kategori seçin..."
              disabled={!!mapping}
            />
          )}
        </label>
        <label className="form-col-span-2">
          Hedef Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={targetAccountCode}
            onChange={setTargetAccountCode}
            placeholder="Hesap planından bir hesap seçin..."
          />
          <span className="form-hint">
            Burada seçilen hesap, bu ürün/kategori {BASE_CODE_LABEL[baseCode]} için KDV oranına
            göre otomatik hesaplanan hesabın yerine geçer.
          </span>
        </label>
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={isActive} onChange={(e) => setIsActive(e.target.checked)} />
          Aktif
        </label>
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
