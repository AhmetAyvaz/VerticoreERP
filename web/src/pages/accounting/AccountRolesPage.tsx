import { ListChecks } from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { AccountRole, ChartOfAccount } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { DataTable, deleteWithConfirm, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

/**
 * Muhasebe Hesap Tanımları (Muhasebe > Kurulum). Diğer Hesap Bağlantısı sayfalarıyla (Cari/Vergi/
 * Banka-Kasa/Stok) BİREBİR aynı DataTable + Modal deseni: yevmiye motorunda eskiden kodda sabit
 * yazılı olan her hesap bir "rol"dür (satır sayısı SABİT - kullanıcı yeni satır eklemez/silmez,
 * yalnızca her rolün hesabını atar/kaldırır). Bu bir kural editörü DEĞİLDİR (borç/alacak yönü ve
 * satır yapısı kodda sabit kalır) - yalnızca "hangi rol hangi hesap" bilgisi tutulur. Tanımsız rol,
 * ilgili belgenin onayını engeller (varsayılan yoktur). Değişiklik yalnızca sonraki fişleri etkiler.
 */
export function AccountRolesPage() {
  const [rows, setRows] = useState<AccountRole[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [editing, setEditing] = useState<AccountRole | undefined>(undefined)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () => {
    apiClient.get<AccountRole[]>('/api/accounting/account-roles').then((res) => setRows(res.data))
  }
  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data)).catch(() => {})
  }, [])

  const undefinedCount = rows.filter((r) => !r.accountCode).length
  // Atanmış hesabı hesap planında olmayan rol de kullanılamaz (belge onayı engellenir) - "tanımlı" sayılmaz.
  const missingCount = rows.filter((r) => r.accountCode && r.accountMissingInChart).length
  const usableCount = rows.length - undefinedCount - missingCount

  const openEdit = (r: AccountRole) => {
    setEditing(r)
    setModalOpen(true)
  }
  const onSaved = () => {
    setModalOpen(false)
    load()
  }
  const clearRole = async (r: AccountRole) => {
    const ok = await deleteWithConfirm(() => apiClient.delete(`/api/accounting/account-roles/${r.roleKey}`))
    if (ok) load()
  }

  const accountLabel = (r: AccountRole) => {
    if (!r.accountCode) return '-'
    return `${r.accountCode}${r.accountName ? ' — ' + r.accountName : ''}`
  }

  const statusOf = (r: AccountRole): 'Tanımlı' | 'Hesap Yok' | 'TANIMSIZ' =>
    !r.accountCode ? 'TANIMSIZ' : r.accountMissingInChart ? 'Hesap Yok' : 'Tanımlı'

  const columns: ColumnDef<AccountRole>[] = [
    { key: 'group', header: 'Modül', accessor: (r) => r.group, filterType: 'enum', enumOptions: [...new Set(rows.map((r) => r.group))], width: '130px' },
    { key: 'title', header: 'Hesap Rolü', accessor: (r) => r.title, filterType: 'text' },
    { key: 'usedIn', header: 'Kullanıldığı Yer', accessor: (r) => r.usedIn, filterType: 'text', width: '200px' },
    { key: 'accountCode', header: 'Atanmış Hesap', accessor: accountLabel, filterType: 'text', width: '260px' },
    {
      key: 'status',
      header: 'Durum',
      accessor: statusOf,
      filterType: 'enum',
      enumOptions: ['Tanımlı', 'Hesap Yok', 'TANIMSIZ'],
      width: '120px',
      render: (r) => {
        const s = statusOf(r)
        return (
          <span className={`status-badge ${s === 'Tanımlı' ? 'status-approved' : 'status-cancelled'}`} title={r.description}>
            {s}
          </span>
        )
      },
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Kurulum', 'Muhasebe Hesap Tanımları']}
        title="Muhasebe Hesap Tanımları"
        badge={{ icon: ListChecks, text: `${usableCount} / ${rows.length} tanımlı` }}
      />
      <p className="form-hint" style={{ marginTop: 0 }}>
        Yevmiye motorunda kullanılan her hesabın rolünü (ör. "Stok Açılış Karşı Hesabı") burada bir hesap planı koduna
        bağlarsınız - borç/alacak yönü ve fiş yapısı sabittir, yalnızca hesap kodu seçilir. Bir satır düzenlendiğinde
        değişiklik yalnızca <strong>bundan sonraki</strong> fişleri etkiler, mevcut yevmiye kayıtları değişmez.
        {undefinedCount > 0 && (
          <>
            {' '}
            <strong style={{ color: 'var(--color-danger)' }}>
              {undefinedCount} rol tanımsız.
            </strong>{' '}
            Tanımsız bir rolü kullanan belge (fiş, fatura vb.) onaylanamaz.
          </>
        )}
        {missingCount > 0 && (
          <>
            {' '}
            <strong style={{ color: 'var(--color-danger)' }}>
              {missingCount} rolün hesabı hesap planında yok.
            </strong>{' '}
            Bu rolleri kullanan belge onaylanamaz - "Hesap Yok" satırlarına geçerli bir hesap atayın.
          </>
        )}
      </p>
      <DataTable
        rows={rows}
        columns={columns}
        getRowId={(r) => r.roleKey}
        onEdit={openEdit}
        onDelete={clearRole}
        searchPlaceholder="Rol / kullanıldığı yer / hesap ara..."
        storageKey="table_account_roles_v1"
      />
      {modalOpen && editing && (
        <Modal title={`${editing.title} - Hesap Ata`} onClose={() => setModalOpen(false)}>
          <AccountRoleForm role={editing} accounts={accounts} onSaved={onSaved} />
        </Modal>
      )}
    </div>
  )
}

function AccountRoleForm({ role, accounts, onSaved }: { role: AccountRole; accounts: ChartOfAccount[]; onSaved: () => void }) {
  const { showNotification } = useNotification()
  const [accountCode, setAccountCode] = useState(role.accountCode ?? '')
  const [saving, setSaving] = useState(false)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    if (!accountCode.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Hesap kodu zorunludur' })
      return
    }
    setSaving(true)
    try {
      await apiClient.put(`/api/accounting/account-roles/${role.roleKey}`, { accountCode: accountCode.trim() })
      showNotification({
        type: 'success',
        title: 'Kaydedildi',
        message: `${role.title}: ${accountCode.trim()}. Bu değişiklik yalnızca bundan sonraki fişleri etkiler.`,
      })
      onSaved()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap tanımı kaydedilemedi',
      })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form onSubmit={onSubmit}>
      <div className="form-grid-2">
        <label className="form-col-span-2">
          Hesap Rolü
          <input value={role.title} disabled />
        </label>
        <label className="form-col-span-2">
          Açıklama
          <input value={role.description} disabled />
        </label>
        <label className="form-col-span-2">
          Kullanıldığı Yer
          <input value={role.usedIn} disabled />
        </label>
        <label className="form-col-span-2">
          Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
          <AccountOrTokenPicker
            accounts={accounts}
            tokens={[]}
            value={accountCode}
            onChange={setAccountCode}
            placeholder="Hesap planından bir hesap seçin..."
          />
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
