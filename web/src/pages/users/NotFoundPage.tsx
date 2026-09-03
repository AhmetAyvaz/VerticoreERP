import { Compass } from 'lucide-react'
import { useNavigate } from 'react-router-dom'

/**
 * bkz. PROGRESS madde 130 (test.md OBS-L-003) - App.tsx router'ında catch-all `*` rotası
 * yoktu; yanlış/eski bir link (ör. `/sales/invoices/new`) tamamen boş ekran veriyordu
 * (sidebar bile yok). Artık AppLayout içinde tanımsız her yol bu sayfayı gösterir.
 * ForbiddenPage.tsx ile AYNI desen.
 */
export function NotFoundPage() {
  const navigate = useNavigate()
  return (
    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', minHeight: '60vh', textAlign: 'center', gap: '1rem' }}>
      <Compass size={56} color="var(--color-text-muted)" />
      <h2 style={{ margin: 0 }}>Sayfa Bulunamadı</h2>
      <p style={{ color: 'var(--color-text-muted)', maxWidth: '420px' }}>
        Aradığınız sayfa taşınmış veya adres hatalı olabilir. Menüden ilgili modüle
        giderek devam edebilirsiniz.
      </p>
      <button type="button" className="btn btn-primary" onClick={() => navigate('/')}>
        Ana Sayfaya Dön
      </button>
    </div>
  )
}
