/**
 * bkz. PROGRESS madde 155 FAZ 6 — Süreç İzleme kolonları (Teklif→Sipariş, Sipariş→Sevk/Fatura,
 * İrsaliye→Fatura). Mevcut evrak statülerine DOKUNMADAN eklenen ikincil ilerleme rozeti:
 * `X/Y (%N)` — gri (0), sarı (kısmi), yeşil (%100).
 */
export function ProgressBadge({ done, total }: { done?: number | null; total?: number | null }) {
  const d = Number(done ?? 0)
  const t = Number(total ?? 0)
  const pct = t > 0 ? Math.round((d / t) * 100) : 0
  const cls = t <= 0 ? 'status-badge-gray' : pct >= 100 ? 'status-badge-green' : pct > 0 ? 'status-badge-amber' : 'status-badge-gray'
  const nf = (n: number) => n.toLocaleString('tr-TR', { maximumFractionDigits: 3 })
  return (
    <span className={`status-badge ${cls}`} title={`${nf(d)} / ${nf(t)} (%${pct})`}>
      {nf(d)}/{nf(t)} (%{pct})
    </span>
  )
}
