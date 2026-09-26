import { ChevronsDownUp, ChevronsUpDown } from 'lucide-react'

/**
 * bkz. "UI/UX Standardizasyonu, Sayfa Yapılandırması ve Refactoring Yönergesi" madde 1.1/1.2 -
 * Özet kartları içeren sayfalarda sağ üst eylem alanındaki "Özeti Göster/Gizle" (Toggle Summary)
 * butonu. KPI/özet kartları VARSAYILAN OLARAK GİZLİDİR (`collapsed = true`).
 *
 * `ReorderAlertsPage`'teki (PROGRESS madde 125) inline desen DRY'landı.
 */
export function SummaryToggleButton({
  collapsed,
  onToggle,
}: {
  collapsed: boolean
  onToggle: () => void
}) {
  return (
    <button type="button" className="btn btn-secondary no-print" onClick={onToggle}>
      {collapsed ? <ChevronsUpDown size={15} /> : <ChevronsDownUp size={15} />}
      {collapsed ? ' Özeti Göster' : ' Özeti Gizle'}
    </button>
  )
}
