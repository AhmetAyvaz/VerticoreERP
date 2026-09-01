import { ChevronDown, Download, FileText, Upload } from 'lucide-react'
import { useRef, useState } from 'react'
import { useNotification } from '../layout/NotificationContext'
import { downloadFromApi } from '../utils/downloadBlob'
import { ExcelImportModal } from './ExcelImportModal'
import { PortalMenu } from './PortalMenu'

/**
 * bkz. PROGRESS madde 120 bölüm 3 - 20 tanım/liste sayfasında "+ Ekle" butonunun soluna konan
 * generic Excel İşlemler dropdown'ı: Excel İle Yükle / Excel'e Aktar / Örnek Şablon İndir.
 * Fatura listesindeki "Toplu İşlemler" (`BulkInvoiceActionsBar`) görsel deseniyle birebir
 * (`btn btn-secondary` + `ChevronDown` + `PortalMenu` + `.dropdown-item`).
 */
export function ExcelDataOperationsDropdown({
  entityKey,
  entityLabel,
  onImported,
}: {
  entityKey: string
  entityLabel?: string
  onImported?: () => void
}) {
  const { showNotification } = useNotification()
  const triggerRef = useRef<HTMLButtonElement>(null)
  const [open, setOpen] = useState(false)
  const [importOpen, setImportOpen] = useState(false)
  const [busy, setBusy] = useState(false)

  const run = async (kind: 'export' | 'template') => {
    setOpen(false)
    setBusy(true)
    try {
      await downloadFromApi(
        `/api/settings/excel/${kind}`,
        `${entityKey}_${kind === 'export' ? 'Aktarim' : 'Sablon'}.xlsx`,
        { entity: entityKey },
      )
    } catch (err: any) {
      showNotification({
        type: 'error',
        title: kind === 'export' ? 'Dışa Aktarılamadı' : 'Şablon İndirilemedi',
        message: err.response?.data?.message ?? err.message ?? 'İşlem başarısız.',
      })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div style={{ position: 'relative', display: 'inline-block' }}>
      <button
        ref={triggerRef}
        type="button"
        className="btn btn-secondary"
        disabled={busy}
        onClick={() => setOpen((v) => !v)}
      >
        İşlemler <ChevronDown size={14} />
      </button>
      <PortalMenu open={open} anchorRef={triggerRef} onClose={() => setOpen(false)} align="left" minWidth={230}>
        <button type="button" className="dropdown-item" onClick={() => { setOpen(false); setImportOpen(true) }}>
          <Upload size={14} /> Excel İle Yükle
        </button>
        <button type="button" className="dropdown-item" onClick={() => run('export')}>
          <Download size={14} /> Excel'e Aktar
        </button>
        <button type="button" className="dropdown-item" onClick={() => run('template')}>
          <FileText size={14} /> Örnek Excel Şablonu İndir
        </button>
      </PortalMenu>

      {importOpen && (
        <ExcelImportModal
          entityKey={entityKey}
          title={entityLabel ? `${entityLabel} — Excel ile Yükle` : 'Excel ile Yükle'}
          onClose={() => setImportOpen(false)}
          onImported={onImported}
        />
      )}
    </div>
  )
}
