import { confirmDialog } from '../../components/ConfirmDialog'
import { BookOpen, ChevronDown, ChevronRight, Download, Pencil, Trash2, Upload } from 'lucide-react'
import { useEffect, useMemo, useRef, useState, type ChangeEvent, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import type { ChartOfAccount, ChartOfAccountImportResult } from '../../api/types'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { IfPageAction } from '../../components/PermissionGuard'

const ACCOUNT_LEVEL_LABELS: Record<string, string> = {
  GRUP: 'Grup',
  SINIF: 'Sınıf',
  ANA_HESAP: 'Ana Hesap',
  ALT_HESAP: 'Alt Hesap',
}
const LEVEL_DEPTH: Record<string, number> = { GRUP: 0, SINIF: 1, ANA_HESAP: 2, ALT_HESAP: 3 }
const FSC_LABELS: Record<string, string> = {
  DONEN_VARLIK: 'Dönen Varlık',
  DURAN_VARLIK: 'Duran Varlık',
  KV_YABANCI_KAYNAK: 'KV Yabancı Kaynak',
  UV_YABANCI_KAYNAK: 'UV Yabancı Kaynak',
  OZKAYNAK: 'Özkaynak',
}
/** bkz. GÖREV bölüm 17 - "Financial Statement Filter" (ACTIVE/PASSIVE/INCOME/EXPENSE/
 * OFF-BALANCE); bu şemada karşılığı `accountType` (AKTIF/PASIF/GELIR/GIDER) - OFF-BALANCE
 * (nazım hesaplar) bu projede henüz modellenmediğinden filtre seçeneklerinde YOK (bilinçli
 * kapsam sınırı, PROGRESS.md'de belgelenecek). */
const TYPE_FILTER_LABELS: Record<string, string> = { AKTIF: 'Aktif (Varlık)', PASIF: 'Pasif (Kaynak)', GELIR: 'Gelir', GIDER: 'Gider' }

/** bkz. GÖREV bölüm 10-17 (PHASE 2) - düz `parentCode` listesini gerçek bir ağaca (DFS
 * pre-order, kod alfabetik sıralı) çevirir; `DataTable`nin genel-amaçlı sıralama/sanallaştırma
 * mantığı ağaç-sırasını (parent hep child'lardan ÖNCE) koruyamayacağından bu ekran BİLİNÇLİ
 * olarak `DataTable`yi KULLANMAZ, kendi hafif (sanallaştırılmamış - TDHP hiyerarşisi büyük
 * veri seti değildir) tablo render'ını yapar. */
function buildOrderedTree(accounts: ChartOfAccount[]): ChartOfAccount[] {
  const childrenByParent = new Map<string, ChartOfAccount[]>()
  const roots: ChartOfAccount[] = []
  for (const a of accounts) {
    if (a.parentCode) {
      const list = childrenByParent.get(a.parentCode) ?? []
      list.push(a)
      childrenByParent.set(a.parentCode, list)
    } else {
      roots.push(a)
    }
  }
  const byCode = (arr: ChartOfAccount[]) => arr.sort((x, y) => x.accountCode.localeCompare(y.accountCode, 'tr'))
  byCode(roots)
  childrenByParent.forEach(byCode)
  const ordered: ChartOfAccount[] = []
  const visit = (node: ChartOfAccount) => {
    ordered.push(node)
    ;(childrenByParent.get(node.accountCode) ?? []).forEach(visit)
  }
  roots.forEach(visit)
  return ordered
}

type WizardStep = 'select' | 'preview' | 'done'

/**
 * bkz. serp-spec.md SS5.1 (Tek Duzen Hesap Plani) ve GÖREV bölüm 1 (madde
 * 47) + PHASE 2 (Muhasebe Altyapısı, Tree-Grid) - Excel Import Wizard
 * (Format/Validation/Preview - bkz. GÖREV bölüm 21), Düzenle/Sil (kullanım
 * guard'ı + soft-delete), effective-active gösterimi (bkz. GÖREV bölüm 16).
 * Manuel eklemede TEK TEK eklenen hesaplar yalnızca Alt Hesap olabilir,
 * Grup/Sınıf/Ana Hesap seçenekleri KİLİTLİDİR (yalnızca Excel Import tüm
 * hiyerarşiyi kurabilir) - bu kısıt madde 47'den DEĞİŞMEDİ.
 */
export function ChartOfAccountsPage() {
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [modalOpen, setModalOpen] = useState(false)
  const [accountCode, setAccountCode] = useState('')
  const [accountName, setAccountName] = useState('')
  const [parentCode, setParentCode] = useState('')
  const { showNotification } = useNotification()
  const [search, setSearch] = useState('')
  const [typeFilter, setTypeFilter] = useState('')
  const [expanded, setExpanded] = useState<Set<string>>(new Set())
  const [editing, setEditing] = useState<ChartOfAccount | null>(null)
  const fileInputRef = useRef<HTMLInputElement>(null)

  // Import Wizard state
  const [wizardOpen, setWizardOpen] = useState(false)
  const [wizardStep, setWizardStep] = useState<WizardStep>('select')
  const [wizardFile, setWizardFile] = useState<File | null>(null)
  const [wizardMode, setWizardMode] = useState<'UPSERT' | 'RESET'>('UPSERT')
  const [wizardResult, setWizardResult] = useState<ChartOfAccountImportResult | null>(null)
  const [wizardBusy, setWizardBusy] = useState(false)

  const load = () => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => {
      setAccounts(res.data)
      // bkz. GÖREV bölüm 10 - ilk yüklemede TÜMÜ açık (kullanıcı ihtiyaç duydukça daraltır).
      setExpanded((prev) => (prev.size === 0 ? new Set(res.data.map((a) => a.accountCode)) : prev))
    })
  }

  useEffect(load, [])

  const byCode = useMemo(() => {
    const map = new Map<string, ChartOfAccount>()
    accounts.forEach((a) => map.set(a.accountCode, a))
    return map
  }, [accounts])

  const orderedAccounts = useMemo(() => buildOrderedTree(accounts), [accounts])

  const matchesFilter = (a: ChartOfAccount) => {
    if (typeFilter && a.accountType !== typeFilter) return false
    if (search) {
      const q = search.toLocaleLowerCase('tr')
      return a.accountCode.toLocaleLowerCase('tr').includes(q) || a.accountName.toLocaleLowerCase('tr').includes(q)
    }
    return true
  }

  const isVisible = (a: ChartOfAccount): boolean => {
    // bkz. sinif yorumu - arama/filtre AKTİFKEN daraltma (collapse) durumu YOK SAYILIR, kullanıcı
    // eşleşen HER satırı (nerede olursa olsun) görebilsin diye.
    if (search || typeFilter) return matchesFilter(a)
    let current = a.parentCode ? byCode.get(a.parentCode) : undefined
    while (current) {
      if (!expanded.has(current.accountCode)) return false
      current = current.parentCode ? byCode.get(current.parentCode) : undefined
    }
    return true
  }

  const visibleRows = orderedAccounts.filter(isVisible)
  const hasChildrenOf = (code: string) => accounts.some((a) => a.parentCode === code)

  const toggleExpand = (code: string) => {
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(code)) next.delete(code)
      else next.add(code)
      return next
    })
  }

  // bkz. GÖREV bölüm 1 - manuel eklemede Ust Hesap secimi yalnizca Ana Hesap seviyesindeki
  // kayitlarla sinirlidir (bir Alt Hesap'in altina baska bir Alt Hesap acilamaz).
  const anaHesapOptions = accounts.filter((a) => a.accountLevel === 'ANA_HESAP')

  const openNew = () => {
    setAccountCode('')
    setAccountName('')
    setParentCode('')
    setModalOpen(true)
  }

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    try {
      await apiClient.post('/api/accounting/chart-of-accounts', { accountCode, accountName, parentCode })
      showNotification({ type: 'success', title: 'Hesap Oluşturuldu', message: `${accountCode} - ${accountName} başarıyla oluşturuldu.` })
      setModalOpen(false)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hesap Oluşturulamadı', message: err.response?.data?.message ?? 'Hesap oluşturulamadı' })
    }
  }

  const onEditSave = async (e: FormEvent) => {
    e.preventDefault()
    if (!editing) return
    try {
      await apiClient.put(`/api/accounting/chart-of-accounts/${editing.id}`, {
        accountName: editing.accountName,
        isActive: editing.isActive,
      })
      showNotification({ type: 'success', title: 'Hesap Güncellendi', message: `${editing.accountCode} başarıyla güncellendi.` })
      setEditing(null)
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hesap Güncellenemedi', message: err.response?.data?.message ?? 'Hesap güncellenemedi' })
    }
  }

  const onDelete = async (a: ChartOfAccount) => {
    if (!await confirmDialog(`${a.accountCode} - ${a.accountName} silinsin mi?`)) return
    try {
      await apiClient.delete(`/api/accounting/chart-of-accounts/${a.id}`)
      showNotification({ type: 'success', title: 'Hesap Silindi', message: `${a.accountCode} - ${a.accountName} silindi.` })
      load()
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Hesap Silinemedi', message: err.response?.data?.message ?? 'Hesap silinemedi' })
    }
  }

  const onDownloadTemplate = async () => {
    const res = await apiClient.get('/api/accounting/chart-of-accounts/import-template', { responseType: 'blob' })
    const url = window.URL.createObjectURL(new Blob([res.data]))
    const a = document.createElement('a')
    a.href = url
    a.download = 'Ornek_TDHP_Import_Sablonu.xlsx'
    document.body.appendChild(a)
    a.click()
    a.remove()
    window.URL.revokeObjectURL(url)
  }

  // bkz. GÖREV bölüm 21 (Excel Import Wizard) - STEP 1 (Format, bkz. Modal içeriği) -> STEP 2
  // (dryRun=true ile Validation/Preview, bu fonksiyon) -> STEP 3 (kullanıcı onayı, bkz.
  // onWizardConfirm) -> Confirm (dryRun=false ile gerçek yazma).
  const openWizard = (mode: 'UPSERT' | 'RESET') => {
    setWizardMode(mode)
    setWizardStep('select')
    setWizardFile(null)
    setWizardResult(null)
    setWizardOpen(true)
  }

  const onWizardFileSelected = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = ''
    if (!file) return
    setWizardFile(file)
    setWizardBusy(true)
    try {
      const formData = new FormData()
      formData.append('file', file)
      const res = await apiClient.post<ChartOfAccountImportResult>(
        '/api/accounting/chart-of-accounts/import',
        formData,
        { params: { dryRun: true, mode: wizardMode } },
      )
      setWizardResult(res.data)
      setWizardStep('preview')
    } catch (err: any) {
      setWizardResult({ importedCount: 0, errors: [{ row: 0, message: err.response?.data?.message ?? 'Excel dosyası okunamadı' }] })
      setWizardStep('preview')
    } finally {
      setWizardBusy(false)
    }
  }

  const onWizardConfirm = async () => {
    if (!wizardFile) return
    setWizardBusy(true)
    try {
      const formData = new FormData()
      formData.append('file', wizardFile)
      const res = await apiClient.post<ChartOfAccountImportResult>(
        '/api/accounting/chart-of-accounts/import',
        formData,
        { params: { dryRun: false, mode: wizardMode } },
      )
      setWizardResult(res.data)
      setWizardStep('done')
      if (res.data.errors.length === 0) {
        load()
        showNotification({ type: 'success', title: 'İçe Aktarım Tamamlandı', message: `${res.data.importedCount} hesap başarıyla içe aktarıldı.` })
      } else {
        showNotification({ type: 'warning', title: 'İçe Aktarım Kısmen Başarısız', message: `${res.data.errors.length} satırda hata var - detaylar aşağıda listelendi.` })
      }
    } catch (err: any) {
      const message = err.response?.data?.message ?? 'Excel dosyası içe aktarılamadı'
      setWizardResult({ importedCount: 0, errors: [{ row: 0, message }] })
      setWizardStep('done')
      showNotification({ type: 'error', title: 'İçe Aktarım Başarısız', message })
    } finally {
      setWizardBusy(false)
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Kurulum', 'Tek Düzen Hesap Planı']}
        title="Tek Düzen Hesap Planı"
        badge={{ icon: BookOpen, text: `Toplam: ${accounts.length} Hesap` }}
        actions={
          <>
            <button type="button" className="btn btn-secondary" onClick={onDownloadTemplate}>
              <Download size={14} style={{ marginRight: '0.35rem', verticalAlign: '-2px' }} />
              Şablon İndir
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => openWizard('UPSERT')}>
              <Upload size={14} style={{ marginRight: '0.35rem', verticalAlign: '-2px' }} />
              Excel Import
            </button>
            <IfPageAction action="CREATE">
              <button type="button" className="btn btn-primary" onClick={openNew}>
                + Ekle
              </button>
            </IfPageAction>
          </>
        }
      />

      {/* bkz. GÖREV bölüm 17 - Action Bar: Search + Financial Statement Filter. */}
      <div style={{ display: 'flex', gap: '0.6rem', marginBottom: 'var(--space-3)', flexWrap: 'wrap' }}>
        <input
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Hesap ara (kod veya ad)..."
          style={{ minWidth: '240px' }}
        />
        <select value={typeFilter} onChange={(e) => setTypeFilter(e.target.value)}>
          <option value="">Tüm Mali Tablo Sınıfları</option>
          {Object.entries(TYPE_FILTER_LABELS).map(([code, label]) => (
            <option key={code} value={code}>
              {label}
            </option>
          ))}
        </select>
        <button type="button" className="btn btn-secondary btn-sm" onClick={() => setExpanded(new Set(accounts.map((a) => a.accountCode)))}>
          Tümünü Genişlet
        </button>
        <button type="button" className="btn btn-secondary btn-sm" onClick={() => setExpanded(new Set())}>
          Tümünü Daralt
        </button>
      </div>

      <div className="card" style={{ padding: 0, overflowX: 'auto' }}>
        <table className="items-table" style={{ width: '100%' }}>
          <thead>
            <tr>
              <th style={{ minWidth: '260px' }}>Hesap Kodu / Adı</th>
              <th>Seviye</th>
              <th>Seçilebilir</th>
              <th>Mali Tablo Sınıfı</th>
              <th>Aktif</th>
              <th>İşlemler</th>
            </tr>
          </thead>
          <tbody>
            {visibleRows.map((a) => {
              const depth = LEVEL_DEPTH[a.accountLevel ?? ''] ?? 0
              const canExpand = hasChildrenOf(a.accountCode)
              const isExpanded = expanded.has(a.accountCode) || !!search || !!typeFilter
              return (
                <tr key={a.id}>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '0.3rem', paddingLeft: `${depth * 20}px` }}>
                      {canExpand ? (
                        <button
                          type="button"
                          onClick={() => toggleExpand(a.accountCode)}
                          style={{ padding: '0.1rem' }}
                          title={isExpanded ? 'Daralt' : 'Genişlet'}
                        >
                          {isExpanded ? <ChevronDown size={14} /> : <ChevronRight size={14} />}
                        </button>
                      ) : (
                        <span style={{ display: 'inline-block', width: '18px' }} />
                      )}
                      <strong>{a.accountCode}</strong>
                      <span style={{ color: 'var(--color-text-secondary)' }}>{a.accountName}</span>
                    </div>
                  </td>
                  <td>
                    <span className="status-badge status-default">{ACCOUNT_LEVEL_LABELS[a.accountLevel ?? ''] ?? '-'}</span>
                  </td>
                  <td>{a.isSelectable ? '✓' : '—'}</td>
                  <td>{FSC_LABELS[a.financialStatementClass ?? ''] ?? '-'}</td>
                  <td>
                    {a.effectiveActive ? (
                      <span className="status-badge status-approved">Aktif</span>
                    ) : a.isActive ? (
                      <span className="status-badge status-draft" title="Üst hesaplarından biri pasif olduğu için bu hesap etkin olarak pasiftir.">
                        Kalıtsal Pasif
                      </span>
                    ) : (
                      <span className="status-badge status-cancelled">Pasif</span>
                    )}
                  </td>
                  <td>
                    <div style={{ display: 'flex', gap: '0.15rem' }}>
                      <button type="button" title="Düzenle" onClick={() => setEditing(a)}>
                        <Pencil size={14} />
                      </button>
                      <button
                        type="button"
                        title={a.isDeletable ? 'Sil' : 'Bu hesap alt hesaplara/muhasebe hareketlerine sahip olabilir - silme denemesi kesin sonucu gösterecektir'}
                        onClick={() => onDelete(a)}
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  </td>
                </tr>
              )
            })}
            {visibleRows.length === 0 && (
              <tr>
                <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-secondary)', padding: '1rem' }}>
                  Kayıt bulunamadı.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      {modalOpen && (
        <Modal title="Yeni Alt Hesap Ekle" onClose={() => setModalOpen(false)}>
          <p className="form-hint">
            Manuel eklemede yalnızca <strong>Alt Hesap</strong> tanımlanabilir - Grup/Sınıf/Ana Hesap seviyeleri yalnızca Excel Import
            ile eklenebilir.
          </p>
          <form onSubmit={onCreate}>
            <div className="form-grid-2">
              <label>
                Üst Hesap (Ana Hesap) <span style={{ color: 'var(--color-danger)' }}>*</span>
                <select value={parentCode} onChange={(e) => setParentCode(e.target.value)} required>
                  <option value="">Seçiniz</option>
                  {anaHesapOptions.map((a) => (
                    <option key={a.accountCode} value={a.accountCode}>
                      {a.accountCode} - {a.accountName}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={accountCode} onChange={(e) => setAccountCode(e.target.value)} placeholder="örn. 100.02" required />
              </label>
              <label className="form-col-span-2">
                Hesap Adı <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={accountName} onChange={(e) => setAccountName(e.target.value)} required />
              </label>
              <label className="field-checkbox">
                <input type="checkbox" checked disabled />
                Hesap Türü: Alt Hesap (kilitli)
              </label>
            </div>
            <div className="card-actions">
              <button type="submit" className="btn btn-primary">
                Kaydet
              </button>
            </div>
          </form>
        </Modal>
      )}

      {editing && (
        <Modal title={`Hesabı Düzenle - ${editing.accountCode}`} onClose={() => setEditing(null)}>
          <form onSubmit={onEditSave}>
            <p className="form-hint">
              Hesap Kodu/Üst Hesap/Seviye değiştirilemez (hiyerarşi bütünlüğü için) - yalnızca Hesap Adı ve Aktif/Pasif durumu
              düzenlenebilir.
            </p>
            <div className="form-grid-2">
              <label className="form-col-span-2">
                Hesap Adı
                <input value={editing.accountName} onChange={(e) => setEditing({ ...editing, accountName: e.target.value })} required />
              </label>
              <label className="field-checkbox">
                <input type="checkbox" checked={!!editing.isActive} onChange={(e) => setEditing({ ...editing, isActive: e.target.checked })} />
                Aktif
              </label>
            </div>
            <div className="card-actions">
              <button type="submit" className="btn btn-primary">
                Kaydet
              </button>
            </div>
          </form>
        </Modal>
      )}

      {wizardOpen && (
        <Modal title="Excel Import Sihirbazı" onClose={() => setWizardOpen(false)} wide>
          {wizardStep === 'select' && (
            <div>
              <p className="form-hint">
                Şablon: <strong>A</strong>=Hesap Kodu, <strong>B</strong>=Hesap Adı, <strong>C</strong>=Hesap Türü (Grup/Sınıf/Ana
                Hesap/Alt Hesap), <strong>D</strong>=Üst Grubu. Dosyanız yukarıdan aşağıya (Grup → Sınıf → Ana Hesap → Alt Hesap)
                sırayla doldurulmuş olmalıdır - her satırın üst hesabı ya veritabanında ya da kendisinden ÖNCEKİ bir satırda
                tanımlı olmalıdır, aksi halde dosyanın TAMAMI reddedilir.
              </p>
              <div className="form-grid-2" style={{ marginBottom: '1rem' }}>
                <label>
                  İçe Aktarma Modu
                  <select value={wizardMode} onChange={(e) => setWizardMode(e.target.value as 'UPSERT' | 'RESET')}>
                    <option value="UPSERT">Ekle/Güncelle (mevcut hesap planı korunur)</option>
                    <option value="RESET">Sıfırla ve İçe Aktar (kullanılmayan hesaplar önce temizlenir)</option>
                  </select>
                </label>
              </div>
              {wizardMode === 'RESET' && (
                <p className="form-error" style={{ marginBottom: '1rem' }}>
                  ⚠ Sıfırla modu, Yevmiye hareketi/alt hesabı/Kasa-Banka bağlantısı OLMAYAN tüm hesapları içe aktarmadan ÖNCE
                  siler. Kullanımdaki hesaplara dokunulmaz.
                </p>
              )}
              <input ref={fileInputRef} type="file" accept=".xlsx,.xls" onChange={onWizardFileSelected} disabled={wizardBusy} />
              {wizardBusy && <p className="form-hint">Doğrulanıyor...</p>}
            </div>
          )}
          {wizardStep === 'preview' && wizardResult && (
            <div>
              {wizardResult.errors.length > 0 ? (
                <div className="form-error">
                  <div>Doğrulama başarısız - hiçbir satır eklenmedi. Hatalar:</div>
                  <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.25rem' }}>
                    {wizardResult.errors.map((err, idx) => (
                      <li key={idx}>
                        Satır {err.row}: {err.message}
                      </li>
                    ))}
                  </ul>
                </div>
              ) : (
                <div>
                  <p className="saved-hint">✓ Doğrulama başarılı - {wizardResult.preview?.length ?? 0} hesap içe aktarılmaya hazır.</p>
                  <div style={{ maxHeight: '320px', overflowY: 'auto' }}>
                    <table className="items-table">
                      <thead>
                        <tr>
                          <th>Hesap Kodu</th>
                          <th>Hesap Adı</th>
                          <th>Seviye</th>
                          <th>Üst Grubu</th>
                          <th>Durum</th>
                        </tr>
                      </thead>
                      <tbody>
                        {(wizardResult.preview ?? []).map((p, idx) => (
                          <tr key={idx}>
                            <td>{p.accountCode}</td>
                            <td>{p.accountName}</td>
                            <td>{ACCOUNT_LEVEL_LABELS[p.accountLevel] ?? p.accountLevel}</td>
                            <td>{p.parentCode ?? '-'}</td>
                            <td>{p.newAccount ? <span className="status-badge status-approved">Yeni</span> : <span className="status-badge status-default">Güncelleme</span>}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  <div className="card-actions" style={{ marginTop: '1rem' }}>
                    <button type="button" className="btn btn-primary" onClick={onWizardConfirm} disabled={wizardBusy}>
                      {wizardBusy ? 'İçe Aktarılıyor...' : 'Onayla ve İçe Aktar'}
                    </button>
                    <button type="button" className="btn btn-secondary" onClick={() => setWizardStep('select')} disabled={wizardBusy}>
                      Geri
                    </button>
                  </div>
                </div>
              )}
              {wizardResult.errors.length > 0 && (
                <div className="card-actions" style={{ marginTop: '1rem' }}>
                  <button type="button" className="btn btn-secondary" onClick={() => setWizardStep('select')}>
                    Farklı Dosya Seç
                  </button>
                </div>
              )}
            </div>
          )}
          {wizardStep === 'done' && wizardResult && (
            <div>
              {wizardResult.errors.length === 0 ? (
                <p className="saved-hint">✓ {wizardResult.importedCount} hesap başarıyla içe aktarıldı.</p>
              ) : (
                <div className="form-error">
                  <div>İçe aktarma başarısız:</div>
                  <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.25rem' }}>
                    {wizardResult.errors.map((err, idx) => (
                      <li key={idx}>
                        Satır {err.row}: {err.message}
                      </li>
                    ))}
                  </ul>
                </div>
              )}
              <div className="card-actions" style={{ marginTop: '1rem' }}>
                <button type="button" className="btn btn-primary" onClick={() => setWizardOpen(false)}>
                  Kapat
                </button>
              </div>
            </div>
          )}
        </Modal>
      )}
    </div>
  )
}
