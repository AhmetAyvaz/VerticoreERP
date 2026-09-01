import { AlertTriangle, CheckCircle2, FileSpreadsheet, Upload } from 'lucide-react'
import { useRef, useState, type ChangeEvent } from 'react'
import { apiClient } from '../api/client'
import { useNotification } from '../layout/NotificationContext'
import { Modal } from './Modal'

interface RowError {
  row: number
  message: string
}
interface ImportResult {
  importedCount: number
  failedCount: number
  dryRun: boolean
  errors: RowError[]
  preview: Record<string, string>[]
}

/**
 * bkz. PROGRESS madde 120 bölüm 3 - tek varlık Excel içe aktarma sihirbazı (TDHP
 * `ChartOfAccountsPage` wizard deseni): Seç → (dryRun) Önizleme/Hata → Onayla → Sonuç.
 */
export function ExcelImportModal({
  entityKey,
  title,
  onClose,
  onImported,
}: {
  entityKey: string
  title?: string
  onClose: () => void
  onImported?: () => void
}) {
  const { showNotification } = useNotification()
  const fileInputRef = useRef<HTMLInputElement>(null)
  const [step, setStep] = useState<'select' | 'preview' | 'done'>('select')
  const [file, setFile] = useState<File | null>(null)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [busy, setBusy] = useState(false)

  const post = async (dryRun: boolean, f: File) => {
    const fd = new FormData()
    fd.append('file', f)
    const res = await apiClient.post<ImportResult>('/api/settings/excel/import', fd, {
      params: { entity: entityKey, dryRun },
    })
    return res.data
  }

  const onFileSelected = async (e: ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0]
    e.target.value = ''
    if (!f) return
    setFile(f)
    setBusy(true)
    try {
      setResult(await post(true, f))
      setStep('preview')
    } catch (err: any) {
      setResult({
        importedCount: 0,
        failedCount: 0,
        dryRun: true,
        preview: [],
        errors: [{ row: 0, message: err.response?.data?.message ?? 'Excel dosyası okunamadı.' }],
      })
      setStep('preview')
    } finally {
      setBusy(false)
    }
  }

  const onConfirm = async () => {
    if (!file) return
    setBusy(true)
    try {
      const r = await post(false, file)
      setResult(r)
      setStep('done')
      onImported?.()
      if (r.errors.length === 0) {
        showNotification({ type: 'success', title: 'İçe Aktarım Tamamlandı', message: `${r.importedCount} kayıt içe aktarıldı.` })
      } else {
        showNotification({ type: 'warning', title: 'İçe Aktarım Kısmen Başarılı', message: `${r.importedCount} kayıt aktarıldı, ${r.errors.length} satır hatalı.` })
      }
    } catch (err: any) {
      const message = err.response?.data?.message ?? 'İçe aktarılamadı.'
      setResult({ importedCount: 0, failedCount: 0, dryRun: false, preview: [], errors: [{ row: 0, message }] })
      setStep('done')
      showNotification({ type: 'error', title: 'İçe Aktarım Başarısız', message })
    } finally {
      setBusy(false)
    }
  }

  const previewHeaders = result?.preview?.[0] ? Object.keys(result.preview[0]) : []

  return (
    <Modal title={title ?? 'Excel ile Yükle'} onClose={onClose} wide>
      {step === 'select' && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '1rem', padding: '0.5rem 0' }}>
          <p className="form-hint">
            Önce <strong>Örnek Şablon</strong>u indirip doldurun, ardından burada seçin. Dosya önce doğrulanır
            (hiçbir kayıt yazılmaz), önizlemeyi onayladıktan sonra içe aktarılır.
          </p>
          <input
            ref={fileInputRef}
            type="file"
            accept=".xlsx,.xls"
            onChange={onFileSelected}
            disabled={busy}
          />
          {busy && <p className="form-hint">Doğrulanıyor...</p>}
        </div>
      )}

      {step === 'preview' && result && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
          {result.errors.length > 0 && (
            <div className="form-error" style={{ display: 'flex', flexDirection: 'column', gap: '0.25rem' }}>
              <strong><AlertTriangle size={14} style={{ verticalAlign: '-2px' }} /> {result.errors.length} satırda hata:</strong>
              <ul style={{ margin: 0, paddingLeft: '1.2rem', maxHeight: 160, overflowY: 'auto' }}>
                {result.errors.map((er, i) => (
                  <li key={i}>{er.row > 0 ? `Satır ${er.row}: ` : ''}{er.message}</li>
                ))}
              </ul>
            </div>
          )}
          {result.preview.length > 0 && (
            <>
              <p className="form-hint">{result.preview.length} geçerli satır — içe aktarılacak:</p>
              <div style={{ maxHeight: 320, overflow: 'auto', border: '1px solid var(--color-border)', borderRadius: 'var(--radius-sm)' }}>
                <table className="items-table" style={{ minWidth: 480 }}>
                  <thead>
                    <tr>{previewHeaders.map((h) => <th key={h}>{h}</th>)}</tr>
                  </thead>
                  <tbody>
                    {result.preview.slice(0, 50).map((r, i) => (
                      <tr key={i}>{previewHeaders.map((h) => <td key={h}>{r[h]}</td>)}</tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </>
          )}
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" disabled={busy} onClick={() => setStep('select')}>
              Farklı Dosya Seç
            </button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={busy || result.preview.length === 0}
              onClick={onConfirm}
            >
              <Upload size={14} /> {busy ? 'İçe Aktarılıyor...' : `Onayla ve İçe Aktar (${result.preview.length})`}
            </button>
          </div>
        </div>
      )}

      {step === 'done' && result && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
          <p className="saved-hint">
            <CheckCircle2 size={16} style={{ verticalAlign: '-3px' }} /> {result.importedCount} kayıt içe aktarıldı.
          </p>
          {result.errors.length > 0 && (
            <div className="form-error">
              <strong>{result.errors.length} satır aktarılamadı:</strong>
              <ul style={{ margin: 0, paddingLeft: '1.2rem', maxHeight: 200, overflowY: 'auto' }}>
                {result.errors.map((er, i) => (
                  <li key={i}>{er.row > 0 ? `Satır ${er.row}: ` : ''}{er.message}</li>
                ))}
              </ul>
            </div>
          )}
          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <button type="button" className="btn btn-primary" onClick={onClose}>
              <FileSpreadsheet size={14} /> Kapat
            </button>
          </div>
        </div>
      )}
    </Modal>
  )
}
