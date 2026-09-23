import { useEffect, useRef, useState } from 'react'
import { CheckCircle2, ChevronDown, KeyRound, LogOut, Pencil, Plus, UserCog, XCircle } from 'lucide-react'
import { apiClient } from '../../api/client'
import type { AppRole, AppUser, PermissionNode } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { PageHeader } from '../../components/PageHeader'
import { PortalMenu } from '../../components/PortalMenu'
import { useNotification } from '../../layout/NotificationContext'
import { UserFormDrawer } from './UserFormDrawer'
import { IfPageAction } from '../../components/PermissionGuard'

const STATUS_LABELS: Record<string, string> = { ACTIVE: 'Aktif', INACTIVE: 'Pasif', INVITED: 'Davet Edildi', LOCKED: 'Kilitli' }
const STATUS_BADGE: Record<string, string> = { ACTIVE: 'status-approved', INACTIVE: 'status-default', INVITED: 'status-pending', LOCKED: 'status-cancelled' }

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.A - "Kullanıcı Listesi ve Davet / Ekleme Yönetimi (/users)".
 */
export function UserListPage() {
  const [users, setUsers] = useState<AppUser[]>([])
  const [roles, setRoles] = useState<AppRole[]>([])
  const [permissions, setPermissions] = useState<PermissionNode[]>([])
  const [drawerUser, setDrawerUser] = useState<AppUser | 'NEW' | null>(null)
  const [selectedIds, setSelectedIds] = useState<Set<string | number>>(new Set())
  const [bulkOpen, setBulkOpen] = useState(false)
  const bulkTriggerRef = useRef<HTMLButtonElement>(null)
  const { showNotification } = useNotification()

  const load = () => {
    apiClient.get<AppUser[]>('/api/users').then((res) => setUsers(res.data))
  }

  useEffect(() => {
    load()
    apiClient.get<AppRole[]>('/api/roles').then((res) => setRoles(res.data))
    apiClient.get<PermissionNode[]>('/api/permissions').then((res) => setPermissions(res.data))
  }, [])

  const roleName = (id: number) => roles.find((r) => r.id === id)?.name ?? `#${id}`
  const departments = [...new Set(users.map((u) => u.department).filter(Boolean))] as string[]

  const onChangeStatus = async (user: AppUser, activate: boolean) => {
    try {
      await apiClient.patch(`/api/users/${user.id}/${activate ? 'activate' : 'deactivate'}`)
      showNotification({ type: 'success', title: activate ? 'Kullanıcı Aktifleştirildi' : 'Kullanıcı Pasifleştirildi', message: `${user.fullName ?? user.username} durumu güncellendi.` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Durum Değiştirilemedi', message: err.response?.data?.message ?? 'Durum değiştirilemedi' })
    }
  }

  const onForceLogout = async (user: AppUser) => {
    try {
      const res = await apiClient.post(`/api/users/${user.id}/force-logout`)
      showNotification({
        type: 'success',
        title: 'Oturumlar Kapatıldı',
        message: `${user.fullName ?? user.username} kullanıcısının ${(res.data as { count: number }).count} oturumu kapatıldı.`,
      })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Oturumlar Kapatılamadı', message: err.response?.data?.message ?? 'Oturumlar kapatılamadı' })
    }
  }

  const onSendResetLink = async (user: AppUser) => {
    try {
      const res = await apiClient.post(`/api/users/${user.id}/reset-password-link`)
      const link = `${window.location.origin}/reset-password?token=${encodeURIComponent((res.data as { resetToken: string }).resetToken)}`
      navigator.clipboard?.writeText(link)
      showNotification({ type: 'success', title: 'Sıfırlama Bağlantısı Oluşturuldu', message: 'Bağlantı panoya kopyalandı, kullanıcıya iletebilirsiniz.' })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Bağlantı Oluşturulamadı', message: err.response?.data?.message ?? 'Şifre sıfırlama bağlantısı oluşturulamadı' })
    }
  }

  const onBulkTriggerClick = () => {
    if (selectedIds.size === 0) {
      showNotification({ type: 'warning', title: 'Seçim Gerekli', message: 'Lütfen önce tablodan en az bir satır seçiniz.' })
      return
    }
    setBulkOpen((v) => !v)
  }

  const runBulkDeactivate = async () => {
    setBulkOpen(false)
    const res = await apiClient.post('/api/users/bulk/deactivate', { ids: [...selectedIds] })
    showNotification({ type: 'success', title: 'Toplu İşlem Tamamlandı', message: `${(res.data as { count: number }).count} kullanıcı pasife alındı.` })
    load()
  }

  const runBulkReinvite = async () => {
    setBulkOpen(false)
    const res = await apiClient.post('/api/users/bulk/reinvite', { ids: [...selectedIds] })
    showNotification({ type: 'success', title: 'Toplu İşlem Tamamlandı', message: `${(res.data as { count: number }).count} kullanıcının davet bağlantısı yenilendi.` })
    load()
  }

  const columns: ColumnDef<AppUser>[] = [
    {
      key: 'fullName',
      header: 'Ad Soyad',
      accessor: (u) => u.fullName ?? u.username,
      filterType: 'text',
      width: 'minmax(180px, 1.4fr)',
      render: (u) => (
        <a
          href="#"
          className="table-link"
          onClick={(e) => {
            e.preventDefault()
            setDrawerUser(u)
          }}
        >
          {u.fullName ?? u.username}
        </a>
      ),
    },
    { key: 'username', header: 'E-posta', accessor: (u) => u.username, filterType: 'text', width: 'minmax(180px, 1.3fr)' },
    {
      key: 'roles',
      header: 'Atanmış Rol(ler)',
      accessor: (u) => (u.roleIds ?? []).map(roleName).join(', '),
      filterType: 'text',
      width: 'minmax(180px, 1.3fr)',
      render: (u) => (
        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.25rem' }}>
          {(u.roleIds ?? []).length === 0 ? '-' : (u.roleIds ?? []).map((rid) => (
            <span key={rid} className="status-badge status-default">
              {roleName(rid)}
            </span>
          ))}
        </div>
      ),
    },
    { key: 'department', header: 'Departman', accessor: (u) => u.department ?? '-', filterType: 'enum', enumOptions: departments },
    {
      key: 'totp',
      header: '2FA Durumu',
      accessor: (u) => (u.totpEnabled ? 'Açık' : 'Kapalı'),
      filterType: 'enum',
      enumOptions: ['Açık', 'Kapalı'],
      width: '110px',
      render: (u) => <span className={`status-badge ${u.totpEnabled ? 'status-approved' : 'status-default'}`}>{u.totpEnabled ? 'Açık' : 'Kapalı'}</span>,
    },
    {
      key: 'status',
      header: 'Statü',
      accessor: (u) => STATUS_LABELS[u.status ?? ''] ?? u.status ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(STATUS_LABELS),
      width: '120px',
      render: (u) => <span className={`status-badge ${STATUS_BADGE[u.status ?? ''] ?? 'status-default'}`}>{STATUS_LABELS[u.status ?? ''] ?? u.status}</span>,
    },
    {
      key: 'lastLogin',
      header: 'Son Giriş Tarihi & IP',
      accessor: (u) => (u.lastLoginAt ? new Date(u.lastLoginAt).toLocaleString('tr-TR') : '-'),
      filterType: 'text',
      width: 'minmax(160px, 1.2fr)',
      render: (u) => (u.lastLoginAt ? (
        <span>
          {new Date(u.lastLoginAt).toLocaleString('tr-TR')}
          {u.lastLoginIp && <span className="form-hint"> ({u.lastLoginIp})</span>}
        </span>
      ) : '-'),
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Kullanıcı Yönetimi', 'İşlemler', 'Kullanıcı Listesi']}
        title="Kullanıcı Listesi"
        badge={{ icon: UserCog, text: `${users.filter((u) => u.status === 'INVITED').length} Davet Edildi / ${users.filter((u) => u.status === 'ACTIVE').length} Aktif` }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <div style={{ position: 'relative', display: 'inline-block' }}>
              <button ref={bulkTriggerRef} type="button" className="btn btn-secondary" onClick={onBulkTriggerClick}>
                Toplu İşlemler {selectedIds.size > 0 && `(${selectedIds.size})`} <ChevronDown size={14} />
              </button>
              <PortalMenu open={bulkOpen && selectedIds.size > 0} anchorRef={bulkTriggerRef} onClose={() => setBulkOpen(false)} align="left" minWidth={240}>
                <button type="button" className="dropdown-item" onClick={runBulkDeactivate}>
                  <XCircle size={14} /> Pasife Al
                </button>
                <button type="button" className="dropdown-item" onClick={runBulkReinvite}>
                  <KeyRound size={14} /> Davet Linkini Tekrar Gönder
                </button>
              </PortalMenu>
            </div>
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={() => setDrawerUser('NEW')}>
                <Plus size={16} /> Yeni Kullanıcı Ekle
              </button>
            </IfPageAction>
          </div>
        }
      />
      <DataTable
        rows={users}
        columns={columns}
        getRowId={(u) => u.id!}
        searchPlaceholder="Ad, e-posta veya telefon ile ara..."
        actionsWidth="200px"
        selectable
        onSelectionChange={setSelectedIds}
        renderRowActions={(u) => (
          <div style={{ display: 'flex', gap: '0.15rem', justifyContent: 'flex-end' }}>
            <button type="button" title="Düzenle" onClick={() => setDrawerUser(u)}>
              <Pencil size={16} />
            </button>
            <button type="button" title="Oturumları Kapat" onClick={() => onForceLogout(u)}>
              <LogOut size={16} />
            </button>
            <button type="button" title="Şifre Sıfırlama Bağlantısı Gönder" onClick={() => onSendResetLink(u)}>
              <KeyRound size={16} />
            </button>
            {u.status === 'INACTIVE' ? (
              <button type="button" title="Aktifleştir" onClick={() => onChangeStatus(u, true)}>
                <CheckCircle2 size={16} />
              </button>
            ) : (
              <button type="button" title="Pasife Al" onClick={() => onChangeStatus(u, false)}>
                <XCircle size={16} />
              </button>
            )}
          </div>
        )}
      />

      {drawerUser && (
        <UserFormDrawer
          user={drawerUser === 'NEW' ? undefined : drawerUser}
          roles={roles}
          permissions={permissions}
          onClose={() => setDrawerUser(null)}
          onSaved={() => {
            setDrawerUser(null)
            load()
          }}
        />
      )}
    </div>
  )
}
