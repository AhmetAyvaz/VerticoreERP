import { KeyRound } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { ParameterCard } from '../settings/ParameterCard'

/**
 * bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP, FİNANS VE KULLANICI YÖNETİMİ MODÜLÜ SYSTEM
 * REFACTORING" bölüm 9.C - "Şifre Politikası ve Güvenlik Ayarları (/security-settings)".
 * Ayrı bir tablo/uç nokta AÇILMADI - bu ekran, `SystemControlPanelPage.tsx`'in ZATEN
 * kanıtlanmış `useSystemSettings()`/`ParameterCard`/`/api/settings/parameters` altyapısına,
 * yalnızca `SEC_` önekli parametreleri filtreleyen DEDİKE bir görünümdür (bkz. V67 migration
 * seed satırları) - GÖREV'in kendi dilekçesindeki alt maddeler (şifre karmaşıklığı, brute-force,
 * 2FA açma/kapama, oturum güvenliği) bu parametrelerin display_title/description'larına
 * BİREBİR karşılık gelir.
 */
export function SecuritySettingsPage() {
  const { catalog, parameters, loading, refresh } = useSystemSettings()
  const securityParams = catalog
    .filter((c) => c.paramKey.startsWith('SEC_'))
    .sort((a, b) => (a.displayTitle || a.paramKey).localeCompare(b.displayTitle || b.paramKey, 'tr'))

  const onSaveParam = async (paramKey: string, value: string) => {
    if (!parameters.some((p) => p.paramKey === paramKey)) {
      await apiClient.post('/api/settings/parameters', { paramKey })
    }
    await apiClient.put(`/api/settings/parameters/${paramKey}`, { value })
    await refresh()
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Kullanıcı Yönetimi', 'İşlemler', 'Şifre Politikası ve Güvenlik Ayarları']}
        title="Şifre Politikası ve Güvenlik Ayarları"
        subtitle="Şifre karmaşıklığı, brüte-force koruması, 2FA ve oturum güvenliği kurallarını yönetin."
        badge={{ icon: KeyRound, text: `${securityParams.length} Parametre` }}
      />
      {loading ? (
        <p>Yükleniyor...</p>
      ) : (
        <div className="parameter-card-grid">
          {securityParams.map((c) => (
            <ParameterCard key={c.paramKey} entry={c} onSave={onSaveParam} />
          ))}
        </div>
      )}
    </div>
  )
}
