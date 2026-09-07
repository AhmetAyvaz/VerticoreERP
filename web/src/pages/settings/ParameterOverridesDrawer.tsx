import { useEffect, useState } from 'react'
import { Drawer } from '../../components/Drawer'
import { apiClient } from '../../api/client'
import type { ParameterCatalogEntry, ParameterOverride } from '../../api/types'
import { useNotification } from '../../layout/NotificationContext'

/**
 * bkz. test.md FP-01 FAZ 2 - bir parametrenin kapsam (COMPANY/WAREHOUSE/...) + tarih bazlı
 * override'ları: açık istisnalar + "Yeni Kapsam İstisnası" formu + geçmiş (kapalılar dahil).
 * Silme YOK - "kaldır" = valid_to bugüne çekilir (kapatma).
 */
export function ParameterOverridesDrawer({
  entry,
  onClose,
  onChanged,
}: {
  entry: ParameterCatalogEntry
  onClose: () => void
  onChanged: () => void
}) {
  const { showNotification } = useNotification()
  const [rows, setRows] = useState<ParameterOverride[]>([])
  const [history, setHistory] = useState<ParameterOverride[]>([])
  const [showHistory, setShowHistory] = useState(false)
  const [busy, setBusy] = useState(false)

  const load = () => {
    apiClient.get<ParameterOverride[]>(`/api/settings/parameters/${entry.paramKey}/overrides`).then((r) => setRows(r.data))
    apiClient.get<ParameterOverride[]>(`/api/settings/parameters/${entry.paramKey}/overrides/history`).then((r) => setHistory(r.data))
  }
  useEffect(load, [entry.paramKey])

  // scope hedef listesi (depo)
  const [whList, setWhList] = useState<{ id: number; name: string }[]>([])
  useEffect(() => {
    apiClient
      .get<Array<{ id: number; warehouseName: string }>>('/api/inventory/warehouses')
      .then((r) => setWhList(r.data.map((w) => ({ id: w.id, name: w.warehouseName }))))
      .catch(() => setWhList([]))
  }, [])

  // form state
  const scopeChoices = entry.scopeLevels.filter((s) => s !== 'GLOBAL' && s !== 'COMPANY')
  const [scopeType, setScopeType] = useState(scopeChoices[0] ?? 'COMPANY')
  const [scopeId, setScopeId] = useState<string>('')
  const [value, setValue] = useState(entry.defaultValue ?? '')
  const [validFrom, setValidFrom] = useState(new Date().toISOString().slice(0, 10))
  const [validTo, setValidTo] = useState('')
  const [note, setNote] = useState('')

  const enumOptions = entry.enumOptions ? entry.enumOptions.split(',').map((o) => o.trim()).filter(Boolean) : []
  const needsTarget = scopeType !== 'COMPANY'

  const submit = async () => {
    setBusy(true)
    try {
      await apiClient.post(`/api/settings/parameters/${entry.paramKey}/overrides`, {
        scopeType,
        scopeId: needsTarget ? Number(scopeId) || null : null,
        value,
        validFrom,
        validTo: validTo || null,
        note: note || null,
      })
      showNotification({ type: 'success', title: 'Kapsam İstisnası Eklendi', message: `${entry.paramKey}` })
      setNote('')
      load()
      onChanged()
    } catch (e: unknown) {
      const err = e as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Eklenemedi', message: err.response?.data?.message ?? 'Eklenemedi' })
    } finally {
      setBusy(false)
    }
  }

  const close = async (id: number) => {
    setBusy(true)
    try {
      await apiClient.post(`/api/settings/parameters/${entry.paramKey}/overrides/${id}/close`)
      load()
      onChanged()
    } finally {
      setBusy(false)
    }
  }

  const targetName = (o: ParameterOverride) => {
    if (o.scopeType === 'WAREHOUSE') return whList.find((w) => w.id === o.scopeId)?.name ?? `#${o.scopeId}`
    return o.scopeId != null ? `#${o.scopeId}` : '—'
  }

  return (
    <Drawer title={`Kapsam Bazlı Ayarlar — ${entry.displayTitle || entry.paramKey}`} onClose={onClose} width="720px">
      <div style={{ padding: 'var(--space-4)' }}>
        <p style={{ color: 'var(--color-text-muted)', fontSize: '.85rem' }}>
          Şirket geneli değer: <code>{entry.currentCompanyValue ?? entry.defaultValue ?? '—'}</code>.
          Aşağıda belirli bir hedef (ör. depo) ve/veya tarih aralığı için istisna tanımlayın; en spesifik + o
          tarihte etkili olan kazanır.
        </p>

        {scopeChoices.length === 0 ? (
          <div className="dynamic-row-empty">Bu parametre yalnızca şirket geneli tanımlanabilir (kapsam istisnası desteklenmiyor).</div>
        ) : (
          <div className="card" style={{ marginBottom: 'var(--space-4)' }}>
            <h4 style={{ marginTop: 0 }}>Yeni Kapsam İstisnası</h4>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 'var(--space-3)' }}>
              <label>
                Kapsam
                <select value={scopeType} onChange={(e) => setScopeType(e.target.value)}>
                  {scopeChoices.map((s) => (
                    <option key={s} value={s} disabled={s === 'BRANCH' || s === 'DEPARTMENT'}>
                      {s}
                      {s === 'BRANCH' || s === 'DEPARTMENT' ? ' (yakında)' : ''}
                    </option>
                  ))}
                </select>
              </label>
              {needsTarget && (
                <label>
                  Hedef
                  {scopeType === 'WAREHOUSE' ? (
                    <select value={scopeId} onChange={(e) => setScopeId(e.target.value)}>
                      <option value="">— seçin —</option>
                      {whList.map((w) => (
                        <option key={w.id} value={w.id}>
                          {w.name}
                        </option>
                      ))}
                    </select>
                  ) : (
                    <input type="number" value={scopeId} onChange={(e) => setScopeId(e.target.value)} placeholder="Kimlik" />
                  )}
                </label>
              )}
              <label>
                Değer
                {enumOptions.length > 0 ? (
                  <select value={value} onChange={(e) => setValue(e.target.value)}>
                    {enumOptions.map((o) => (
                      <option key={o} value={o}>
                        {o}
                      </option>
                    ))}
                  </select>
                ) : (
                  <input value={value} onChange={(e) => setValue(e.target.value)} />
                )}
              </label>
              <label>
                Geçerlilik Başlangıcı
                <input type="date" value={validFrom} onChange={(e) => setValidFrom(e.target.value)} />
              </label>
              <label>
                Bitiş (opsiyonel)
                <input type="date" value={validTo} onChange={(e) => setValidTo(e.target.value)} />
              </label>
              <label>
                Not
                <input value={note} onChange={(e) => setNote(e.target.value)} />
              </label>
            </div>
            <div className="card-actions">
              <button type="button" className="btn btn-primary" disabled={busy || (needsTarget && !scopeId)} onClick={submit}>
                Ekle
              </button>
            </div>
          </div>
        )}

        <h4>Açık İstisnalar ({rows.length})</h4>
        {rows.length === 0 ? (
          <div className="dynamic-row-empty">Açık kapsam istisnası yok.</div>
        ) : (
          <table className="items-table">
            <thead>
              <tr>
                <th>Kapsam</th>
                <th>Hedef</th>
                <th>Değer</th>
                <th>Başlangıç</th>
                <th>Bitiş</th>
                <th>Not</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {rows.map((o) => (
                <tr key={o.id}>
                  <td>{o.scopeType}</td>
                  <td>{targetName(o)}</td>
                  <td>
                    <code>{o.paramValue}</code>
                  </td>
                  <td>{o.validFrom}</td>
                  <td>{o.validTo ?? '—'}</td>
                  <td>{o.note ?? ''}</td>
                  <td>
                    <button type="button" className="btn btn-secondary" disabled={busy} onClick={() => close(o.id)}>
                      Kaldır
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}

        <button type="button" className="btn btn-link" style={{ marginTop: 'var(--space-3)' }} onClick={() => setShowHistory((v) => !v)}>
          {showHistory ? 'Geçmişi gizle' : `Geçmişi göster (${history.length})`}
        </button>
        {showHistory && (
          <table className="items-table" style={{ marginTop: 'var(--space-2)' }}>
            <thead>
              <tr>
                <th>Kapsam</th>
                <th>Hedef</th>
                <th>Değer</th>
                <th>Başlangıç</th>
                <th>Bitiş</th>
                <th>Durum</th>
              </tr>
            </thead>
            <tbody>
              {history.map((o) => (
                <tr key={o.id} style={{ opacity: o.open ? 1 : 0.6 }}>
                  <td>{o.scopeType}</td>
                  <td>{targetName(o)}</td>
                  <td>
                    <code>{o.paramValue}</code>
                  </td>
                  <td>{o.validFrom}</td>
                  <td>{o.validTo ?? '—'}</td>
                  <td>{o.open ? 'Açık' : 'Kapalı'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </Drawer>
  )
}
