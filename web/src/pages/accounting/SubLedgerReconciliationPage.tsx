import { useEffect, useState } from 'react'
import { Scale } from 'lucide-react'
import { apiClient } from '../../api/client'
import { PageHeader } from '../../components/PageHeader'
import { formatMoney } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

interface Row {
  ledger: string
  glAccountPrefix: string
  subLedgerTotal: number
  glBalance: number
  difference: number
  status: 'OK' | 'MISMATCH'
}

/**
 * bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-009]) - Alt Defter ↔ Mizan Mutabakatı. Her yardımcı
 * defer (cari, kasa/banka, çek/senet, stok) toplamı ile Mizan'daki karşılık hesabının net
 * bakiyesi karşılaştırılır; fark > 1 TL ise MISMATCH (eksik/çift yevmiye, elle düzeltme göstergesi).
 */
export function SubLedgerReconciliationPage() {
  const [asOf, setAsOf] = useState(new Date().toISOString().slice(0, 10))
  const [rows, setRows] = useState<Row[]>([])
  const [loading, setLoading] = useState(false)

  const load = () => {
    setLoading(true)
    apiClient
      .get<Row[]>('/api/accounting/sub-ledger-reconciliation', { params: { asOf } })
      .then((r) => setRows(r.data))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  const mismatchCount = rows.filter((r) => r.status === 'MISMATCH').length

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Alt Defter / Mizan Mutabakatı']}
        title="Alt Defter ↔ Mizan Mutabakatı"
        badge={{ icon: Scale, text: 'Sub-ledger ↔ GL' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <label>
            Tarih İtibarıyla
            <DateField value={asOf} onChange={(e) => setAsOf(e.target.value)} />
          </label>
          <button type="button" className="btn btn-primary" onClick={load} disabled={loading}>
            {loading ? 'Kontrol ediliyor…' : 'Mutabakatı Çalıştır'}
          </button>
        </div>

        {rows.length > 0 && (
          <div className="kpi-grid">
            <div className={`kpi-card ${mismatchCount > 0 ? 'kpi-card-warning' : ''}`}>
              <div className="kpi-card-label">Tutarsız Defter</div>
              <div className="kpi-card-value">{mismatchCount}</div>
            </div>
            <div className="kpi-card">
              <div className="kpi-card-label">Kontrol Edilen Defter</div>
              <div className="kpi-card-value">{rows.length}</div>
            </div>
          </div>
        )}

        <div className="report-table-scroll">
          <table className="items-table">
            <thead>
              <tr>
                <th>Yardımcı Defter</th>
                <th>Mizan Hesabı</th>
                <th style={{ textAlign: 'right' }}>Alt Defter Toplamı</th>
                <th style={{ textAlign: 'right' }}>Mizan Bakiyesi</th>
                <th style={{ textAlign: 'right' }}>Fark</th>
                <th style={{ textAlign: 'center' }}>Durum</th>
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && (
                <tr>
                  <td colSpan={6} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>
                    Mutabakatı çalıştırın.
                  </td>
                </tr>
              )}
              {rows.map((r) => (
                <tr key={r.ledger} className={r.status === 'MISMATCH' ? 'row-danger' : undefined}>
                  <td>{r.ledger}</td>
                  <td>{r.glAccountPrefix}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.subLedgerTotal)}</td>
                  <td style={{ textAlign: 'right' }}>{formatMoney(r.glBalance)}</td>
                  <td style={{ textAlign: 'right' }} className={r.status === 'MISMATCH' ? 'cell-danger' : undefined}>
                    {formatMoney(r.difference)}
                  </td>
                  <td style={{ textAlign: 'center' }}>
                    <span className={`status-badge ${r.status === 'OK' ? 'status-approved' : 'status-rejected'}`}>
                      {r.status === 'OK' ? 'TUTUYOR' : 'TUTARSIZ'}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p style={{ color: 'var(--color-text-muted)', fontSize: '0.85rem', marginTop: 'var(--space-3)' }}>
          Not: Dövizli kasa/banka ve çek/senet için alt defter tutarı nominal (yerel-para varsayımı) alınır;
          gerçek TL karşılığı için önce "Dönem Sonu Kur Değerleme" çalıştırılmalıdır.
        </p>
      </div>
    </div>
  )
}
