import { confirmDialog } from '../../components/ConfirmDialog'
import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import type { PayrollAttendanceDay, PayrollItemDefinition, PayrollLine, PayrollPeriod } from '../../api/types'
import { ArrowLeft, Building, CalendarClock, CheckCircle2, FileSpreadsheet, FileText, Plus, Printer, Receipt, RefreshCw, Trash2, TrendingUp, Wallet, Zap } from 'lucide-react'
import { DataTable, type ColumnDef } from '../../components/DataTable'
import { Modal } from '../../components/Modal'
import { PageHeader } from '../../components/PageHeader'
import { useNotification } from '../../layout/NotificationContext'
import { exportRowsAsCsv, formatMoney } from '../../utils/reportExport'

const MONTH_LABELS = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık']

/**
 * bkz. PayrollPage.tsx sınıf yorumu - eski tek sayfanın GERÇEK içeriği (KPI özeti + satır
 * tablosu + tahakkuk/export aksiyonları) artık burada, TEK bir dönem odaklı. En büyük UI
 * değişikliği: eskiden HER hücre kendi başına `PUT` atan canlı-düzenlenebilir bir tablo vardı
 * (yanlışlıkla tek bir tuş vuruşuyla bordro rakamı değişebiliyordu); artık satırlar salt-okunur,
 * kalem ikonuna tıklayınca açılan bir modalda TÜM kırılım (gizli kalan yemek/yol/SGK-teşvik
 * tutarları dahil) görünür ve değişiklikler tek bir "Kaydet" ile açıkça onaylanır.
 */
export function PayrollPeriodDetailPage() {
  const { periodId } = useParams<{ periodId: string }>()
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [period, setPeriod] = useState<PayrollPeriod | null>(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [editingLine, setEditingLine] = useState<PayrollLine | null>(null)
  // bkz. İK Modülü Komple Ele Alış Faz 2 - hangi personelin bu dönem için puantaj kaydı
  // GİRİLMİŞ olduğu (PayrollAttendancePage.tsx'in KENDİ "tümünü çek, client-side filtrele"
  // deseniyle AYNI - ayrı bir backend uç noktası GEREKMEDİ).
  const [attendedEmployeeIds, setAttendedEmployeeIds] = useState<Set<number>>(new Set())
  // bkz. PROGRESS madde 237 FAZ 3 - satır-detay modalındaki "Kalem Ekle" dropdown'ını besler.
  const [itemDefinitions, setItemDefinitions] = useState<PayrollItemDefinition[]>([])
  useEffect(() => {
    apiClient.get<PayrollItemDefinition[]>('/api/hr/payroll/item-definitions/active').then((res) => setItemDefinitions(res.data)).catch(() => {})
  }, [])

  const load = () => {
    setLoading(true)
    apiClient.get<PayrollPeriod>(`/api/hr/payroll/periods/${periodId}`)
      .then((res) => setPeriod(res.data))
      .catch(() => {
        showNotification({ type: 'error', title: 'Bulunamadı', message: 'Bordro dönemi bulunamadı.' })
        navigate('/hr/operations/payroll')
      })
      .finally(() => setLoading(false))
  }

  useEffect(load, [periodId]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!periodId) return
    apiClient.get<PayrollAttendanceDay[]>('/api/hr/payroll/attendance', { params: { periodId } })
      .then((res) => setAttendedEmployeeIds(new Set(res.data.map((d) => d.employeeId).filter((id): id is number => id != null))))
      .catch(() => {})
  }, [periodId])

  const locked = period?.status === 'POSTED_TO_FINANCE'
  const lines = period?.lines ?? []

  const refresh = () => {
    if (!period) return
    setRefreshing(true)
    apiClient
      .post<PayrollPeriod>('/api/hr/payroll/periods/generate', null, { params: { year: period.periodYear, month: period.periodMonth } })
      .then((res) => {
        setPeriod(res.data)
        showNotification({ type: 'success', title: 'Yenilendi', message: 'Dönem satırları yeniden hesaplandı.' })
      })
      .catch((err) => {
        const e = err as { response?: { data?: { message?: string } } }
        showNotification({ type: 'error', title: 'Yenilenemedi', message: e.response?.data?.message ?? 'Dönem yenilenemedi' })
      })
      .finally(() => setRefreshing(false))
  }

  const postToFinance = async () => {
    if (!period?.id) return
    if (!await confirmDialog(`${period.periodYear}-${String(period.periodMonth).padStart(2, '0')} dönemi Finansa tahakkuk ettirilsin mi? Bu işlem GERİ ALINAMAZ.`)) return
    try {
      const res = await apiClient.post<PayrollPeriod>(`/api/hr/payroll/periods/${period.id}/post-to-finance`)
      setPeriod(res.data)
      showNotification({ type: 'success', title: 'Tahakkuk Ettirildi', message: 'Dönem finansa tahakkuk ettirildi ve kilitlendi.' })
    } catch (err) {
      const e = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Tahakkuk Ettirilemedi', message: e.response?.data?.message ?? 'İşlem başarısız' })
    }
  }

  const exportBankEft = () =>
    exportRowsAsCsv(
      `banka_eft_listesi_${period?.periodYear}_${String(period?.periodMonth).padStart(2, '0')}.csv`,
      ['Ad Soyad', 'IBAN', 'Net Ödeme Tutarı'],
      lines.map((l) => [l.employeeName ?? '', l.iban ?? '', l.netPayable]),
    )

  // bkz. PROGRESS madde 237 FAZ 5 - MUHSGK XML Export (dürüstçe belgelenmiş kapsam sınırı için
  // bkz. MuhsgkXmlGenerator.java sınıf yorumu - GİB resmi şemasına karşı doğrulanmamıştır).
  const exportMuhsgkXml = async () => {
    if (!period?.id) return
    const res = await apiClient.get(`/api/hr/payroll/periods/${period.id}/muhsgk-xml`, { responseType: 'blob' })
    const url = window.URL.createObjectURL(new Blob([res.data]))
    const a = document.createElement('a')
    a.href = url
    a.download = `MUHSGK_${period.periodYear}_${String(period.periodMonth).padStart(2, '0')}.xml`
    document.body.appendChild(a)
    a.click()
    a.remove()
    window.URL.revokeObjectURL(url)
  }

  const exportCsv = () =>
    exportRowsAsCsv(
      `bordro_${period?.periodYear}_${String(period?.periodMonth).padStart(2, '0')}.csv`,
      [
        'Personel', 'Departman', 'Brut', 'FM %50 Saat', 'FM %100 Saat', 'FM Tutarı', 'Prim/Ikramiye',
        'Yemek Yardımı', 'Yol Yardımı', 'SGK İşçi', 'İşsizlik İşçi', 'GV Matrahı', 'Kümülatif GV Matrahı',
        'Gelir V.', 'Asg. Ücret GV Ist.', 'Damga V.', 'Asg. Ücret DV Ist.', 'Engellilik Ind.', 'BES',
        'SGK Teşvik Tutarı', 'Icra', 'Avans', 'Eksik Gün', 'Toplam SGK (işçi+işveren)', 'Ödenecek Net', 'İşveren Maliyeti',
      ],
      lines.map((l) => [
        l.employeeName ?? '', l.department ?? '', l.grossSalary ?? 0, l.overtime50Hours ?? 0, l.overtime100Hours ?? 0,
        l.overtimeAmount ?? 0, l.overtimeBonus, l.mealAllowance ?? 0, l.transportAllowance ?? 0, l.sgkEmployee ?? 0,
        l.unemploymentEmployee ?? 0, l.incomeTaxBase ?? 0, l.incomeTaxBaseCumulative ?? 0, l.incomeTax ?? 0,
        l.minwageIncomeTaxExemption ?? 0, l.stampTax ?? 0, l.minwageStampTaxExemption ?? 0, l.disabilityDeduction ?? 0,
        l.besDeduction ?? 0, l.sgkIncentiveAmount ?? 0, l.garnishmentDeduction ?? 0, l.advanceDeduction,
        l.missingDayDeduction, l.sgkEmployer, l.netPayable, l.employerCost,
      ]),
    )

  const kpi = {
    totalEmployerCost: lines.reduce((sum, l) => sum + l.employerCost, 0),
    totalNetPayable: lines.reduce((sum, l) => sum + l.netPayable, 0),
    totalOvertimePrim: lines.reduce((sum, l) => sum + l.overtimeBonus, 0),
  }

  const columns: ColumnDef<PayrollLine>[] = [
    { key: 'employeeName', header: 'Personel', accessor: (l) => l.employeeName ?? '-', filterType: 'text' },
    { key: 'department', header: 'Departman', accessor: (l) => l.department ?? '-', filterType: 'enum', enumOptions: Array.from(new Set(lines.map((l) => l.department).filter(Boolean))) as string[], width: '160px' },
    {
      key: 'attendance', header: 'Puantaj', width: '150px',
      accessor: (l) => (attendedEmployeeIds.has(l.employeeId) ? 'Girildi' : 'Girilmedi'),
      filterType: 'enum', enumOptions: ['Girildi', 'Girilmedi'],
      render: (l) => {
        const entered = attendedEmployeeIds.has(l.employeeId)
        return <span className={`status-badge ${entered ? 'status-approved' : 'status-pending'}`}>{entered ? 'Girildi' : 'Girilmedi'}</span>
      },
    },
    {
      key: 'grossSalary', header: 'Brüt', accessor: (l) => l.grossSalary ?? 0, filterType: 'numberRange', width: '130px',
      render: (l) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(l.grossSalary ?? 0)}</span>,
    },
    {
      key: 'netPayable', header: 'Ödenecek Net', accessor: (l) => l.netPayable, filterType: 'numberRange', width: '140px',
      render: (l) => <span style={{ display: 'block', textAlign: 'right' }}><strong>{formatMoney(l.netPayable)}</strong></span>,
    },
    {
      key: 'employerCost', header: 'İşveren Maliyeti', accessor: (l) => l.employerCost, filterType: 'numberRange', width: '150px',
      render: (l) => <span style={{ display: 'block', textAlign: 'right' }}>{formatMoney(l.employerCost)}</span>,
    },
  ]

  if (loading) return <div>Yükleniyor…</div>
  if (!period) return null

  return (
    <div>
      <PageHeader
        breadcrumb={['İnsan Kaynakları', 'İşlemler', 'Aylık Bordro & Maaş Tahakkuk Listesi', `${period.periodYear} - ${MONTH_LABELS[period.periodMonth - 1]}`]}
        title={`${period.periodYear} - ${MONTH_LABELS[period.periodMonth - 1]} Bordro Dönemi`}
        badge={{
          icon: CheckCircle2,
          text: period.status === 'POSTED_TO_FINANCE' ? 'Tahakkuk Etti' : 'Bekliyor',
        }}
        actions={
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => navigate('/hr/operations/payroll')}>
              <ArrowLeft size={14} /> Listeye Dön
            </button>
            <button type="button" className="btn btn-secondary" onClick={refresh} disabled={locked || refreshing}>
              <RefreshCw size={14} /> {refreshing ? 'Yenileniyor…' : 'Yenile'}
            </button>
            <button type="button" className="btn btn-primary" onClick={postToFinance} disabled={locked}>
              <Zap size={14} /> Finansa Tahakkuk Ettir
            </button>
          </div>
        }
      />

      <div className="kpi-grid">
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-purple"><Building size={13} /></span>
            Toplam İşveren Maliyeti
          </div>
          <div className="kpi-card-value">{formatMoney(kpi.totalEmployerCost)} TRY</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-green"><Wallet size={13} /></span>
            Ödenecek Toplam Net Maaş
          </div>
          <div className="kpi-card-value">{formatMoney(kpi.totalNetPayable)} TRY</div>
        </div>
        <div className="kpi-card">
          <div className="kpi-card-label">
            <span className="kpi-card-icon kpi-card-icon-blue"><TrendingUp size={13} /></span>
            Toplam Mesai / Prim Ödemesi
          </div>
          <div className="kpi-card-value">{formatMoney(kpi.totalOvertimePrim)} TRY</div>
        </div>
        <div className={`kpi-card ${locked ? '' : 'kpi-card-warning'}`}>
          <div className="kpi-card-label">
            <span className={`kpi-card-icon ${locked ? 'kpi-card-icon-green' : 'kpi-card-icon-yellow'}`}><CheckCircle2 size={13} /></span>
            Ödeme / Tahakkuk Durumu
          </div>
          <div className="kpi-card-value" style={{ fontSize: '1rem' }}>{locked ? 'TAHAKKUK ETTİ' : 'BEKLİYOR'}</div>
        </div>
      </div>

      <div className="report-toolbar-actions no-print" style={{ marginBottom: 'var(--space-3)' }}>
        <button type="button" className="btn btn-secondary" onClick={exportCsv} title="Excel (CSV)">
          <FileSpreadsheet size={14} /> Excel
        </button>
        <button type="button" className="btn btn-secondary" onClick={exportBankEft}>
          <FileSpreadsheet size={14} /> Banka EFT Listesi Al
        </button>
        <button type="button" className="btn btn-secondary" onClick={exportMuhsgkXml} title="Resmi GİB şemasına karşı doğrulanmamıştır - kaynak veri amaçlıdır">
          <FileText size={14} /> MUHSGK XML İndir
        </button>
        <button type="button" className="btn btn-secondary" onClick={() => window.print()}>
          <Printer size={14} /> PDF / Yazdır
        </button>
      </div>

      <p className="form-hint" style={{ marginTop: 0 }}>
        Yasal brütten hesap: SGK İşçi %14 + İşsizlik %1, kümülatif artan-oranlı gelir vergisi, damga vergisi %0,759,
        asgari ücret gelir/damga vergisi istisnası, engellilik indirimi ve BES otomatik katılım kesintisi dahildir.
        Fazla mesai saatleri Puantaj ekranından da beslenebilir. Bir satırı düzenlemek için kalem ikonuna tıklayın.
      </p>

      <DataTable
        rows={lines}
        columns={columns}
        getRowId={(l) => l.id!}
        onEdit={(l) => setEditingLine(l)}
        searchPlaceholder="Personel ara..."
        storageKey="table_payroll_lines_v1"
        emptyMessage="Bu dönemde aktif personel bulunamadı."
      />

      {editingLine && (
        <PayrollLineDetailModal
          line={editingLine}
          locked={locked}
          attendanceEntered={attendedEmployeeIds.has(editingLine.employeeId)}
          periodId={period.id!}
          itemDefinitions={itemDefinitions}
          onClose={() => setEditingLine(null)}
          onSaved={(updated) => {
            setPeriod((prev) => (prev ? { ...prev, lines: prev.lines?.map((l) => (l.id === updated.id ? updated : l)) } : prev))
            setEditingLine(null)
          }}
          onItemsChanged={(updated) => {
            setPeriod((prev) => (prev ? { ...prev, lines: prev.lines?.map((l) => (l.id === updated.id ? updated : l)) } : prev))
            setEditingLine(updated)
          }}
        />
      )}
    </div>
  )
}

function PayrollLineDetailModal({
  line,
  locked,
  attendanceEntered,
  periodId,
  itemDefinitions,
  onClose,
  onSaved,
  onItemsChanged,
}: {
  line: PayrollLine
  locked: boolean
  attendanceEntered: boolean
  periodId: number
  itemDefinitions: PayrollItemDefinition[]
  onClose: () => void
  onSaved: (updated: PayrollLine) => void
  onItemsChanged: (updated: PayrollLine) => void
}) {
  const navigate = useNavigate()
  const { showNotification } = useNotification()
  const [overtime50Hours, setOvertime50Hours] = useState(line.overtime50Hours ?? 0)
  const [overtime100Hours, setOvertime100Hours] = useState(line.overtime100Hours ?? 0)
  const [overtimeBonus, setOvertimeBonus] = useState(line.overtimeBonus)
  const [garnishmentDeduction, setGarnishmentDeduction] = useState(line.garnishmentDeduction ?? 0)
  const [advanceDeduction, setAdvanceDeduction] = useState(line.advanceDeduction)
  const [saving, setSaving] = useState(false)

  // bkz. PROGRESS madde 237 FAZ 3 - "Kalem Ekle": eklenen/silinen kalem satırı anında yansıtmak
  // için tam bir "Kaydet" akışı GEREKMEZ - onSaved (modalı kapatan) yerine bu satırın kendi
  // içindeki `line` prop'unu güncelleyen ayrı bir yol kullanılır (bkz. PayrollPeriodDetailPage
  // içindeki onItemsChanged).
  const [newItemDefId, setNewItemDefId] = useState<number | ''>('')
  const [newItemAmount, setNewItemAmount] = useState<number>(0)
  const [addingItem, setAddingItem] = useState(false)

  const addItem = async () => {
    if (!newItemDefId || newItemAmount <= 0) {
      showNotification({ type: 'error', title: 'Doğrulama Hatası', message: 'Kalem ve tutar (sıfırdan büyük) zorunludur' })
      return
    }
    setAddingItem(true)
    try {
      const res = await apiClient.post<PayrollLine>(`/api/hr/payroll/lines/${line.id}/items`, {
        itemDefinitionId: newItemDefId, amount: newItemAmount,
      })
      onItemsChanged(res.data)
      setNewItemDefId('')
      setNewItemAmount(0)
      showNotification({ type: 'success', title: 'Eklendi', message: 'Kalem bordro satırına eklendi.' })
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Eklenemedi', message: e2.response?.data?.message ?? 'Kalem eklenemedi' })
    } finally {
      setAddingItem(false)
    }
  }

  const removeItem = async (itemId: number) => {
    try {
      const res = await apiClient.delete<PayrollLine>(`/api/hr/payroll/line-items/${itemId}`)
      onItemsChanged(res.data)
      showNotification({ type: 'success', title: 'Kaldırıldı', message: 'Kalem bordro satırından kaldırıldı.' })
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaldırılamadı', message: e2.response?.data?.message ?? 'Kalem kaldırılamadı' })
    }
  }

  const incomeTaxNet = Math.max(0, (line.incomeTax ?? 0) - (line.minwageIncomeTaxExemption ?? 0))
  const stampTaxNet = Math.max(0, (line.stampTax ?? 0) - (line.minwageStampTaxExemption ?? 0))
  const minwageExemptionTotal = (line.minwageIncomeTaxExemption ?? 0) + (line.minwageStampTaxExemption ?? 0)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaving(true)
    try {
      const res = await apiClient.put<PayrollLine>(`/api/hr/payroll/lines/${line.id}`, {
        overtime50Hours, overtime100Hours, overtimeBonus, garnishmentDeduction, advanceDeduction,
      })
      showNotification({ type: 'success', title: 'Kaydedildi', message: `${line.employeeName} bordro satırı güncellendi.` })
      onSaved(res.data)
    } catch (err) {
      const e2 = err as { response?: { data?: { message?: string } } }
      showNotification({ type: 'error', title: 'Kaydedilemedi', message: e2.response?.data?.message ?? 'Bordro satırı güncellenemedi' })
    } finally {
      setSaving(false)
    }
  }

  return (
    <Modal title={`Bordro Satırı - ${line.employeeName}`} onClose={onClose} wide>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: 'var(--space-3)' }}>
        <span className={`status-badge ${attendanceEntered ? 'status-approved' : 'status-pending'}`}>
          Puantaj: {attendanceEntered ? 'Girildi' : 'Girilmedi'}
        </span>
        <div style={{ display: 'flex', gap: '0.5rem' }}>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => navigate(`/hr/operations/payroll/lines/${line.id}/payslip`)}
          >
            <Receipt size={14} /> Bordro Fişini Görüntüle
          </button>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => navigate(`/hr/operations/attendance?periodId=${periodId}&employeeId=${line.employeeId}`)}
          >
            <CalendarClock size={14} /> Puantajı Gör / Düzenle
          </button>
        </div>
      </div>

      <h4 style={{ marginTop: 0 }}>Kalemler (Dinamik Kazanç/Kesinti)</h4>
      {(line.items?.length ?? 0) > 0 && (
        <table style={{ marginTop: 0, marginBottom: 'var(--space-2)' }}>
          <thead>
            <tr>
              <th>Kalem</th>
              <th style={{ textAlign: 'right' }}>Tutar</th>
              <th style={{ textAlign: 'right' }}>Vergiye Tabi</th>
              <th style={{ textAlign: 'right' }}>İstisna</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {line.items!.map((it) => (
              <tr key={it.id}>
                <td>{it.itemDefinitionName ?? `#${it.itemDefinitionId}`} <span className="form-hint">({it.itemType === 'DEDUCTION' ? 'Kesinti' : 'Kazanç'})</span></td>
                <td style={{ textAlign: 'right' }}>{formatMoney(it.amount)}</td>
                <td style={{ textAlign: 'right' }}>{formatMoney(it.taxableAmount ?? 0)}</td>
                <td style={{ textAlign: 'right' }}>{formatMoney(it.exemptAmount ?? 0)}</td>
                <td style={{ textAlign: 'right' }}>
                  {!locked && (
                    <button type="button" className="icon-btn icon-btn-danger" title="Kaldır" onClick={() => removeItem(it.id!)}>
                      <Trash2 size={14} />
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {!locked && (
        <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'flex-end', marginBottom: 'var(--space-3)' }}>
          <label style={{ flex: 2 }}>
            Kalem
            <select value={newItemDefId} onChange={(e) => setNewItemDefId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Seçin...</option>
              {itemDefinitions.map((d) => (
                <option key={d.id} value={d.id}>{d.name} ({d.itemType === 'DEDUCTION' ? 'Kesinti' : 'Kazanç'})</option>
              ))}
            </select>
          </label>
          <label style={{ flex: 1 }}>
            Tutar
            <input type="number" step="0.01" value={newItemAmount || ''} onChange={(e) => setNewItemAmount(Number(e.target.value))} />
          </label>
          <button type="button" className="btn btn-secondary" disabled={addingItem} onClick={addItem}>
            <Plus size={14} /> Ekle
          </button>
        </div>
      )}
      {itemDefinitions.length === 0 && (
        <p className="form-hint" style={{ marginTop: 0 }}>
          Henüz tanımlı bir bordro kalemi yok - İK &gt; Kurulum &gt; Bordro Kalem Tanımları'ndan yeni bir tip ekleyebilirsiniz.
        </p>
      )}

      <form onSubmit={onSubmit}>
        <h4 style={{ marginTop: 0 }}>Girdiler {locked && '(Kilitli - Tahakkuk Etmiş Dönem)'}</h4>
        <div className="form-grid-3">
          <label>
            FM %50 (saat)
            <input type="number" step="0.5" disabled={locked} value={overtime50Hours} onChange={(e) => setOvertime50Hours(Number(e.target.value))} />
          </label>
          <label>
            FM %100 (saat)
            <input type="number" step="0.5" disabled={locked} value={overtime100Hours} onChange={(e) => setOvertime100Hours(Number(e.target.value))} />
          </label>
          <label>
            Prim / İkramiye
            <input type="number" step="0.01" disabled={locked} value={overtimeBonus} onChange={(e) => setOvertimeBonus(Number(e.target.value))} />
          </label>
          <label>
            İcra Kesintisi
            <input type="number" step="0.01" disabled={locked} value={garnishmentDeduction} onChange={(e) => setGarnishmentDeduction(Number(e.target.value))} />
          </label>
          <label>
            Avans Kesintisi
            <input type="number" step="0.01" disabled={locked} value={advanceDeduction} onChange={(e) => setAdvanceDeduction(Number(e.target.value))} />
          </label>
        </div>

        <h4>Hesaplanan Değerler (Salt Okunur)</h4>
        <div className="form-grid-3">
          <div><strong>Brüt:</strong> {formatMoney(line.grossSalary ?? 0)}</div>
          <div><strong>Mesai Tutarı:</strong> {formatMoney(line.overtimeAmount ?? 0)}</div>
          <div><strong>Çalışılan Gün:</strong> {line.workedDays ?? '-'}</div>
          <div><strong>Eksik Gün:</strong> {line.missingDays ?? 0} ({formatMoney(line.missingDayDeduction)})</div>
          <div><strong>SGK İşçi:</strong> {formatMoney(line.sgkEmployee ?? 0)}</div>
          <div><strong>İşsizlik İşçi:</strong> {formatMoney(line.unemploymentEmployee ?? 0)}</div>
          <div><strong>GV Matrahı:</strong> {formatMoney(line.incomeTaxBase ?? 0)}</div>
          <div><strong>Gelir Vergisi (net):</strong> {formatMoney(incomeTaxNet)}</div>
          <div><strong>Damga Vergisi (net):</strong> {formatMoney(stampTaxNet)}</div>
          <div className={minwageExemptionTotal > 0 ? 'cell-success' : undefined}>
            <strong>Asgari Ücret İstisnası:</strong> {formatMoney(minwageExemptionTotal)}
          </div>
          <div><strong>Engellilik İndirimi:</strong> {formatMoney(line.disabilityDeduction ?? 0)}</div>
          <div><strong>BES Kesintisi:</strong> {formatMoney(line.besDeduction ?? 0)}</div>
          <div><strong>Yemek Yardımı (Brüt):</strong> {formatMoney(line.mealAllowance ?? 0)}</div>
          <div><strong>Yol Yardımı (Brüt):</strong> {formatMoney(line.transportAllowance ?? 0)}</div>
          <div className={(line.sgkIncentiveAmount ?? 0) > 0 ? 'cell-success' : undefined}>
            <strong>SGK Teşvik Tutarı:</strong> {formatMoney(line.sgkIncentiveAmount ?? 0)}
          </div>
          <div style={{ gridColumn: '1 / -1', borderTop: '1px solid var(--glass-border)', paddingTop: '0.5rem', marginTop: '0.25rem' }}>
            <strong>Ödenecek Net: {formatMoney(line.netPayable)} TRY</strong>
            {' · '}
            <strong>İşveren Maliyeti: {formatMoney(line.employerCost)} TRY</strong>
          </div>
        </div>

        {!locked && (
          <div className="card-actions">
            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Kaydediliyor…' : 'Kaydet'}
            </button>
          </div>
        )}
      </form>
    </Modal>
  )
}
