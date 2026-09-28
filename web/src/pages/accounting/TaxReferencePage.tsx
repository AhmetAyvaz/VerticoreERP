import { FileSpreadsheet } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'
import { useNotification } from '../../layout/NotificationContext'

interface TaxCode {
  id?: number
  code: string
  name: string
  isActive: boolean
  [extra: string]: unknown
}

interface FieldSpec {
  key: string
  label: string
  type: 'text' | 'number' | 'select'
  options?: { value: string; label: string }[]
  required?: boolean
  hint?: string
}

interface TabSpec {
  id: string
  label: string
  endpoint: string
  itemLabel: string
  fields: FieldSpec[]
  initial: Record<string, unknown>
}

const TABS: TabSpec[] = [
  {
    id: 'withholding',
    label: 'KDV Tevkifat Kodları',
    endpoint: '/api/accounting/tax-reference/withholding-codes',
    itemLabel: 'Tevkifat Kodu',
    fields: [
      { key: 'code', label: 'Kod', type: 'text', required: true, hint: 'GİB tevkifat kodu (601, 602 ...)' },
      { key: 'name', label: 'Ad', type: 'text', required: true },
      { key: 'numerator', label: 'Kesir Payı', type: 'number', required: true, hint: 'Örn. 7/10 için 7' },
      { key: 'denominator', label: 'Kesir Paydası', type: 'number', required: true },
    ],
    initial: { denominator: 10, isActive: true },
  },
  {
    id: 'exemption',
    label: 'İstisna Nedenleri',
    endpoint: '/api/accounting/tax-reference/exemption-reasons',
    itemLabel: 'İstisna Nedeni',
    fields: [
      { key: 'code', label: 'Kod', type: 'text', required: true, hint: 'GİB istisna kodu (301, 350 ...)' },
      { key: 'name', label: 'Ad', type: 'text', required: true },
      {
        key: 'appliesTo',
        label: 'Uygulandığı Tür',
        type: 'select',
        options: [
          { value: 'ISTISNA', label: 'İstisna' },
          { value: 'IHRACAT', label: 'İhracat' },
          { value: 'OZELMATRAH', label: 'Özel Matrah' },
          { value: 'TEVKIFAT', label: 'Tevkifat' },
        ],
      },
    ],
    initial: { appliesTo: 'ISTISNA', isActive: true },
  },
  {
    id: 'income-tax',
    label: 'Gelir Vergisi Stopaj Kodları',
    endpoint: '/api/accounting/tax-reference/income-tax-codes',
    itemLabel: 'Stopaj Kodu',
    fields: [
      { key: 'code', label: 'Kod', type: 'text', required: true },
      { key: 'name', label: 'Ad', type: 'text', required: true },
      { key: 'ratePercent', label: 'Stopaj Oranı (%)', type: 'number', required: true },
      {
        key: 'receiptType',
        label: 'Varsayılan Olduğu Makbuz',
        type: 'select',
        hint: 'Makbuzda oran girilmezse bu türün varsayılan kodunun oranı kullanılır.',
        options: [
          { value: '', label: 'Varsayılan değil' },
          { value: 'SMM', label: 'Serbest Meslek Makbuzu' },
          { value: 'MUSTAHSIL', label: 'Müstahsil Makbuzu' },
        ],
      },
    ],
    initial: { receiptType: '', isActive: true },
  },
]

/** Muhasebe > Kurulum > Vergi Kodları: KDV tevkifat kodları, istisna nedenleri ve gelir vergisi stopaj kodları (şirket seviyesi). */
export function TaxReferencePage() {
  const [active, setActive] = useState(TABS[0].id)
  const tab = TABS.find((t) => t.id === active)!
  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Kurulum', 'Vergi Kodları']}
        title="Vergi Kodları"
        badge={{ icon: FileSpreadsheet, text: tab.label }}
      />
      <div className="pill-tabs" style={{ marginBottom: '0.9rem' }}>
        {TABS.map((t) => (
          <button
            key={t.id}
            type="button"
            className={`pill-tab${t.id === active ? ' pill-tab-active' : ''}`}
            onClick={() => setActive(t.id)}
          >
            {t.label}
          </button>
        ))}
      </div>
      <TaxCodeTab key={tab.id} spec={tab} />
    </div>
  )
}

function TaxCodeTab({ spec }: { spec: TabSpec }) {
  const [rows, setRows] = useState<TaxCode[]>([])
  const [editing, setEditing] = useState<TaxCode | 'new' | undefined>(undefined)

  const load = () => {
    apiClient.get<TaxCode[]>(spec.endpoint, { params: { activeOnly: false } }).then((res) => setRows(res.data))
  }
  useEffect(load, [spec.endpoint])

  const columns: ColumnDef<TaxCode>[] = [
    ...spec.fields.map((f) => ({
      key: f.key,
      header: f.label,
      accessor: (r: TaxCode) => String(f.type === 'select' ? f.options?.find((o) => o.value === String(r[f.key] ?? ''))?.label ?? r[f.key] ?? '' : r[f.key] ?? ''),
      filterType: 'text' as const,
    })),
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (r) => (r.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '110px',
    },
  ]

  return (
    <div>
      <IfPageAction action="CREATE">
        <button type="button" className="btn btn-primary" style={{ marginBottom: 'var(--space-3)' }} onClick={() => setEditing('new')}>
          + Yeni {spec.itemLabel}
        </button>
      </IfPageAction>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.id!}
        onEdit={setEditing}
        searchPlaceholder="Ara..."
        storageKey={`table_tax_reference_${spec.id}_v1`}
      />
      {editing && (
        <Modal title={editing === 'new' ? `Yeni ${spec.itemLabel}` : `${spec.itemLabel} Düzenle`} onClose={() => setEditing(undefined)}>
          <TaxCodeForm
            spec={spec}
            item={editing === 'new' ? undefined : editing}
            onSaved={() => {
              setEditing(undefined)
              load()
            }}
          />
        </Modal>
      )}
    </div>
  )
}

function TaxCodeForm({ spec, item, onSaved }: { spec: TabSpec; item?: TaxCode; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [form, setForm] = useState<Record<string, unknown>>({ ...spec.initial, ...(item ?? {}) })
  const [saving, setSaving] = useState(false)
  const set = (key: string, value: unknown) => setForm((f) => ({ ...f, [key]: value }))

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      const payload: Record<string, unknown> = { ...form }
      spec.fields.filter((f) => f.type === 'number').forEach((f) => (payload[f.key] = Number(form[f.key])))
      await apiClient.post(spec.endpoint, payload)
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${String(form.code)} kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Kayıt yapılamadı' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        {spec.fields.map((f) => (
          <label key={f.key} className={f.key === 'name' ? 'form-col-span-2' : undefined}>
            {f.label} {f.required && <span style={{ color: 'var(--color-danger)' }}>*</span>}
            {f.type === 'select' ? (
              <select value={String(form[f.key] ?? '')} onChange={(e) => set(f.key, e.target.value)}>
                {f.options?.map((o) => (
                  <option key={o.value} value={o.value}>{o.label}</option>
                ))}
              </select>
            ) : (
              <input
                type={f.type}
                step={f.type === 'number' ? 'any' : undefined}
                value={String(form[f.key] ?? '')}
                onChange={(e) => set(f.key, e.target.value)}
                required={f.required}
              />
            )}
            {f.hint && <span className="form-hint">{f.hint}</span>}
          </label>
        ))}
        <label className="field-checkbox form-col-span-2">
          <input type="checkbox" checked={Boolean(form.isActive)} onChange={(e) => set('isActive', e.target.checked)} />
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
