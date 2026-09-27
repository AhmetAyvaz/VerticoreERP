import { Package, Pencil, Trash2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import { DataTable, type ColumnDef } from '../components/DataTable'
import { Modal } from '../components/Modal'
import { PageHeader } from '../components/PageHeader'
import { confirmDialog } from '../components/ConfirmDialog'
import { useNotification } from '../layout/NotificationContext'
import { MODULE_LABEL } from './platformLabels'

interface Plan { code: string; name: string; description: string | null; modules: string[]; parameters: Record<string, string> }
type Form = { code: string; name: string; description: string; modules: string[]; parameters: { key: string; value: string }[] }

const blank = (): Form => ({ code: '', name: '', description: '', modules: [], parameters: [] })
const errMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

/** Paket Oluşturucu: modül seti + isteğe bağlı varsayılan parametre değeri taşıyan paketler (Temel/Profesyonel/Kurumsal vb.). */
export function PlatformPlansPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Plan[]>([])
  const [open, setOpen] = useState(false)
  const [editingCode, setEditingCode] = useState<string | null>(null)
  const [form, setForm] = useState<Form>(blank())

  const load = useCallback(() => {
    apiClient.get<Plan[]>('/api/platform/plans').then((r) => setRows(r.data))
  }, [])
  useEffect(load, [load])

  const openCreate = () => {
    setEditingCode(null)
    setForm(blank())
    setOpen(true)
  }
  const openEdit = (p: Plan) => {
    setEditingCode(p.code)
    setForm({ code: p.code, name: p.name, description: p.description ?? '', modules: p.modules, parameters: Object.entries(p.parameters).map(([key, value]) => ({ key, value })) })
    setOpen(true)
  }

  const toggleModule = (m: string) =>
    setForm((f) => ({ ...f, modules: f.modules.includes(m) ? f.modules.filter((x) => x !== m) : [...f.modules, m] }))

  const save = async () => {
    const payload = {
      code: form.code.trim().toUpperCase(),
      name: form.name.trim(),
      description: form.description.trim() || null,
      modules: form.modules,
      parameters: Object.fromEntries(form.parameters.filter((p) => p.key.trim()).map((p) => [p.key.trim(), p.value])),
    }
    try {
      if (editingCode) {
        await apiClient.put(`/api/platform/plans/${editingCode}`, payload)
      } else {
        await apiClient.post('/api/platform/plans', payload)
      }
      setOpen(false)
      load()
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${payload.name} paketi kaydedildi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: errMsg(e, 'Paket kaydedilemedi.') })
    }
  }

  const remove = async (p: Plan) => {
    if (!(await confirmDialog(`"${p.name}" paketini silmek istediğinize emin misiniz?`))) return
    try {
      await apiClient.delete(`/api/platform/plans/${p.code}`)
      load()
      showNotification({ type: 'success', title: 'Silindi', message: `${p.name} paketi silindi.` })
    } catch (e) {
      showNotification({ type: 'error', title: 'Silinemedi', message: errMsg(e, 'Bu paket bir şirkette kullanımda olabilir.') })
    }
  }

  const columns: ColumnDef<Plan>[] = [
    { key: 'name', header: 'Paket', accessor: (p) => p.name, filterType: 'text', searchable: true, render: (p) => (
      <div>
        <strong>{p.name}</strong> <code style={{ fontSize: '0.72rem', color: 'var(--color-text-muted)' }}>{p.code}</code>
        {p.description && <div className="form-hint">{p.description}</div>}
      </div>
    ) },
    { key: 'modules', header: 'Modüller', accessor: (p) => p.modules.map((m) => MODULE_LABEL[m] ?? m).join(', '), filterType: 'text' },
    { key: 'params', header: 'Parametre Varsayılanı', accessor: (p) => String(Object.keys(p.parameters).length), filterType: 'text', width: '160px', render: (p) => (Object.keys(p.parameters).length ? `${Object.keys(p.parameters).length} parametre` : '—') },
  ]

  return (
    <div className="page">
      <PageHeader
        breadcrumb={['Platform', 'Paketler']}
        title="Paketler"
        subtitle="Şirketlere uygulanan modül + varsayılan parametre setleri. Bir şirkete paket uygulamak için Şirketler > Paket & Erişim'i kullanın."
        badge={{ icon: Package, text: `${rows.length} paket` }}
        actions={<button type="button" className="btn btn-primary" onClick={openCreate}>+ Paket Oluştur</button>}
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(p) => p.code}
        searchPlaceholder="Paket ara..."
        storageKey="table_platform_plans_v1"
        emptyMessage="Henüz paket tanımlanmadı."
        renderRowActions={(p) => (
          <>
            <button type="button" title="Düzenle" onClick={() => openEdit(p)}>
              <Pencil size={16} />
            </button>
            <button type="button" title="Sil" onClick={() => remove(p)}>
              <Trash2 size={16} />
            </button>
          </>
        )}
      />

      {open && (
        <Modal title={editingCode ? `Paketi Düzenle — ${form.name}` : 'Yeni Paket Oluştur'} onClose={() => setOpen(false)}>
          <div className="form-grid-2">
            <label>
              Paket Kodu {editingCode && <span className="form-hint">(değiştirilemez)</span>}
              <input
                value={form.code}
                disabled={!!editingCode}
                onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, '') })}
                placeholder="ör. KOBI_PLUS"
              />
            </label>
            <label>
              Paket Adı
              <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="ör. KOBİ Plus" />
            </label>
            <label className="form-col-span-2">
              Açıklama
              <input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} placeholder="Müşteriye/ekibe gösterilecek kısa açıklama" />
            </label>
          </div>

          <div className="form-hint" style={{ marginTop: '0.75rem', marginBottom: '0.3rem' }}>Modüller</div>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(160px, 1fr))', gap: '0.4rem' }}>
            {Object.entries(MODULE_LABEL).map(([key, label]) => (
              <label key={key} className="field-checkbox">
                <input type="checkbox" checked={form.modules.includes(key)} onChange={() => toggleModule(key)} />
                {label}
              </label>
            ))}
          </div>

          <div className="form-hint" style={{ marginTop: '0.75rem', marginBottom: '0.3rem' }}>
            Varsayılan Parametreler (isteğe bağlı) — paket uygulandığında bu değerler şirkete yazılır.
          </div>
          {form.parameters.map((p, i) => (
            <div key={i} style={{ display: 'flex', gap: '0.4rem', marginBottom: '0.3rem' }}>
              <input
                placeholder="Parametre anahtarı (ör. SALES_INV_DEFAULT_DUE_DAYS)"
                value={p.key}
                onChange={(e) => setForm({ ...form, parameters: form.parameters.map((x, j) => (j === i ? { ...x, key: e.target.value } : x)) })}
                style={{ flex: 2 }}
              />
              <input
                placeholder="Değer"
                value={p.value}
                onChange={(e) => setForm({ ...form, parameters: form.parameters.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)) })}
                style={{ flex: 1 }}
              />
              <button type="button" className="btn btn-secondary" onClick={() => setForm({ ...form, parameters: form.parameters.filter((_, j) => j !== i) })}>Kaldır</button>
            </div>
          ))}
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setForm({ ...form, parameters: [...form.parameters, { key: '', value: '' }] })}>
            + Parametre Ekle
          </button>
          <span className="form-hint" style={{ display: 'block', marginTop: '0.3rem' }}>
            Anahtar, ilgili şirket ekranındaki (ör. Stok/Satış Ayarları) sistem parametresi koduyla aynı olmalıdır.
          </span>

          <div className="card-actions" style={{ marginTop: '1rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setOpen(false)}>Vazgeç</button>
            <button type="button" className="btn btn-primary" disabled={!form.code.trim() || !form.name.trim() || form.modules.length === 0} onClick={save}>
              Kaydet
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
