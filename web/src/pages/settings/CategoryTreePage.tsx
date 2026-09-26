import { confirmDialog, alertDialog } from '../../components/ConfirmDialog'
import { CheckCircle2, ChevronRight, ListTree, Pencil, Plus, Power, Sigma, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { Category, CategoryRollup } from '../../api/types'
import { ExcelDataOperationsDropdown } from '../../components/ExcelDataOperationsDropdown'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

const API_BASE = '/api/inventory/categories'

/**
 * bkz. GÖREV bölüm 3 (STOK &gt; Kurulum &gt; Kategori İlişki Listesi - Sınırsız
 * Hiyerarşi / Tree View). Backend'in ID tabanlı `path`i (bkz. Category entity)
 * bu ekranda hiç görünmez - ağaç, düz listeden (`parentId`) istemci
 * tarafında kurulur; insan-okur tam yol (`pathLabel`) yalnızca Ürün Kartı/
 * Fatura seçim ekranlarındaki Autocomplete için kullanılır (bkz.
 * `useCategoryOptions` benzeri tüketiciler, `/api/config/categories`).
 */
export function CategoryTreePage() {
  const [categories, setCategories] = useState<Category[]>([])
  const [expanded, setExpanded] = useState<Set<number>>(new Set())
  const [modalState, setModalState] = useState<{ mode: 'create' | 'edit'; parentId: number | null; category?: Category } | null>(
    null,
  )
  const [rollups, setRollups] = useState<Record<number, CategoryRollup>>({})
  const [dragId, setDragId] = useState<number | null>(null)

  const load = () => {
    apiClient.get<Category[]>(API_BASE).then((res) => setCategories(res.data))
  }

  useEffect(load, [])

  const childrenByParent = useMemo(() => {
    const map = new Map<number | 'root', Category[]>()
    for (const c of categories) {
      const key = c.parentId ?? 'root'
      if (!map.has(key)) map.set(key, [])
      map.get(key)!.push(c)
    }
    for (const list of map.values()) {
      list.sort((a, b) => a.name.localeCompare(b.name, 'tr'))
    }
    return map
  }, [categories])

  const toggle = (id: number) => {
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  const openCreate = (parentId: number | null) => {
    setModalState({ mode: 'create', parentId })
  }

  const openEdit = (category: Category) => {
    setModalState({ mode: 'edit', parentId: category.parentId ?? null, category })
  }

  const onSaved = () => {
    setModalState(null)
    load()
  }

  // bkz. GÖREV bölüm 3.C.2 - Sil ONCE denenir (guard'a takilirsa - alt kategori/aktif urun/
  // gecmis hareket - backend 409 dondurur), reddedilirse kullaniciya Pasife Al alternatifi sunulur.
  const onDeleteOrDeactivate = async (category: Category) => {
    try {
      await apiClient.delete(`${API_BASE}/${category.id}`)
      load()
      return
    } catch (err: any) {
      const message = err?.response?.data?.message ?? 'Kategori silinemedi.'
      if (err?.response?.status === 409) {
        const wantsDeactivate = await confirmDialog(message + '\n\nBunun yerine Pasife almak ister misiniz?')
        if (wantsDeactivate) {
          await apiClient.put(`${API_BASE}/${category.id}/status`, { status: false })
          load()
        }
        return
      }
      void alertDialog(message)
    }
  }

  const onToggleStatus = async (category: Category) => {
    await apiClient.put(`${API_BASE}/${category.id}/status`, { status: !category.status })
    load()
  }

  const loadRollup = async (id: number) => {
    const res = await apiClient.get<CategoryRollup>(`${API_BASE}/${id}/rollup`)
    setRollups((prev) => ({ ...prev, [id]: res.data }))
  }

  // bkz. GÖREV bölüm 3.B.1 (Drag & Drop) - native HTML5 DnD (DataTable'in kolon
  // surukle-birakiyla ayni desen). Dongusel-baglanti kontrolu SUNUCUDA yapilir
  // (bkz. CategoryService.doReparent) - burada yalnizca istek gonderilir, 400/409
  // donerse kullaniciya mesaj gosterilir.
  const onDrop = async (targetParentId: number | null) => {
    if (dragId == null || dragId === targetParentId) {
      setDragId(null);
      return
    }
    const dragged = dragId
    setDragId(null)
    try {
      await apiClient.put(`${API_BASE}/${dragged}/reparent`, { parentId: targetParentId })
      load()
    } catch (err: any) {
      void alertDialog(err?.response?.data?.message ?? 'Kategori taşınamadı.')
    }
  }

  const roots = childrenByParent.get('root') ?? []

  return (
    <div>
      <PageHeader
        breadcrumb={['Stok Yönetimi', 'Kurulum', 'Kategori İlişki Listesi']}
        title="Kategori İlişki Listesi"
        badge={{ icon: ListTree, text: `Toplam: ${categories.length} Kategori` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
            <ExcelDataOperationsDropdown entityKey="CATEGORIES" entityLabel="Kategori" onImported={load} />
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => openCreate(null)}>
                + Yeni Kök Kategori Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />
      <div className="card">
        <div
          className="category-tree-root-drop"
          onDragOver={(e) => e.preventDefault()}
          onDrop={() => onDrop(null)}
          title="Kök seviyeye taşımak için buraya bırakın"
        >
          {roots.length === 0 && <p className="form-hint">Henüz kategori tanımlanmadı.</p>}
          {roots.map((c) => (
            <CategoryTreeNode
              key={c.id}
              category={c}
              depth={0}
              childrenByParent={childrenByParent}
              expanded={expanded}
              onToggle={toggle}
              onAddChild={openCreate}
              onEdit={openEdit}
              onDelete={onDeleteOrDeactivate}
              onToggleStatus={onToggleStatus}
              rollups={rollups}
              onLoadRollup={loadRollup}
              dragId={dragId}
              setDragId={setDragId}
              onDrop={onDrop}
            />
          ))}
        </div>
      </div>
      {modalState && (
        <Modal
          title={modalState.mode === 'create' ? 'Yeni Kategori' : 'Kategori Düzenle'}
          onClose={() => setModalState(null)}
        >
          <CategoryForm
            mode={modalState.mode}
            parentId={modalState.parentId}
            category={modalState.category}
            allCategories={categories}
            onSaved={onSaved}
          />
        </Modal>
      )}
    </div>
  )
}

function CategoryTreeNode({
  category,
  depth,
  childrenByParent,
  expanded,
  onToggle,
  onAddChild,
  onEdit,
  onDelete,
  onToggleStatus,
  rollups,
  onLoadRollup,
  dragId,
  setDragId,
  onDrop,
}: {
  category: Category
  depth: number
  childrenByParent: Map<number | 'root', Category[]>
  expanded: Set<number>
  onToggle: (id: number) => void
  onAddChild: (parentId: number) => void
  onEdit: (category: Category) => void
  onDelete: (category: Category) => void
  onToggleStatus: (category: Category) => void
  rollups: Record<number, CategoryRollup>
  onLoadRollup: (id: number) => void
  dragId: number | null
  setDragId: (id: number | null) => void
  onDrop: (targetParentId: number | null) => void
}) {
  const id = category.id!
  const children = childrenByParent.get(id) ?? []
  const hasChildren = children.length > 0
  const isOpen = expanded.has(id)
  const rollup = rollups[id]

  return (
    <div>
      <div
        className={`category-tree-row${dragId === id ? ' category-tree-row-dragging' : ''}`}
        style={{ paddingLeft: `${depth * 24 + 8}px` }}
        draggable
        onDragStart={() => setDragId(id)}
        onDragOver={(e) => e.preventDefault()}
        onDrop={(e) => {
          e.stopPropagation()
          onDrop(id)
        }}
      >
        <button
          type="button"
          className="category-tree-toggle"
          onClick={() => onToggle(id)}
          disabled={!hasChildren}
          aria-label={isOpen ? 'Daralt' : 'Genişlet'}
        >
          {hasChildren && <ChevronRight size={14} className={isOpen ? 'category-tree-chevron-open' : ''} />}
        </button>
        <span className="category-tree-name">
          {category.name}
          {category.code && <span className="form-hint" style={{ marginLeft: 'var(--space-2)' }}>({category.code})</span>}
        </span>
        <span className={`status-badge ${category.status === false ? 'status-default' : 'status-approved'}`}>
          {category.status === false ? 'Pasif' : 'Aktif'}
        </span>
        {rollup && (
          <span className="form-hint category-tree-rollup">
            Toplam Stok: {rollup.totalStockWithDescendants} ({rollup.productCount} urun)
          </span>
        )}
        <span className="category-tree-actions">
          <button type="button" className="btn btn-secondary btn-sm" title="Stok Özeti (Recursive CTE)" onClick={() => onLoadRollup(id)}>
            <Sigma size={13} />
          </button>
          <button type="button" className="btn btn-secondary btn-sm" title="Alt Kategori Ekle" onClick={() => onAddChild(id)}>
            <Plus size={13} />
          </button>
          <button type="button" className="btn btn-secondary btn-sm" title="Düzenle" onClick={() => onEdit(category)}>
            <Pencil size={13} />
          </button>
          <button type="button" className="btn btn-secondary btn-sm" title={category.status === false ? 'Aktife Al' : 'Pasife Al'} onClick={() => onToggleStatus(category)}>
            {category.status === false ? <CheckCircle2 size={13} /> : <Power size={13} />}
          </button>
          <button type="button" className="btn btn-danger btn-sm" title="Sil" onClick={() => onDelete(category)}>
            <Trash2 size={13} />
          </button>
        </span>
      </div>
      {isOpen &&
        children.map((child) => (
          <CategoryTreeNode
            key={child.id}
            category={child}
            depth={depth + 1}
            childrenByParent={childrenByParent}
            expanded={expanded}
            onToggle={onToggle}
            onAddChild={onAddChild}
            onEdit={onEdit}
            onDelete={onDelete}
            onToggleStatus={onToggleStatus}
            rollups={rollups}
            onLoadRollup={onLoadRollup}
            dragId={dragId}
            setDragId={setDragId}
            onDrop={onDrop}
          />
        ))}
    </div>
  )
}

function CategoryForm({
  mode,
  parentId,
  category,
  allCategories,
  onSaved,
}: {
  mode: 'create' | 'edit'
  parentId: number | null
  category?: Category
  allCategories: Category[]
  onSaved: () => void
}) {
  const [name, setName] = useState(category?.name ?? '')
  const [code, setCode] = useState(category?.code ?? '')
  const [selectedParentId, setSelectedParentId] = useState<string>(parentId != null ? String(parentId) : '')
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  // bkz. GÖREV bölüm 3.C.1 - dongusel baglanti son savunmasi sunucuda; burada yalnizca
  // kendisi disari birakilir (istemci-tarafi kolaylik, kesin kural degil).
  const parentOptions = allCategories.filter((c) => c.id !== category?.id)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kategori Adı zorunludur' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        name: name.trim(),
        code: code.trim() || undefined,
        parentId: selectedParentId ? Number(selectedParentId) : null,
      }
      if (mode === 'edit' && category?.id) {
        await apiClient.put(`${API_BASE}/${category.id}`, payload)
      } else {
        await apiClient.post(API_BASE, payload)
      }
      showNotification({ type: 'success', title: 'Kategori Kaydedildi', message: `${name.trim()} başarıyla kaydedildi.` })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kategori Kaydedilemedi', message: err.response?.data?.message ?? 'Kategori kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label>
          Kategori Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input value={name} onChange={(e) => setName(e.target.value)} required autoFocus />
        </label>
        <label>
          Kategori Kodu
          <input
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
            placeholder="örn. GID"
            maxLength={20}
            title="Numaratör önek tokeni {CATEGORY_CODE} bu değeri kullanır (orn. Barkod üretiminde)."
          />
        </label>
        <label className="form-col-span-2">
          Üst Kategori
          <select value={selectedParentId} onChange={(e) => setSelectedParentId(e.target.value)}>
            <option value="">(Kök seviye - üst kategori yok)</option>
            {parentOptions.map((c) => (
              <option key={c.id} value={c.id}>
                {c.pathLabel || c.name}
              </option>
            ))}
          </select>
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
