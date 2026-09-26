import { X } from 'lucide-react'
import { useEffect, useState, type FormEvent, type KeyboardEvent } from 'react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { ChartOfAccount, Customer, JournalEntry, JournalEntryLine, Supplier } from '../../api/types'
import { SearchableSelect } from '../../components/SearchableSelect'
import { LookupField } from '../../components/LookupField'
import { customerLookupColumns, supplierLookupColumns, partyDisplayLabel, partySearchText } from '../../components/lookupColumns'
import { todayLocalDate } from '../../utils/date'
import { DateField } from '../../components/DateField'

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
 * `/accounting/journal-entries/form` sayfasının YERİNE geçer.
 * bkz. GÖREV bölüm 2/5.C (madde 48) - `editEntry` verilirse form DÜZENLEME modunda açılır
 * (PUT /{id}) - yalnızca manuel (OTOMATIK olmayan) fişler için JournalEntryListPage.tsx
 * tarafından ("✏️ Düzenle") çağrılır; backend zaten bu kısıtı tekrar doğrular
 * (bkz. JournalEntryController.update() - "Statü Kısıt Mimarisi").
 * bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 1 - Fatura Ekleme Formu'yla
 * (bkz. SalesInvoiceFormPage.tsx) BİREBİR aynı `.card`/`.card-field-grid` kart düzenini kendi
 * İÇİNDE taşır (böylece `JournalEntryCreatePage.tsx` VE `JournalEntryDetailPage.tsx`
 * DÜZENLEME modu AYNI görünümü otomatik alır); satır tablosu `table-layout: fixed` + yüzdesel
 * sütun genişlikleriyle konteynerin İÇİNE kesin sığar (yatay scroll OLUŞTURMAZ) - "Satır
 * Açıklaması" esnek/geniş, "Hesap Kodu"/"Borç"/"Alacak" minimal sabit genişlikte, "Belge
 * Tarihi & No" küçük yazı tipiyle sıkıştırılmıştır.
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
  const { showNotification } = useNotification()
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
  const hasAmount = (l: FormLine) => (Number(l.debit) || 0) > 0 || (Number(l.credit) || 0) > 0
  const validLineCount = lines.filter((l) => l.accountCode && hasAmount(l)).length
  // bkz. "SERP Yevmiye Fişi UI, Otomatik Açıklama, e-İrsaliye/Fatura Paralel Mantığı & Tablo
  // Layout Refactoring" master prompt bölüm 5 - "Strict Balance Guard & Field Validation":
  // Borç/Alacak tutarı girilmiş ama Hesap Kodu SEÇİLMEMİŞ bir satır eskiden sessizce submit
  // payload'ından filtrelenip (bkz. onSubmit) YOK SAYILIYORDU - kullanıcı satırı "dolu"
  // sanırken fiş o veri OLMADAN kaydediliyordu. Artık böyle bir "yetim" satır VARSA kaydetme
  // TAMAMEN engellenir (yalnızca o satırı görmezden gelmek YERİNE) ve Hesap Kodu hücresi
  // kırmızı çerçeveyle işaretlenir (bkz. render).
  const orphanLineKeys = new Set(lines.filter((l) => hasAmount(l) && !l.accountCode).map((l) => l._key))

  // bkz. GÖREV bölüm 3.C.3 (Katı Kaydetme Şartları) - 3 şart AYNI ANDA saglanmali + yetim satir yok.
  const canSave = diff === 0 && totalDebit > 0 && validLineCount >= 2 && orphanLineKeys.size === 0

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
    if (!canSave) {
      showNotification({
        type: 'error',
        title: 'Doğrulama Hatası',
        message: 'Fiş dengelenmeden, en az 2 geçerli satır olmadan, toplam sıfırken veya Hesap Kodu eksik bir satır varken kaydedilemez.',
      })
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
      showNotification({ type: 'success', title: 'Yevmiye Fişi Kaydedildi', message: 'Yevmiye fişi başarıyla kaydedildi.' })
      onSaved()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Yevmiye Fişi Kaydedilemedi', message: err.response?.data?.message ?? 'Yevmiye fişi kaydedilemedi' })
    } finally {
      setSaving(false)
    }
  }

  const money = (n: number) => n.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

  return (
    <div className="card">
      <form onSubmit={onSubmit}>
      <div className="card-field-grid">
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
            placeholder="Boş bırakılırsa otomatik atanır (örn. YEV-2026-000001)"
          />
        </label>
        <label>
          Tarih <span style={{ color: 'var(--color-danger)' }}>*</span>
          <DateField value={entryDate} onChange={(e) => setEntryDate(e.target.value)} required />
        </label>
        <label style={{ flex: '1 1 260px' }}>
          Fiş Açıklaması
          <input value={description} onChange={(e) => setDescription(e.target.value)} />
        </label>
      </div>

      {/* bkz. sınıf yorumu + PROGRESS madde 115 QA (BUG-13) - `table-layout: fixed` + yüzdesel
          genişlikler; "Satır Açıklaması" en büyük payı alır. BORÇ/ALACAK sütunları %8→%11'e
          çıkarıldı (6+ haneli tutarların kırpılmaması için) ve konteyner dar kalırsa yatay
          scroll'a izin verilir (min-width ile). */}
      <div style={{ width: '100%', overflowX: 'auto' }}>
        <table className="items-table journal-entry-table" style={{ minWidth: '1100px' }}>
          <thead>
            <tr>
              <th style={{ width: '14%' }}>Hesap Kodu *</th>
              <th style={{ width: '10%' }}>Hesap Adı</th>
              <th style={{ width: '18%' }}>Satır Açıklaması</th>
              <th style={{ width: '9%' }}>Belge Tipi</th>
              <th style={{ width: '11%' }}>Belge Tarihi &amp; No</th>
              <th style={{ width: '13%' }}>Cari / VKN-TCKN</th>
              <th style={{ width: '11%' }}>Borç (TL)</th>
              <th style={{ width: '11%' }}>Alacak (TL)</th>
              <th style={{ width: '3%' }}></th>
            </tr>
          </thead>
          <tbody>
            {lines.map((line) => {
              const kind = partyKindFor(line.accountCode)
              return (
                <tr key={line._key}>
                  <td style={orphanLineKeys.has(line._key) ? { boxShadow: 'inset 0 0 0 1px var(--color-danger)' } : undefined}>
                    <SearchableSelect
                      options={selectableAccounts}
                      getId={(a) => a.id!}
                      getLabel={(a) => `${a.accountCode} - ${a.accountName}`}
                      value={accounts.find((a) => a.accountCode === line.accountCode)?.id ?? ''}
                      onChange={(id) => {
                        const account = accounts.find((a) => a.id === id)
                        if (account) onAccountChange(line._key, account)
                      }}
                      placeholder="Hesap ara... (örn. 100)"
                      tableCell
                    />
                    {orphanLineKeys.has(line._key) && (
                      <div className="form-error" style={{ fontSize: '0.7rem' }}>
                        Hesap Kodu zorunlu
                      </div>
                    )}
                  </td>
                  <td>
                    <input value={line.accountName ?? ''} disabled title="Hesap kodu seçilince otomatik dolar" />
                  </td>
                  <td>
                    <input value={line.description ?? ''} onChange={(e) => updateLine(line._key, { description: e.target.value })} />
                  </td>
                  <td>
                    <select
                      value={line.documentType ?? ''}
                      onChange={(e) => updateLine(line._key, { documentType: e.target.value || undefined })}
                    >
                      <option value="">Seçiniz</option>
                      {Object.entries(DOCUMENT_TYPE_LABELS).map(([code, label]) => (
                        <option key={code} value={code}>
                          {label}
                        </option>
                      ))}
                    </select>
                  </td>
                  <td>
                    {/* bkz. sınıf yorumu - "Belge Tarihi & No" küçük yazı tipi/sıkıştırılmış
                        input'larla (Fatura'daki İskonto hücresiyle AYNI kompaktlık ilkesi). */}
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '0.2rem' }}>
                      <DateField value={line.documentDate ?? ''}
                        onChange={(e) => updateLine(line._key, { documentDate: e.target.value || undefined })}
                        style={{ padding: '0.2rem 0.3rem', fontSize: '0.75rem' }} />
                      <input
                        value={line.documentNumber ?? ''}
                        onChange={(e) => updateLine(line._key, { documentNumber: e.target.value || undefined })}
                        placeholder="Belge No"
                        style={{ padding: '0.2rem 0.3rem', fontSize: '0.75rem' }}
                      />
                    </div>
                  </td>
                  <td>
                    {kind === 'CUSTOMER' ? (
                      <LookupField
                        options={customers}
                        getId={(c) => c.id!}
                        columns={customerLookupColumns}
                        getDisplayLabel={partyDisplayLabel}
                        searchText={partySearchText}
                        value={line.partyId ?? ''}
                        onChange={(id) => updateLine(line._key, { partyId: id, partyType: 'CUSTOMER' })}
                        placeholder="Müşteri ara..."
                        tableCell
                      />
                    ) : kind === 'SUPPLIER' ? (
                      <LookupField
                        options={suppliers}
                        getId={(s) => s.id!}
                        columns={supplierLookupColumns}
                        getDisplayLabel={partyDisplayLabel}
                        searchText={partySearchText}
                        value={line.partyId ?? ''}
                        onChange={(id) => updateLine(line._key, { partyId: id, partyType: 'SUPPLIER' })}
                        placeholder="Tedarikçi ara..."
                        tableCell
                      />
                    ) : (
                      <input disabled title="Cari yalnızca 120 (Alıcılar) veya 320 (Satıcılar) hesaplarinda seçilebilir" />
                    )}
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.01"
                      value={line.debit || ''}
                      onChange={(e) => updateLine(line._key, { debit: Number(e.target.value) || 0, credit: 0 })}
                      onKeyDown={(e) => onBalanceShortcut(e, line._key, 'debit')}
                      title="Boş hücrede CTRL+Space veya F9 ile farkı otomatik doldurabilirsiniz"
                    />
                  </td>
                  <td>
                    <input
                      type="number"
                      step="0.01"
                      value={line.credit || ''}
                      onChange={(e) => updateLine(line._key, { credit: Number(e.target.value) || 0, debit: 0 })}
                      onKeyDown={(e) => onBalanceShortcut(e, line._key, 'credit')}
                      title="Boş hücrede CTRL+Space veya F9 ile farkı otomatik doldurabilirsiniz"
                    />
                  </td>
                  <td>
                    <button type="button" className="btn btn-danger btn-sm" onClick={() => removeLine(line._key)} title="Sil" style={{ padding: '0.35rem 0.5rem' }}>
                      <X size={14} />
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

      {/* bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 1 - "Strict Balance
          Guard": canlı hesaplama rozetleri (Toplam Borç/Toplam Alacak/Fark). Fark sıfırdan
          farklıysa VEYA toplamlar sıfıra eşitse (0=0 dahil) "Kaydet" düğmesi `canSave`
          üzerinden ZATEN kilitli tutulur (bkz. aşağı) - bu rozetler yalnızca GÖRSEL geri
          bildirimdir, asıl kilit mantığı `canSave` hesabındadır. */}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1rem', flexWrap: 'wrap' }}>
        <span className="status-badge status-default">Toplam Borç: {money(totalDebit)}</span>
        <span className="status-badge status-default">Toplam Alacak: {money(totalCredit)}</span>
        <span className={`status-badge ${diff === 0 && totalDebit > 0 ? 'status-approved' : 'status-cancelled'}`}>
          {diff === 0 && totalDebit > 0 ? `✓ DENGELİ - Fark: ${money(diff)}` : `✗ Fark: ${money(diff)}`}
        </span>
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
            Kaydet icin: Borc = Alacak, toplam &gt; 0, en az 2 gecerli satir VE her tutarli satirda Hesap Kodu secili olmalidir.
          </span>
        )}
      </div>
      </form>
    </div>
  )
}
