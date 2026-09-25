import { useEffect, useState } from 'react'
import { Modal } from './Modal'

/**
 * Tarayıcının `window.confirm/prompt/alert` pencerelerinin yerine geçen ortak pencereler.
 * Kullanım (async işleyicide): `if (!(await confirmDialog('Silinsin mi?'))) return`,
 * `const reason = await promptDialog('Gerekçe:')` (vazgeçilirse null), `await alertDialog('Hata metni')`.
 * `<ConfirmHost />` uygulamada bir kez (AppLayout) render edilir.
 */
type Req =
  | { kind: 'confirm'; message: string; resolve: (v: boolean) => void }
  | { kind: 'alert'; message: string; resolve: () => void }
  | { kind: 'prompt'; message: string; resolve: (v: string | null) => void }
let listener: ((req: Req) => void) | null = null

export function confirmDialog(message: string): Promise<boolean> {
  return new Promise((resolve) => {
    // Host henüz bağlı değilse (beklenmez) güvenli tarafta kal: onaylama.
    if (!listener) return resolve(false)
    listener({ kind: 'confirm', message, resolve })
  })
}

export function alertDialog(message: string): Promise<void> {
  return new Promise((resolve) => {
    if (!listener) return resolve()
    listener({ kind: 'alert', message, resolve })
  })
}

export function promptDialog(message: string): Promise<string | null> {
  return new Promise((resolve) => {
    if (!listener) return resolve(null)
    listener({ kind: 'prompt', message, resolve })
  })
}

export function ConfirmHost() {
  const [req, setReq] = useState<Req | null>(null)
  const [text, setText] = useState('')

  useEffect(() => {
    listener = (r) => {
      setText('')
      setReq(r)
    }
    return () => {
      listener = null
    }
  }, [])

  if (!req) return null
  const close = (ok: boolean) => {
    if (req.kind === 'confirm') req.resolve(ok)
    else if (req.kind === 'alert') req.resolve()
    else req.resolve(ok ? text : null)
    setReq(null)
  }
  return (
    <Modal title={req.kind === 'alert' ? 'Bilgi' : req.kind === 'prompt' ? 'Bilgi Girişi' : 'Onay'} onClose={() => close(false)}>
      <p style={{ whiteSpace: 'pre-line', margin: '0 0 1rem' }}>{req.message}</p>
      {req.kind === 'prompt' && (
        <input
          className="form-input"
          style={{ width: '100%', marginBottom: '1rem' }}
          autoFocus
          value={text}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && close(true)}
        />
      )}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
        {req.kind !== 'alert' && (
          <button type="button" className="btn btn-secondary" onClick={() => close(false)}>
            Vazgeç
          </button>
        )}
        <button type="button" className="btn btn-primary" autoFocus={req.kind !== 'prompt'} onClick={() => close(true)}>
          {req.kind === 'alert' ? 'Tamam' : req.kind === 'prompt' ? 'Tamam' : 'Onayla'}
        </button>
      </div>
    </Modal>
  )
}
