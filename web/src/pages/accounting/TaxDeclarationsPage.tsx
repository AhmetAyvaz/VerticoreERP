import { useState } from 'react'
import { FileSpreadsheet } from 'lucide-react'
import { apiClient } from '../../api/client'
import { confirmDialog } from '../../components/ConfirmDialog'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney, exportRowsAsCsv } from '../../utils/reportExport'

type Tab = 'BABS' | 'KDV1' | 'MUHTASAR'

interface BaBsRow { partyName: string; taxNumber?: string; amount: number; documentCount: number }
interface BaBsResult { year: number; month: number; threshold: number; ba: BaBsRow[]; bs: BaBsRow[]; baTotal: number; bsTotal: number }
interface KdvResult {
  hesaplananByAccount: Record<string, number>
  indirilecekByAccount: Record<string, number>
  hesaplananTotal: number; indirilecekTotal: number; oncekiDevir: number
  tevkifat: number; otv: number; konaklama: number; oiv: number
  odenecekKdv: number; sonrakiDoneneDevir: number
}
interface MuhtasarResult { gelirDamgaStopaji: number; sorumluSifatiylaKdv: number; sgkKesinti: number; toplamStopaj: number }

/**
 * bkz. PROGRESS madde 135 ([TC-VERGI-142/143]) - Ba/Bs + KDV1 + Muhtasar (MUHSGK) beyanname
 * HAZIRLIK özetleri. Canlı mizan + fatura verisinden hesaplanır; resmi GİB XML/BEDS gönderimi
 * (Mali Mühür + şema doğrulama) Faz 2.
 */
export function TaxDeclarationsPage() {
  const { showNotification } = useNotification()
  const now = new Date()
  const [tab, setTab] = useState<Tab>('BABS')
  const [year, setYear] = useState(now.getFullYear())
  const [month, setMonth] = useState(now.getMonth() + 1)
  const [busy, setBusy] = useState(false)
  const [babs, setBabs] = useState<BaBsResult | null>(null)
  const [kdv, setKdv] = useState<KdvResult | null>(null)
  const [muh, setMuh] = useState<MuhtasarResult | null>(null)

  const run = async () => {
    setBusy(true)
    try {
      if (tab === 'BABS') setBabs((await apiClient.get<BaBsResult>('/api/accounting/tax-declarations/ba-bs', { params: { year, month } })).data)
      if (tab === 'KDV1') setKdv((await apiClient.get<KdvResult>('/api/accounting/tax-declarations/kdv1', { params: { year, month } })).data)
      if (tab === 'MUHTASAR') setMuh((await apiClient.get<MuhtasarResult>('/api/accounting/tax-declarations/muhtasar', { params: { year, month } })).data)
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Hesaplanamadı', message: e.response?.data?.message ?? 'Beyanname özeti alınamadı' })
    } finally {
      setBusy(false)
    }
  }

  const kv = (label: string, value: number, strong = false) => (
    <div style={{ display: 'flex', justifyContent: 'space-between', padding: '0.35rem 0', fontWeight: strong ? 700 : 400, borderTop: '1px solid var(--color-border)' }}>
      <span>{label}</span>
      <span>{formatMoney(value)} TL</span>
    </div>
  )

  const settleKdv = async () => {
    if (!await confirmDialog(`${month}/${year} dönemi için 391 Hesaplanan ve 191 İndirilecek KDV kapatılıp fark 360.02 (ödenecek) veya 190.01 (devreden) hesabına alınacak. Devam edilsin mi?`)) return
    try {
      const res = await apiClient.post<{ journalEntryNumber: string }>('/api/accounting/tax-declarations/kdv1/settle', null, { params: { year, month } })
      showNotification({ type: 'success', title: 'Mahsup yapıldı', message: `Yevmiye fişi: ${res.data.journalEntryNumber}` })
    } catch (err) {
      const message = (err as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'KDV mahsubu yapılamadı'
      showNotification({ type: 'error', title: 'Hata', message })
    }
  }

  return (
    <div>
      <PageHeader
        breadcrumb={['Muhasebe Yönetimi', 'Raporlar', 'Beyanname Hazırlık']}
        title="Beyanname Hazırlık (Ba/Bs · KDV1 · Muhtasar)"
        badge={{ icon: FileSpreadsheet, text: 'Hazırlık Özeti' }}
      />

      <div className="card">
        <div className="report-toolbar">
          <div className="tab-buttons" style={{ display: 'flex', gap: '0.25rem' }}>
            {(['BABS', 'KDV1', 'MUHTASAR'] as Tab[]).map((t) => (
              <button key={t} type="button" className={`btn ${tab === t ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setTab(t)}>
                {t === 'BABS' ? 'Form Ba / Bs' : t === 'KDV1' ? 'KDV Beyannamesi (1 No.lu)' : 'Muhtasar (MUHSGK)'}
              </button>
            ))}
          </div>
          <label>Yıl<input type="number" value={year} onChange={(e) => setYear(Number(e.target.value))} style={{ width: '5.5rem' }} /></label>
          <label>Ay<input type="number" min={1} max={12} value={month} onChange={(e) => setMonth(Number(e.target.value))} style={{ width: '4rem' }} /></label>
          <button type="button" className="btn btn-primary" onClick={run} disabled={busy}>{busy ? 'Hesaplanıyor…' : 'Hesapla'}</button>
        </div>

        {tab === 'BABS' && babs && (
          <>
            <p style={{ color: 'var(--color-text-muted)' }}>Eşik: {formatMoney(babs.threshold)} TL (KDV hariç, mükellef bazında aylık toplam).</p>
            <div style={{ display: 'flex', gap: '2rem', flexWrap: 'wrap' }}>
              {(['ba', 'bs'] as const).map((k) => (
                <div key={k} style={{ flex: '1 1 380px' }}>
                  <h4>
                    Form {k === 'ba' ? 'Ba (Alımlar)' : 'Bs (Satımlar)'} — Toplam {formatMoney(k === 'ba' ? babs.baTotal : babs.bsTotal)} TL
                    <button type="button" className="btn btn-secondary btn-sm" style={{ marginLeft: '0.5rem' }}
                      onClick={() => exportRowsAsCsv(`form_${k}_${year}_${month}.csv`, ['Mükellef', 'VKN/TCKN', 'Tutar', 'Belge Adedi'],
                        (k === 'ba' ? babs.ba : babs.bs).map((r) => [r.partyName, r.taxNumber ?? '', r.amount, r.documentCount]))}>Excel</button>
                  </h4>
                  <div className="report-table-scroll">
                    <table className="items-table">
                      <thead><tr><th>Mükellef</th><th>VKN/TCKN</th><th style={{ textAlign: 'right' }}>Tutar</th><th style={{ textAlign: 'right' }}>Belge</th></tr></thead>
                      <tbody>
                        {(k === 'ba' ? babs.ba : babs.bs).length === 0 && <tr><td colSpan={4} style={{ textAlign: 'center', color: 'var(--color-text-muted)' }}>Eşiği aşan mükellef yok.</td></tr>}
                        {(k === 'ba' ? babs.ba : babs.bs).map((r, i) => (
                          <tr key={i}><td>{r.partyName}</td><td>{r.taxNumber ?? '-'}</td><td style={{ textAlign: 'right' }}>{formatMoney(r.amount)}</td><td style={{ textAlign: 'right' }}>{r.documentCount}</td></tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              ))}
            </div>
          </>
        )}

        {tab === 'KDV1' && kdv && (
          <div style={{ maxWidth: '520px' }}>
            <h4>Hesaplanan KDV (391 alt hesap bazında)</h4>
            {Object.entries(kdv.hesaplananByAccount).map(([acc, v]) => kv(acc, v))}
            {kv('Toplam Hesaplanan KDV', kdv.hesaplananTotal, true)}
            <h4 style={{ marginTop: "1rem" }}>İndirilecek KDV (191 alt hesap bazında)</h4>
            {Object.entries(kdv.indirilecekByAccount).map(([acc, v]) => kv(acc, v))}
            {kv('Toplam İndirilecek KDV', kdv.indirilecekTotal, true)}
            <h4 style={{ marginTop: '1rem' }}>Sonuç</h4>
            {kv('Önceki Dönemden Devreden KDV (190)', kdv.oncekiDevir)}
            {kv('Sorumlu Sıfatıyla Ödenecek KDV (2 No.lu — 360.03)', kdv.tevkifat)}
            {kv('Ödenecek ÖTV (360.05)', kdv.otv)}
            {kv('Ödenecek Konaklama Vergisi (360.06)', kdv.konaklama)}
            {kv('Ödenecek ÖİV (360.07)', kdv.oiv)}
            {kv('ÖDENECEK KDV', kdv.odenecekKdv, true)}
            {kv('Sonraki Döneme Devreden KDV', kdv.sonrakiDoneneDevir, true)}
            <button type="button" className="btn btn-secondary" style={{ marginTop: '0.75rem' }} onClick={settleKdv}>
              Ay Sonu KDV Mahsubunu Yap (391/191 kapat)
            </button>
          </div>
        )}

        {tab === 'MUHTASAR' && muh && (
          <div style={{ maxWidth: '520px' }}>
            {kv('Gelir + Damga Vergisi Stopajı (360.01)', muh.gelirDamgaStopaji)}
            {kv('Sorumlu Sıfatıyla KDV (360.03)', muh.sorumluSifatiylaKdv)}
            {kv('TOPLAM STOPAJ (Muhtasar)', muh.toplamStopaj, true)}
            {kv('SGK Prim + Kesinti (361 — APHB)', muh.sgkKesinti, true)}
            <p style={{ color: 'var(--color-text-muted)', marginTop: '0.5rem' }}>
              Not: Gelir vs. damga vergisi ayrımı ve kira/serbest meslek stopajı türleri, bordro/kira
              fişi kaynak kırılımı genişletildikçe ayrıştırılacaktır (Faz 2 — GİB BEDS XML).
            </p>
          </div>
        )}
      </div>
    </div>
  )
}
