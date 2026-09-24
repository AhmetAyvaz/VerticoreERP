import type { HelpEntry } from '../types'
import { SALES_INVOICE_PAGES } from './sales-invoice'

export const SALES_PAGES: HelpEntry[] = [...SALES_INVOICE_PAGES]

export const SALES_SECTIONS: HelpEntry[] = [
  {
    key: 'party.accountLink',
    title: 'Muhasebe Hesap Bağlantısı',
    summary: [
      'Bu cariyle yapılan her ticari işlem (fatura, tahsilat, ödeme) muhasebe kaydında burada seçtiğiniz hesaba yazılır. Müşteriler için 120 ile, tedarikçiler için 320 ile başlayan alt hesaplar kullanılır (ör. 120.01.001).',
      'Bu hesap, cari bakiyenin muhasebedeki (mizan) karşılığıdır. Bu yüzden "Müşteri Alacak Raporu" ile Mizan\'daki 120 bakiyesinin uyuşması için her cari doğru hesaba bağlı olmalıdır.',
    ],
    steps: [
      'Cari Grubu seçtiğinizde, o grup için Muhasebe > Kurulum > Cari Hesap Bağlantısı ekranında bir eşleştirme tanımlıysa hesap kodu kendiliğinden gelir.',
      'Eşleştirme yoksa veya farklı bir hesap istiyorsanız "Muhasebe Hesap Kodu" alanına yazarak hesap planından seçin.',
      'Kodu elle değiştirdiyseniz, sonradan grubu değiştirseniz bile sizin seçtiğiniz kod korunur.',
    ],
    links: [
      {
        title: 'İlgili ekranlar',
        items: [
          { label: 'Cari Hesap Bağlantısı (kurulum)', to: '/accounting/setup/account-mappings', note: 'Grup bazında varsayılan hesabı burada tanımlarsınız; yeni carilerde otomatik gelir.' },
          { label: 'Tek Düzen Hesap Planı', to: '/accounting/chart-of-accounts', note: 'Seçilebilecek hesapların listesi.' },
          { label: 'Mizan', to: '/accounting/reports/trial-balance', note: 'Carinin bakiyesini muhasebe tarafında burada görürsünüz.' },
        ],
      },
    ],
    warnings: ['Hesap kodu zorunludur; boşsa cari kaydedilemez.'],
  },
]
