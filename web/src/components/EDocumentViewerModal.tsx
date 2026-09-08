import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Download, FileCode2, FileText, Printer } from 'lucide-react'
import { apiClient } from '../api/client'
import { Modal } from './Modal'
import { XmlView } from './XmlView'
import { useNotification } from '../layout/NotificationContext'

/**
 * bkz. "Tüm e-Dönüşüm Modülleri" 2.B - "e-Belge Gör" / "XML İndir". Entegratörden çekilen resmi
 * XSLT HTML varsa onu gösterir (bkz. backend OfficialHtmlBranding - imza damgası kaldırılmış,
 * logo firma/VertiCore logosuyla değiştirilmiş); yoksa {@code fallback} (yerel şablon) render
 * edilir. "XML" sekmesi imzalı/giden ham UBL'yi syntax-highlight ile gösterir + indirir.
 *
 * <p>bkz. kullanıcı isteği: "PDF indir tuşuna basıldığında e-belgedeki fatura şeması indirilmeli"
 * - "PDF / Yazdır" butonu resmi XSLT iframe'ini (varsa) doğrudan yazdırır (tarayıcı "PDF'e
 * kaydet"); yoksa yerel şablon yazdırılır. {@code autoPrint} ile açılır açılmaz tetiklenir
 * (liste ekranındaki "PDF İndir" ikonu bu yolu kullanır).
 */
export function EDocumentViewerModal({
  documentType,
  documentId,
  title,
  fallback,
  autoPrint = false,
  onClose,
}: {
  documentType: string
  documentId: number
  title: string
  fallback: ReactNode
  autoPrint?: boolean
  onClose: () => void
}) {
  const { showNotification } = useNotification()
  const [tab, setTab] = useState<'preview' | 'xml'>('preview')
  const [officialHtml, setOfficialHtml] = useState<string | null>(null)
  const [xml, setXml] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const iframeRef = useRef<HTMLIFrameElement>(null)
  const autoPrintedRef = useRef(false)

  const base = `/api/e-documents/${documentType}/${documentId}`

  useEffect(() => {
    setLoading(true)
    apiClient
      .get<string>(`${base}/official-html`, { headers: { Accept: 'text/html' } })
      .then((r) => setOfficialHtml(typeof r.data === 'string' ? r.data : null))
      .catch(() => setOfficialHtml(null))
      .finally(() => setLoading(false))
  }, [base])

  const doPrint = () => {
    setTab('preview')
    if (officialHtml && iframeRef.current?.contentWindow) {
      iframeRef.current.contentWindow.focus()
      iframeRef.current.contentWindow.print()
      return
    }
    // Yerel şablon: modal @media print kuralı (index.css) yalnızca .modal-panel içeriğini yazdırır.
    window.print()
  }

  useEffect(() => {
    if (!autoPrint || loading || autoPrintedRef.current) return
    autoPrintedRef.current = true
    const t = setTimeout(doPrint, 400)
    return () => clearTimeout(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [autoPrint, loading, officialHtml])

  const loadXml = () => {
    if (xml != null) return
    apiClient
      .get<string>(`${base}/xml`, { headers: { Accept: 'application/xml' } })
      .then((r) => setXml(typeof r.data === 'string' ? r.data : JSON.stringify(r.data)))
      .catch((e) => {
        const err = e as { response?: { data?: { message?: string } } }
        setXml('')
        showNotification({ type: 'warning', title: 'XML yok', message: err.response?.data?.message ?? 'Bu belge için UBL XML üretilmedi.' })
      })
  }

  const downloadXml = async () => {
    try {
      const r = await apiClient.get(`${base}/xml`, { responseType: 'blob' })
      const url = URL.createObjectURL(r.data as Blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `${title.replace(/[^\w.-]+/g, '_')}.xml`
      a.click()
      URL.revokeObjectURL(url)
    } catch {
      showNotification({ type: 'error', title: 'İndirilemedi', message: 'UBL XML indirilemedi.' })
    }
  }

  return (
    <Modal title={`e-Belge — ${title}`} onClose={onClose} wide>
      <div className="tab-bar no-print" style={{ display: 'flex', gap: 4, marginBottom: 'var(--space-3)' }}>
        <button
          type="button"
          className={`btn btn-sm ${tab === 'preview' ? 'btn-primary' : 'btn-ghost'}`}
          onClick={() => setTab('preview')}
        >
          <FileText size={13} /> Önizleme {officialHtml ? '(Resmi XSLT)' : '(Yerel)'}
        </button>
        <button
          type="button"
          className={`btn btn-sm ${tab === 'xml' ? 'btn-primary' : 'btn-ghost'}`}
          onClick={() => {
            setTab('xml')
            loadXml()
          }}
        >
          <FileCode2 size={13} /> UBL XML
        </button>
        {tab === 'xml' ? (
          <button type="button" className="btn btn-sm btn-ghost" onClick={downloadXml} style={{ marginLeft: 'auto' }}>
            <Download size={13} /> İndir
          </button>
        ) : (
          <button type="button" className="btn btn-sm btn-secondary" onClick={doPrint} style={{ marginLeft: 'auto' }}>
            <Printer size={13} /> PDF / Yazdır
          </button>
        )}
      </div>

      {tab === 'preview' &&
        (loading ? (
          <div>Yükleniyor…</div>
        ) : officialHtml ? (
          <iframe
            ref={iframeRef}
            title="Resmi e-Belge"
            srcDoc={officialHtml}
            style={{ width: '100%', height: '70vh', border: '1px solid var(--color-border)' }}
          />
        ) : (
          fallback
        ))}

      {tab === 'xml' && (xml == null ? <div>Yükleniyor…</div> : xml === '' ? <div>UBL XML bulunamadı.</div> : <XmlView xml={xml} maxHeight="70vh" />)}
    </Modal>
  )
}
