import { type LucideIcon } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'
import type { PartyGroup } from '../api/types'
import { DataTable, deleteWithConfirm, type ColumnDef } from './DataTable'
import { ExcelDataOperationsDropdown } from './ExcelDataOperationsDropdown'
import { Modal } from './Modal'
import { PageHeader } from './PageHeader'
import { IfPageAction } from './PermissionGuard'

/**
 * bkz. GÖREV bölüm 2 (Müşteri/Tedarikçi Grup Yönetimi). `CustomerGroupListPage`/
 * `SupplierGroupListPage` (ikisi de bu bileşenin ince birer sarmalayıcısı,
 * bkz. sales/settings/CustomerGroupListPage.tsx ve purchases/settings/
 * SupplierGroupListPage.tsx) tarafından ortak kullanılır - iş kuralları
 * (2-seviye kısıtı, yetim-önleyici silme) backend'de {@link PartyGroupService}
 * tek yerde uygular; burada yalnızca `apiBase`/etiketler farklıdır (bkz.
 * `docs/ui-patterns.md` §1 - Tek Form Kaynağı deseni, WarehouseListPage ile
 * aynı yaklaşım: satır içi ekleme yok, "+ Ekle" + Modal).
 */
export function PartyGroupListPage({
  apiBase,
  breadcrumbModule,
  title,
  itemLabel,
  icon: Icon,
  excelEntityKey,
}: {
  /** '/api/customer-groups' | '/api/supplier-groups'. */
  apiBase: string
  breadcrumbModule: string
  title: string
  itemLabel: string
  icon: LucideIcon
  /** bkz. PROGRESS madde 120 bölüm 3 - "CUSTOMER_GROUPS" | "SUPPLIER_GROUPS". */
  excelEntityKey?: string
}) {
  const [groups, setGroups] = useState<PartyGroup[]>([])
  const [editing, setEditing] = useState<PartyGroup | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<PartyGroup[]>(apiBase).then((res) => setGroups(res.data))
  }

  useEffect(load, [apiBase])

  const openNew = () => {
    setEditing(undefined)
    setModalOpen(true)
  }

  const openEdit = (group: PartyGroup) => {
    setEditing(group)
    setModalOpen(true)
  }

  const onSaved = () => {
    setModalOpen(false)
    load()
  }

  const onDelete = async (group: PartyGroup) => {
    // bkz. GÖREV bölüm 2.B.3 - Cascade Delete YOK; backend alt grubu olan bir Ana Grubu
    // 409 ile reddeder, deleteWithConfirm bunu (needsConfirmation olmadigi icin) dogrudan
    // uyari mesaji olarak gosterir.
    const ok = await deleteWithConfirm((force) => apiClient.delete(`${apiBase}/${group.id}`, { params: { force } }))
    if (ok) load()
  }

  const columns: ColumnDef<PartyGroup>[] = [
    { key: 'groupNo', header: 'Grup No', accessor: (g) => g.groupNo ?? '', filterType: 'text' },
    { key: 'name', header: 'Grup Adı', accessor: (g) => g.name, filterType: 'text' },
    {
      key: 'isMainGroup',
      header: 'Tip',
      accessor: (g) => (g.isMainGroup ? 'Ana Grup' : 'Alt Grup'),
      filterType: 'enum',
      enumOptions: ['Ana Grup', 'Alt Grup'],
      render: (g) => (
        <span className={`status-badge ${g.isMainGroup ? 'status-approved' : 'status-default'}`}>
          {g.isMainGroup ? 'Ana Grup' : 'Alt Grup'}
        </span>
      ),
    },
    { key: 'parentName', header: 'Üst Grup', accessor: (g) => g.parentName ?? '-', filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={[breadcrumbModule, 'Kurulum', title]}
        title={title}
        badge={{ icon: Icon, text: `Toplam: ${groups.length} Grup` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            {excelEntityKey && <ExcelDataOperationsDropdown entityKey={excelEntityKey} entityLabel={itemLabel} onImported={load} />}
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={openNew}>
                + Yeni {itemLabel} Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />
      <DataTable
        rows={groups}
        columns={columns}
        getRowId={(g) => g.id!}
        onEdit={openEdit}
        onDelete={onDelete}
        searchPlaceholder={`${itemLabel} ara...`}
        storageKey={`table_${apiBase.replace(/\W+/g, '_')}_v1`}
      />
      {modalOpen && (
        <Modal title={editing ? `${itemLabel} Düzenle` : `Yeni ${itemLabel}`} onClose={() => setModalOpen(false)}>
          <PartyGroupForm apiBase={apiBase} group={editing} allGroups={groups} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function PartyGroupForm({
  apiBase,
  group,
  allGroups,
  onSaved,
}: {
  apiBase: string
  group?: PartyGroup
  allGroups: PartyGroup[]
  onSaved: () => void
}) {
  const [name, setName] = useState(group?.name ?? '')
  const [isMainGroup, setIsMainGroup] = useState(group?.isMainGroup ?? true)
  const [parentId, setParentId] = useState<string>(group?.parentId != null ? String(group.parentId) : '')
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  // bkz. GÖREV bölüm 2.B.1 - "Ana Grup Mu?" isaretlenmemisse dinamik olarak Ana Grup
  // Secimi dropdown'u acilir; yalnizca sistemde tanimli Ana Gruplar listelenir (kendisi haric).
  const mainGroupOptions = allGroups.filter((g) => g.isMainGroup && g.id !== group?.id)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Grup Adı zorunludur' })
      return
    }
    if (!isMainGroup && !parentId) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Alt Grup için Ana Grup Seçimi zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        name: name.trim(),
        isMainGroup,
        parentId: isMainGroup ? null : Number(parentId),
      }
      if (group?.id) {
        await apiClient.put(`${apiBase}/${group.id}`, payload)
      } else {
        await apiClient.post(apiBase, payload)
      }
      showNotification({ type: 'success', title: 'Grup Kaydedildi', message: `${name} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Grup Kaydedilemedi', message: err.response?.data?.message ?? 'Grup kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Grup No
          <input value={group?.groupNo ?? 'Kaydedilince otomatik verilir'} disabled readOnly />
        </label>
        <label className="form-col-span-2">
          Grup Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={name} onChange={(e) => setName(e.target.value)} required />
        </label>
        <label className="field-checkbox form-col-span-2">
          <input
            type="checkbox"
            checked={isMainGroup}
            onChange={(e) => setIsMainGroup(e.target.checked)}
            // bkz. GÖREV bölüm 2.B.2 - alt grubu olan bir Ana Grubun bayragi kaldirilamaz;
            // bu istemci-tarafi ipucu (nihai kural her zaman sunucuda da zorlanir).
            disabled={Boolean(group?.id) && Boolean(group?.isMainGroup) && allGroups.some((g) => g.parentId === group?.id)}
          />
          Ana Grup Mu?
        </label>
        {!isMainGroup && (
          <label className="form-col-span-2">
            Ana Grup Seçimi <span style={{ color: 'var(--color-danger)' }}>*</span>
            <select value={parentId} onChange={(e) => setParentId(e.target.value)} required>
              <option value="">Seçiniz</option>
              {mainGroupOptions.map((g) => (
                <option key={g.id} value={g.id}>
                  {g.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={saving}>
          Kaydet
        </button>
      </div>
    </form>
  )
}
