import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PayrollPayslip } from '../../api/types'
import { ArrowLeft, Printer, Receipt } from 'lucide-react'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { formatMoney } from '../../utils/reportExport'

const MONTH_LABELS = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık']

/**
 * bkz. PROGRESS madde 237 FAZ 4 - kullanıcının 2026-09-17 mesajında kapsama eklediği 4. sayfa
 * ("4. sayfayı yani kişi bazlı bordro fişinide kapsama dahil et"): tek bir bordro satırının
 * (bir çalışanın bir dönemdeki bordrosu) yazdırılabilir/görüntülenebilir resmi fiş görünümü.
 * Dönem Detayı'ndaki satır-detay modalından ("Bordro Fişini Görüntüle" butonu) ulaşılır - Personel
 * Formu'nun `:id/edit` deseniyle AYNI, sidebar'a/AppLayout.tsx IMPLEMENTED_ROUTES'a EKLENMEZ
 * (yalnızca modaldan navigasyonla ulaşılıyor). Hesaplama kırılımı TEKRAR YAZILMAZ - salt
 * `PayrollLineDto`'nun zaten hesaplanmış alanları görüntülenir (bkz. PayrollService#recalculateLine).
 */
export function PayrollPayslipPage() {
  const { lineId } = useParams<{ lineId: string }>()
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [payslip, setPayslip] = useState<PayrollPayslip | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    apiClient.get<PayrollPayslip>(`/api/hr/payroll/lines/${lineId}/payslip`)
      .then((res) => setPayslip(res.data))
      .catch(() => {
        showNotification({ type: 'error', title: 'Bulunamadı', message: 'Bordro fişi bulunamadı.' })
        navigate('/hr/operations/payroll')
      })
      .finally(() => setLoading(false))
  }, [lineId]) // eslint-disable-line react-hooks/exhaustive-deps

  if (loading) return <div>Yükleniyor…</div>
  if (!payslip) return null

  const l = payslip.line
  const incomeTaxNet = Math.max(0, (l.incomeTax ?? 0) - (l.minwageIncomeTaxExemption ?? 0))
  const stampTaxNet = Math.max(0, (l.stampTax ?? 0) - (l.minwageStampTaxExemption ?? 0))
  const earningItems = (l.items ?? []).filter((it) => it.itemType === 'EARNING')
  const deductionItems = (l.items ?? []).filter((it) => it.itemType === 'DEDUCTION')
  const totalDeductions = (l.sgkEmployee ?? 0) + (l.unemploymentEmployee ?? 0) + incomeTaxNet + stampTaxNet
    + (l.besDeduction ?? 0) + (l.garnishmentDeduction ?? 0) + (l.privateInsuranceDeduction ?? 0)
    + (l.advanceDeduction ?? 0)
    + deductionItems.reduce((sum, it) => sum + it.amount, 0)

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Aylık Bordro & Maaş Tahakkuk Listesi', 'Bordro Fişi']}
        title={`Bordro Fişi - ${payslip.employeeFullName ?? ''}`}
        badge={{ icon: Receipt, text: `${payslip.periodYear} - ${MONTH_LABELS[payslip.periodMonth - 1]}` }}
        actions={
          <div className="no-print" style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => navigate(-1)}>
              <ArrowLeft size={14} /> Geri Dön
            </button>
            <button type="button" className="btn btn-primary" onClick={() => window.print()}>
              <Printer size={14} /> Yazdır
            </button>
          </div>
        }
      />

      <div className="card" style={{ maxWidth: '900px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', borderBottom: '1px solid var(--glass-border)', paddingBottom: 'var(--space-3)', marginBottom: 'var(--space-3)' }}>
          <div>
            <strong style={{ fontSize: '1.1rem' }}>{payslip.companyName ?? '-'}</strong>
            <div className="form-hint">{payslip.companyAddress ?? '-'}</div>
            <div className="form-hint">
              Vergi Dairesi: {payslip.companyTaxOffice ?? '-'} · VKN: {payslip.companyTaxNumber ?? '-'}
            </div>
          </div>
          <div style={{ textAlign: 'right' }}>
            <strong style={{ fontSize: '1.1rem' }}>ÜCRET BORDROSU</strong>
            <div className="form-hint">{payslip.periodYear} - {MONTH_LABELS[payslip.periodMonth - 1]}</div>
          </div>
        </div>

        <h4 style={{ marginTop: 0 }}>Personel Bilgileri</h4>
        <div className="form-grid-3" style={{ marginBottom: 'var(--space-3)' }}>
          <div><strong>Ad Soyad:</strong> {payslip.employeeFullName ?? '-'}</div>
          <div><strong>TCKN:</strong> {payslip.employeeTckn ?? '-'}</div>
          <div><strong>Personel No:</strong> {payslip.employeePersonnelNo ?? '-'}</div>
          <div><strong>Departman:</strong> {payslip.employeeDepartment ?? '-'}</div>
          <div><strong>Unvan:</strong> {payslip.employeeJobTitle ?? '-'}</div>
          <div><strong>İşe Giriş Tarihi:</strong> {payslip.employeeHireDate ? new Date(payslip.employeeHireDate).toLocaleDateString('tr-TR') : '-'}</div>
          <div><strong>SGK Sicil No:</strong> {payslip.employeeSgkRegistrationNo ?? '-'}</div>
          <div><strong>Çalışılan Gün:</strong> {l.workedDays ?? '-'}</div>
          <div><strong>Eksik Gün:</strong> {l.missingDays ?? 0}</div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 'var(--space-4)' }}>
          <div>
            <h4 style={{ marginTop: 0 }}>Kazançlar</h4>
            <table style={{ marginTop: 0 }}>
              <tbody>
                <tr><td>Brüt Ücret</td><td style={{ textAlign: 'right' }}>{formatMoney(l.grossSalary ?? 0)}</td></tr>
                {(l.overtimeAmount ?? 0) > 0 && (
                  <tr><td>Fazla Mesai (dahil)</td><td style={{ textAlign: 'right' }}>{formatMoney(l.overtimeAmount ?? 0)}</td></tr>
                )}
                {(l.overtimeBonus ?? 0) > 0 && (
                  <tr><td>Prim / İkramiye (dahil)</td><td style={{ textAlign: 'right' }}>{formatMoney(l.overtimeBonus ?? 0)}</td></tr>
                )}
                {(l.mealAllowance ?? 0) > 0 && (
                  <tr><td>Yemek Yardımı (dahil)</td><td style={{ textAlign: 'right' }}>{formatMoney(l.mealAllowance ?? 0)}</td></tr>
                )}
                {(l.transportAllowance ?? 0) > 0 && (
                  <tr><td>Yol Yardımı (dahil)</td><td style={{ textAlign: 'right' }}>{formatMoney(l.transportAllowance ?? 0)}</td></tr>
                )}
                {earningItems.map((it) => (
                  <tr key={it.id}><td>{it.itemDefinitionName} (dahil)</td><td style={{ textAlign: 'right' }}>{formatMoney(it.amount)}</td></tr>
                ))}
                <tr style={{ fontWeight: 700, borderTop: '2px solid var(--glass-border)' }}>
                  <td>Toplam Brüt</td><td style={{ textAlign: 'right' }}>{formatMoney(l.grossSalary ?? 0)}</td>
                </tr>
                {(l.missingDays ?? 0) > 0 && (
                  // test.md IK-02 - eksik gün ücrete (ve SGK/vergi matrahına) çalışılan gün oranında yansır;
                  // ayrı bir kesinti DEĞİLDİR (eskiden hem matrah tam ay alınıp hem net'ten ayrıca düşülüyordu).
                  <tr className="form-hint">
                    <td>
                      Çalışılan Gün: {l.workedDays ?? 30} / 30 (eksik gün: {l.missingDays}) - ücrete etkisi
                    </td>
                    <td style={{ textAlign: 'right' }}>-{formatMoney(l.missingDayDeduction ?? 0)}</td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <div>
            <h4 style={{ marginTop: 0 }}>Kesintiler</h4>
            <table style={{ marginTop: 0 }}>
              <tbody>
                <tr><td>SGK İşçi Primi</td><td style={{ textAlign: 'right' }}>{formatMoney(l.sgkEmployee ?? 0)}</td></tr>
                <tr><td>İşsizlik Sigortası (İşçi)</td><td style={{ textAlign: 'right' }}>{formatMoney(l.unemploymentEmployee ?? 0)}</td></tr>
                <tr><td>Gelir Vergisi</td><td style={{ textAlign: 'right' }}>{formatMoney(incomeTaxNet)}</td></tr>
                <tr><td>Damga Vergisi</td><td style={{ textAlign: 'right' }}>{formatMoney(stampTaxNet)}</td></tr>
                {(l.besDeduction ?? 0) > 0 && <tr><td>BES Kesintisi</td><td style={{ textAlign: 'right' }}>{formatMoney(l.besDeduction ?? 0)}</td></tr>}
                {(l.garnishmentDeduction ?? 0) > 0 && <tr><td>İcra Kesintisi</td><td style={{ textAlign: 'right' }}>{formatMoney(l.garnishmentDeduction ?? 0)}</td></tr>}
                {(l.privateInsuranceDeduction ?? 0) > 0 && <tr><td>Özel Sigorta Kesintisi</td><td style={{ textAlign: 'right' }}>{formatMoney(l.privateInsuranceDeduction ?? 0)}</td></tr>}
                {(l.advanceDeduction ?? 0) > 0 && <tr><td>Avans Kesintisi</td><td style={{ textAlign: 'right' }}>{formatMoney(l.advanceDeduction ?? 0)}</td></tr>}
                {deductionItems.map((it) => (
                  <tr key={it.id}><td>{it.itemDefinitionName}</td><td style={{ textAlign: 'right' }}>{formatMoney(it.amount)}</td></tr>
                ))}
                <tr style={{ fontWeight: 700, borderTop: '2px solid var(--glass-border)' }}>
                  <td>Toplam Kesinti</td><td style={{ textAlign: 'right' }}>{formatMoney(totalDeductions)}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>

        {((l.minwageIncomeTaxExemption ?? 0) + (l.minwageStampTaxExemption ?? 0) > 0 || (l.sgkIncentiveAmount ?? 0) > 0 || (l.disabilityDeduction ?? 0) > 0) && (
          <p className="form-hint">
            {(l.minwageIncomeTaxExemption ?? 0) + (l.minwageStampTaxExemption ?? 0) > 0 && (
              <>Asgari Ücret Gelir/Damga Vergisi İstisnası: {formatMoney((l.minwageIncomeTaxExemption ?? 0) + (l.minwageStampTaxExemption ?? 0))} · </>
            )}
            {(l.disabilityDeduction ?? 0) > 0 && <>Engellilik İndirimi: {formatMoney(l.disabilityDeduction ?? 0)} · </>}
            {(l.sgkIncentiveAmount ?? 0) > 0 && <>SGK Teşvik Tutarı (işveren maliyetinden düşüldü): {formatMoney(l.sgkIncentiveAmount ?? 0)}</>}
          </p>
        )}

        <div style={{ borderTop: '2px solid var(--glass-border)', marginTop: 'var(--space-3)', paddingTop: 'var(--space-3)', display: 'flex', justifyContent: 'space-between' }}>
          <strong style={{ fontSize: '1.1rem' }}>ÖDENECEK NET ÜCRET</strong>
          <strong style={{ fontSize: '1.1rem' }}>{formatMoney(l.netPayable)} TRY</strong>
        </div>
        <div className="form-hint" style={{ textAlign: 'right' }}>İşveren Maliyeti: {formatMoney(l.employerCost)} TRY</div>
      </div>
    </div>
  )
}
