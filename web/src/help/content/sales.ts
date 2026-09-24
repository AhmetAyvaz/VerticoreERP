import type { HelpEntry } from '../types'

export const SALES_PAGES: HelpEntry[] = [
  {
    route: '/sales/invoices',
    title: 'Giden Faturalar',
    summary:
      'Müşterilerinize kestiğiniz satış faturalarının listesi. Faturayı buradan oluşturur, onaylar, GİB\'e (e-Fatura / e-Arşiv) gönderir, iptal eder ve tahsilatını takip edersiniz.',
    whenToUse: [
      'Yeni bir satış faturası kesmek için.',
      'Bir faturanın GİB\'de hangi aşamada olduğunu görmek için.',
      'Faturayı iptal etmek, iade etmek veya PDF/e-posta ile göndermek için.',
    ],
    steps: [
      '"+ Fatura Oluştur" ile yeni fatura formunu açın; müşteri, ürün ve miktarı girip kaydedin (fatura "Taslak" olur).',
      'Taslağı "Kaydet" ile onaya gönderin, ardından "Onayla" deyin. Bu adım stoğu ve müşteri bakiyesini günceller.',
      'Onaylanan faturada "GİB\'e Gönder" düğmesine basın. Başarılı gönderimde durum "Cevap Bekleniyor" olur.',
      '"Sorgula" ile GİB\'in cevabını kontrol edin. Cevap olumluysa fatura "GİB Onaylandı" olur ve muhasebe kaydı (yevmiye fişi) oluşur.',
      'Tahsilat geldiğinde satırdaki "Tahsilat Ekle" ile ödemeyi faturaya bağlayın.',
    ],
    flow: {
      title: 'Faturanın yaşam döngüsü',
      steps: [
        { label: 'Taslak', note: 'Düzenlenebilir' },
        { label: 'Kaydedildi', note: 'Onay bekler' },
        { label: 'Onaylandı', note: 'Stok ve cari güncellenir' },
        { label: 'GİB\'e Gönder', note: 'UBL-TR XML gönderilir' },
        { label: 'Cevap Bekleniyor', note: '"Sorgula" ile kontrol' },
        {
          label: 'GİB Sonucu',
          alt: [
            { label: 'GİB Onaylandı', note: 'Yevmiye fişi oluşur', tone: 'ok' },
            { label: 'GİB Reddedildi', note: 'Hatayı düzeltip yeniden kopyalayın', tone: 'end' },
          ],
        },
      ],
    },
    buttons: [
      { name: 'Kaydet (satırda)', effect: 'Taslak faturayı onaya gönderir; artık düzenlenemez, onaylanabilir.' },
      { name: 'Düzenle / Sil', effect: 'Yalnızca Taslak faturada görünür. Silinen taslak geri gelmez.' },
      { name: 'Onayla / Reddet', effect: 'Onay bekleyen faturayı onaylar (risk limiti ve vade kontrolü yapılır, stok ve cari bakiye güncellenir) veya geri çevirir.' },
      { name: 'GİB\'e Gönder / Tekrar Gönder', effect: 'Faturayı e-Fatura entegratörünüze iletir. Bağlantı hatası olursa hata mesajı görünür ve aynı düğmeyle yeniden denersiniz.' },
      { name: 'İptal Et', effect: 'GİB\'e gönderilmemiş faturayı iptal eder; stok ve cari bakiye geri alınır.' },
      { name: 'Sorgula', effect: 'GİB\'e gönderilmiş faturanın son durumunu entegratörden sorar.' },
      { name: 'E-Belge Gör / PDF İndir / E-Posta Gönder', effect: 'GİB onaylı faturanın resmi görünümünü açar, PDF olarak indirir veya müşteriye e-posta ile yollar.' },
      { name: 'İade Et', effect: 'GİB onaylı faturadan iade faturası formunu açar.' },
      { name: 'GİB İptal / İtiraz İşle', effect: 'GİB onaylanmış faturanın iptal veya itirazını sisteme işler.' },
      { name: 'Tahsilat Ekle', effect: 'Faturanın ödemesini kaydeder; müşteri bakiyesi ve kalan tutar güncellenir.' },
      { name: 'Kopyala / Yenile', effect: 'Faturadan yeni bir taslak üretir (reddedilen veya iptal edilen faturayı düzeltip tekrar kesmek için).' },
      { name: 'Bağlı Belgeler', effect: 'Faturanın kaynak sipariş/irsaliyesini ve ilgili tahsilat, yevmiye kayıtlarını gösterir.' },
    ],
    warnings: [
      'GİB\'e gönderilen fatura elle değiştirilemez; hata varsa iptal/iade veya kopyalayarak yeniden kesme yolu izlenir.',
      'Onay sırasında müşterinin risk limiti aşılıyorsa veya vadesi geçmiş borcu varsa sistem onayı engelleyebilir.',
      'Yevmiye fişi GİB onayıyla oluşur; GİB\'e göndermediğiniz faturanın muhasebe kaydı henüz yoktur.',
    ],
    related: [
      { label: 'Müşteri Listesi', to: '/sales/customers' },
      { label: 'Tahsilat / Ödeme Giriş Listesi', to: '/finance/transactions' },
      { label: 'Yevmiye Fiş Listesi', to: '/accounting/journal-entries' },
    ],
  },
]

export const SALES_SECTIONS: HelpEntry[] = [
  {
    key: 'party.accountLink',
    title: 'Muhasebe Hesap Bağlantısı',
    summary:
      'Bu cariyle yapılan her işlem (fatura, tahsilat, ödeme) muhasebe kaydında burada seçtiğiniz hesaba yazılır. Müşteriler için 120, tedarikçiler için 320 ile başlayan alt hesaplar kullanılır.',
    steps: [
      'Cari Grubu seçtiğinizde, o grup için Muhasebe > Kurulum > Cari Hesap Bağlantısı ekranında bir eşleştirme tanımlıysa hesap kodu kendiliğinden gelir.',
      'Eşleştirme yoksa veya farklı bir hesap istiyorsanız "Muhasebe Hesap Kodu" alanına yazarak hesap planından seçin.',
      'Kodu elle değiştirdiyseniz, sonradan grubu değiştirseniz bile sizin seçtiğiniz kod korunur.',
    ],
    warnings: [
      'Hesap kodu zorunludur; boşsa cari kaydedilemez.',
    ],
    related: [{ label: 'Cari Hesap Bağlantısı (kurulum)', to: '/accounting/setup/account-mappings' }],
  },
]
