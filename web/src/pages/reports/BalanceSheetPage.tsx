import { ChevronDown, ChevronRight, Columns2, FileSpreadsheet, Printer } from 'lucide-react'
import { Fragment, useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { BalanceSheetResponse, BalanceSheetRow } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'
import { todayLocalDate } from '../../utils/date'
import { exportRowsAsCsv } from '../../utils/reportExport'
import { DateField } from '../../components/DateField'

type DetailLevel = 'TUMU' | 'OZET' | 'ANA_HESAP' | 'ALT_HESAP'

const money = (n?: number) => (n ?? 0).toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/**
 * Raporların Ayrı Sayfalara Bölünmesi (kullanıcı talebi, bkz. AGENT_PROGRESS.md) - önceden
 * `AccountingReportsPage.tsx`nin Bilanço bölümüydü (PHASE 5, GÖREV §34-41), artık kendi
 * bağımsız sayfası/route'u (`/accounting/reports/balance-sheet`).
 *
 * <p>bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
 * prompt bölüm 15 - "Bilanço Hesap Görünürlük Filtresi": varsayılan görünüm artık 'TUMU' (Ana
 * Hesap + Alt Hesap TEK bir ağaç/accordion yapısında birlikte); kullanıcı dilerse "Sadece Ana
 * Hesaplar" veya "Sadece Detay Hesaplar"a daraltabilir. Ana Hesap satırının tutarı backend'de
 * `SUM(ROUND(alt_hesap, 2))` olarak türetilir (Rounding Rule) - ekranda görünen Ana Hesap
 * toplamı HER ZAMAN altındaki detay satırlarıyla birebir toplanır.
 */
export function BalanceSheetPage() {
  const [balanceSheet, setBalanceSheet] = useState<BalanceSheetResponse | null>(null)
  const [asOfDate, setAsOfDate] = useState(() => todayLocalDate())
  const [detailLevel, setDetailLevel] = useState<DetailLevel>('TUMU')
  const [expanded, setExpanded] = useState<Set<string>>(new Set())

  const load = () => {
    apiClient
      .get<BalanceSheetResponse>('/api/accounting/reports/balance-sheet', { params: { asOfDate, detailLevel } })
      .then((res) => setBalanceSheet(res.data))
  }

  useEffect(load, [])

  const toggleExpanded = (code: string) =>
    setExpanded((prev) => {
      const next = new Set(prev)
      if (next.has(code)) next.delete(code)
      else next.add(code)
      return next
    })

  const renderRow = (row: BalanceSheetRow) => {
    const hasChildren = !!row.children && row.children.length > 0
    const isOpen = expanded.has(row.accountCode)
    return (
      // bkz. PROGRESS madde 115 QA bulgusu (FINDING-29) - `section.rows.map(renderRow)` map
      // çıktısının key'i fragment üzerinde olmalı (kısa `<>` key alamıyordu).
      <Fragment key={row.accountCode}>
        <tr>
          <td>
            {hasChildren ? (
              <button type="button" className="icon-btn" onClick={() => toggleExpanded(row.accountCode)} style={{ marginRight: '0.3rem' }}>
                {isOpen ? <ChevronDown size={13} /> : <ChevronRight size={13} />}
              </button>
            ) : (
              <span style={{ display: 'inline-block', width: '1.1rem' }} />
            )}
            {row.accountName} <span className="form-hint">({row.accountCode})</span>
            {row.synthetic && (
              <span className="status-badge status-draft" style={{ marginLeft: '0.35rem', fontSize: '0.7rem' }} title="Gerçek bir fişe karşılık gelmez, dinamik hesaplanmıştır.">
                Dinamik
              </span>
            )}
          </td>
          <td style={{ textAlign: 'right' }}>{money(row.amount)}</td>
        </tr>
        {hasChildren &&
          isOpen &&
          row.children!.map((child) => (
            <tr key={child.accountCode} style={{ color: 'var(--color-text-secondary)' }}>
              <td style={{ paddingLeft: '2.2rem' }}>
                {child.accountName} <span className="form-hint">({child.accountCode})</span>
              </td>
              <td style={{ textAlign: 'right' }}>{money(child.amount)}</td>
            </tr>
          ))}
      </Fragment>
    )
  }

  // bkz. PROGRESS madde 131 (test.md GAP-08) - Excel (CSV) / PDF (Yazdır) dışa aktarım.
  const exportCsv = () => {
    if (!balanceSheet) return
    const rows: (string | number | null | undefined)[][] = []
    const walk = (side: string, r: BalanceSheetRow, depth: number) => {
      rows.push([side, '  '.repeat(depth) + r.accountCode, r.accountName, r.amount])
      ;(r.children ?? []).forEach((c) => walk(side, c, depth + 1))
    }
    ;(balanceSheet.aktifSections ?? []).forEach((s) => {
      s.rows.forEach((r) => walk('AKTİF', r, 0))
      rows.push(['AKTİF', '', s.title + ' - Ara Toplam', s.subtotal])
    })
    rows.push(['AKTİF', '', 'AKTİF TOPLAM', balanceSheet.totalAktif])
    ;(balanceSheet.pasifSections ?? []).forEach((s) => {
      s.rows.forEach((r) => walk('PASİF', r, 0))
      rows.push(['PASİF', '', s.title + ' - Ara Toplam', s.subtotal])
    })
    rows.push(['PASİF', '', 'PASİF TOPLAM', balanceSheet.totalPasif])
    exportRowsAsCsv(`bilanco_${asOfDate}.csv`, ['Taraf', 'Hesap Kodu', 'Hesap Adı', 'Tutar'], rows)
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Bilanço']}
        title="Bilanço"
        badge={{ icon: Columns2, text: 'Muhasebe Raporları' }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={exportCsv} disabled={!balanceSheet} title="Excel (CSV)">
              <FileSpreadsheet size={14} /> Excel
            </button>
            <button type="button" className="btn btn-secondary" onClick={() => window.print()} title="PDF olarak kaydet / Yazdır">
              <Printer size={14} /> Yazdır / PDF
            </button>
          </div>
        }
      />

      <div className="card">
        <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap', marginBottom: '0.75rem', alignItems: 'flex-end' }}>
          <label>
            Tarih İtibarıyla
            <DateField value={asOfDate} onChange={(e) => setAsOfDate(e.target.value)} />
          </label>
          <label>
            Görünüm
            <select value={detailLevel} onChange={(e) => setDetailLevel(e.target.value as DetailLevel)}>
              <option value="TUMU">Tümü (Ana + Detay Hesaplar)</option>
              <option value="ANA_HESAP">Sadece Ana Hesaplar</option>
              <option value="ALT_HESAP">Sadece Detay Hesaplar</option>
              <option value="OZET">Özet (Sınıf)</option>
            </select>
          </label>
          <button type="button" className="btn btn-primary" onClick={load}>
            Getir
          </button>
        </div>

        {balanceSheet && !balanceSheet.balanced && (
          <p className="form-error">
            ⚠ Bilanço Denk Değil - Aktif Toplam ile Pasif Toplam eşit değil. Fark: {money(Math.abs(balanceSheet.difference))}
          </p>
        )}
        {balanceSheet && balanceSheet.balanced && <p className="saved-hint">✓ Bilanço Denk (Aktif = Pasif)</p>}
        {balanceSheet && balanceSheet.netResultSource === 'DYNAMIC_INJECTED' && (
          <p className="form-hint">
            ℹ Dönem Net Kâr/Zarar satırı, Özkaynaklar bölümünde henüz gerçek bir KAPANIŞ fişi bulunmadığı için Gelir Tablosu'ndan{' '}
            <strong>dinamik olarak hesaplanıp</strong> gösteriliyor (herhangi bir fiş oluşturulmadı). Gerçek bir KAPANIŞ fişi girildiğinde
            otomatik olarak onun bakiyesi esas alınır.
          </p>
        )}

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(360px, 1fr))', gap: '1rem' }}>
          <div>
            <h4>AKTİF</h4>
            {(balanceSheet?.aktifSections ?? []).map((section) => (
              <div key={section.classCode} style={{ marginBottom: '0.75rem' }}>
                <table className="items-table">
                  <thead>
                    <tr>
                      <th colSpan={2}>{section.title}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {section.rows.map(renderRow)}
                    {section.rows.length === 0 && (
                      <tr>
                        <td colSpan={2} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                          Kayıt yok
                        </td>
                      </tr>
                    )}
                  </tbody>
                  <tfoot>
                    <tr>
                      <td style={{ fontWeight: 700 }}>Ara Toplam</td>
                      <td style={{ textAlign: 'right', fontWeight: 700 }}>{money(section.subtotal)}</td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            ))}
            <p style={{ fontWeight: 700, textAlign: 'right' }}>AKTİF TOPLAM: {money(balanceSheet?.totalAktif)}</p>
          </div>

          <div>
            <h4>PASİF</h4>
            {(balanceSheet?.pasifSections ?? []).map((section) => (
              <div key={section.classCode} style={{ marginBottom: '0.75rem' }}>
                <table className="items-table">
                  <thead>
                    <tr>
                      <th colSpan={2}>{section.title}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {section.rows.map(renderRow)}
                    {section.rows.length === 0 && (
                      <tr>
                        <td colSpan={2} style={{ textAlign: 'center', color: 'var(--color-text-secondary)' }}>
                          Kayıt yok
                        </td>
                      </tr>
                    )}
                  </tbody>
                  <tfoot>
                    <tr>
                      <td style={{ fontWeight: 700 }}>Ara Toplam</td>
                      <td style={{ textAlign: 'right', fontWeight: 700 }}>{money(section.subtotal)}</td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            ))}
            <p style={{ fontWeight: 700, textAlign: 'right' }}>PASİF TOPLAM: {money(balanceSheet?.totalPasif)}</p>
          </div>
        </div>
      </div>
    </div>
  )
}
