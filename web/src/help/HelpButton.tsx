import { Info } from 'lucide-react'
import { useState } from 'react'
import { createPortal } from 'react-dom'
import { useLocation } from 'react-router-dom'
import { Drawer } from '../components/Drawer'
import { HelpDrawerBody } from './HelpDrawerBody'
import { resolveHelp, resolveSectionHelp } from './registry'
import './help.css'

/**
 * Başlığın yanındaki küçük yuvarlak (i) düğmesi. `helpKey` verilmezse bulunulan sayfanın
 * rehberini (rotaya göre), verilirse ilgili bölümün rehberini panelde açar. Bölüm kaydı
 * yoksa hiçbir şey çizmez.
 */
export function HelpButton({ helpKey }: { helpKey?: string }) {
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  const entry = helpKey ? resolveSectionHelp(helpKey) : resolveHelp(pathname)
  if (!entry) return null
  return (
    <>
      <button
        type="button"
        className="help-btn"
        aria-label={helpKey ? `${entry.title} hakkında bilgi` : 'Bu sayfa nasıl kullanılır?'}
        title={helpKey ? 'Bu bölüm hakkında bilgi' : 'Bu sayfa nasıl kullanılır?'}
        onClick={() => setOpen(true)}
      >
        <Info size={13} strokeWidth={2.5} />
      </button>
      {open &&
        createPortal(
          <Drawer title={entry.title} width="640px" onClose={() => setOpen(false)}>
            <HelpDrawerBody entry={entry} onNavigate={() => setOpen(false)} />
          </Drawer>,
          document.body,
        )}
    </>
  )
}
