import { BookOpen, Upload } from 'lucide-react'
import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from 'react'
import { apiClient } from '../../api/client'
import type { ChartOfAccount, ChartOfAccountImportResult } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'

const ACCOUNT_LEVEL_LABELS: Record<string, string> = {
  GRUP: 'Grup',
  SINIF: 'Sınıf',
  ANA_HESAP: 'Ana Hesap',
  ALT_HESAP: 'Alt Hesap',
}

/**
 * bkz. serp-spec.md SS5.1 (Tek Duzen Hesap Plani) ve GÖREV bölüm 1 (madde
 * 47) - Excel Import (.xlsx/.xls, şablon: A=Hesap Kodu, B=Hesap Adı,
 * C=Hesap Türü, D=Üst Grubu) ve manuel ekleme kısıtı: Sistem Kurulum'dan
 * TEK TEK eklenen hesaplar yalnızca Alt Hesap olabilir, Grup/Sınıf/Ana Hesap
 * seçenekleri KİLİTLİDİR (yalnızca Excel Import tüm hiyerarşiyi kurabilir).
 */
export function ChartOfAccountsPage() {
  const [accounts, setAccounts] = useState<ChartOfAccount[]>([])
  const [modalOpen, setModalOpen] = useState(false)
  const [accountCode, setAccountCode] = useState('')
  const [accountName, setAccountName] = useState('')
  const [parentCode, setParentCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [importing, setImporting] = useState(false)
  const [importResult, setImportResult] = useState<ChartOfAccountImportResult | null>(null)
  const fileInputRef = useRef<HTMLInputElement>(null)

  const load = () => {
    apiClient.get<ChartOfAccount[]>('/api/accounting/chart-of-accounts').then((res) => setAccounts(res.data))
  }

  useEffect(load, [])

  // bkz. GÖREV bölüm 1 - manuel eklemede Ust Hesap secimi yalnizca Ana Hesap seviyesindeki
  // kayitlarla sinirlidir (bir Alt Hesap'in altina baska bir Alt Hesap acilamaz).
  const anaHesapOptions = accounts.filter((a) => a.accountLevel === 'ANA_HESAP')

  const openNew = () => {
    setAccountCode('')
    setAccountName('')
    setParentCode('')
    setError(null)
    setModalOpen(true)
  }

  const onCreate = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    try {
      await apiClient.post('/api/accounting/chart-of-accounts', {
        accountCode,
        accountName,
        parentCode,
      })
      setModalOpen(false)
      load()
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Hesap olusturulamadi')
    }
  }

  const onImportClick = () => fileInputRef.current?.click()

  const onFileSelected = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = ''
    if (!file) return
    setImporting(true)
    setImportResult(null)
    try {
      const formData = new FormData()
      formData.append('file', file)
      // bkz. yorum - Content-Type kasitli olarak ELLE ayarlanmaz: axios/tarayici FormData
      // gonderirken 'boundary' parametresini kendisi ekler, elle 'multipart/form-data'
      // yazmak bu parametreyi kaybettirip sunucunun govdeyi parcalayamamasina yol acar.
      const res = await apiClient.post<ChartOfAccountImportResult>('/api/accounting/chart-of-accounts/import', formData)
      setImportResult(res.data)
      if (res.data.errors.length === 0) load()
    } catch (err: any) {
      setImportResult({ importedCount: 0, errors: [{ row: 0, message: err.response?.data?.message ?? 'Excel dosyasi ice aktarilamadi' }] })
    } finally {
      setImporting(false)
    }
  }

  const columns: ColumnDef<ChartOfAccount>[] = [
    { key: 'accountCode', header: 'Hesap Kodu', accessor: (a) => a.accountCode, filterType: 'text', width: '140px' },
    { key: 'accountName', header: 'Hesap Adı', accessor: (a) => a.accountName, filterType: 'text' },
    {
      key: 'accountLevel',
      header: 'Hesap Türü',
      accessor: (a) => ACCOUNT_LEVEL_LABELS[a.accountLevel ?? ''] ?? '-',
      filterType: 'enum',
      enumOptions: Object.values(ACCOUNT_LEVEL_LABELS),
    },
    { key: 'parentCode', header: 'Üst Grubu', accessor: (a) => a.parentCode ?? '-', filterType: 'text' },
    { key: 'accountType', header: 'Mali Tablo Sınıfı', accessor: (a) => a.accountType ?? '-', filterType: 'text' },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Kurulum', 'Tek Düzen Hesap Planı']}
        title="Tek Düzen Hesap Planı"
        badge={{ icon: BookOpen, text: `Toplam: ${accounts.length} Hesap` }}
        actions={
          <>
            <input ref={fileInputRef} type="file" accept=".xlsx,.xls" style={{ display: 'none' }} onChange={onFileSelected} />
            <button type="button" className="btn btn-secondary" onClick={onImportClick} disabled={importing}>
              <Upload size={14} style={{ marginRight: '0.35rem', verticalAlign: '-2px' }} />
              {importing ? 'Ice Aktariliyor...' : 'Excel Import'}
            </button>
            <button type="button" className="btn btn-primary" onClick={openNew}>
              + Ekle
            </button>
          </>
        }
      />
      {importResult && (
        <div className={importResult.errors.length > 0 ? 'form-error' : 'saved-hint'} style={{ marginBottom: 'var(--space-3)' }}>
          {importResult.errors.length === 0 ? (
            <span>✓ {importResult.importedCount} hesap basariyla ice aktarildi.</span>
          ) : (
            <div>
              <div>Import basarisiz - hicbir satir eklenmedi. Hatalar:</div>
              <ul style={{ margin: '0.35rem 0 0', paddingLeft: '1.25rem' }}>
                {importResult.errors.map((err, idx) => (
                  <li key={idx}>
                    Satir {err.row}: {err.message}
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
      <DataTable
        rows={accounts}
        columns={columns}
        getRowId={(a) => a.id!}
        searchPlaceholder="Hesap ara..."
        storageKey="table_chart_of_accounts_v1"
        defaultPinnedKeys={['accountCode', 'accountName']}
      />
      {modalOpen && (
        <Modal title="Yeni Alt Hesap Ekle" onClose={() => setModalOpen(false)}>
          <p className="form-hint">
            Manuel eklemede yalnızca <strong>Alt Hesap</strong> tanımlanabilir - Grup/Sınıf/Ana Hesap seviyeleri yalnızca Excel Import
            ile eklenebilir.
          </p>
          <form onSubmit={onCreate}>
            {error && <p className="form-error">{error}</p>}
            <div className="form-grid-2">
              <label>
                Üst Hesap (Ana Hesap) <span style={{ color: 'var(--color-danger)' }}>*</span>
                <select value={parentCode} onChange={(e) => setParentCode(e.target.value)} required>
                  <option value="">Seciniz</option>
                  {anaHesapOptions.map((a) => (
                    <option key={a.accountCode} value={a.accountCode}>
                      {a.accountCode} - {a.accountName}
                    </option>
                  ))}
                </select>
              </label>
              <label>
                Hesap Kodu <span style={{ color: 'var(--color-danger)' }}>*</span>
                <input value={accountCode} onChange={(e) => setAccountCode(e.target.value)} placeholder="orn. 100.02" required />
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
    </div>
  )
}
