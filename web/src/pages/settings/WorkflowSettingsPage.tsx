import { GitBranch, Pencil, Plus, Trash2 } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { useNotification } from '../../layout/NotificationContext'
import type { WorkflowDefinition, WorkflowTransition } from '../../api/types'
import { IfPageAction } from '../../components/PermissionGuard'

/** bkz. ApprovalController#rules - bu ekrana özel, minimal alan seti (madde 160 devam). */
interface ApprovalRuleLite {
  id: number
  docType: string
  minAmount: number
  maxAmount: number | null
  stepOrder: number
  requiredRole?: string | null
  requiredUserId?: number | null
}

const STATE_LABELS: Record<string, string> = {
  DRAFT: 'Taslak', PENDING: 'Beklemede', PENDING_APPROVAL: 'Onay Bekliyor', APPROVED: 'Onaylandı', REJECTED: 'Reddedildi',
  CANCELLED: 'İptal', CANCELED: 'İptal', COMPLETED: 'Tamamlandı', CLOSED: 'Kapandı', OPEN: 'Açık', SENT: 'Gönderildi',
  CONFIRMED: 'Onaylı', INVOICED: 'Faturalandı', DELIVERED: 'Teslim Edildi', PAID: 'Ödendi', PARTIALLY_PAID: 'Kısmen Ödendi',
  PARTIAL: 'Kısmi', RECEIVED: 'Teslim Alındı', EXPIRED: 'Süresi Doldu', ACCEPTED: 'Kabul Edildi', POSTED: 'Muhasebeleşti',
  PARTIALLY_FULFILLED: 'Kısmen Karşılandı', FULFILLED: 'Karşılandı', PARTIALLY_RECEIVED: 'Kısmen Teslim Alındı',
  CONVERTED_TO_ORDER: 'Siparişe Dönüştü', TASLAK: 'Taslak', KAYDEDILDI: 'Kaydedildi', ONAYLANDI: 'Onaylandı',
  HATA_ALINDI: 'Hata Alındı', GIB_ONAYLANDI: 'GİB Onayladı', KISMI_ONAYLANDI: 'Kısmen Onaylandı', GIB_REDDEDILDI: 'GİB Reddetti',
  PORTFOYDE: 'Portföyde', TAHSILDE: 'Tahsilde', TEMINATA_VERILDI: 'Teminata Verildi', TAHSIL_EDILDI: 'Tahsil Edildi',
  CIRO_EDILDI: 'Ciro Edildi', KARSILIKSIZ: 'Karşılıksız', IADE_EDILDI: 'İade Edildi',
}
const stateLabel = (s: string) => (STATE_LABELS[s] ? `${STATE_LABELS[s]} (${s})` : s)

// Koşul oluşturucu: "#doc.grandTotal.doubleValue() <= 50000" biçimindeki ifadeleri alan/operatör/değer olarak düzenler.
const GUARD_RE = /^#doc\.grandTotal\.doubleValue\(\)\s*(<=|>=|<|>|==)\s*(\d+(?:\.\d+)?)$/
const GUARD_OPS = ['<=', '<', '>=', '>', '==']
const OP_LABEL: Record<string, string> = { '<=': 'en fazla', '<': 'küçüktür', '>=': 'en az', '>': 'büyüktür', '==': 'eşittir' }

function describeGuard(expr?: string | null) {
  if (!expr) return '—'
  const m = GUARD_RE.exec(expr.trim())
  return m ? `Genel toplam ${OP_LABEL[m[1]]} ${Number(m[2]).toLocaleString('tr-TR')}` : <code>{expr}</code>
}

/**
 * bkz. test.md §15 (RC-4) - Workflow Engine FAZ 2. Belge durum-geçiş kuralları
 * (workflow_transition) yönetimi: geçiş ekle/çıkar/pasifleştir + SpEL guard_expression
 * (#doc değişkeni). Kaydetme sonrası backend WorkflowEngine önbelleğini otomatik tazeler.
 */
export function WorkflowSettingsPage() {
  return <WorkflowManager apiBase="/api/settings/workflows" approvalRulesApiBase="/api/approvals/rules" />
}

/** bkz. kullanıcı direktifi - "Sistem" modülü şirket tarafından kaldırılır, İş Akışı de dahil bu
 * ekranlar yalnızca platform panelinden (bkz. PlatformCompanyManagePage > ConfigTab) yönetilir.
 * `apiBase`/`approvalRulesApiBase`'e göre hem eski şirket rotasında (yukarıdaki thin wrapper -
 * kaldırılacak) hem platform panelinde AYNEN çalışır - mantık tekrar edilmez. */
export function WorkflowManager({ apiBase, approvalRulesApiBase, embedded }: { apiBase: string; approvalRulesApiBase: string; embedded?: boolean }) {
  const { showNotification } = useNotification()
  const [defs, setDefs] = useState<WorkflowDefinition[]>([])
  const [activeType, setActiveType] = useState<string>('')
  const [editing, setEditing] = useState<WorkflowTransition | null>(null)
  const [modalOpen, setModalOpen] = useState(false)

  const load = () =>
    apiClient.get<WorkflowDefinition[]>(apiBase).then((r) => {
      setDefs(r.data)
      setActiveType((prev) => prev || r.data[0]?.documentType || '')
    })
  useEffect(() => {
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [apiBase])

  const def = useMemo(() => defs.find((d) => d.documentType === activeType), [defs, activeType])

  const graph = useMemo(() => {
    const m: Record<string, string[]> = {}
    for (const t of def?.transitions ?? []) {
      if (!t.active) continue
      ;(m[t.fromState] ??= []).push(t.toState)
    }
    return m
  }, [def])

  const openNew = () => {
    setEditing({
      id: null,
      documentType: activeType,
      fromState: def?.initialState ?? '',
      toState: '',
      guardExpression: '',
      sideEffects: '',
      approvalRuleId: null,
      active: true,
      note: '',
    })
    setModalOpen(true)
  }

  const openEdit = (t: WorkflowTransition) => {
    setEditing(t)
    setModalOpen(true)
  }

  const deactivate = async (t: WorkflowTransition) => {
    try {
      await apiClient.delete(`${apiBase}/${activeType}/transitions/${t.id}`)
      showNotification({ type: 'success', title: 'Pasifleştirildi', message: `${t.fromState} → ${t.toState} geçişi kapatıldı.` })
      load()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hata', message: err.response?.data?.message ?? 'Pasifleştirilemedi' })
    }
  }

  const transitionColumns: ColumnDef<WorkflowTransition>[] = [
    { key: 'fromState', header: 'Kaynak', accessor: (t) => stateLabel(t.fromState), filterType: 'text' },
    { key: 'toState', header: 'Hedef', accessor: (t) => stateLabel(t.toState), filterType: 'text' },
    { key: 'guard', header: 'Koşul', accessor: (t) => t.guardExpression ?? '', filterType: 'text', render: (t) => describeGuard(t.guardExpression) },
    { key: 'note', header: 'Not', accessor: (t) => t.note ?? '', filterType: 'text' },
    {
      key: 'active',
      header: 'Durum',
      accessor: (t) => (t.active ? 'Aktif' : 'Pasif'),
      filterType: 'enum',
      enumOptions: ['Aktif', 'Pasif'],
      render: (t) => <span className={`status-badge ${t.active ? 'status-badge-green' : 'status-badge-gray'}`}>{t.active ? 'Aktif' : 'Pasif'}</span>,
    },
  ]

  const newButton = (
    <button type="button" className="btn btn-primary" onClick={openNew} disabled={!def}>
      <Plus size={14} /> Yeni Geçiş
    </button>
  )

  return (
    <div>
      {embedded ? (
        <div className="card-actions" style={{ justifyContent: 'space-between' }}>
          <p className="form-hint" style={{ margin: 0 }}>{defs.length} belge tipi.</p>
          {newButton}
        </div>
      ) : (
        <PageHeader
          breadcrumb={['Sistem', 'Kurulum', 'İş Akışı']}
          title="İş Akışı — Belge Durum Geçişleri"
          badge={{ icon: GitBranch, text: `${defs.length} belge tipi` }}
          actions={<IfPageAction action="CREATE">{newButton}</IfPageAction>}
        />
      )}
      <p className="form-hint">
        Her belge tipinin izinli durum geçişleri veritabanından okunur (kod değil). Bir geçişe{' '}
        <strong>koşul</strong> eklenirse geçiş yalnız koşul sağlandığında yapılabilir — ör. "Genel toplam en fazla
        50.000". Değişiklikler anında etkilidir.
      </p>

      <div className="pill-tabs" style={{ marginBottom: 'var(--space-3)' }}>
        {defs.map((d) => (
          <button
            key={d.documentType}
            type="button"
            className={`pill-tab${d.documentType === activeType ? ' pill-tab-active' : ''}`}
            onClick={() => setActiveType(d.documentType)}
          >
            {d.label}
          </button>
        ))}
      </div>

      {def && (
        <>
          <div className="card" style={{ marginBottom: 'var(--space-3)' }}>
            <h4 style={{ margin: '0 0 var(--space-2)' }}>Durum Grafiği</h4>
            <div style={{ fontSize: '.85rem' }}>
              <div>
                Başlangıç: <span className="status-badge status-default">{stateLabel(def.initialState)}</span>
                {def.terminalStates.length > 0 && (
                  <>
                    {'  '}· Terminal:{' '}
                    {def.terminalStates.map((s) => (
                      <span key={s} className="status-badge status-default" style={{ marginLeft: 4 }}>
                        {stateLabel(s)}
                      </span>
                    ))}
                  </>
                )}
              </div>
              <ul style={{ margin: 'var(--space-2) 0 0', paddingLeft: 18 }}>
                {def.states.map((s) => (
                  <li key={s}>
                    <strong>{stateLabel(s)}</strong> →{' '}
                    {(graph[s] ?? []).length === 0 ? (
                      <em style={{ color: 'var(--color-text-muted)' }}>hiçbir geçiş (terminal)</em>
                    ) : (
                      (graph[s] ?? []).map((to) => (
                        <span key={to} className="status-badge status-approved" style={{ marginRight: 4 }}>
                          {stateLabel(to)}
                        </span>
                      ))
                    )}
                  </li>
                ))}
              </ul>
            </div>
          </div>

          <DataTable
            rows={def.transitions}
            columns={transitionColumns}
            getRowId={(t) => t.id ?? 0}
            searchPlaceholder="Geçiş ara..."
            storageKey={embedded ? undefined : 'table_workflow_transitions_v1'}
            emptyMessage="Geçiş tanımı yok."
            renderRowActions={(t) => (
              <>
                <button type="button" title="Düzenle" onClick={() => openEdit(t)}>
                  <Pencil size={16} />
                </button>
                {t.active && (
                  <button type="button" title="Geçişi pasifleştir" onClick={() => deactivate(t)}>
                    <Trash2 size={16} />
                  </button>
                )}
              </>
            )}
          />
        </>
      )}

      {modalOpen && editing && def && (
        <Modal
          title={editing.id ? `${editing.fromState} → ${editing.toState}` : `${def.label} — Yeni Geçiş`}
          onClose={() => setModalOpen(false)}
        >
          <TransitionForm
            apiBase={apiBase}
            approvalRulesApiBase={approvalRulesApiBase}
            def={def}
            transition={editing}
            onSaved={() => {
              setModalOpen(false)
              load()
            }}
          />
        </Modal>
      )}
    </div>
  )
}

function TransitionForm({
  apiBase,
  approvalRulesApiBase,
  def,
  transition,
  onSaved,
}: {
  apiBase: string
  approvalRulesApiBase: string
  def: WorkflowDefinition
  transition: WorkflowTransition
  onSaved: () => void
}) {
  const { showNotification } = useNotification()
  const [fromState, setFromState] = useState(transition.fromState)
  const [toState, setToState] = useState(transition.toState)
  const [guardExpression, setGuardExpression] = useState(transition.guardExpression ?? '')
  const parsed = GUARD_RE.exec((transition.guardExpression ?? '').trim())
  const [advanced, setAdvanced] = useState(!!transition.guardExpression && !parsed)
  const [op, setOp] = useState(parsed?.[1] ?? '<=')
  const [amount, setAmount] = useState(parsed?.[2] ?? '')
  const [sideEffects, setSideEffects] = useState(transition.sideEffects ?? '')
  const [note, setNote] = useState(transition.note ?? '')
  const [active, setActive] = useState(transition.active)
  // bkz. kullanıcının UI'sı hiç yoktu bulgusu (madde 160 devam) - approvalRuleId ÖNCEDEN
  // formda hiç düzenlenemiyordu, yalnızca mevcut değer değişmeden geri gönderiliyordu.
  const [approvalRuleId, setApprovalRuleId] = useState<number | null>(transition.approvalRuleId ?? null)
  const [approvalRules, setApprovalRules] = useState<ApprovalRuleLite[]>([])
  useEffect(() => {
    apiClient.get<ApprovalRuleLite[]>(approvalRulesApiBase).then((r) => setApprovalRules(r.data)).catch(() => {})
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [approvalRulesApiBase])
  const [saving, setSaving] = useState(false)
  const isNew = !transition.id

  const submit = async () => {
    if (fromState === toState) {
      showNotification({ type: 'error', title: 'Doğrulama', message: 'Kaynak ve hedef durum aynı olamaz' })
      return
    }
    setSaving(true)
    try {
      const payload = {
        documentType: def.documentType,
        fromState,
        toState,
        guardExpression: advanced
          ? guardExpression.trim() || null
          : amount.trim()
            ? `#doc.grandTotal.doubleValue() ${op} ${amount.trim()}`
            : null,
        sideEffects: sideEffects.trim() || null,
        approvalRuleId,
        active,
        note: note.trim() || null,
        version: transition.version ?? null,
      }
      if (isNew) {
        await apiClient.post(`${apiBase}/${def.documentType}/transitions`, payload)
      } else {
        await apiClient.put(`${apiBase}/${def.documentType}/transitions/${transition.id}`, payload)
      }
      showNotification({ type: 'success', title: 'Kaydedildi', message: 'Geçiş kuralı güncellendi ve motora yüklendi.' })
      onSaved()
    } catch (e) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: err.response?.data?.message ?? 'Hata' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <div className="form-grid-2">
        <label>
          Kaynak Durum
          <select value={fromState} onChange={(e) => setFromState(e.target.value)} disabled={!isNew}>
            {def.states.map((s) => (
              <option key={s} value={s}>
                {stateLabel(s)}
              </option>
            ))}
          </select>
        </label>
        <label>
          Hedef Durum
          <select value={toState} onChange={(e) => setToState(e.target.value)} disabled={!isNew}>
            <option value="">— seçin —</option>
            {def.states.map((s) => (
              <option key={s} value={s}>
                {stateLabel(s)}
              </option>
            ))}
          </select>
        </label>
        <div className="form-col-span-2">
          <label className="field-checkbox">
            <input type="checkbox" checked={advanced} onChange={(e) => setAdvanced(e.target.checked)} />
            Gelişmiş mod (SpEL ifadesi)
          </label>
          {advanced ? (
            <label>
              Koşul İfadesi (SpEL, opsiyonel)
              <input
                value={guardExpression}
                onChange={(e) => setGuardExpression(e.target.value)}
                placeholder="#doc.grandTotal.doubleValue() <= 50000"
                style={{ fontFamily: 'monospace' }}
              />
              <span className="form-hint">
                Boş = koşulsuz. <code>#doc</code> = belge nesnesi. Geçiş yalnız ifade <code>true</code> dönerse yapılabilir.
              </span>
            </label>
          ) : (
            <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
              <span>Genel toplam</span>
              <select value={op} onChange={(e) => setOp(e.target.value)}>
                {GUARD_OPS.map((o) => (
                  <option key={o} value={o}>
                    {OP_LABEL[o]}
                  </option>
                ))}
              </select>
              <input type="number" min="0" step="any" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder="Boş = koşulsuz" />
            </div>
          )}
        </div>
        <label className="form-col-span-2">
          Onay Kuralı (opsiyonel)
          <select value={approvalRuleId ?? ''} onChange={(e) => setApprovalRuleId(e.target.value ? Number(e.target.value) : null)}>
            <option value="">— Yok —</option>
            {approvalRules.map((r) => (
              <option key={r.id} value={r.id}>
                {r.docType} · Adım {r.stepOrder} · {r.minAmount.toLocaleString('tr-TR')}
                {r.maxAmount != null ? `–${r.maxAmount.toLocaleString('tr-TR')}` : '+'} ·{' '}
                {r.requiredRole ?? (r.requiredUserId ? `Kullanıcı #${r.requiredUserId}` : '—')}
              </option>
            ))}
          </select>
        </label>
        <label className="form-col-span-2">
          Yan Etkiler (bilgi amaçlı, virgülle)
          <input
            value={sideEffects}
            onChange={(e) => setSideEffects(e.target.value)}
            placeholder="POST_JOURNAL, DEDUCT_STOCK"
          />
          <span className="form-hint">
            Bu geçiş sırasında çalışan işlemler — <strong>belgeleme amaçlıdır</strong>, orkestrasyon ilgili
            serviste kalır (yevmiye/stok sırası korunur).
          </span>
        </label>
        <label className="form-col-span-2">
          Not / Reddedilince gösterilecek mesaj
          <input value={note} onChange={(e) => setNote(e.target.value)} />
        </label>
        <label className="field-checkbox">
          <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
          Aktif
        </label>
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-primary" onClick={submit} disabled={saving || !toState}>
          Kaydet
        </button>
      </div>
    </div>
  )
}
