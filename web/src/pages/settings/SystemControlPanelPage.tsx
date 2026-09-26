import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { Modal } from '../../components/Modal'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import type { FieldDefinition, ParameterCatalogEntry } from '../../api/types'
import { useSystemSettings } from '../../layout/SystemSettingsContext'
import { useNotification } from '../../layout/NotificationContext'
import { ParameterCard } from './ParameterCard'
import { FieldDefinitionForm } from './FieldDefinitionForm'
import { screensForModule } from './screenRegistry'
import { CompanySetupWizard } from './CompanySetupWizard'

/**
 * bkz. "SİSTEM KONTROL PANELİ" VE MERKEZİ İŞ KURALLARI MİMARİSİ (PHASE 2)" master promptu -
 * `/sales/settings`, `/purchases/settings`, `/inventory/settings`, `/finance/settings`,
 * `/accounting/settings`, `/settings/system` (6 dağınık modül ayar sayfası, eski
 * `SettingsPage.tsx` - bkz. o dosyanın SİLİNME kaydı) TEK bu sayfada birleştirildi.
 *
 * <p><b>BİLİNÇLİ kapsam genişletmesi - "Alan Ayarları" (field_definitions) KAYBOLMADI:</b>
 * GÖREV yalnızca `system_parameters` ("Genel Ayarlar"/iş kuralları) birleştirmesinden
 * bahsediyor, ama eski `SettingsPage.tsx` AYNI zamanda "Alan Ayarları" (özel/zorunlu alan
 * tanımları, screen_key bazlı) yönetimini de barındırıyordu - GÖREV'in "eski rotaları
 * SİLMEK yerine yönlendir" talimatını HARFİYEN uygulayıp o işlevi hiç taşımadan bırakmak
 * GERÇEK, çalışan bir özelliği kaybettirirdi (45+ ekranda kullanılan özel alan tanımları).
 * Bu yüzden her sekmenin ALTINDA "Alan Ayarları" bölümü de (AYNI `FieldDefinitionForm`/
 * `screenRegistry` bileşenleri yeniden kullanılarak) korundu - GÖREV'in "tek merkezden
 * yönetin" sözünü DAHA DA tam karşılıyor, hiçbir işlev kaybı olmadan.
 */
const TABS: { key: string; icon: string; label: string }[] = [
  { key: 'SALES', icon: '🛒', label: 'Satış & Pazarlama' },
  { key: 'PURCHASE', icon: '🛍️', label: 'Satın Alma' },
  { key: 'INVENTORY', icon: '📦', label: 'Stok & Depo' },
  { key: 'FINANCE', icon: '💰', label: 'Finans & Kasa/Banka' },
  { key: 'ACCOUNTING', icon: '📑', label: 'Muhasebe' },
  { key: 'SYSTEM', icon: '⚙️', label: 'Genel Sistem' },
  // bkz. PROGRESS madde 120 bölüm 4 - çoklu-sheet Excel ile toplu şirket kurulumu.
  { key: 'COMPANY_SETUP', icon: '🏢', label: 'Şirket Kurulumu' },
]

/** Gelişmiş veya henüz iş mantığına bağlanmamış (kullanan servisi olmayan) ayarlar sade görünümde gösterilmez. */
const isVisibleByDefault = (c: ParameterCatalogEntry) => !c.advanced && (c.consumedBy?.length ?? 0) > 0

export function SystemControlPanelPage() {
  const { catalog, parameters, loading, refresh } = useSystemSettings()
  const { showNotification } = useNotification()
  const [activeTab, setActiveTab] = useState(TABS[0].key)
  const [showAdvanced, setShowAdvanced] = useState(false)

  // bkz. test.md FP-01 - kartlar KATALOGTAN gelir (serbest parametre yaratma kaldırıldı).
  const catalogForTab = catalog
    .filter((c) => c.module === activeTab)
    // Teknik (gelişmiş) ve henüz iş mantığına bağlanmamış ayarlar varsayılan olarak gizlidir.
    .filter((c) => showAdvanced || isVisibleByDefault(c))
    .sort((a, b) => (a.displayTitle || a.paramKey).localeCompare(b.displayTitle || b.paramKey, 'tr'))
  const advancedCount = catalog.filter((c) => c.module === activeTab && !isVisibleByDefault(c)).length

  const onSaveParam = async (paramKey: string, value: string) => {
    try {
      // Bu şirket için henüz satır yoksa önce katalogdan materialize et.
      if (!parameters.some((p) => p.paramKey === paramKey)) {
        await apiClient.post('/api/settings/parameters', { paramKey })
      }
      await apiClient.put(`/api/settings/parameters/${paramKey}`, { value })
      await refresh()
      showNotification({ type: 'success', title: 'Ayar Kaydedildi', message: `${paramKey} güncellendi.` })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e.response?.data?.message ?? 'Ayar kaydedilemedi.' })
      await refresh()
    }
  }

  // --- Alan Ayarları (field_definitions), sekme bazlı ---
  const screens = screensForModule(activeTab)
  const [fields, setFields] = useState<FieldDefinition[]>([])
  const [screenKey, setScreenKey] = useState(screens[0]?.screenKey ?? '')
  const [editingField, setEditingField] = useState<FieldDefinition | undefined>(undefined)
  const [fieldModalOpen, setFieldModalOpen] = useState(false)

  const loadFields = () => {
    apiClient.get<FieldDefinition[]>('/api/field-definitions', { params: { module: activeTab } }).then((res) => setFields(res.data))
  }
  useEffect(() => {
    loadFields()
    const nextScreens = screensForModule(activeTab)
    setScreenKey(nextScreens[0]?.screenKey ?? '')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeTab])

  const fieldColumns: ColumnDef<FieldDefinition>[] = [
    { key: 'fieldLabel', header: 'Alan Adı', accessor: (f) => f.fieldLabel, filterType: 'text' },
    { key: 'description', header: 'Açıklama', accessor: (f) => f.description || '-', filterType: 'text' },
    { key: 'fieldType', header: 'Tip', accessor: (f) => f.fieldType, filterType: 'enum', enumOptions: ['TEXT', 'NUMBER', 'DATE', 'DROPDOWN'], width: '110px' },
    { key: 'isActive', header: 'Aktif mi', accessor: (f) => (f.isActive ? 'Evet' : 'Hayır'), filterType: 'text', width: '90px' },
    { key: 'isRequired', header: 'Zorunlu mu', accessor: (f) => (f.isRequired ? 'Evet' : 'Hayır'), filterType: 'text', width: '100px' },
  ]
  const fieldsForScreen = fields.filter((f) => f.screenKey === screenKey)

  const activeTabInfo = TABS.find((t) => t.key === activeTab)!

  return (
    <div>
      <PageHeader
        breadcrumb={['Sistem', 'Kurulum', 'Kontrol Paneli']}
        title="Sistem Kontrol Paneli"
        actions={
          activeTab === 'COMPANY_SETUP' || advancedCount === 0 ? undefined : (
            <button type="button" className="btn btn-secondary" onClick={() => setShowAdvanced((v) => !v)}>
              {showAdvanced ? 'Gelişmiş ayarları gizle' : `Gelişmiş ayarları göster (${advancedCount})`}
            </button>
          )
        }
      />

      <div className="tabs-bar">
        {TABS.map((tab) => (
          <button
            key={tab.key}
            type="button"
            className={`tabs-tab${activeTab === tab.key ? ' tabs-tab-active' : ''}`}
            onClick={() => setActiveTab(tab.key)}
          >
            {tab.icon} {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'COMPANY_SETUP' ? (
        <CompanySetupWizard />
      ) : (
        <>
      {/* bkz. PROGRESS madde 115 (Numaratör Konsolidasyonu - Single Source of Truth) - belge
          numara/kod formatı parametreleri Kontrol Paneli'nden KALDIRILDI (V71); artık yalnızca
          Numaratör Yönetimi'nden yönetilir. */}
      {['SALES', 'PURCHASE', 'ACCOUNTING'].includes(activeTab) && (
        <div className="dynamic-row-empty" style={{ textAlign: 'left', marginBottom: 'var(--space-4)' }}>
          Fatura, İrsaliye, Yevmiye Fişi ve Cari (Müşteri/Tedarikçi) kodu numara biçimleri artık{' '}
          <a href="/settings/numerators" style={{ color: 'var(--color-primary)', fontWeight: 600 }}>
            Sistem → Numaratör Yönetimi
          </a>{' '}
          ekranından yönetilir (tek kaynak).
        </div>
      )}

      {loading ? (
        <p>Yükleniyor...</p>
      ) : catalogForTab.length === 0 ? (
        <div className="dynamic-row-empty">Bu modülde tanımlı parametre yok.</div>
      ) : (
        <div className="parameter-card-grid">
          {catalogForTab.map((c) => (
            <ParameterCard key={c.paramKey} entry={c} showKey={showAdvanced} onSave={onSaveParam} onOverridesChanged={refresh} />
          ))}
        </div>
      )}

      <div className="card" style={{ marginTop: 'var(--space-6)' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 'var(--space-3)' }}>
          <h3 className="card-title" style={{ margin: 0 }}>
            {activeTabInfo.icon} {activeTabInfo.label} - Alan Ayarları
          </h3>
          <button type="button" className="btn btn-secondary" onClick={() => { setEditingField(undefined); setFieldModalOpen(true) }} disabled={screens.length === 0}>
            + Ekle
          </button>
        </div>
        {screens.length === 0 ? (
          <p style={{ color: 'var(--color-text-muted)', fontSize: '0.85rem' }}>Bu modülde tanımlı ekran yok.</p>
        ) : (
          <>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 'var(--space-1)', maxWidth: '360px', marginBottom: 'var(--space-3)' }}>
              Ekran
              <select value={screenKey} onChange={(e) => setScreenKey(e.target.value)}>
                {screens.map((s) => (
                  <option key={s.screenKey} value={s.screenKey}>
                    {s.screenLabel}
                  </option>
                ))}
              </select>
            </label>
            <DataTable
              rows={fieldsForScreen}
              columns={fieldColumns}
              getRowId={(f) => f.id!}
              onEdit={(f) => { setEditingField(f); setFieldModalOpen(true) }}
              searchPlaceholder="Alan ara..."
            />
          </>
        )}
      </div>
        </>
      )}

      {fieldModalOpen && (
        <Modal title={editingField ? `Düzenle: ${editingField.fieldLabel}` : 'Yeni Alan Tanımı'} onClose={() => setFieldModalOpen(false)}>
          <FieldDefinitionForm
            module={activeTab}
            existing={editingField}
            defaultScreenKey={screenKey}
            onSaved={() => {
              setFieldModalOpen(false)
              loadFields()
            }}
          />
        </Modal>
      )}
    </div>
  )
}
