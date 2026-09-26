import { Megaphone, Wrench, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'

interface Announcement { id: number; title: string; body: string; kind: string; startsAt: string; endsAt: string }

const DISMISSED_KEY = 'serp.dismissedAnnouncements'
const readDismissed = (): number[] => {
  try {
    return JSON.parse(sessionStorage.getItem(DISMISSED_KEY) ?? '[]')
  } catch {
    return []
  }
}

/** Platform ekibinin yayımladığı duyuru ve bakım pencereleri; oturum boyunca kapatılabilir. */
export function AnnouncementBanner() {
  const [items, setItems] = useState<Announcement[]>([])
  const [dismissed, setDismissed] = useState<number[]>(readDismissed)

  useEffect(() => {
    const load = () => apiClient.get<Announcement[]>('/api/announcements/active').then((r) => setItems(r.data)).catch(() => undefined)
    load()
    const t = window.setInterval(load, 5 * 60_000)
    return () => window.clearInterval(t)
  }, [])

  const visible = items.filter((a) => !dismissed.includes(a.id))
  if (visible.length === 0) return null
  const dismiss = (id: number) => {
    const next = [...dismissed, id]
    setDismissed(next)
    try {
      sessionStorage.setItem(DISMISSED_KEY, JSON.stringify(next))
    } catch {
      /* depolama kapalıysa yalnızca bellekte kalır */
    }
  }
  return (
    <div className="announcement-stack">
      {visible.map((a) => (
        <div key={a.id} className={`announcement-banner announcement-${a.kind.toLowerCase()}`} role="status">
          {a.kind === 'MAINTENANCE' ? <Wrench size={16} /> : <Megaphone size={16} />}
          <span>
            <strong>{a.title}</strong> — {a.body}
            {a.kind === 'MAINTENANCE' && ` (${new Date(a.startsAt).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' })} – ${new Date(a.endsAt).toLocaleString('tr-TR', { dateStyle: 'short', timeStyle: 'short' })})`}
          </span>
          <button type="button" aria-label="Kapat" onClick={() => dismiss(a.id)}><X size={14} /></button>
        </div>
      ))}
    </div>
  )
}
