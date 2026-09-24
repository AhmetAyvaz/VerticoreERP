import { confirmDialog } from './ConfirmDialog'
import { useRef, useState } from 'react'
import { apiClient } from '../api/client'
import { Download, Paperclip, Trash2, Upload } from 'lucide-react'

type Attachment = { id: number; fileName: string; sizeBytes?: number }

/** bkz. PROGRESS madde 157 - Satın Alma Siparişi ek dosyaları (teklif PDF'i / e-posta görseli). */
export function PurchaseOrderAttachments({
  orderId,
  readOnly,
  attachments,
  onChange,
}: {
  orderId: number
  readOnly: boolean
  attachments: Attachment[]
  onChange: (a: Attachment[]) => void
}) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)

  const upload = async (file: File) => {
    setBusy(true)
    try {
      const form = new FormData()
      form.append('file', file)
      const res = await apiClient.post<Attachment>(`/api/purchases/orders/${orderId}/attachments`, form, {
        headers: { 'Content-Type': 'multipart/form-data' },
      })
      onChange([...attachments, res.data])
    } finally {
      setBusy(false)
      if (inputRef.current) inputRef.current.value = ''
    }
  }

  const remove = async (id: number) => {
    if (!await confirmDialog('Bu ek dosya silinsin mi?')) return
    await apiClient.delete(`/api/purchases/orders/attachments/${id}`)
    onChange(attachments.filter((a) => a.id !== id))
  }

  const download = async (a: Attachment) => {
    const res = await apiClient.get(`/api/purchases/orders/attachments/${a.id}/download`, { responseType: 'blob' })
    const url = URL.createObjectURL(res.data as Blob)
    const link = document.createElement('a')
    link.href = url
    link.download = a.fileName
    link.click()
    URL.revokeObjectURL(url)
  }

  return (
    <div style={{ marginTop: '1rem', borderTop: '1px solid var(--color-border)', paddingTop: '0.75rem' }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
        <Paperclip size={16} />
        <b>Belge / Ek Dosya</b>
        {!readOnly && (
          <>
            <input ref={inputRef} type="file" style={{ display: 'none' }} onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])} />
            <button type="button" className="btn btn-secondary btn-sm" disabled={busy} onClick={() => inputRef.current?.click()}>
              <Upload size={14} /> {busy ? 'Yükleniyor…' : 'Dosya Yükle'}
            </button>
          </>
        )}
      </div>
      {attachments.length === 0 ? (
        <span style={{ fontSize: 13, color: 'var(--color-text-muted)' }}>Ek dosya yok.</span>
      ) : (
        <ul style={{ listStyle: 'none', padding: 0, margin: 0, display: 'grid', gap: 4 }}>
          {attachments.map((a) => (
            <li key={a.id} style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13 }}>
              <button type="button" title="İndir" onClick={() => download(a)}><Download size={14} /></button>
              <span>{a.fileName}</span>
              {a.sizeBytes != null && <span style={{ color: 'var(--color-text-muted)' }}>({Math.round(a.sizeBytes / 1024)} KB)</span>}
              {!readOnly && (
                <button type="button" title="Sil" onClick={() => remove(a.id)}><Trash2 size={14} /></button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
