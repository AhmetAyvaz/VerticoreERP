import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useMemo, useState } from 'react'
import { ChevronDown, ChevronRight, Plus, ShieldCheck, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { AppRole, PermissionNode } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { IfPageAction } from '../../components/PermissionGuard'

const LEVEL_LABELS: Record<string, string> = { MODULE: 'Modül', PAGE: 'Sayfa', TAB: 'Sekme/Bölüm', BUTTON: 'Buton/Aksiyon' }

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.B - "Rol ve İzin Yönetimi (/roles)": Ağaç Yapılı İzin Matrisi (4
 * hiyerarşik seviye: Modül -&gt; Sayfa -&gt; Sekme/Bölüm -&gt; Buton/Aksiyon).
 */
export function RoleListPage() {
  const [roles, setRoles] = useState<AppRole[]>([])
  const [permissions, setPermissions] = useState<PermissionNode[]>([])
  const [selectedRoleId, setSelectedRoleId] = useState<number | null>(null)
  const [checked, setChecked] = useState<Set<string>>(new Set())
  const [expanded, setExpanded] = useState<Set<number>>(new Set())
  const [saving, setSaving] = useState(false)
  const [newRoleModal, setNewRoleModal] = useState(false)
  const [newRoleName, setNewRoleName] = useState('')
  const [newRoleDescription, setNewRoleDescription] = useState('')
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<AppRole[]>('/api/roles').then((res) => {
      setRoles(res.data)
      if (!selectedRoleId && res.data.length > 0) setSelectedRoleId(res.data[0].id!)
    })
  }

  useEffect(() => {
    load()
    apiClient.get<PermissionNode[]>('/api/permissions').then((res) => setPermissions(res.data))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const selectedRole = roles.find((r) => r.id === selectedRoleId)

  useEffect(() => {
    setChecked(new Set(selectedRole?.permissionKeys ?? []))
  }, [selectedRole])

  const childrenOf = (parentId: number | null) => permissions.filter((p) => (p.parentId ?? null) === parentId).sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
  const descendantsOf = (node: PermissionNode): PermissionNode[] => {
    const direct = childrenOf(node.id)
    return direct.flatMap((c) => [c, ...descendantsOf(c)])
  }

  const toggleExpand = (id: number) => {
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  // madde 242 adım 4 - yetki kuralı (backend UserPermissionService ile AYNI): MODÜL işareti modüldeki her ekranı ve
  // butonu verir; bir BUTON işareti o ekranı görüntülemeyi de içerir. Bunlar ağaçta "dolaylı" (işaretli, pasif) görünür
  // - admin fiilen neyin verildiğini görür, kaydedilen yalnızca açıkça işaretlenenlerdir.
  const implied = useMemo(() => {
    const byKey = new Map(permissions.map((p) => [p.key, p]))
    const byId = new Map(permissions.map((p) => [p.id, p]))
    const out = new Map<string, string>()
    for (const key of checked) {
      const node = byKey.get(key)
      if (!node) continue
      if (node.level === 'MODULE') {
        for (const d of descendantsOf(node)) if (!checked.has(d.key)) out.set(d.key, `"${node.label}" modülü ile verildi`)
      } else if (node.level === 'BUTTON' && node.parentId != null) {
        const parent = byId.get(node.parentId)
        if (parent && !checked.has(parent.key) && !out.has(parent.key)) out.set(parent.key, 'Bir buton izni ekranı görüntülemeyi içerir')
      }
    }
    return out
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [checked, permissions])

  const isChecked = (node: PermissionNode) => checked.has(node.key) || implied.has(node.key)
  const toggleNode = (node: PermissionNode) => {
    setChecked((prev) => {
      const next = new Set(prev)
      const willCheck = !next.has(node.key)
      if (willCheck) {
        next.add(node.key)
      } else {
        next.delete(node.key)
        // bkz. GÖREV bölüm 9.B - bir üst seviyeyi kapatmak (ör. Sayfa) altındaki TÜM
        // alt düğümleri (Sekme/Buton) de mantıksal olarak erişilemez kılar.
        for (const d of descendantsOf(node)) next.delete(d.key)
      }
      return next
    })
  }

  const savePermissions = async () => {
    if (!selectedRoleId) return
    setSaving(true)
    try {
      const permissionIds = permissions.filter((p) => checked.has(p.key)).map((p) => p.id)
      await apiClient.put(`/api/roles/${selectedRoleId}/permissions`, { permissionIds })
      showNotification({ type: 'success', title: 'İzinler Kaydedildi', message: `${selectedRole?.name} rolünün izinleri güncellendi.` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İzinler Kaydedilemedi', message: err.response?.data?.message ?? 'İzinler kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const createRole = async () => {
    if (!newRoleName.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Rol adı zorunludur' })
      return
    }
    try {
      const res = await apiClient.post<AppRole>('/api/roles', { code: newRoleName, name: newRoleName, description: newRoleDescription })
      showNotification({ type: 'success', title: 'Rol Oluşturuldu', message: `${newRoleName} rolü oluşturuldu.` })
      setNewRoleModal(false)
      setNewRoleName('')
      setNewRoleDescription('')
      setSelectedRoleId(res.data.id!)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Rol Oluşturulamadı', message: err.response?.data?.message ?? 'Rol oluşturulamadı' })
    }
  }

  const deleteRole = async (role: AppRole) => {
    if (!await confirmDialog(`${role.name} rolü silinsin mi?`)) return
    try {
      await apiClient.delete(`/api/roles/${role.id}`)
      showNotification({ type: 'success', title: 'Rol Silindi', message: `${role.name} rolü silindi.` })
      setSelectedRoleId(null)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Rol Silinemedi', message: err.response?.data?.message ?? 'Rol silinemedi' })
    }
  }

  const renderNode = (node: PermissionNode, depth: number) => {
    const children = childrenOf(node.id)
    const hasChildren = children.length > 0
    const isOpen = expanded.has(node.id)
    return (
      <div key={node.id}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.4rem', padding: '0.3rem 0', paddingLeft: `${depth * 1.5}rem` }}>
          {hasChildren ? (
            <button type="button" onClick={() => toggleExpand(node.id)} style={{ background: 'none', border: 'none', cursor: 'pointer', padding: 0 }}>
              {isOpen ? <ChevronDown size={14} /> : <ChevronRight size={14} />}
            </button>
          ) : (
            <span style={{ width: 14, display: 'inline-block' }} />
          )}
          <label className="field-checkbox" style={{ margin: 0 }}>
            <input
              type="checkbox"
              checked={isChecked(node)}
              onChange={() => toggleNode(node)}
              disabled={!selectedRole || (selectedRole.isSystem === true && selectedRole.code === 'ADMIN') || implied.has(node.key)}
              title={implied.get(node.key)}
            />
            <span title={implied.get(node.key)}>
              {node.label}
              {implied.has(node.key) && <em style={{ color: 'var(--color-text-muted)', marginLeft: 6 }}>(dolaylı)</em>}
            </span>
          </label>
          <span className="status-badge status-default" style={{ fontSize: '0.65rem' }}>
            {LEVEL_LABELS[node.level] ?? node.level}
          </span>
        </div>
        {hasChildren && isOpen && children.map((c) => renderNode(c, depth + 1))}
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Kullanıcı Yönetimi', 'İşlemler', 'Rol ve İzin Yönetimi']}
        title="Rol ve İzin Yönetimi"
        badge={{ icon: ShieldCheck, text: `${roles.length} Rol` }}
        actions={
          <IfPageAction action="CREATE">
            <button type="button" className="btn btn-primary" onClick={() => setNewRoleModal(true)}>
              <Plus size={16} /> Yeni Rol Ekle
            </button>
          </IfPageAction>
        }
      />
      <div style={{ display: 'grid', gridTemplateColumns: '280px 1fr', gap: 'var(--space-4)' }}>
        <div className="card">
          <h4 style={{ marginTop: 0 }}>Roller</h4>
          {roles.map((role) => (
            <div
              key={role.id}
              onClick={() => setSelectedRoleId(role.id!)}
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                padding: '0.5rem 0.6rem',
                borderRadius: 'var(--radius-sm)',
                cursor: 'pointer',
                background: selectedRoleId === role.id ? 'var(--color-primary-bg-soft)' : 'transparent',
                marginBottom: '0.25rem',
              }}
            >
              <div>
                <div style={{ fontWeight: 600, fontSize: '0.9rem' }}>{role.name}</div>
                {role.description && <div className="form-hint">{role.description}</div>}
              </div>
              {!role.isSystem && (
                <button
                  type="button"
                  className="icon-btn-lg icon-btn-danger"
                  title="Rolü Sil"
                  onClick={(e) => {
                    e.stopPropagation()
                    deleteRole(role)
                  }}
                >
                  <Trash2 size={14} />
                </button>
              )}
            </div>
          ))}
        </div>
        <div className="card">
          {!selectedRole ? (
            <p className="form-hint">Bir rol seçiniz.</p>
          ) : (
            <>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.75rem' }}>
                <h4 style={{ margin: 0 }}>{selectedRole.name} - İzin Ağacı</h4>
                <button type="button" className="btn btn-primary btn-sm" disabled={saving} onClick={savePermissions}>
                  {saving ? 'Kaydediliyor...' : 'Kaydet'}
                </button>
              </div>
              {selectedRole.code === 'ADMIN' && <p className="form-hint">ADMIN rolü daima TÜM izinlere sahiptir (kod seviyesinde garanti edilir).</p>}
              <p className="form-hint" style={{ marginTop: 0 }}>
                <strong>Modül</strong> işareti modüldeki tüm ekranları ve butonları verir. <strong>Sayfa</strong> işareti
                yalnızca ekranı görüntülemeyi verir; ekle/düzenle/sil/onayla gibi işlemler için ilgili{' '}
                <strong>buton</strong> ayrıca işaretlenmelidir (buton işareti ekranı görüntülemeyi de içerir). Menü, ekranlar
                ve API aynı izne bakar.
              </p>
              <div style={{ maxHeight: '520px', overflowY: 'auto' }}>{childrenOf(null).map((n) => renderNode(n, 0))}</div>
            </>
          )}
        </div>
      </div>

      {newRoleModal && (
        <Modal title="Yeni Rol Ekle" onClose={() => setNewRoleModal(false)}>
          <div className="card-field-grid">
            <label>
              Rol Adı *
              <input value={newRoleName} onChange={(e) => setNewRoleName(e.target.value)} />
            </label>
            <label className="form-col-span-2">
              Açıklama
              <textarea value={newRoleDescription} onChange={(e) => setNewRoleDescription(e.target.value)} rows={2} />
            </label>
          </div>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={() => setNewRoleModal(false)}>
              Vazgeç
            </button>
            <button type="button" className="btn btn-primary" onClick={createRole}>
              Oluştur
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
