import { useState, type ReactNode } from 'react'

export interface TabDef {
  key: string
  label: string
  content: ReactNode
}

/**
 * bkz. PROGRESS.md madde 34 - genis/sekmeli tanimlama formlari (Musteri/
 * Tedarikci/Urun/Kasa-Banka) icin ortak Sekmeli (Tabs) bileseni. Her sekmenin
 * icerigi cagiran tarafindan hazirlanir (bkz. useFieldDefinitions group_key
 * filtrelemesi) - bu bilesen yalnizca sekme gecisini/gorunumunu yonetir.
 */
export function Tabs({ tabs, defaultKey }: { tabs: TabDef[]; defaultKey?: string }) {
  const [active, setActive] = useState(defaultKey ?? tabs[0]?.key)
  const activeTab = tabs.find((t) => t.key === active) ?? tabs[0]

  return (
    <div className="tabs">
      <div className="tabs-bar" role="tablist">
        {tabs.map((t) => (
          <button
            key={t.key}
            type="button"
            role="tab"
            aria-selected={t.key === active}
            className={`tabs-tab${t.key === active ? ' tabs-tab-active' : ''}`}
            onClick={() => setActive(t.key)}
          >
            {t.label}
          </button>
        ))}
      </div>
      <div className="tabs-panel">{activeTab?.content}</div>
    </div>
  )
}
