import { Trash2 } from 'lucide-react'
import type { PartyBankAccount } from '../api/types'
import { ibanValidationMessage, sanitizeIban } from '../utils/iban'

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 6 -
 * `PartyContactManager`/`PartyAddressManager` ile AYNI desen: TAMAMEN KONTROLLU, üst formun
 * `bankAccounts[]` state'inin bir parçası, Kaydet'e basılana kadar yerel state'te yönetilir.
 * IBAN alanı: paste/type anında otomatik sanitize + MOD97 doğrulama sonucu satır altında
 * anlık gösterilir (kaydetme engellenmez - salt uyarı; sunucu tarafı da kendi kuralını
 * uygular, bkz. CustomerController/SupplierController).
 */
export function PartyBankAccountManager({ value, onChange }: { value: PartyBankAccount[]; onChange: (next: PartyBankAccount[]) => void }) {
  const update = (index: number, patch: Partial<PartyBankAccount>) => {
    onChange(value.map((a, i) => (i === index ? { ...a, ...patch } : a)))
  }

  const setDefault = (index: number) => {
    onChange(value.map((a, i) => ({ ...a, isDefault: i === index })))
  }

  const add = () => {
    onChange([...value, { bankName: '', branchCode: '', iban: '', accountHolderName: '', currency: 'TRY', swiftBic: '', isDefault: value.length === 0 }])
  }

  const remove = (index: number) => {
    onChange(value.filter((_, i) => i !== index))
  }

  return (
    <div>
      {value.length === 0 && <div className="dynamic-row-empty">Henuz banka hesabi eklenmedi.</div>}
      <div className="dynamic-row-list">
        {value.map((account, index) => {
          const ibanWarning = ibanValidationMessage(account.iban ?? '')
          return (
            <div key={account.id ?? `new-${index}`} className="dynamic-row-card">
              <div className="dynamic-row-card-header">
                <span className="dynamic-row-card-badge">Banka Hesabi {index + 1}</span>
                <button type="button" className="btn btn-danger btn-sm" onClick={() => remove(index)} title="Sil">
                  <Trash2 size={14} />
                </button>
              </div>
              <div className="form-grid-2">
                <label>
                  Banka Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <input value={account.bankName} onChange={(e) => update(index, { bankName: e.target.value })} required />
                </label>
                <label>
                  Şube Kodu
                  <input value={account.branchCode ?? ''} onChange={(e) => update(index, { branchCode: e.target.value })} />
                </label>
                <label className="form-col-span-2">
                  IBAN <span style={{ color: 'var(--color-danger)' }}>*</span>
                  <input
                    value={account.iban}
                    onChange={(e) => update(index, { iban: sanitizeIban(e.target.value) })}
                    onPaste={(e) => {
                      e.preventDefault()
                      update(index, { iban: sanitizeIban(e.clipboardData.getData('text')) })
                    }}
                    placeholder="TR.."
                    maxLength={34}
                    required
                  />
                  {ibanWarning && (
                    <span className="form-field-hint" style={{ color: 'var(--color-danger)' }}>
                      ⚠ {ibanWarning}
                    </span>
                  )}
                  {!ibanWarning && account.iban && (
                    <span className="form-field-hint" style={{ color: 'var(--color-success)' }}>
                      ✓ Geçerli IBAN
                    </span>
                  )}
                </label>
                <label>
                  Hesap Sahibi Ünvanı
                  <input value={account.accountHolderName ?? ''} onChange={(e) => update(index, { accountHolderName: e.target.value })} />
                </label>
                <label>
                  Döviz Cinsi
                  <select value={account.currency ?? 'TRY'} onChange={(e) => update(index, { currency: e.target.value as PartyBankAccount['currency'] })}>
                    <option value="TRY">TRY</option>
                    <option value="USD">USD</option>
                    <option value="EUR">EUR</option>
                  </select>
                </label>
                <label>
                  Swift/BIC Kodu
                  <input value={account.swiftBic ?? ''} onChange={(e) => update(index, { swiftBic: e.target.value.toUpperCase() })} maxLength={11} />
                </label>
                <label className="field-checkbox form-col-span-2">
                  <input type="radio" name="party-bank-account-default" checked={account.isDefault ?? false} onChange={() => setDefault(index)} />
                  Varsayılan Hesap
                </label>
              </div>
            </div>
          )
        })}
      </div>
      <button type="button" className="btn btn-secondary" style={{ marginTop: 'var(--space-4)' }} onClick={add}>
        + Yeni Banka/IBAN Ekle
      </button>
    </div>
  )
}
