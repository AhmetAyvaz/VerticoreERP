import { HelpButton } from '../../help/HelpButton'
import { useState } from 'react'
import { apiClient } from '../../api/client'
import { useNotification } from '../../layout/NotificationContext'

const PRESETS = [
  {
    value: 'BAKKAL_MARKET',
    label: 'Bakkal / Market',
    description: 'POS aktif; açık irsaliye ve sicak satış kapalı.',
  },
  {
    value: 'KAFE_RESTORAN',
    label: 'Kafe / Restoran',
    description: 'POS aktif; açık irsaliye ve sicak satış kapalı.',
  },
  {
    value: 'TOPTANCI_DISTRIBUTOR',
    label: 'Toptancı / Distributor',
    description: 'POS kapalı; açık irsaliye (satış+satın alma), sicak satış ve cek/senet takibi aktif.',
  },
]

/** bkz. serp-spec.md SS10.1 (Sektorel Profil Secim Sayfasi). "Kucuk Fabrika" Faz 1 kapsami disidir. */
export function PresetWizardPage() {
  const [applying, setApplying] = useState<string | null>(null)
  const { showNotification } = useNotification()

  const apply = async (preset: string) => {
    setApplying(preset)
    try {
      await apiClient.post('/api/settings/preset-wizard', null, { params: { preset } })
      showNotification({
        type: 'success',
        title: 'Profil Uygulandı',
        message: `${preset} preset'i uygulandi. Kurulum ekranlarindaki ilgili parametreler güncellendi.`,
      })
    } catch (err: any) {
      showNotification({ type: 'error', title: 'Profil Uygulanamadı', message: err.response?.data?.message ?? 'Preset uygulanamadı' })
    } finally {
      setApplying(null)
    }
  }

  return (
    <div>
      <h2>Sektorel Profil Sihirbazı</h2><HelpButton />
      <p>Bir profil seciminiz, ilgili sistem parametrelerini (POS, açık irsaliye, sicak satış, cek/senet takibi) toplu olarak ayarlar.</p>
      <div style={{ display: 'flex', gap: '1rem', marginTop: '1rem' }}>
        {PRESETS.map((preset) => (
          <div key={preset.value} style={{ flex: 1, background: 'white', padding: '1rem', borderRadius: 8, border: '1px solid var(--color-border)' }}>
            <h3>{preset.label}</h3>
            <p style={{ fontSize: '0.85rem', color: '#666' }}>{preset.description}</p>
            <button type="button" onClick={() => apply(preset.value)} disabled={applying === preset.value}>
              {applying === preset.value ? 'Uygulaniyor...' : 'Bu Profili Uygula'}
            </button>
          </div>
        ))}
      </div>
    </div>
  )
}
