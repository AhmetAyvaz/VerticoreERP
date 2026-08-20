import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { JournalEntryLine } from '../../api/types'
import { isFieldActive, isFieldRequired, useFieldDefinitions } from '../../hooks/useFieldDefinitions'
import { todayLocalDate } from '../../utils/date'

const SCREEN_KEY = 'accounting.journal_entries.form'
const emptyLine: JournalEntryLine = { accountCode: '', description: '', debit: 0, credit: 0 }

/** bkz. serp-spec.md SS5.2 (Yevmiye Fisi Olusturma - manuel MAHSUP fisi), docs/ui-patterns.md SS5,
 * SS0.1/SS1/SS4/SS13. DOKUNMA: Kaydet butonunun disabled={!balanced} mantigina dokunulmadi - bu
 * borc/alacak denge kontrolu, onay (DRAFT->APPROVED) akisiyla ilgisiz, ayri bir is kurali. */
export function JournalEntryFormPage() {
  const navigate = useNavigate()
  const { fields } = useFieldDefinitions(SCREEN_KEY)
  const [entryDate, setEntryDate] = useState(() => todayLocalDate())
  const [description, setDescription] = useState('')
  const [lines, setLines] = useState<JournalEntryLine[]>([{ ...emptyLine }, { ...emptyLine }])
  const [error, setError] = useState<string | null>(null)

  const entryDateActive = isFieldActive(fields, 'entry_date')
  const entryDateRequired = isFieldRequired(fields, 'entry_date')
  const descriptionActive = isFieldActive(fields, 'description')
  const accountCodeActive = isFieldActive(fields, 'account_code')
  const accountCodeRequired = isFieldRequired(fields, 'account_code')
  const lineDescriptionActive = isFieldActive(fields, 'line_description')
  const debitActive = isFieldActive(fields, 'debit')
  const creditActive = isFieldActive(fields, 'credit')

  const updateLine = (index: number, patch: Partial<JournalEntryLine>) => {
    setLines((prev) => prev.map((l, i) => (i === index ? { ...l, ...patch } : l)))
  }

  const addLine = () => setLines((prev) => [...prev, { ...emptyLine }])
  const removeLine = (index: number) => setLines((prev) => prev.filter((_, i) => i !== index))

  const totalDebit = lines.reduce((sum, l) => sum + (Number(l.debit) || 0), 0)
  const totalCredit = lines.reduce((sum, l) => sum + (Number(l.credit) || 0), 0)
  const balanced = totalDebit === totalCredit && totalDebit > 0

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!balanced) {
      setError('Borc ve alacak toplamlari esit ve sifirdan buyuk olmali')
      return
    }
    try {
      await apiClient.post('/api/accounting/journal-entries', {
        entryDate: entryDateActive ? entryDate : undefined,
        entryType: 'MAHSUP',
        description: descriptionActive ? description || undefined : undefined,
        lines: lines.filter((l) => l.accountCode),
      })
      navigate('/accounting/transactions')
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Yevmiye fisi kaydedilemedi')
    }
  }

  return (
    <div>
      <h2>Yevmiye Fisi Olustur</h2>
      <div className="card">
        {error && <p className="form-error">{error}</p>}
        <form onSubmit={onSubmit}>
          <div className="card-field-grid">
            {entryDateActive && (
              <label>
                Tarih{entryDateRequired && <span style={{ color: 'var(--color-danger)' }}> *</span>}
                <input type="date" value={entryDate} onChange={(e) => setEntryDate(e.target.value)} required={entryDateRequired} />
              </label>
            )}
            {descriptionActive && (
              <label>
                Aciklama
                <input value={description} onChange={(e) => setDescription(e.target.value)} />
              </label>
            )}
          </div>
          <table className="items-table">
            <thead>
              <tr>
                {accountCodeActive && <th>Hesap Kodu{accountCodeRequired && ' *'}</th>}
                {lineDescriptionActive && <th>Aciklama</th>}
                {debitActive && <th>Borc</th>}
                {creditActive && <th>Alacak</th>}
                <th></th>
              </tr>
            </thead>
            <tbody>
              {lines.map((line, index) => (
                <tr key={index}>
                  {accountCodeActive && (
                    <td>
                      <input
                        value={line.accountCode}
                        onChange={(e) => updateLine(index, { accountCode: e.target.value })}
                        required={accountCodeRequired}
                      />
                    </td>
                  )}
                  {lineDescriptionActive && (
                    <td>
                      <input value={line.description ?? ''} onChange={(e) => updateLine(index, { description: e.target.value })} />
                    </td>
                  )}
                  {debitActive && (
                    <td>
                      <input
                        type="number"
                        value={line.debit}
                        onChange={(e) => updateLine(index, { debit: Number(e.target.value) || 0, credit: 0 })}
                      />
                    </td>
                  )}
                  {creditActive && (
                    <td>
                      <input
                        type="number"
                        value={line.credit}
                        onChange={(e) => updateLine(index, { credit: Number(e.target.value) || 0, debit: 0 })}
                      />
                    </td>
                  )}
                  <td>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => removeLine(index)}>
                      Sil
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="card-actions">
            <button type="button" className="btn btn-secondary" onClick={addLine}>
              + Satir Ekle
            </button>
          </div>
          <p>
            Toplam Borc: {totalDebit.toFixed(2)} / Toplam Alacak: {totalCredit.toFixed(2)}{' '}
            {!balanced && <span className="form-error">(esit degil)</span>}
          </p>
          <div className="card-actions">
            <button type="submit" className="btn btn-primary" disabled={!balanced}>
              Kaydet
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
