import { useEffect, useState } from 'react'
import { apiClient } from '../api/client'
import type { ParameterCatalogEntry } from '../api/types'
import { ParameterCard } from '../pages/settings/ParameterCard'
import { MODULE_LABEL } from './platformLabels'

/** Alan Ayarları (field_definitions) ve Excel ile toplu Şirket Kurulumu (COMPANY_SETUP) sekmesi bu
 * ilk sürüme dahil değil (bkz. sınırlı kapsam kararı) - yalnızca iş kuralı parametreleri (Kontrol
 * Paneli'nin asıl işlevi: KDV, para birimi, onay eşiği vb.) platform panelinden yönetilir. */
const MODULES = ['SALES', 'PURCHASE', 'INVENTORY', 'FINANCE', 'ACCOUNTING', 'SYSTEM']

/**
 * bkz. kullanıcı direktifi - "Sistem" modülü şirket tarafından kaldırılır, Kontrol Paneli dahil
 * bu ayarlar yalnızca platform panelinden (Şirketler > Yönet > Yapılandırma) yönetilir. Aynı
 * `ParameterCard` bileşeni (şirket tarafındaki `SystemControlPanelPage` ile) yeniden kullanılır -
 * yalnızca veri kaynağı `/api/platform/companies/{id}/parameter-catalog` (sırlar düz metin).
 */
export function PlatformControlPanelTab({ companyId }: { companyId: number }) {
  const [catalog, setCatalog] = useState<ParameterCatalogEntry[]>([])
  const [loading, setLoading] = useState(true)
  const [activeModule, setActiveModule] = useState(MODULES[0])
  const [showAdvanced, setShowAdvanced] = useState(false)

  const load = () => {
    apiClient.get<ParameterCatalogEntry[]>(`/api/platform/companies/${companyId}/parameter-catalog`)
      .then((r) => setCatalog(r.data))
      .finally(() => setLoading(false))
  }
  useEffect(load, [companyId])

  const isVisibleByDefault = (c: ParameterCatalogEntry) => !c.advanced && (c.consumedBy?.length ?? 0) > 0
  const forModule = catalog
    .filter((c) => c.module === activeModule)
    .filter((c) => showAdvanced || isVisibleByDefault(c))
    .sort((a, b) => (a.displayTitle || a.paramKey).localeCompare(b.displayTitle || b.paramKey, 'tr'))
  const advancedCount = catalog.filter((c) => c.module === activeModule && !isVisibleByDefault(c)).length

  const onSaveParam = async (paramKey: string, value: string) => {
    const exists = catalog.some((c) => c.module === activeModule && c.paramKey === paramKey && c.currentCompanyValue != null);
    if (!exists) {
      await apiClient.post(`/api/platform/companies/${companyId}/parameters`, { paramKey })
    }
    await apiClient.put(`/api/platform/companies/${companyId}/parameters/${paramKey}`, { value })
    load()
  }

  if (loading) return <p className="form-hint">Yükleniyor...</p>

  return (
    <div>
      <div className="tab-bar" style={{ display: 'flex', gap: 4, flexWrap: 'wrap', marginBottom: 'var(--space-3)' }}>
        {MODULES.map((m) => (
          <button key={m} type="button" className={`btn btn-sm ${activeModule === m ? 'btn-primary' : 'btn-ghost'}`} onClick={() => setActiveModule(m)}>
            {MODULE_LABEL[m] ?? m}
          </button>
        ))}
      </div>
      {advancedCount > 0 && (
        <button type="button" className="btn btn-secondary btn-sm" style={{ marginBottom: 'var(--space-3)' }} onClick={() => setShowAdvanced((v) => !v)}>
          {showAdvanced ? 'Gelişmiş ayarları gizle' : `Gelişmiş ayarları göster (${advancedCount})`}
        </button>
      )}
      {forModule.length === 0 ? (
        <div className="dynamic-row-empty">Bu modülde tanımlı parametre yok.</div>
      ) : (
        <div className="parameter-card-grid">
          {forModule.map((c) => (
            <ParameterCard key={c.paramKey} entry={c} showKey={showAdvanced} onSave={onSaveParam} revealSecrets disableScopeOverrides />
          ))}
        </div>
      )}
    </div>
  )
}
