import { Ruler } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Unit } from '../../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama" (Stok > Tanımlamalar). Ürün
 * formundaki serbest-metin birim kodu girişleri (Alternatif Birimler tablosu, eski sabit İkincil
 * Birim listesi) artık bu merkezi katalogdan seçilir - `ProductTypeListPage.tsx` ile AYNI desen
 * (düz tanım listesi, fiziksel silme yok, yalnızca Aktif/Pasif).
 */
export function UnitListPage() {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<Unit[]>([])
  const [editing, setEditing] = useState<Unit | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<Unit[]>('/api/inventory/units').then((res) => setRows(res.data))
  }

  useEffect(load, [])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }
  const openEdit = (u: Unit) => {
    setEditing(u)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (u: Unit) => {
    if (u.isSystem) {
      showNotification({ type: 'warning', title: 'Silinemez', message: 'Çekirdek birim silinemez, Pasife Al kullanın.' })
      return
    }
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/inventory/units/${u.id}`))
    if (ok) load()
  }

  const toggleStatus = async (u: Unit) => {
    await apiClient.put(`/api/inventory/units/${u.id}/status`, { isActive: !u.isActive })
    load()
  }

  const columns: ColumnDef<Unit>[] = [
    { key: 'unitNo', header: 'Birim Kodu', accessor: (u) => u.unitNo ?? '', filterType: 'text', width: '130px' },
    { key: 'code', header: 'Birim Kısaltması', accessor: (u) => u.code, filterType: 'text', width: '170px' },
    {
      key: 'name',
      header: 'Birim Adı',
      accessor: (u) => u.name,
      filterType: 'text',
      render: (u) => (
        <span>
          {u.name}
          {u.isSystem && (
            <span className="status-badge status-default" style={{ marginLeft: '0.4rem', fontSize: '0.7rem' }}>
              ÇEKİRDEK
            </span>
          )}
        </span>
      ),
    },
    {
      key: 'isActive',
      header: 'Durum',
      accessor: (u) => (u.isActive ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      width: '120px',
      render: (u) => (
        <button
          type="button"
          className={`status-badge ${u.isActive ? 'status-approved' : 'status-cancelled'}`}
          onClick={() => toggleStatus(u)}
          title="Durumu değiştir"
        >
          {u.isActive ? 'Aktif' : 'Pasif'}
        </button>
      ),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Tanımlamalar', 'Birim Tanımlama']}
        title="Birim Tanımlama"
        badge={{ icon: Ruler, text: `Toplam: ${rows.length} Birim` }}
        actions={
          <button type="button" className="btn btn-primary" onClick={openNew}>
            + Yeni Birim Ekle
          </button>
        }
      />
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(u) => u.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder="Birim ara..."
        storageKey="table_units_v1"
      />
      {modalOpen && (
        <Modal title={editing ? 'Birim Düzenle' : 'Yeni Birim'} onClose={() => setModalOpen(false)}>
          <UnitForm unit={editing} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function UnitForm({ unit, onSaved }: { unit?: Unit; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [code, setCode] = useState(unit?.code ?? '')
  const [name, setName] = useState(unit?.name ?? '')
  const [isActive, setIsActive] = useState(unit?.isActive ?? true)
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!code.trim() || !name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Birim Kısaltması ve Birim Adı zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        code: code.trim().toUpperCase(),
        name: name.trim(),
        isActive,
      }
      if (unit?.id) {
        await apiClient.put(`/api/inventory/units/${unit.id}`, payload)
      } else {
        await apiClient.post('/api/inventory/units', payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${name} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Birim kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Birim Kodu
          <input value={unit?.unitNo ?? 'Kaydedilince otomatik verilir'} disabled readOnly />
        </label>
        <label>
          Birim Kısaltması <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
            required
            disabled={unit?.isSystem}
            placeholder="Örn. KOLI"
          />
        </label>
        <label>
          Birim Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={name} onChange={(e) => setName(e.target.value)} required />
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
