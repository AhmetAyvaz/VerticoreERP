import { useEffect, useState, type FormEvent, type KeyboardEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount, Customer, JournalEntry, JournalEntryLine, Supplier } from '../../api/types'
import { SearchableSelect } from '../../components/SearchableSelect'
import { todayLocalDate } from '../../utils/date'

const ENTRY_TYPE_LABELS: Record<string, string> = {
  ACILIS: 'Açılış Fişi',
  TAHSIL: 'Tahsil Fişi',
  TEDIYE: 'Tediye Fişi',
  MAHSUP: 'Mahsup Fişi',
  KAPANIS: 'Kapanış Fişi',
}
const DOCUMENT_TYPE_LABELS: Record<string, string> = {
  FATURA: 'Fatura',
  CEK: 'Çek',
  MAKBUZ: 'Makbuz',
  DEKONT: 'Dekont',
  Z_RAPORU: 'Z Raporu',
  DIGER: 'Diğer',
}

interface FormLine extends JournalEntryLine {
  /** Yalnizca UI - satirin kendine ozel React key'i (silme/yeniden siralamada index kaymasini onler). */
  _key: number
}

let lineKeySeq = 0
function emptyLine(): FormLine {
  return { _key: ++lineKeySeq, accountCode: '', accountName: '', description: '', debit: 0, credit: 0 }
}

/** bkz. GÖREV bölüm 3.B.6 (madde 47) - hesap kodu 120 ile basliyorsa Musteri, 320 ile
 * basliyorsa Tedarikci; digerlerinde Cari alani kilitlidir. */
function partyKindFor(accountCode: string): 'CUSTOMER' | 'SUPPLIER' | null {
  if (accountCode.startsWith('120')) return 'CUSTOMER'
  if (accountCode.startsWith('320')) return 'SUPPLIER'
  return null
}

/**
 * bkz. GÖREV bölüm 2-3 (madde 47) - Yevmiye Fişi formu; eski standalone
 * `/accounting/journal-entries/form` sayfasının YERİNE geçer, artık
 * `JournalEntryListPage.tsx`'in "+ Yeni Yevmiye Fişi" butonuyla açtığı
 * `Drawer.tsx` içinde render edilir (bkz. GÖREV bölüm 2 - "Ultra Geniş
 * Slide-over Drawer", 9 sütunlu tablonun sıkışmasını önlemek için).
 * bkz. GÖREV bölüm 2/5.C (madde 48) - `editEntry` verilirse form DÜZENLEME modunda açılır
 * (PUT /{id}) - yalnızca manuel (OTOMATIK olmayan) fişler için JournalEntryListPage.tsx
 * tarafından ("✏️ Düzenle") çağrılır; backend zaten bu kısıtı tekrar doğrular
 * (bkz. JournalEntryController.update() - "Statü Kısıt Mimarisi").
 */
export function JournalEntryForm({ onSaved, editEntry }: { onSaved: () => void; editEntry?: JournalEntry }) {
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [customers, setCustomers] = useState<Customer[]>([])
  const [suppliers, setSuppliers] = useState<Supplier[]>([])

  const [entryType, setEntryType] = useState(editEntry?.entryType ?? 'MAHSUP')
  const [entryNumber, setEntryNumber] = useState(editEntry?.entryNumber ?? '')
  const [entryDate, setEntryDate] = useState(() => editEntry?.entryDate ?? todayLocalDate())
  const [description, setDescription] = useState(editEntry?.description ?? '')
  const [lines, setLines] = useState<FormLine[]>(
    editEntry?.lines?.length ? editEntry.lines.map((l) => ({ ...l, _key: ++lineKeySeq })) : [emptyLine(), emptyLine()],
  )
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  // bkz. PHASE 3 (Muhasebe Altyapısı) - GÖREV bölüm 14: fişte yalnızca Alt Hesap (isSelectable)
  // seçilebilir; backend artık AYNI kısıtı ZORUNLU kılıyor (bkz. JournalEntryController.
  // validateLines()) - burada filtrelenmezse kullanıcı GRUP/SINIF/ANA_HESAP seçip submit
  // anında şaşırtıcı bir 400 hatasıyla karşılaşırdı.
  const selectableAccounts = accounts.filter((a) => a.isSelectable)

  useEffect(() => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
    apiClient.get<Customer[]>('/api/sales/customers').then((res) => setCustomers(res.data))
    apiClient.get<Supplier[]>('/api/purchases/suppliers').then((res) => setSuppliers(res.data))
  }, [])

  const updateLine = (key: number, patch: Partial<FormLine>) => {
    setLines((prev) => prev.map((l) => (l._key === key ? { ...l, ...patch } : l)))
  }

  const onAccountChange = (key: number, account: ChartOfAccount) => {
    const kind = partyKindFor(account.accountCode)
    updateLine(key, {
      accountCode: account.accountCode,
      accountName: account.accountName,
      // bkz. GÖREV bölüm 3.B.6 - hesap degisince Cari secimi sifirlanir (onceki hesabin
      // Cari'si baska bir hesap turune tasinip yanlislikla kalici olmasin diye).
      partyType: kind ?? undefined,
      partyId: undefined,
    })
  }

  const addLine = () => setLines((prev) => [...prev, emptyLine()])
  const removeLine = (key: number) => setLines((prev) => prev.filter((l) => l._key !== key))

  const totalDebit = lines.reduce((sum, l) => sum + (Number(l.debit) || 0), 0)
  const totalCredit = lines.reduce((sum, l) => sum + (Number(l.credit) || 0), 0)
  const diff = Math.round((totalDebit - totalCredit) * 100) / 100
  const validLineCount = lines.filter((l) => l.accountCode && ((Number(l.debit) || 0) > 0 || (Number(l.credit) || 0) > 0)).length

  // bkz. GÖREV bölüm 3.C.3 (Katı Kaydetme Şartları) - 3 şart AYNI ANDA saglanmali.
  const canSave = diff === 0 && totalDebit > 0 && validLineCount >= 2

  /** bkz. GÖREV bölüm 3.C.2 (Otomatik Bakiye Eşitleme Kısayolu) - CTRL+Space veya F9,
   * tarayicinin varsayilan davranisini (sayfa kaydirma vb.) engelleyip mevcut Borc-Alacak
   * farkini bu hucreye yazarak fisi dengeler. */
  const onBalanceShortcut = (e: KeyboardEvent<HTMLInputElement>, key: number, side: 'debit' | 'credit') => {
    const isShortcut = (e.ctrlKey && e.code === 'Space') || e.key === 'F9'
    if (!isShortcut) return
    e.preventDefault()
    if (side === 'debit') {
      const amount = Math.max(0, Math.round((totalCredit - totalDebit) * 100) / 100)
      updateLine(key, { debit: amount, credit: 0 })
    } else {
      const amount = Math.max(0, Math.round((totalDebit - totalCredit) * 100) / 100)
      updateLine(key, { credit: amount, debit: 0 })
    }
  }

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!canSave) {
      setError('Fis dengelenmeden, en az 2 gecerli satir olmadan veya toplam sifirken kaydedilemez.')
      return
    }
    setSaving(true)
    try {
      const payload: Partial<JournalEntry> = {
        entryNumber: entryNumber.trim() || undefined,
        entryDate,
        entryType,
        description: description.trim() || undefined,
        lines: lines
          .filter((l) => l.accountCode && ((Number(l.debit) || 0) > 0 || (Number(l.credit) || 0) > 0))
          .map(({ _key: _k, accountName: _an, ...rest }) => rest),
      }
      if (editEntry?.id) {
        await apiClient.put(`/api/accounting/journal-entries/${editEntry.id}`, payload)
      } else {
        await apiClient.post('/api/accounting/journal-entries', payload)
      }
      onSaved()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Yevmiye fisi kaydedilemedi')
    } finally {
      setSaving(false)
    }
  }

  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  return (
    <form onSubmit={onSubmit}>
      {error && <p className="form-error">{error}</p>}
      <div className="form-grid-2">
        <label>
          Fiş Tipi <span style={{ color: 'var(--color-danger)' }}>*</span>
          <select value={entryType} onChange={(e) => setEntryType(e.target.value)} required>
            {Object.entries(ENTRY_TYPE_LABELS).map(([code, label]) => (
              <option key={code} value={code}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label>
          Fiş Numarası
          <input
            value={entryNumber}
            onChange={(e) => setEntryNumber(e.target.value)}
            placeholder="Bos birakilirsa otomatik atanir (orn. YEV-2026-000001)"
          />
        </label>
        <label>
          Tarih <span style={{ color: 'var(--color-danger)' }}>*</span>
          <input type="date" value={entryDate} onChange={(e) => setEntryDate(e.target.value)} required />
        </label>
        <label className="form-col-span-2">
          Fiş Açıklaması
          <input value={description} onChange={(e) => setDescription(e.target.value)} />
        </label>
      </div>

      <div style={{ overflowX: 'auto' }}>
        <table className="items-table">
          <thead>
            <tr>
              <th style={{ minWidth: '200px' }}>Hesap Kodu *</th>
              <th style={{ minWidth: '160px' }}>Hesap Adı</th>
              <th style={{ minWidth: '160px' }}>Satır Açıklaması</th>
              <th style={{ minWidth: '120px' }}>Belge Tipi</th>
              <th style={{ minWidth: '140px' }}>Belge Tarihi &amp; No</th>
              <th style={{ minWidth: '180px' }}>Cari / VKN-TCKN</th>
              <th style={{ minWidth: '110px' }}>Borç (TL)</th>
              <th style={{ minWidth: '110px' }}>Alacak (TL)</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {lines.map((line) => {
              const kind = partyKindFor(line.accountCode)
              return (
                <tr key={line._key}>
                  <td>
                    <SearchableSelect
                      options={selectableAccounts}
                      getId={(a) => a.id!}
                      getLabel={(a) => `${a.accountCode} - ${a.accountName}`}
                      value={accounts.find((a) => a.accountCode === line.accountCode)?.id ?? ''}
                      onChange={(id) => {
                        const account = accounts.find((a) => a.id === id)
                        if (account) onAccountChange(line._key, account)
                      }}
                      placeholder="Hesap ara... (orn. 100)"
                      tableCell
                    />
                  </td>
                  <td>
                    <input value={line.accountName ?? ''} disabled title="Hesap kodu secilince otomatik dolar" />
                  </td>
                  <td>
                    <input value={line.description ?? ''} onChange={(e) => updateLine(line._key, { description: e.target.value })} />
                  </td>
                  <td>
                    <select
                      value={line.documentType ?? ''}
                      onChange={(e) => updateLine(line._key, { documentType: e.target.value || undefined })}
                    >
                      <option value="">Seciniz</option>
                      {Object.entries(DOCUMENT_TYPE_LABELS).map(([code, label]) => (
                        <option key={code} value={code}>
                          {label}
                        </option>
                      ))}
                    </select>
                  </td>
                  <td>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.2rem' }}>
                      <input
                        type="date"
                        value={line.documentDate ?? ''}
                        onChange={(e) => updateLine(line._key, { documentDate: e.target.value || undefined })}
                        style={{ padding: '0.25rem' }}
                      />
                      <input
                        value={line.documentNumber ?? ''}
                        onChange={(e) => updateLine(line._key, { documentNumber: e.target.value || undefined })}
                        placeholder="Belge No"
                        style={{ padding: '0.25rem' }}
                      />
                    </div>
                  </td>
                  <td>
                    {kind === 'CUSTOMER' ? (
                      <SearchableSelect
                        options={customers}
                        getId={(c) => c.id!}
                        getLabel={(c) => `${c.companyName}${c.taxNumber ? ` (${c.taxNumber})` : ''}`}
                        value={line.partyId ?? ''}
                        onChange={(id) => updateLine(line._key, { partyId: id, partyType: 'CUSTOMER' })}
                        placeholder="Musteri ara..."
                        tableCell
                      />
                    ) : kind === 'SUPPLIER' ? (
                      <SearchableSelect
                        options={suppliers}
                        getId={(s) => s.id!}
                        getLabel={(s) => `${s.companyName}${s.taxNumber ? ` (${s.taxNumber})` : ''}`}
                        value={line.partyId ?? ''}
                        onChange={(id) => updateLine(line._key, { partyId: id, partyType: 'SUPPLIER' })}
                        placeholder="Tedarikci ara..."
                        tableCell
                      />
                    ) : (
                      <input disabled title="Cari yalnizca 120 (Alicilar) veya 320 (Saticilar) hesaplarinda secilebilir" />
                    )}
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.01"
                      value={line.debit || ''}
                      onChange={(e) => updateLine(line._key, { debit: Number(e.target.value) || 0, credit: 0 })}
                      onKeyDown={(e) => onBalanceShortcut(e, line._key, 'debit')}
                      title="Bos hucrede CTRL+Space veya F9 ile farki otomatik doldurabilirsiniz"
                    />
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.01"
                      value={line.credit || ''}
                      onChange={(e) => updateLine(line._key, { credit: Number(e.target.value) || 0, debit: 0 })}
                      onKeyDown={(e) => onBalanceShortcut(e, line._key, 'credit')}
                      title="Bos hucrede CTRL+Space veya F9 ile farki otomatik doldurabilirsiniz"
                    />
                  </td>
                  <td>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => removeLine(line._key)}>
                      Sil
                    </button>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
      <div className="card-actions">
        <button type="button" className="btn btn-secondary" onClick={addLine}>
          + Satır Ekle
        </button>
      </div>

      <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '1rem' }}>
        <div style={{ minWidth: '260px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span>Toplam Borç</span>
            <span>{money(totalDebit)}</span>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between' }}>
            <span>Toplam Alacak</span>
            <span>{money(totalCredit)}</span>
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700 }}>
            <span>Fark</span>
            <span className={diff !== 0 ? 'form-error' : undefined}>{money(diff)}</span>
          </div>
        </div>
      </div>

      <div className="card-actions">
        <button type="submit" className="btn btn-primary" disabled={!canSave || saving}>
          {editEntry ? 'Kaydet' : 'Taslak Olarak Kaydet'}
        </button>
        {/* bkz. PHASE 1 (Muhasebe Altyapısı) - CONFLICT #1: yeni fişler artık DRAFT (Taslak)
            başlar, listeden "Postala" ile kesinleştirilir (bkz. JournalEntryListPage.tsx). */}
        {!editEntry && <span className="form-hint">Fiş Taslak (DRAFT) olarak kaydedilecek; raporlara dahil olması için listeden Postalanmalıdır.</span>}
        {!canSave && (
          <span className="form-hint">
            Kaydet icin: Borc = Alacak, toplam &gt; 0 ve en az 2 gecerli satir gerekir.
          </span>
        )}
      </div>
    </form>
  )
}
