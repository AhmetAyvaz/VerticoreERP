import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { FieldDefinition, SystemParameter } from '../../api/types'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { FieldDefinitionForm } from './FieldDefinitionForm'
import { screensForModule } from './screenRegistry'
import { SettingsParameterForm } from './SettingsParameterForm'

const DATA_TYPE_OPTIONS = ['BOOLEAN', 'STRING', 'INTEGER', 'DECIMAL', 'ENUM']
const SCOPE_OPTIONS = ['HEADER', 'LINE_ITEM', 'LIST_COLUMN']
const SCOPE_LABELS: Record<string, string> = { HEADER: 'Genel', LINE_ITEM: 'Kalem', LIST_COLUMN: 'Liste Kolonu' }

const constraintSummary = (f: FieldDefinition): string => {
  if (f.fieldType === 'NUMBER') {
    const parts: string[] = []
    if (f.minValue != null) parts.push(`Min: ${f.minValue}`)
    if (f.maxValue != null) parts.push(`Max: ${f.maxValue}`)
    return parts.join(', ') || '-'
  }
  if (f.fieldType === 'TEXT') return f.exactLength != null ? `Uzunluk: ${f.exactLength}` : '-'
  if (f.fieldType === 'DATE') return f.formatPattern || '-'
  if (f.fieldType === 'DROPDOWN') return f.dropdownOptions || '-'
  return '-'
}

/**
 * bkz. serp-spec.md SS0.1 ("Kurulum ekrani - Alan/Surec ayrimi"), SS4,
 * SS4.1, SS4.2, SS13 ve docs/ui-patterns.md SS1/SS3/SS4. Tum 6 Kurulum
 * ekrani (Satis/Satin Alma/Stok/Finans/Muhasebe/Sistem) artik iki bolumlu:
 * "Alan Ayarlari" (field_definitions, Ekran dropdown filtresiyle) ve
 * "Genel Ayarlar" (system_parameters, degismedi). Ikisi de standart
 * DataTable + Ekle/Duzenle Modal deseniyle calisir.
 */
export function SettingsPage({ module, title }: { module: string; title: string }) {
  const screens = screensForModule(module)

  // --- Alan Ayarlari (field_definitions) ---
  const [fields, setFields] = useState<FieldDefinition[]>([])
  const [screenKey, setScreenKey] = useState(screens[0]?.screenKey ?? '')
  const [editingField, setEditingField] = useState<FieldDefinition | undefined>(undefined)
  const [fieldModalOpen, setFieldModalOpen] = useState(false)

  const loadFields = () => {
    apiClient.get<FieldDefinition[]>('/api/field-definitions', { params: { module } }).then((res) => setFields(res.data))
  }
  useEffect(loadFields, [module])

  const openNewField = () => {
    setEditingField(undefined)
    setFieldModalOpen(true)
  }
  const openEditField = (f: FieldDefinition) => {
    setEditingField(f)
    setFieldModalOpen(true)
  }
  const onFieldSaved = () => {
    setFieldModalOpen(false)
    loadFields()
  }

  const fieldColumns: ColumnDef<FieldDefinition>[] = [
    { key: 'fieldLabel', header: 'Alan Adi', accessor: (f) => f.fieldLabel, filterType: 'text' },
    { key: 'description', header: 'Aciklama', accessor: (f) => f.description || '-', filterType: 'text' },
    {
      key: 'fieldScope',
      header: 'Kapsam',
      accessor: (f) => f.fieldScope,
      filterType: 'enum',
      enumOptions: SCOPE_OPTIONS,
      render: (f) => SCOPE_LABELS[f.fieldScope] ?? f.fieldScope,
      width: '120px',
    },
    { key: 'fieldType', header: 'Tip', accessor: (f) => f.fieldType, filterType: 'enum', enumOptions: ['TEXT', 'NUMBER', 'DATE', 'DROPDOWN'], width: '110px' },
    { key: 'isActive', header: 'Aktif mi', accessor: (f) => (f.isActive ? 'Evet' : 'Hayir'), filterType: 'text', width: '90px' },
    { key: 'isRequired', header: 'Zorunlu mu', accessor: (f) => (f.isRequired ? 'Evet' : 'Hayir'), filterType: 'text', width: '100px' },
    { key: 'isLocked', header: 'Kilitli mi', accessor: (f) => (f.isLocked ? 'Evet' : 'Hayir'), filterType: 'text', width: '90px' },
    { key: 'constraint', header: 'Kisit', accessor: (f) => constraintSummary(f), filterType: 'text' },
  ]

  // --- Genel Ayarlar (system_parameters) ---
  const [params, setParams] = useState<SystemParameter[]>([])
  const [editingParam, setEditingParam] = useState<SystemParameter | undefined>(undefined)
  const [paramModalOpen, setParamModalOpen] = useState(false)

  const loadParams = () => {
    apiClient.get<SystemParameter[]>('/api/settings/parameters', { params: { module } }).then((res) => setParams(res.data))
  }
  useEffect(loadParams, [module])

  const openNewParam = () => {
    setEditingParam(undefined)
    setParamModalOpen(true)
  }
  const openEditParam = (p: SystemParameter) => {
    setEditingParam(p)
    setParamModalOpen(true)
  }
  const onParamSaved = () => {
    setParamModalOpen(false)
    loadParams()
  }

  const displayValue = (p: SystemParameter) => {
    if (p.dataType === 'BOOLEAN') return p.paramValue === 'true' ? 'Evet' : 'Hayir'
    return p.paramValue || '-'
  }

  const paramColumns: ColumnDef<SystemParameter>[] = [
    { key: 'paramKey', header: 'Parametre', accessor: (p) => p.paramKey, filterType: 'text', render: (p) => <code>{p.paramKey}</code> },
    { key: 'description', header: 'Aciklama', accessor: (p) => p.description ?? '', filterType: 'text' },
    { key: 'dataType', header: 'Tip', accessor: (p) => p.dataType, filterType: 'enum', enumOptions: DATA_TYPE_OPTIONS, width: '110px' },
    {
      key: 'paramValue',
      header: 'Deger',
      accessor: (p) => p.paramValue,
      filterType: 'text',
      render: (p) => (
        <span style={p.isActiveLogic === false ? { opacity: 0.55 } : undefined}>
          {displayValue(p)}
          {p.isActiveLogic === false && ' (placeholder)'}
        </span>
      ),
    },
  ]

  const fieldsForScreen = fields.filter((f) => f.screenKey === screenKey)

  return (
    <div>
      <h2>{title}</h2>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 'var(--space-3)' }}>
          <h3 className="card-title" style={{ margin: 0 }}>
            Alan Ayarlari
          </h3>
          <button type="button" className="btn btn-primary" onClick={openNewField} disabled={screens.length === 0}>
            + Ekle
          </button>
        </div>
        {screens.length === 0 ? (
          <p>Bu modulde tanimli ekran yok.</p>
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
              onEdit={openEditField}
              searchPlaceholder="Alan ara..."
            />
          </>
        )}
      </div>

      <div className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 'var(--space-3)' }}>
          <h3 className="card-title" style={{ margin: 0 }}>
            Genel Ayarlar
          </h3>
          <button type="button" className="btn btn-primary" onClick={openNewParam}>
            + Ekle
          </button>
        </div>
        <DataTable
          rows={params}
          columns={paramColumns}
          getRowId={(p) => p.paramKey}
          onEdit={openEditParam}
          searchPlaceholder="Parametre ara..."
        />
      </div>

      {fieldModalOpen && (
        <Modal title={editingField ? `Duzenle: ${editingField.fieldLabel}` : 'Yeni Alan Tanimi'} onClose={() => setFieldModalOpen(false)}>
          <FieldDefinitionForm module={module} existing={editingField} defaultScreenKey={screenKey} onSaved={onFieldSaved} />
        </Modal>
      )}
      {paramModalOpen && (
        <Modal title={editingParam ? `Duzenle: ${editingParam.paramKey}` : 'Yeni Parametre'} onClose={() => setParamModalOpen(false)}>
          <SettingsParameterForm module={module} existing={editingParam} onSaved={onParamSaved} />
        </Modal>
      )}
    </div>
  )
}
