import { useState } from 'react'
import { apiClient } from '../../api/client'

const PRESETS = [
  {
    value: 'BAKKAL_MARKET',
    label: 'Bakkal / Market',
    description: 'POS aktif; acik irsaliye ve sicak satis kapali.',
  },
  {
    value: 'KAFE_RESTORAN',
    label: 'Kafe / Restoran',
    description: 'POS aktif; acik irsaliye ve sicak satis kapali.',
  },
  {
    value: 'TOPTANCI_DISTRIBUTOR',
    label: 'Toptanci / Distributor',
    description: 'POS kapali; acik irsaliye (satis+satin alma), sicak satis ve cek/senet takibi aktif.',
  },
]

/** bkz. serp-spec.md SS10.1 (Sektorel Profil Secim Sayfasi). "Kucuk Fabrika" Faz 1 kapsami disidir. */
export function PresetWizardPage() {
  const [applying, setApplying] = useState<string | null>(null)
  const [result, setResult] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const apply = async (preset: string) => {
    setApplying(preset)
    setError(null)
    setResult(null)
    try {
      await apiClient.post('/api/settings/preset-wizard', null, { params: { preset } })
      setResult(`${preset} preset'i uygulandi. Kurulum ekranlarindaki ilgili parametreler guncellendi.`)
    } catch (err: any) {
      setError(err.response?.data?.message ?? 'Preset uygulanamadi')
    } finally {
      setApplying(null)
    }
  }

  return (
    <div>
      <h2>Sektorel Profil Sihirbazi</h2>
      <p>Bir profil seciminiz, ilgili sistem parametrelerini (POS, acik irsaliye, sicak satis, cek/senet takibi) toplu olarak ayarlar.</p>
      {error && <p className="form-error">{error}</p>}
      {result && <p className="saved-hint">{result}</p>}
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
