import { useMemo, useState } from 'react'
import { Plus, Trash2 } from 'lucide-react'
import { Modal } from '../../components/Modal'
import { useNotification } from '../../layout/NotificationContext'
import { AccountOrTokenPicker } from '../../components/AccountOrTokenPicker'
import { masterDataValue, useMasterData } from '../../hooks/useMasterData'
import type { ChartOfAccount, PostingRule, PostingRuleCondition, PostingRuleLine } from '../../api/types'
import {
  ACCOUNT_TOKENS,
  AMOUNT_BASIS_LABELS,
  CONDITION_FIELDS,
  ENUM_OPERATORS,
  EVENT_TYPE_LABELS,
  NUMBER_OPERATORS,
  OPERATOR_LABELS,
  SIDE_LABELS,
  checkBalance,
  type ConditionFieldDef,
} from './postingRuleConstants'

let rowKeySeq = 0
function nextKey() {
  return ++rowKeySeq
}

interface ConditionRow {
  _key: number
  field: string
  operator: string
  value: string
  /** IN operatoru icin coklu secim (enum alanlarda). */
  values: string[]
}

interface LineRow {
  _key: number
  accountCode: string
  side: 'DEBIT' | 'CREDIT'
  amountBasis: string
}

/** bkz. sınıf yorumu (postingRuleConstants.ts) - `rule.conditionJson`i ({"all":[...]} ya da
 * tek bir düz koşul nesnesi) görsel `ConditionRow[]`e çevirir (bkz. GÖREV bölüm 3.E "Read/
 * Unserialize"). */
function parseConditionJson(conditionJson: string | undefined): ConditionRow[] {
  if (!conditionJson || !conditionJson.trim()) return []
  try {
    const parsed = JSON.parse(conditionJson)
    const nodes: any[] = parsed.all ?? parsed.any ?? (parsed.field ? [parsed] : [])
    return nodes.map((n) => {
      const isArrayValue = Array.isArray(n.value)
      return {
        _key: nextKey(),
        field: n.field ?? '',
        operator: n.operator ?? 'EQUALS',
        value: isArrayValue ? '' : String(n.value ?? ''),
        values: isArrayValue ? n.value.map((v: unknown) => String(v)) : [],
      }
    })
  } catch {
    return []
  }
}

/** bkz. GÖREV bölüm 3.E "Write/Serialize" - görsel `ConditionRow[]`i backend'in beklediği
 * `{"all":[{"field":...,"operator":...,"value":...}]}` JSON ağacına geri paketler. Boş
 * satır listesi -> `undefined` (koşulsuz kural). */
function serializeConditions(rows: ConditionRow[]): string | undefined {
  if (rows.length === 0) return undefined
  const conditions: PostingRuleCondition[] = rows.map((r) => ({
    field: r.field,
    operator: r.operator as PostingRuleCondition['operator'],
    value: r.operator === 'IN' ? r.values : CONDITION_FIELDS[r.field]?.type === 'number' ? Number(r.value) : r.value,
  }))
  return JSON.stringify({ all: conditions })
}

export function PostingRuleModal({
  rule,
  accounts,
  onSave,
  onClose,
}: {
  /** null = "Yeni Kural Ekle", dolu = "Düzenle". */
  rule: PostingRule | null
  accounts: ChartOfAccount[]
  onSave: (payload: PostingRule) => Promise<void>
  onClose: () => void
}) {
  const [name, setName] = useState(rule?.name ?? '')
  const [eventType, setEventType] = useState(rule?.eventType ?? 'SALES_INVOICE_APPROVED')
  const [priority, setPriority] = useState(rule?.priority ?? 10)
  const [isActive, setIsActive] = useState(rule?.isActive ?? true)
  const [conditions, setConditions] = useState<ConditionRow[]>(() => parseConditionJson(rule?.conditionJson))
  const [lines, setLines] = useState<LineRow[]>(() =>
    rule?.lines.length
      ? rule.lines.map((l) => ({ _key: nextKey(), accountCode: l.accountCode, side: l.side, amountBasis: l.amountBasis }))
      : [
          { _key: nextKey(), accountCode: '', side: 'DEBIT', amountBasis: 'GRAND_TOTAL' },
          { _key: nextKey(), accountCode: '', side: 'CREDIT', amountBasis: 'NET_TOTAL' },
        ],
  )
  const { showNotification } = useNotification()
  const [saving, setSaving] = useState(false)

  // bkz. postingRuleConstants.ts `invoice_type` yorumu - şirketten şirkete farklılaşabilen
  // Fatura Tipi listesi Kurulum > Sistem Tanımlamaları'ndaki INVOICE_TYPE master verisinden
  // canlı çekilip statik başlangıç listesiyle BİRLEŞTİRİLİR - şirket kendi tipini eklerse
  // (örn. "TEVKIFATLI") bu ekran kod değişikliği OLMADAN o değeri de sunar.
  const { items: invoiceTypeMasterItems } = useMasterData('INVOICE_TYPE')
  const conditionFields = useMemo((): Record<string, ConditionFieldDef> => {
    const invoiceTypeDef = CONDITION_FIELDS.invoice_type
    const merged = [...(invoiceTypeDef?.options ?? [])]
    for (const it of invoiceTypeMasterItems) {
      const value = masterDataValue(it)
      if (!merged.some((m) => m.value === value)) merged.push({ value, label: it.name })
    }
    return { ...CONDITION_FIELDS, invoice_type: { ...invoiceTypeDef, options: merged } }
  }, [invoiceTypeMasterItems])

  const addCondition = () =>
    setConditions((prev) => [...prev, { _key: nextKey(), field: 'payment_type', operator: 'EQUALS', value: '', values: [] }])
  const updateCondition = (key: number, patch: Partial<ConditionRow>) =>
    setConditions((prev) => prev.map((c) => (c._key === key ? { ...c, ...patch } : c)))
  const removeCondition = (key: number) => setConditions((prev) => prev.filter((c) => c._key !== key))

  const addLine = (side: 'DEBIT' | 'CREDIT') =>
    setLines((prev) => [...prev, { _key: nextKey(), accountCode: '', side, amountBasis: 'GRAND_TOTAL' }])
  const updateLine = (key: number, patch: Partial<LineRow>) =>
    setLines((prev) => prev.map((l) => (l._key === key ? { ...l, ...patch } : l)))
  const removeLine = (key: number) => setLines((prev) => prev.filter((l) => l._key !== key))

  // bkz. GÖREV bölüm 3.D - "[💾 Kuralı Kaydet] butonu, Borç ve Alacak tutar bazları
  // matematiksel olarak denkleşmediği sürece pasif (disabled) kalacaktır." Canlı, her
  // render'da yeniden hesaplanır (bkz. postingRuleConstants.ts `checkBalance`).
  const balance = useMemo(() => checkBalance(lines), [lines])

  const save = async () => {
    if (!name.trim()) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kural Adı zorunludur.' })
      return
    }
    if (lines.some((l) => !l.accountCode)) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Tüm yevmiye satırlarında Hesap seçimi zorunludur.' })
      return
    }
    if (!balance.balanced) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: balance.message ?? 'Borç/Alacak dengesi hatalı.' })
      return
    }
    const payload: PostingRule = {
      id: rule?.id,
      name: name.trim(),
      eventType,
      priority,
      isActive,
      conditionJson: serializeConditions(conditions),
      lines: lines.map((l, i): PostingRuleLine => ({ accountCode: l.accountCode, side: l.side, amountBasis: l.amountBasis as PostingRuleLine['amountBasis'], lineOrder: i + 1 })),
    }
    setSaving(true)
    try {
      await onSave(payload)
    } catch {
      // bkz. çağıranın (PostingRulesPage.tsx) kendi onSave sarmalayıcısı - hata orada zaten
      // showNotification ile toast'a bağlanıp yeniden fırlatılıyor; burada modal AÇIK kalsın
      // (kullanıcı düzeltip tekrar deneyebilsin) diye yalnızca saving state resetlenir.
    } finally {
      setSaving(false)
    }
  }

  const debitLines = lines.filter((l) => l.side === 'DEBIT')
  const creditLines = lines.filter((l) => l.side === 'CREDIT')

  return (
    <Modal title={rule ? 'Kuralı Düzenle' : 'Yeni Kural Ekle'} onClose={onClose} wide>
      <div className="posting-rule-modal-section">
        <div className="form-grid-2">
          <label className="form-col-span-2">
            Kural Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
            <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Örn. Peşin Satış Faturası" required />
          </label>
          <label>
            Tetikleyici Olay <span style={{ color: 'var(--color-danger)' }}>*</span>
            <select value={eventType} onChange={(e) => setEventType(e.target.value)}>
              {Object.entries(EVENT_TYPE_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label} ({code})
                </option>
              ))}
            </select>
          </label>
          <label>
            Öncelik
            <input type="number" value={priority} onChange={(e) => setPriority(Number(e.target.value))} />
            <span className="form-field-hint">Düşük sayı önce denenir - aynı olay için birden fazla kural varsa sırayla eşleşen ilki kullanılır.</span>
          </label>
          <label>
            Durum
            <select value={isActive ? '1' : '0'} onChange={(e) => setIsActive(e.target.value === '1')}>
              <option value="1">Aktif</option>
              <option value="0">Pasif</option>
            </select>
          </label>
        </div>
      </div>

      <div className="posting-rule-modal-section">
        <div className="posting-rule-modal-section-header">
          <h4>EĞER (Şartlar)</h4>
          <button type="button" className="btn btn-secondary btn-sm" onClick={addCondition}>
            <Plus size={14} /> Şart Ekle
          </button>
        </div>
        {conditions.length === 0 && <div className="dynamic-row-empty">Şart eklenmedi - bu kural her zaman eşleşir (koşulsuz).</div>}
        <div className="dynamic-row-list">
          {conditions.map((cond) => {
            const fieldDef = conditionFields[cond.field]
            const operators = fieldDef?.type === 'number' ? NUMBER_OPERATORS : ENUM_OPERATORS
            return (
              <div key={cond._key} className="posting-rule-condition-row">
                <select
                  value={cond.field}
                  onChange={(e) => {
                    const nextField = e.target.value
                    const nextType = conditionFields[nextField]?.type
                    updateCondition(cond._key, { field: nextField, operator: nextType === 'number' ? 'EQUALS' : 'EQUALS', value: '', values: [] })
                  }}
                >
                  {Object.entries(conditionFields).map(([f, def]) => (
                    <option key={f} value={f}>
                      {def.label} ({f})
                    </option>
                  ))}
                </select>
                <select value={cond.operator} onChange={(e) => updateCondition(cond._key, { operator: e.target.value, value: '', values: [] })}>
                  {operators.map((op) => (
                    <option key={op} value={op}>
                      {OPERATOR_LABELS[op]}
                    </option>
                  ))}
                </select>
                {fieldDef?.type === 'enum' && cond.operator === 'IN' && (
                  <div className="posting-rule-condition-checklist">
                    {fieldDef.options?.map((opt) => (
                      <label key={opt.value} className="posting-rule-condition-checklist-item">
                        <input
                          type="checkbox"
                          checked={cond.values.includes(opt.value)}
                          onChange={(e) =>
                            updateCondition(cond._key, {
                              values: e.target.checked ? [...cond.values, opt.value] : cond.values.filter((v) => v !== opt.value),
                            })
                          }
                        />
                        {opt.label}
                      </label>
                    ))}
                  </div>
                )}
                {fieldDef?.type === 'enum' && cond.operator !== 'IN' && (
                  <select value={cond.value} onChange={(e) => updateCondition(cond._key, { value: e.target.value })}>
                    <option value="">Seçiniz</option>
                    {fieldDef.options?.map((opt) => (
                      <option key={opt.value} value={opt.value}>
                        {opt.label}
                      </option>
                    ))}
                  </select>
                )}
                {fieldDef?.type === 'number' && (
                  <input type="number" value={cond.value} onChange={(e) => updateCondition(cond._key, { value: e.target.value })} placeholder="Değer" />
                )}
                <button type="button" className="icon-btn" title="Şartı Sil" onClick={() => removeCondition(cond._key)}>
                  <Trash2 size={14} />
                </button>
              </div>
            )
          })}
        </div>
      </div>

      <div className="posting-rule-modal-section">
        <div className="posting-rule-modal-section-header">
          <h4>İSE (Yevmiye Şablonu)</h4>
        </div>
        <div className="posting-rule-line-columns">
          <div className="posting-rule-line-column">
            <div className="posting-rule-line-column-header status-badge status-approved">{SIDE_LABELS.DEBIT}</div>
            {debitLines.map((line) => (
              <LineRowEditor key={line._key} line={line} accounts={accounts} onChange={(patch) => updateLine(line._key, patch)} onRemove={() => removeLine(line._key)} />
            ))}
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => addLine('DEBIT')}>
              <Plus size={14} /> Satır Ekle
            </button>
          </div>
          <div className="posting-rule-line-column">
            <div className="posting-rule-line-column-header status-badge status-cancelled">{SIDE_LABELS.CREDIT}</div>
            {creditLines.map((line) => (
              <LineRowEditor key={line._key} line={line} accounts={accounts} onChange={(patch) => updateLine(line._key, patch)} onRemove={() => removeLine(line._key)} />
            ))}
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => addLine('CREDIT')}>
              <Plus size={14} /> Satır Ekle
            </button>
          </div>
        </div>
        <div className={`posting-rule-balance-hint ${balance.balanced ? 'posting-rule-balance-ok' : 'posting-rule-balance-error'}`}>
          {balance.balanced ? '✓ Borç ve Alacak dengeli.' : balance.message}
        </div>
      </div>

      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={onClose}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" disabled={!balance.balanced || saving} onClick={save}>
          💾 Kuralı Kaydet
        </button>
      </div>
    </Modal>
  )
}

function LineRowEditor({
  line,
  accounts,
  onChange,
  onRemove,
}: {
  line: LineRow
  accounts: ChartOfAccount[]
  onChange: (patch: Partial<LineRow>) => void
  onRemove: () => void
}) {
  return (
    <div className="posting-rule-line-row">
      <AccountOrTokenPicker accounts={accounts} tokens={ACCOUNT_TOKENS} value={line.accountCode} onChange={(code) => onChange({ accountCode: code })} />
      <select value={line.amountBasis} onChange={(e) => onChange({ amountBasis: e.target.value })}>
        {Object.entries(AMOUNT_BASIS_LABELS).map(([basis, label]) => (
          <option key={basis} value={basis}>
            {label}
          </option>
        ))}
      </select>
      <button type="button" className="icon-btn" title="Satırı Sil" onClick={onRemove}>
        <Trash2 size={14} />
      </button>
    </div>
  )
}
