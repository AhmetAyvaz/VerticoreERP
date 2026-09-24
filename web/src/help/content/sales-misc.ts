import type { HelpEntry } from '../types'

export const SALES_MISC_PAGES: HelpEntry[] = [
  {
    route: '/sales/pos/terminal',
    title: 'POS Terminali (Hızlı Satış / Kasa)',
    summary: [
      'Mağaza veya tezgâh satışı için dokunmatik/barkodlu kasa ekranıdır. Ürünü barkodla okutur veya listeden seçer, sepete ekler, ödemeyi alır ve fişi yazdırırsınız. Müşteri bir kişi değilse satış "Perakende Müşteri"ye yazılır.',
      'Her satış ANINDA stoktan düşer ve tahsilat kasaya/bankaya işlenir. Vardiya (kasa açılışı) açık olmadan satış yapılamaz.',
    ],
    whenToUse: ['Peşin veya kartla hızlı perakende satış yaparken.', 'Bir müşteriye anında e-Fatura kesmek gerektiğinde ("Münferit E-Fatura / Cari Satış").'],
    steps: [
      'Ekran ilk açıldığında kasa seçili değilse "Kasa" alanından kasanızı seçin. Açık vardiya yoksa ekran kilitli gelir: "Açılış Kasası (Bozuk Para)" tutarını yazıp "Vardiyayı Başlat"a basın.',
      'Üstte Depo, Kasa (Nakit) ve Banka/POS (Kart) hesabını ve Aktif Müşteriyi kontrol edin.',
      'Ürünleri barkod okutarak ekleyin (hızlı miktar için "5*BARKOD" yazıp Enter) veya kategori/arama ile seçin. Sepette satırın iskontosunu (% veya TL) ayarlayabilirsiniz; seri takipli üründe seri no zorunludur.',
      'Ödeme yöntemini seçin: Nakit, Kredi Kartı/POS, Parçalı Ödeme (nakit + kart + yemek çeki + açık hesap). Nakitte "Alınan Nakit"i yazınca para üstü hesaplanır.',
      '"Satışı Tamamla"ya basın. Fiş önizlemesi açılır; "Yazdır" ile çıktı alın.',
      'Müşteri fatura istiyorsa "Münferit E-Fatura / Cari Satış" ile müşteri seçin veya unvan ve VKN/TCKN girerek e-Fatura kesin.',
    ],
    buttons: [
      { name: 'Vardiyayı Başlat', effect: 'Kasayı açılış bozuk parasıyla açar ve terminali satışa hazır hale getirir.' },
      { name: 'Satışı Tamamla', effect: 'Fişi kaydeder: ürünler stoktan düşer, ödeme tahsilat olarak kasa/bankaya işlenir, açık hesap payı müşteri borcuna yazılır, muhasebe kaydı oluşur.' },
      { name: 'Hızlı Kilit / Kilidi Aç', effect: 'Kasadan uzaklaşırken terminali kilitler; "Kilidi Aç" ile tekrar kullanıma açılır.' },
      { name: 'Münferit E-Fatura / Cari Satış', effect: 'Satışa e-Fatura kesmek için müşteri seçtirir veya yeni müşteri bilgisi ister; fatura oluşturulup fişe bağlanır.' },
      { name: 'Fiş Önizleme / Yazdır', effect: 'Satış fişini gösterir ve yazıcıya gönderir.' },
    ],
    fields: [
      { name: 'Kasa', meaning: 'Hangi kasada (vardiyada) çalıştığınız.' },
      { name: 'Depo', meaning: 'Stokun düşeceği depo.' },
      { name: 'Kasa (Nakit) / Banka/POS (Kart)', meaning: 'Nakit ve kart tahsilatının işleneceği hesaplar.' },
      { name: 'Aktif Müşteri', meaning: 'Satışın yazılacağı cari; varsayılan Perakende Müşteri (VKN 11111111111).' },
      { name: 'Ödeme yöntemleri', meaning: 'Nakit, Kredi Kartı/POS, Parçalı, Yemek Çeki/Kartı, Açık Hesap (veresiye).' },
      { name: 'Ödenecek Genel Tutar', meaning: 'İskontolar düşülüp KDV eklendikten sonra tahsil edilecek tutar. Parçalı ödemede tutarlar toplamı buna eşit olmalıdır.' },
    ],
    tables: [
      {
        title: 'Satışı tamamlayınca ne olur? Ne artar, ne azalır?',
        headers: ['Nereye bakıyoruz', 'Etki'],
        rows: [
          ['Stok', 'Satılan miktar kadar AZALIR (fiş anında)'],
          ['Kasa / Banka bakiyesi', 'Nakit ve kart tutarı kadar ARTAR'],
          ['Müşteri bakiyesi', 'Yalnızca "Açık Hesap" kısmı kadar ARTAR'],
          ['Vardiya toplamları', 'Gün sonu (Z raporu) tutarları artar'],
          ['Fatura', 'Otomatik kesilmez; "Gün Sonu" veya fişten "Faturaya Dönüştür" ile faturalanır'],
        ],
      },
    ],
    settings: [
      { name: 'Perakende (Nihai Tüketici) Müşteri', where: 'Satış Kurulumu / Müşteri Listesi', effect: 'Kimlik vermeyen müşteriler bu varsayılan cariye yazılır; tanımlı değilse terminal açılışında uyarı görürsünüz.' },
    ],
    links: [
      {
        title: 'Komşu ekranlar',
        items: [
          { label: 'POS Operasyon & Kasa Yönetimi', to: '/sales/pos-operations', note: 'Fişler, vardiya, Z raporu ve gün sonu faturalama.' },
          { label: 'Stok/Ürün Listesi', to: '/inventory/products', note: 'Barkod ve fiyatlar buradan gelir.' },
          { label: 'Kasa/Banka Listesi', to: '/finance/accounts', note: 'Nakit ve kart hesapları.' },
        ],
      },
    ],
    warnings: ['Açık vardiya olmadan satış yapılamaz.', 'Parçalı ödemede tutarlar eşleşmezse satış tamamlanmaz.', 'Faturalanmış fiş iptal edilemez.'],
  },
  {
    route: '/sales/pos-operations',
    title: 'POS Operasyon ve Kasa Yönetimi',
    summary: [
      'POS satışlarının arka ofis ekranıdır. Üç işi tek yerde yaparsınız: (1) Sıcak satış fişlerini görmek ve faturalamak, (2) vardiya açıp kapatmak (Z raporu, kasa devri), (3) yazarkasa (ÖKC) Z raporlarını ERP satışlarıyla karşılaştırmak. Üstte canlı satış hacmi, nakit/kart dağılımı ve faturalama durumu görünür.',
    ],
    whenToUse: ['Gün sonunda kasa kapatmak ve toplu e-Arşiv faturası kesmek için.', 'Bir fişi iptal etmek veya faturaya dönüştürmek için.', 'Yazarkasa toplamı ile ERP toplamı tutuyor mu kontrol etmek için.'],
    steps: [
      '"Sıcak Satış & Fiş İcmali" sekmesinde bugünkü fişleri, toplam satışı, nakit/kart toplamlarını ve faturalanmamış fiş sayısını görün.',
      'Tek fiş için "Faturaya Dönüştür" (e-Arşiv faturası) veya hatalı fiş için "Fiş İptal" kullanın; faturalanmış fiş iptal edilemez.',
      'Gün sonunda "Gün Sonu Yap ve Faturalandır": tarih (ve isteğe bağlı depo) seçin, sistem faturalanmamış fişleri Nihai Tüketici adına TEK toplu e-Arşiv faturasına çevirir ve Z-Raporu özeti gösterir.',
      '"Vardiya & Çoklu Kasa" sekmesinde vardiyayı kapatın: sayılan nakdi girin; sistem beklenen nakitle farkı hesaplar, isterseniz bir sonraki vardiyaya devredersiniz.',
      '"ÖKC & Yazarkasa Mutabakatı" sekmesinde yazarkasanın Z raporu toplamını ERP satış toplamıyla kıyaslayın; fark varsa "FARK VAR" görünür.',
    ],
    buttons: [
      { name: 'Faturaya Dönüştür', effect: 'Seçili fişten e-Arşiv faturası oluşturur, onaylar ve fişe bağlar.' },
      { name: 'Fiş İptal', effect: 'Faturalanmamış fişi iptal eder; stok geri döner, tahsilat iptal edilir.' },
      { name: 'Gün Sonu Yap ve Faturalandır', effect: 'Seçilen gün/depo için faturalanmamış tüm fişleri tek toplu e-Arşiv faturasına dönüştürür ve Z-Raporu özetini verir. Tanımlı bir Nihai Tüketici carisi gerekir.' },
      { name: 'Vardiya Başlat / Kapat & Kasa Sayımı', effect: 'Açılış bozuk parasıyla vardiya açar; kapanışta sayılan nakit, beklenen nakit ve fark kaydedilir; fark sorumlusu yazılır.' },
      { name: 'Kasa Devir', effect: 'Kapanan vardiyanın nakdini bir sonraki vardiyaya taşır.' },
      { name: 'Z Raporu İçe Aktar / Cihaz Ekle', effect: 'Yazarkasa cihazını tanımlar ve Z raporu toplamını (brüt, nakit, kart) elle girer; ERP ile eşleştirilir.' },
    ],
    fields: [
      { name: 'Fiş No / Tarih-Saat / Cari', meaning: 'POS fişinin kimliği ve hangi cariye yazıldığı.' },
      { name: 'Ödeme Yöntemi', meaning: 'Nakit, Kredi Kartı veya Parçalı.' },
      { name: 'Net Tutar / Genel Toplam', meaning: 'KDV hariç ve KDV dahil satış tutarı.' },
      { name: 'Fatura Durumu', meaning: 'Bekliyor (faturalanmadı), Faturalandı, Direkt e-Fatura veya İptal.' },
      { name: 'Beklenen Nakit / Sayılan / Fark', meaning: 'Vardiya kapanışında sistemin hesapladığı nakit, sizin saydığınız nakit ve aradaki fark.' },
    ],
    tables: [
      {
        title: 'İşlem yapınca nereler etkilenir?',
        headers: ['İşlem', 'Stok', 'Kasa/Banka', 'Muhasebe / Fatura'],
        rows: [
          ['Fiş iptali', 'Geri ARTAR', 'Tahsilat iptal, bakiye AZALIR', 'Fiş iptal edilir'],
          ['Faturaya dönüştür / gün sonu', 'Değişmez (satışta zaten düşmüştü)', 'Değişmez', 'e-Arşiv faturası oluşur, fatura onay yevmiyesi kesilir'],
          ['Vardiya kapat', '—', 'Sayım farkı kayda geçer', '—'],
        ],
      },
    ],
    links: [
      {
        title: 'Komşu ekranlar',
        items: [
          { label: 'POS Terminali', to: '/sales/pos/terminal', note: 'Satışların yapıldığı kasa ekranı.' },
          { label: 'Giden Faturalar', to: '/sales/invoices', note: 'Gün sonu faturaları burada listelenir.' },
          { label: 'Kasa/Banka Listesi', to: '/finance/accounts', note: 'Tahsilatların işlendiği hesaplar.' },
        ],
      },
    ],
    warnings: ['Gün sonu faturalama, Nihai Tüketici carisi tanımlı değilse çalışmaz.', 'Vardiya kapatmadan gün sonu sayımı yapmayın; nakit farkı yanlış çıkar.'],
  },
  {
    route: '/sales/reports/movements',
    title: 'Satış Hareketleri (Rapor)',
    summary: [
      'Satış tarafındaki tüm belgelerin (faturalar, irsaliyeler, iadeler) tek listede görüldüğü rapordur. Belgenin türünü, durumunu, müşterisini, tutarını ve bağlı belgelerini (sipariş, irsaliye, yevmiye fişi) gösterir. Üstteki kartlar toplam işlem hacmini, açık işlem sayısını, tamamlanan/faturalanan tutarı ve iptal/red sayısını özetler.',
      'Bu bir RAPORDUR: burada hiçbir belge değiştirilmez; belgeyi açmak için satırdaki belge numarasına tıklarsınız.',
    ],
    whenToUse: ['Bir müşteriye ne kadarlık satış yaptığınızı görmek için.', 'Bir belgenin zincirini (sipariş → irsaliye → fatura → yevmiye) izlemek için.', 'İptal/red olan belgeleri bulmak için.'],
    steps: ['Tarih aralığı, evrak tipi, evrak durumu ve plasiyer süzgeçlerini seçin.', 'Arama kutusuna belge no, ürün adı veya cari ünvanı yazın.', '"Bağlı Evraklar" sütunundan ilgili belgelere geçin.'],
    fields: [
      { name: 'Belge No / Tip', meaning: 'Fatura, İrsaliye veya İade.' },
      { name: 'Evrak Durumu', meaning: 'Belgenin durumu (Taslak, Onaylandı, GİB Onayladı, İptal…).' },
      { name: 'Net Tutar / Genel Toplam', meaning: 'KDV hariç ve dahil tutar.' },
      { name: 'Tarih & Vade', meaning: 'Belge tarihi ve vadesi.' },
    ],
    links: [{ title: 'Kaynak ekranlar', items: [{ label: 'Giden Faturalar', to: '/sales/invoices', note: 'Fatura işlemleri.' }, { label: 'İrsaliye Listesi', to: '/sales/delivery-notes', note: 'Sevk belgeleri.' }] }],
  },
  {
    route: '/reports/b2b-sales-analysis',
    title: 'Müşteri Bazlı Satış Analizi (B2B)',
    summary: [
      'Hangi müşteriden ne kadar ciro elde ettiğinizi, ne kadar iskonto verdiğinizi ve ne kadar iade aldığınızı gösteren analiz raporudur. Üstte net ciro, iskonto ve iade oranları, aktif müşteri sayısı ve müşteri başına ciro; altta plasiyer performansı, segment bazlı dağılım ve müşteri tablosu (satıra tıklayınca ürün kategorileri ve vadesi geçmiş borç riski) bulunur.',
    ],
    whenToUse: ['En çok satış yaptığınız müşterileri belirlemek için.', 'Plasiyerlerin performansını karşılaştırmak için.', 'İskonto ve iade oranını izlemek için.'],
    steps: ['Dönemi seçin (Son 3 Ay, Bu Yıl veya özel tarih aralığı).', 'İsterseniz müşteri grubu, döviz cinsi, fatura tipi ve ödeme türüne (Açık Hesap/Peşin) göre daraltın.', '"Getir" deyin; "Excel (CSV)", "PDF olarak kaydet" veya "Yazdır" ile dışa aktarın.'],
    fields: [
      { name: 'Brüt Tutar', meaning: 'İskonto ve iade düşülmeden satış toplamı.' },
      { name: 'İskonto, İade', meaning: 'Verilen iskonto ve iade edilen tutar.' },
      { name: 'Net Ciro / Ciro Payı %', meaning: 'Brüt − iskonto − iade; müşterinin toplam ciro içindeki payı.' },
      { name: 'Vadesi Geçmiş Borç Riski', meaning: 'Müşterinin vadesi geçmiş alacak bakiyesi.' },
    ],
    links: [{ title: 'Kaynak ekranlar', items: [{ label: 'Giden Faturalar', to: '/sales/invoices', note: 'Rapor onaylı faturalardan üretilir.' }, { label: 'Müşteri Grup Listesi', to: '/sales/settings/customer-groups', note: 'Segment bazlı dağılım.' }] }],
  },
  {
    route: '/inventory/consignment-settlement',
    title: 'Konsinye Sat (Müşteride Bekleyen Mal)',
    summary: [
      'Konsinye, malın müşteriye satılmak üzere emanet bırakılmasıdır: mal depodan çıkmıştır ama müşteri satana kadar fatura kesilmemiştir. Müşteri malı sattığında/kullandığında bu ekrandan o miktar için satış faturası taslağı oluşturursunuz. Depo stoğu tekrar düşmez (mal zaten çıkmıştı); yalnızca "müşteride bekleyen" konsinye bakiyesi kapanır.',
    ],
    whenToUse: ['Emanet bıraktığınız malın bir kısmını müşteri sattığında ve siz faturalamak istediğinizde.'],
    steps: ['Müşteriyi seçin; müşteride bekleyen konsinye kalemleri listelenir.', 'Faturalanacak kalemleri işaretleyin, "Kapatılacak Miktar", birim fiyat ve KDV oranını girin.', '"Fatura Taslağı Oluştur"a basın; oluşan faturayı Giden Faturalar\'dan onaylayın.'],
    buttons: [{ name: 'Fatura Taslağı Oluştur', effect: 'Seçilen kalemler için satış faturası taslağı üretir (en az bir kalem seçilmelidir).' }],
    fields: [{ name: 'Müşteride Bekleyen', meaning: 'Emanet verilen ve henüz faturalanmamış miktar.' }, { name: 'Kapatılacak Miktar', meaning: 'Bu faturayla kapatılan (satılmış sayılan) miktar.' }],
    tables: [{ title: 'Fatura onaylanınca ne olur?', headers: ['Nereye bakıyoruz', 'Etki'], rows: [['Depo stoğu', 'Değişmez (mal zaten depodan çıkmıştı)'], ['Konsinye bakiyesi', 'Kapatılan miktar kadar AZALIR'], ['Müşteri bakiyesi ve muhasebe', 'Normal satış faturası gibi ARTAR / yevmiye kesilir; konsinye nazım hesapları kapanır']] }],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Giden Faturalar', to: '/sales/invoices', note: 'Oluşan taslak burada onaylanır.' }, { label: 'Konsinye Stok Durumu', to: '/inventory/reports/consignment-stock', note: 'Müşterideki emanet stoklar.' }] }],
  },
]
