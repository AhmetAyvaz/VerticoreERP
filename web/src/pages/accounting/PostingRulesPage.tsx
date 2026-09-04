import { useEffect, useState } from 'react'
import { Copy, Pencil, Plus, Trash2 } from 'lucide-react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import { PageHeader } from '../../components/PageHeader'
import type { ChartOfAccount, PostingRule } from '../../api/types'
import { PostingRuleModal } from './PostingRuleModal'
import {
  ACCOUNT_TOKENS,
  AMOUNT_BASIS_LABELS,
  CONDITION_FIELDS,
  EVENT_TYPE_ICONS,
  EVENT_TYPE_LABELS,
  OPERATOR_LABELS,
  SIDE_LABELS,
} from './postingRuleConstants'

/**
 * bkz. "YEV MİYE OTOMASYONU" MİMARİSİ VE GÖRSEL KURAL OLUŞTURUCU (PHASE 2)" master promptu -
 * eski Faz 1 salt-okunur JSON görünümü (bkz. PROGRESS.md madde 2/serp-spec.md SS5.3, eski
 * sınıf yorumu) TAMAMEN kaldırıldı; yerine tam interaktif kural kartları + Rule Builder Modal
 * (bkz. PostingRuleModal.tsx) geldi. Backend artık tam CRUD destekliyor (bkz.
 * PostingRuleController.java) - Faz 1'in "kurallar önceden tanımlanmıştır" kısıtı KALKTI.
 */
export function PostingRulesPage() {
  const [rules, setRules] = useState<PostingRule[]>([])
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [modalRule, setModalRule] = useState<PostingRule | null | undefined>(undefined)
  const { showNotification } = useNotification()

  const load = () => {
    // bkz. PROGRESS madde 140 - .catch() eklendi: bir posting_rules satırının event_type'ı
    // PostingEventType enum'ında karşılıksız kalırsa (bkz. PERIOD_END_REFLECTION_POSTED bulgusu)
    // uç 500 döner; önceden burada hiç ele alınmadığından liste sessizce boş kalıp kullanıcıyı
    // yanıltıyordu (bkz. Madde136PosDayEndTest'teki AYNI "sessiz boş liste" dersi).
    apiClient
      .get<PostingRule[]>('/api/accounting/posting-rules')
      .then((res) => setRules(res.data))
      .catch((err) => {
        const message = (err as { response?: { data?: { message?: string } } })?.response?.data?.message
        showNotification({ type: 'error', title: 'Kurallar Yüklenemedi', message: message ?? 'Yevmiye Otomasyonu kuralları alınamadı.' })
      })
  }

  useEffect(() => {
    load()
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }, [])

  const accountLabel = (code: string) => {
    const account = accounts.find((a) => a.accountCode === code)
    if (account) return `${account.accountCode} - ${account.accountName}`
    const token = ACCOUNT_TOKENS.find((t) => t.code === code)
    return token ? token.label : code
  }

  const conditionBadges = (conditionJson?: string) => {
    if (!conditionJson || !conditionJson.trim()) return []
    try {
      const parsed = JSON.parse(conditionJson)
      const nodes: any[] = parsed.all ?? parsed.any ?? (parsed.field ? [parsed] : [])
      return nodes.map((n) => {
        const fieldDef = CONDITION_FIELDS[n.field]
        const values = Array.isArray(n.value) ? n.value : [n.value]
        const valueLabel = values.map((v: unknown) => fieldDef?.options?.find((o) => o.value === v)?.label ?? String(v)).join(' veya ')
        return `${fieldDef?.label ?? n.field} ${OPERATOR_LABELS[n.operator] ?? n.operator} ${valueLabel}`
      })
    } catch {
      return []
    }
  }

  const toggleActive = async (rule: PostingRule) => {
    await apiClient.patch(`/api/accounting/posting-rules/${rule.id}/active`, { isActive: !rule.isActive })
    load()
  }

  const duplicate = async (rule: PostingRule) => {
    await apiClient.post(`/api/accounting/posting-rules/${rule.id}/duplicate`)
    load()
  }

  // bkz. madde 87/89'un AYNI "ikincil/geri alinamaz aksiyon" konvansiyonu - basit bir hard-delete
  // oldugundan (posting_rules'i baska hicbir tablo referans etmiyor - gecmis yevmiye fisleri
  // account_code/source_event uzerinden yazilir, posting_rule_id'ye DEGIL, bkz. JournalEntry
  // semasi) backend-guard'li `deleteWithConfirm` (DataTable.tsx) YERINE dogrudan `window.confirm`.
  const onDelete = async (rule: PostingRule) => {
    if (!window.confirm(`"${rule.name}" kuralini silmek istediginize emin misiniz?`)) return
    try {
      await apiClient.delete(`/api/accounting/posting-rules/${rule.id}`)
      showNotification({ type: 'success', title: 'Kural Silindi', message: `"${rule.name}" kuralı silindi.` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Kural Silinemedi', message: err.response?.data?.message ?? 'Kural silinemedi.' })
    }
  }

  const onSave = async (payload: PostingRule) => {
    if (payload.id) {
      await apiClient.put(`/api/accounting/posting-rules/${payload.id}`, payload)
    } else {
      await apiClient.post('/api/accounting/posting-rules', payload)
    }
    setModalRule(undefined)
    load()
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yonetimi', 'Kurulum', 'Yevmiye Otomasyonu']}
        title="Yevmiye Otomasyonu"
        subtitle="Ticari işlemlerin (Fatura, Tahsilat, POS vb.) otomatik Tek Düzen Hesap Planı yevmiye kayıt kurallarını yönetin."
        actions={
          <button type="button" className="btn btn-primary" onClick={() => setModalRule(null)}>
            <Plus size={15} /> Yeni Kural Ekle
          </button>
        }
      />
      {rules.length === 0 && <div className="dynamic-row-empty">Henuz kural tanimlanmadi.</div>}
      <div className="posting-rule-card-list">
        {rules
          .sort((a, b) => (a.eventType === b.eventType ? a.priority - b.priority : a.eventType.localeCompare(b.eventType)))
          .map((rule) => (
            <div key={rule.id} className="posting-rule-card">
              <div className="posting-rule-card-header">
                <div className="posting-rule-card-title-group">
                  <span className="posting-rule-card-title">{rule.name}</span>
                  <span className="posting-rule-card-priority">Öncelik: {rule.priority}</span>
                </div>
                <div className="posting-rule-card-actions">
                  <label className="switch" title={rule.isActive ? 'Aktif - Pasif yapmak icin tiklayin' : 'Pasif - Aktif yapmak icin tiklayin'}>
                    <input type="checkbox" checked={rule.isActive} onChange={() => toggleActive(rule)} />
                    <span className="switch-slider" />
                  </label>
                  <button type="button" className="icon-btn" title="Duzenle" onClick={() => setModalRule(rule)}>
                    <Pencil size={15} />
                  </button>
                  <button type="button" className="icon-btn" title="Kopyala" onClick={() => duplicate(rule)}>
                    <Copy size={15} />
                  </button>
                  <button type="button" className="icon-btn" title="Sil" onClick={() => onDelete(rule)}>
                    <Trash2 size={15} />
                  </button>
                </div>
              </div>

              <div className="posting-rule-card-conditions">
                <span className="posting-rule-trigger-badge">
                  {EVENT_TYPE_ICONS[rule.eventType] ?? '🎯'} {EVENT_TYPE_LABELS[rule.eventType] ?? rule.eventType} ({rule.eventType})
                </span>
                {conditionBadges(rule.conditionJson).map((label, i) => (
                  <span key={i} className="posting-rule-condition-badge">
                    💳 {label}
                  </span>
                ))}
              </div>

              <table className="posting-rule-template-table">
                <thead>
                  <tr>
                    <th>Yön</th>
                    <th>Hesap</th>
                    <th>Tutar Bazı</th>
                  </tr>
                </thead>
                <tbody>
                  {rule.lines.map((line, i) => (
                    <tr key={i}>
                      <td>
                        <span className={`status-badge ${line.side === 'DEBIT' ? 'status-approved' : 'status-cancelled'}`}>{SIDE_LABELS[line.side]}</span>
                      </td>
                      <td>{accountLabel(line.accountCode)}</td>
                      <td>
                        <span className="status-badge-gray status-badge">{AMOUNT_BASIS_LABELS[line.amountBasis] ?? line.amountBasis}</span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ))}
      </div>

      {modalRule !== undefined && (
        <PostingRuleModal
          rule={modalRule}
          accounts={accounts}
          onClose={() => setModalRule(undefined)}
          onSave={async (payload) => {
            try {
              await onSave(payload)
              showNotification({ type: 'success', title: 'Kural Kaydedildi', message: `"${payload.name}" kuralı başarıyla kaydedildi.` })
            } catch (err: any) {
              showNotification({ type: 'error', title: 'Kural Kaydedilemedi', message: err.response?.data?.message ?? 'Kural kaydedilemedi.' })
              throw err
            }
          }}
        />
      )}
    </div>
  )
}
