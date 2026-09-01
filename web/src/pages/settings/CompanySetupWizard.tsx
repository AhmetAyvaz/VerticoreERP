import { AlertTriangle, CheckCircle2, Download, FileSpreadsheet, UploadCloud } from 'lucide-react'
import { useRef, useState, type DragEvent } from 'react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'
import { downloadFromApi } from '../../utils/downloadBlob'

interface RowError {
  row: number
  message: string
}
interface SheetResult {
  entity: string
  sheet: string
  present: boolean
  totalRows: number
  imported: number
  failed: number
  errors: RowError[]
}
interface SetupResult {
  dryRun: boolean
  totalImported: number
  totalFailed: number
  sheets: SheetResult[]
}

/**
 * bkz. PROGRESS madde 120 bölüm 4 - Sistem Kontrol Paneli "Şirket Kurulumu" sekmesi. Tek çok-sheet
 * `.xlsx` şablonu indirir; yüklenen master dosyayı backend FK-güvenli (bağımlılık) sırasıyla,
 * sheet-bazlı doğrulama + özet raporla toplu içe aktarır. Canlı % progress bar YOK (kullanıcı
 * kararı) - belirsiz spinner + bitince detaylı özet.
 */
export function CompanySetupWizard() {
  const { showNotification } = useNotification()
  const fileInputRef = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [dragOver, setDragOver] = useState(false)
  const [busy, setBusy] = useState<'idle' | 'validating' | 'importing'>('idle')
  const [step, setStep] = useState<'upload' | 'preview' | 'done'>('upload')
  const [result, setResult] = useState<SetupResult | null>(null)

  const post = async (f: File, dryRun: boolean) => {
    const fd = new FormData()
    fd.append('file', f)
    const res = await apiClient.post<SetupResult>('/api/settings/excel/company-setup-import', fd, { params: { dryRun } })
    return res.data
  }

  const validate = async (f: File) => {
    setFile(f)
    setBusy('validating')
    try {
      setResult(await post(f, true))
      setStep('preview')
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Dosya Okunamadı', message: err.response?.data?.message ?? 'Excel dosyası geçersiz.' })
    } finally {
      setBusy('idle')
    }
  }

  const confirm = async () => {
    if (!file) return
    setBusy('importing')
    try {
      const r = await post(file, false)
      setResult(r)
      setStep('done')
      showNotification({
        type: r.totalFailed > 0 ? 'warning' : 'success',
        title: 'Şirket Kurulumu Tamamlandı',
        message: `${r.totalImported} kayıt içe aktarıldı${r.totalFailed > 0 ? `, ${r.totalFailed} satır hatalı` : ''}.`,
      })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'İçe Aktarım Başarısız', message: err.response?.data?.message ?? 'İşlem başarısız.' })
    } finally {
      setBusy('idle')
    }
  }

  const onDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault()
    setDragOver(false)
    const f = e.dataTransfer.files?.[0]
    if (f) validate(f)
  }

  const reset = () => {
    setFile(null)
    setResult(null)
    setStep('upload')
  }

  const present = result?.sheets.filter((s) => s.present) ?? []

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '1.25rem', maxWidth: 900 }}>
      <div className="card" style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '1rem' }}>
        <div>
          <strong>Şirket Kurulum Şablonu</strong>
          <p className="form-hint" style={{ margin: 0 }}>
            Tüm tanım sayfalarını (Para Birimleri, KDV, Depolar, Müşteriler, Stoklar…) ayrı sheet'ler halinde
            içeren tek Excel dosyası. Doldurup aşağıya yükleyin.
          </p>
        </div>
        <button
          type="button"
          className="btn btn-secondary"
          onClick={() =>
            downloadFromApi('/api/settings/excel/company-setup-template', 'Sirket_Kurulum_Sablonu.xlsx').catch((e) =>
              showNotification({ type: 'error', title: 'İndirilemedi', message: e.message ?? 'Şablon indirilemedi.' }),
            )
          }
        >
          <Download size={14} /> Şablon İndir (.xlsx)
        </button>
      </div>

      {step === 'upload' && (
        <div
          className="card"
          onDragOver={(e) => { e.preventDefault(); setDragOver(true) }}
          onDragLeave={() => setDragOver(false)}
          onDrop={onDrop}
          onClick={() => fileInputRef.current?.click()}
          style={{
            border: `2px dashed ${dragOver ? 'var(--color-primary)' : 'var(--color-border)'}`,
            background: dragOver ? 'var(--color-primary-bg-soft)' : undefined,
            textAlign: 'center',
            padding: '2.5rem 1rem',
            cursor: 'pointer',
            transition: 'border-color .15s, background .15s',
          }}
        >
          <UploadCloud size={36} style={{ color: 'var(--color-text-muted)' }} />
          <p style={{ margin: '0.5rem 0 0', fontWeight: 600 }}>
            {busy === 'validating' ? 'Doğrulanıyor...' : 'Şirket Kurulum Dosyasını buraya sürükleyin veya tıklayıp seçin'}
          </p>
          <p className="form-hint" style={{ margin: 0 }}>.xlsx</p>
          <input
            ref={fileInputRef}
            type="file"
            accept=".xlsx,.xls"
            style={{ display: 'none' }}
            onChange={(e) => {
              const f = e.target.files?.[0]
              e.target.value = ''
              if (f) validate(f)
            }}
          />
        </div>
      )}

      {step === 'preview' && result && (
        <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
          <strong>Ön Doğrulama Özeti — {file?.name}</strong>
          {present.length === 0 && (
            <p className="form-error">Dosyada tanınan hiçbir sheet bulunamadı. Doğru şablonu kullandığınızdan emin olun.</p>
          )}
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table" style={{ minWidth: 520 }}>
              <thead>
                <tr><th>Sheet</th><th style={{ textAlign: 'right' }}>Toplam</th><th style={{ textAlign: 'right' }}>Geçerli</th><th style={{ textAlign: 'right' }}>Hatalı</th></tr>
              </thead>
              <tbody>
                {present.map((s) => (
                  <tr key={s.entity}>
                    <td>{s.sheet}</td>
                    <td style={{ textAlign: 'right' }}>{s.totalRows}</td>
                    <td style={{ textAlign: 'right', color: 'var(--color-success, #059669)' }}>{s.imported}</td>
                    <td style={{ textAlign: 'right', color: s.failed ? 'var(--color-danger, #dc2626)' : undefined }}>{s.failed}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {present.some((s) => s.errors.length > 0) && (
            <details>
              <summary style={{ cursor: 'pointer', color: 'var(--color-danger, #dc2626)' }}>
                <AlertTriangle size={13} style={{ verticalAlign: '-2px' }} /> Hatalı satırları göster
              </summary>
              <ul style={{ maxHeight: 220, overflowY: 'auto', margin: '0.5rem 0 0', paddingLeft: '1.2rem' }}>
                {present.flatMap((s) => s.errors.map((er, i) => (
                  <li key={`${s.entity}-${i}`}><strong>{s.sheet}</strong> {er.row > 0 ? `satır ${er.row}: ` : ''}{er.message}</li>
                )))}
              </ul>
            </details>
          )}
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" disabled={busy !== 'idle'} onClick={reset}>Farklı Dosya</button>
            <button
              type="button"
              className="btn btn-primary"
              disabled={busy !== 'idle' || present.every((s) => s.imported === 0)}
              onClick={confirm}
            >
              <UploadCloud size={14} /> {busy === 'importing' ? 'İçe Aktarılıyor...' : 'Onayla ve İçe Aktar'}
            </button>
          </div>
        </div>
      )}

      {step === 'done' && result && (
        <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
          <p className="saved-hint">
            <CheckCircle2 size={16} style={{ verticalAlign: '-3px' }} /> Toplam {result.totalImported} kayıt içe aktarıldı
            {result.totalFailed > 0 ? `, ${result.totalFailed} satır hatalı.` : '.'}
          </p>
          <div style={{ overflowX: 'auto' }}>
            <table className="items-table" style={{ minWidth: 480 }}>
              <thead><tr><th>Sheet</th><th style={{ textAlign: 'right' }}>İçe Aktarılan</th><th style={{ textAlign: 'right' }}>Hatalı</th></tr></thead>
              <tbody>
                {result.sheets.filter((s) => s.present).map((s) => (
                  <tr key={s.entity}>
                    <td>{s.sheet}</td>
                    <td style={{ textAlign: 'right' }}>{s.imported}</td>
                    <td style={{ textAlign: 'right', color: s.failed ? 'var(--color-danger, #dc2626)' : undefined }}>{s.failed}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {result.sheets.some((s) => s.errors.length > 0) && (
            <details open>
              <summary style={{ cursor: 'pointer', color: 'var(--color-danger, #dc2626)' }}>Hata detayları</summary>
              <ul style={{ maxHeight: 240, overflowY: 'auto', margin: '0.5rem 0 0', paddingLeft: '1.2rem' }}>
                {result.sheets.flatMap((s) => s.errors.map((er, i) => (
                  <li key={`${s.entity}-${i}`}><strong>{s.sheet}</strong> {er.row > 0 ? `satır ${er.row}: ` : ''}{er.message}</li>
                )))}
              </ul>
            </details>
          )}
          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <button type="button" className="btn btn-primary" onClick={reset}>
              <FileSpreadsheet size={14} /> Yeni Dosya Yükle
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
