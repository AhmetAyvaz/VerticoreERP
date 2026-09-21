import { ListChecks } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import type { AccountRole, ChartOfAccount } from '../../api/types'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { FormSectionCard } from '../../components/FormSectionCard'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'

type Filter = 'ALL' | 'UNDEFINED' | 'DEFINED'

/**
 * Muhasebe Hesap Tanımları (Muhasebe > Kurulum). Yevmiye motorunda eskiden kodda sabit yazılı olan her hesap bir
 * "rol"dür; kullanıcı her rol için hesap planından hesabı seçer. Bu bir kural editörü DEĞİLDİR (borç/alacak yönü ve
 * satır yapısı kodda sabit kalır) - yalnızca "hangi rol hangi hesap" bilgisi tutulur. Tanımsız rol, ilgili belgenin
 * onayını engeller (varsayılan yoktur). Değişiklik yalnızca sonraki fişleri etkiler.
 */
export function AccountRolesPage() {
  const { showNotification } = useNotification()
  const [roles, setRoles] = useState<AccountRole[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [filter, setFilter] = useState<Filter>('ALL')
  const [busyKey, setBusyKey] = useState<string | null>(null)

  const load = () => {
    apiClient.get<AccountRole[]>('/api/accounting/account-roles').then((res) => setRoles(res.data))
  }
  useEffect(load, [])
  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data)).catch(() => {})
  }, [])

  const defined = roles.filter((r) => r.accountCode).length
  const undefinedCount = roles.length - defined

  const grouped = useMemo(() => {
    const visible = roles.filter((r) =>
      filter === 'ALL' ? true : filter === 'UNDEFINED' ? !r.accountCode : !!r.accountCode,
    )
    const map = new Map<string, AccountRole[]>()
    visible.forEach((r) => map.set(r.group, [...(map.get(r.group) ?? []), r]))
    return Array.from(map.entries())
  }, [roles, filter])

  const change = async (role: AccountRole, code: string) => {
    setBusyKey(role.roleKey)
    try {
      if (code) {
        await apiClient.put(`/api/accounting/account-roles/${role.roleKey}`, { accountCode: code })
        showNotification({
          type: 'success',
          title: 'Kaydedildi',
          message: `${role.title}: ${code}. Bu değişiklik yalnızca bundan sonraki fişleri etkiler; mevcut yevmiyeler değişmez.`,
        })
      } else {
        await apiClient.delete(`/api/accounting/account-roles/${role.roleKey}`)
        showNotification({
          type: 'warning',
          title: 'Tanım kaldırıldı',
          message: `${role.title} artık tanımsız - bu hesabı kullanan belgeler onaylanamaz.`,
        })
      }
      load()
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: 'Kaydedilemedi',
        message: err.response?.data?.message ?? err.response?.data?.error ?? 'Hesap tanımı kaydedilemedi',
      })
    } finally {
      setBusyKey(null)
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe', 'Kurulum', 'Muhasebe Hesap Tanımları']}
        title="Muhasebe Hesap Tanımları"
        badge={{ icon: ListChecks, text: `${defined} / ${roles.length} tanımlı` }}
      />
      {roles.length > 0 && undefinedCount > 0 && (
        <p className="form-hint" style={{ margin: '0 0 var(--space-3)' }}>
          <strong>{undefinedCount} hesap rolü tanımsız.</strong> Tanımsız bir rolü kullanan belge (fiş, fatura vb.)
          onaylanırken yevmiye kaydı oluşturulamaz ve işlem engellenir. Yeni şirkette kurulum bu ekrandan yapılır.
        </p>
      )}
      <div style={{ display: 'flex', gap: 'var(--space-2)', margin: '0 0 var(--space-3)' }}>
        {(
          [
            ['ALL', `Tümü (${roles.length})`],
            ['UNDEFINED', `Tanımsız (${undefinedCount})`],
            ['DEFINED', `Tanımlı (${defined})`],
          ] as [Filter, string][]
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            className={`btn btn-sm ${filter === key ? 'btn-primary' : 'btn-secondary'}`}
            onClick={() => setFilter(key)}
          >
            {label}
          </button>
        ))}
      </div>

      {grouped.map(([group, items]) => (
        <FormSectionCard key={group} flat icon={ListChecks} title={group}>
          <div style={{ display: 'grid', gap: 'var(--space-3)' }}>
            {items.map((role) => (
              <div
                key={role.roleKey}
                style={{ display: 'grid', gridTemplateColumns: 'minmax(220px, 1fr) minmax(280px, 1.2fr) auto', gap: 'var(--space-3)', alignItems: 'center' }}
              >
                <div>
                  <div style={{ fontWeight: 600 }}>{role.title}</div>
                  <div className="form-hint">{role.description}</div>
                  <div className="form-hint">
                    <span className="status-badge status-default" style={{ fontSize: '0.7rem' }}>
                      {role.usedIn}
                    </span>
                  </div>
                </div>
                <div style={{ opacity: busyKey === role.roleKey ? 0.6 : 1 }}>
                  <AccountOrTokenPicker
                    accounts={accounts}
                    tokens={[]}
                    value={role.accountCode ?? ''}
                    onChange={(code) => change(role, code)}
                    placeholder="Hesap planından bir hesap seçin..."
                  />
                  {role.accountName && <div className="form-hint">{role.accountName}</div>}
                  {role.accountMissingInChart && (
                    <div className="form-hint" style={{ color: 'var(--color-danger)' }}>
                      Bu hesap hesap planında bulunamadı - lütfen geçerli bir hesap seçin.
                    </div>
                  )}
                </div>
                <span className={`status-badge ${role.accountCode && !role.accountMissingInChart ? 'status-approved' : 'status-cancelled'}`}>
                  {role.accountCode ? (role.accountMissingInChart ? 'Hesap yok' : 'Tanımlı') : 'TANIMSIZ'}
                </span>
              </div>
            ))}
          </div>
        </FormSectionCard>
      ))}
      {grouped.length === 0 && roles.length > 0 && <p className="form-hint">Bu filtreye uyan rol yok.</p>}
    </div>
  )
}
