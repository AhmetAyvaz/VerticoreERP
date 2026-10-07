/** Sayfa yüklenirken iskelet: içerik yerleşimini korur, boş ekran göstermez. */
export default function Loading() {
  return (
    <div aria-busy="true" aria-label="Yükleniyor">
      <div className="skeleton skeleton-title" />
      <div className="grid">
        {Array.from({ length: 4 }, (_, i) => (
          <div key={i} className="card">
            <div className="img skeleton" />
            <div className="body"><div className="skeleton skeleton-line" /><div className="skeleton skeleton-line short" /></div>
          </div>
        ))}
      </div>
    </div>
  )
}
