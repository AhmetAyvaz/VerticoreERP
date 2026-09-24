import { useEffect, useState } from 'react'
import { Modal } from './Modal'

/**
 * Tarayıcının kendi `window.confirm` penceresinin yerine geçen ortak onay penceresi.
 * Kullanım (async bir işleyicide): `if (!(await confirmDialog('Silinsin mi?'))) return`.
 * `<ConfirmHost />` uygulamada bir kez (AppLayout) render edilir; mesajı imperatif olarak alır.
 */
type Listener = (req: { message: string; resolve: (ok: boolean) => void }) => void
let listener: Listener | null = null

export function confirmDialog(message: string): Promise<boolean> {
  return new Promise((resolve) => {
    // Host henüz bağlı değilse (beklenmez) güvenli tarafta kal: onaylama.
    if (!listener) return resolve(false)
    listener({ message, resolve })
  })
}

export function ConfirmHost() {
  const [req, setReq] = useState<{ message: string; resolve: (ok: boolean) => void } | null>(null)

  useEffect(() => {
    listener = setReq
    return () => {
      listener = null
    }
  }, [])

  if (!req) return null
  const close = (ok: boolean) => {
    req.resolve(ok)
    setReq(null)
  }
  return (
    <Modal title="Onay" onClose={() => close(false)}>
      <p style={{ whiteSpace: 'pre-line', margin: '0 0 1rem' }}>{req.message}</p>
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
        <button type="button" className="btn btn-secondary" onClick={() => close(false)}>
          Vazgeç
        </button>
        <button type="button" className="btn btn-primary" autoFocus onClick={() => close(true)}>
          Onayla
        </button>
      </div>
    </Modal>
  )
}
