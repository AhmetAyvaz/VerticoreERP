import { Building2 } from 'lucide-react'
import { useEffect, useState } from 'react'
import { apiClient } from '../../api/client'
import type { CompanyProfile } from '../../api/types'
import { PageHeader } from '../../components/PageHeader'

type Row = [label: string, value?: string | null]

/** Şirket künyesi: belge görünümünde salt okunur. Değişiklik yalnızca platform ekibi tarafından yapılır. */
export function CompanyProfileDocumentPage() {
  const [p, setP] = useState<CompanyProfile | null>(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    apiClient.get<CompanyProfile>('/api/company/profile').then((r) => setP(r.data)).catch(() => setError(true))
  }, [])

  if (error) return <div className="form-hint">Şirket profili yüklenemedi.</div>
  if (!p) return <div>Yükleniyor...</div>

  const sections: { title: string; rows: Row[] }[] = [
    {
      title: 'Genel Bilgiler',
      rows: [
        ['Unvan', p.name], ['Vergi Kimlik No', p.taxNumber], ['Vergi Dairesi', p.taxOffice], ['MERSİS No', p.mersisNo],
        ['Ticaret Sicil No', p.tradeRegistryNo], ['Para Birimi', p.defaultCurrency], ['Faaliyet Kodu (NACE)', p.naceCode],
      ],
    },
    {
      title: 'Adres',
      rows: [
        ['Açık Adres', p.address], ['Bina / Kapı No', p.buildingNumber], ['İlçe', p.district], ['İl', p.city],
        ['Posta Kodu', p.postalCode], ['Ülke', p.country],
      ],
    },
    { title: 'İletişim', rows: [['Telefon', p.phone], ['Faks', p.fax], ['E-Posta', p.email], ['Web Sitesi', p.website]] },
    { title: 'Finansal', rows: [['IBAN', p.iban]] },
    {
      title: 'Mali Müşavir (e-Defter)',
      rows: [
        ['Ad', p.accountantName], ['Sözleşme Bilgisi', p.accountantEngagement], ['Telefon', p.accountantPhone],
        ['E-Posta', p.accountantEmail], ['Cadde / Sokak', p.accountantStreet], ['Bina No', p.accountantBuildingNo],
        ['İl', p.accountantCity], ['Posta Kodu', p.accountantZip], ['Ülke', p.accountantCountry],
      ],
    },
  ]

  return (
    <div>
      <PageHeader
        breadcrumb={['Şirket Profili']}
        title="Şirket Profili"
        badge={{ icon: Building2, text: p.name }}
        subtitle="Şirket künyesi salt okunurdur. Bir bilgiyi değiştirmek için destek ekibine başvurun."
      />
      <article className="card profile-doc">
        <header className="profile-doc-head">
          {p.logoDataUri && <img src={p.logoDataUri} alt="Şirket logosu" />}
          <div>
            <h2>{p.name}</h2>
            {p.taxNumber && <span>VKN {p.taxNumber}{p.taxOffice ? ` · ${p.taxOffice}` : ''}</span>}
          </div>
        </header>
        {sections.map((s) => (
          <section key={s.title}>
            <h3>{s.title}</h3>
            <dl>
              {s.rows.filter(([, v]) => v).map(([label, value]) => (
                <div key={label}>
                  <dt>{label}</dt>
                  <dd>{value}</dd>
                </div>
              ))}
            </dl>
          </section>
        ))}
      </article>
      <p className="form-hint" style={{ maxWidth: 860 }}>
        Hizmet kalitesi ve güvenlik için giriş, ekran ziyareti ve veri değişikliği kayıtları tutulur; ekran ziyaret kayıtları 365 gün saklanır. Ayrıntı için aydınlatma metnine bakınız.
      </p>
    </div>
  )
}
