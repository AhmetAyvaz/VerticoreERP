import type { HelpEntry } from '../types'

export const SALES_DOC_PAGES: HelpEntry[] = [
  {
    route: '/sales/offers',
    title: 'Teklif Listesi (Satış Teklifleri)',
    summary: [
      'Müşteriye fiyat vermek için hazırladığınız tekliflerin listesi. Teklif, satış sürecinin ilk adımıdır: teklif → sipariş → irsaliye → fatura. Teklif TAAHHÜT değildir; stoğu, müşteri bakiyesini ve muhasebeyi hiçbir şekilde etkilemez. Müşteri "evet" derse tek tıkla siparişe dönüştürülür.',
      'Buradan teklifi müşteriye e-posta ile gönderir, PDF olarak yazdırır, müşterinin kararına göre kabul/red işler ve siparişe çevirirsiniz.',
    ],
    whenToUse: [
      'Bir müşteriye fiyat/koşul bildirmeniz gerektiğinde.',
      'Verdiğiniz tekliflerin hangi aşamada (gönderildi, kabul, red, süresi doldu) olduğunu izlemek için.',
      'Kabul edilen teklifi siparişe dönüştürmek için.',
    ],
    steps: [
      '"+ Yeni Teklif" ile teklif formunu açın; müşteri, ürünler, fiyat, son geçerlilik tarihi ve koşulları girip kaydedin.',
      'Teklifi "E-Posta Gönder" ile müşteriye yollayın veya "Yazdır / PDF" ile çıktısını alın. Gönderilen teklif "Gönderildi" olur.',
      'Müşteri yanıt verince "Kabul Et" veya "Reddet" ile sonucu işleyin. Son geçerlilik tarihi geçen teklif otomatik "Süresi Doldu" olur.',
      'Kabul edilen tekliflerde "Siparişe Dönüştür"e basın; sistem aynı kalemlerle satış siparişi oluşturur ve teklifi "Siparişe Dönüştürüldü" yapar.',
    ],
    flow: {
      title: 'Teklifin yaşam döngüsü',
      steps: [
        { label: 'Taslak', note: 'Düzenlenebilir' },
        { label: 'Gönderildi', note: 'Müşteriye iletildi' },
        {
          label: 'Müşteri kararı',
          alt: [
            { label: 'Kabul', note: 'Siparişe çevrilebilir', tone: 'ok' },
            { label: 'Red / Süresi Doldu / İptal', tone: 'end' },
          ],
        },
        { label: 'Siparişe Dönüştürüldü', note: 'Sipariş oluştu' },
      ],
    },
    buttons: [
      { name: '+ Yeni Teklif', effect: 'Boş teklif formunu açar.' },
      { name: 'Düzenle / Sil', effect: 'Yalnızca Taslak teklifte kullanılır. Siparişe dönüştürülmüş teklif silinemez; önce iptal edilmelidir.' },
      { name: 'Kaydet (satırda)', effect: 'Taslak teklifi "Gönderildi/Onay bekliyor" aşamasına ilerletir.' },
      { name: 'Kabul Et / Reddet', effect: 'Müşterinin kararını işler. Kabul edilen teklif siparişe çevrilebilir.' },
      { name: 'Siparişe Dönüştür', effect: 'Teklifin kalemlerini yeni bir satış siparişine aktarır. Teklif bu siparişe bağlanır; sipariş iptal edilirse teklif tekrar "Kabul" durumuna döner (geçerlilik tarihi geçmişse "Süresi Doldu").' },
      { name: 'İptal Et', effect: 'Teklifi iptal eder ("Teklif iptal edilecek. Emin misiniz?" onayı istenir).' },
      { name: 'Yazdır / PDF, E-Posta Gönder', effect: 'Teklifin resmî görünümünü açar veya müşteriye e-posta ile yollar (alıcı, konu, mesaj alanları doldurulur).' },
    ],
    fields: [
      { name: 'Teklif No, Rev.', meaning: 'Sistemin verdiği numara ve revizyon sayısı (teklif değiştirilip yeniden hazırlandıkça artar).' },
      { name: 'Müşteri, Plasiyer', meaning: 'Teklifin hazırlandığı cari ve sorumlu satış temsilcisi.' },
      { name: 'Tarih, Son Geçerlilik', meaning: 'Teklif tarihi ve fiyatların geçerli olduğu son gün.' },
      { name: 'Tutar', meaning: 'KDV dahil genel toplam.' },
      { name: 'Durum', meaning: 'Taslak / Gönderildi / Kabul / Red / Süresi Doldu / Siparişe Dönüştürüldü / İptal.' },
      { name: 'Sipariş Durumu, Bağlı Belgeler', meaning: 'Teklifin dönüştüğü siparişin durumu ve ilişkili belge zinciri.' },
    ],
    tables: [
      {
        title: 'İşlem yapınca nereler etkilenir?',
        headers: ['İşlem', 'Stok', 'Müşteri bakiyesi', 'Muhasebe', 'Diğer'],
        rows: [
          ['Teklif kaydet / gönder / kabul', '—', '—', '—', 'Sadece teklif durumu'],
          ['Siparişe dönüştür', '—', '—', '—', 'Yeni sipariş (Taslak) oluşur; stok rezervasyonu siparişi ONAYLAYINCA başlar'],
          ['Teklifi iptal et', '—', '—', '—', 'Bağlı sipariş varsa önce onu iptal etmelisiniz'],
        ],
      },
    ],
    links: [
      {
        title: 'Akıştaki komşu ekranlar',
        items: [
          { label: 'Müşteri Listesi', to: '/sales/customers', note: 'Teklif bir müşteriye hazırlanır.' },
          { label: 'Sipariş Listesi', to: '/sales/orders', note: 'Kabul edilen teklif buraya sipariş olarak dönüşür.' },
          { label: 'Fiyat Listeleri / Cari Anlaşmalar', to: '/pricing/price-lists', note: 'Teklifteki fiyat ve iskontolar bu kurallardan gelir.' },
        ],
      },
    ],
    warnings: ['Teklif fiyat taahhüdüdür ama stok ayırmaz; stok ancak siparişi onayladığınızda rezerve edilir.', 'Süresi geçen teklif siparişe dönüştürülmeden önce yeniden düzenlenmelidir.'],
  },
  {
    route: '/sales/offers/new',
    alsoRoutes: ['/sales/offers/:id/edit', '/sales/offers/:id'],
    title: 'Teklif Formu (Yeni / Düzenle / İncele)',
    summary: [
      'Müşteriye vereceğiniz fiyat teklifini hazırladığınız formdur. Müşteri, ürünler, miktar, fiyat, iskonto, KDV ve son geçerlilik tarihini girersiniz; toplamlar otomatik hesaplanır. Yalnızca Taslak durumundaki teklif düzenlenebilir.',
    ],
    steps: [
      'Müşteriyi, ödeme tipini (Peşin/Vadeli), para birimini ve plasiyeri seçin.',
      'Teklif Tarihi ve Son Geçerlilik Tarihini girin (son geçerlilik tarihi teklif tarihinden önce olamaz).',
      'Ürün satırlarını ekleyin: ürünü seçin, miktar ve birim fiyatı yazın; gerekirse iskonto (yüzde veya TL) ve KDV oranını ayarlayın.',
      '"Teklif Koşulları / Teslimat / Garanti" alanına müşteriye görünecek şartları yazın.',
      '"Kaydet" deyin. Teklif kaydedilir; durum ilerletilemezse Taslak olarak güvende kalır.',
    ],
    buttons: [
      { name: 'Kaydet', effect: 'Teklifi kaydeder ve listeye döner. En az bir ürün satırı, pozitif miktar ve negatif olmayan fiyat zorunludur.' },
      { name: '+ Kalem Ekle', effect: 'Yeni ürün satırı ekler.' },
    ],
    fields: [
      { name: 'Müşteri *', meaning: 'Teklifin hazırlandığı cari.' },
      { name: 'Ödeme Tipi / Para Birimi', meaning: 'Peşin veya vadeli; teklifin para birimi.' },
      { name: 'Plasiyer / Satış Temsilcisi', meaning: 'Teklifi hazırlayan satış temsilcisi.' },
      { name: 'Teklif Tarihi / Son Geçerlilik Tarihi', meaning: 'Fiyatların geçerli olduğu aralık. Son tarih geçince teklif "Süresi Doldu" olur.' },
      { name: 'Ürün, Birim, Miktar, Birim Fiyat', meaning: 'Teklif verilen mal ve fiyatı. Ürün seçilince fiyat, birim ve KDV otomatik gelir.' },
      { name: 'KDV %, İsk. 1/2/3 %, İsk. TL', meaning: 'Kademeli yüzde iskonto ve sabit tutar iskontosu; net tutar bunlara göre hesaplanır.' },
      { name: 'ÖTV, Lot/Seri', meaning: 'Ürün özel vergiye tabiyse otomatik hesaplanır; takipli ürünlerde parti/seri.' },
      { name: 'Teklif Koşulları', meaning: 'Teslimat, garanti, ödeme şartları; çıktıda görünür.' },
    ],
    warnings: ['Yalnızca Taslak teklif düzenlenebilir; Gönderildi olmuş teklifi değiştirmek için revizyon gerekir.'],
  },
  {
    route: '/sales/orders',
    title: 'Sipariş Listesi (Satış Siparişleri)',
    summary: [
      'Müşterinin verdiği ve sizin kabul ettiğiniz satış taahhütlerinin listesi. Sipariş ONAYLANDIĞINDA sistem siparişteki ürünleri sizin için "rezerve" eder: ürün hâlâ depodadır ama başka bir müşteriye satılamaz (kullanılabilir stok azalır). Sonra sipariş irsaliyeye ve/veya faturaya dönüştürülür.',
      'Bu sayfa siparişin üç boyutunu ayrı ayrı gösterir: sipariş durumu, sevk durumu (ne kadarı gönderildi) ve fatura durumu (ne kadarı faturalandı).',
    ],
    whenToUse: [
      'Müşteriden gelen siparişi kaydedip stoğunuzu ona ayırmak için.',
      'Siparişin ne kadarının sevk edildiğini/faturalandığını görmek için.',
      'Siparişi irsaliyeye veya faturaya dönüştürmek için (kısmi sevk/fatura mümkündür).',
    ],
    steps: [
      '"+ Yeni Sipariş" ile siparişi girin (isterseniz "Belge Çağır" ile onaylı tekliften kalemleri alın).',
      'Satırdaki "Kaydet" ile onaya gönderin, ardından "Onayla" deyin. Onayda müşterinin risk limiti ve stoğun yeterliliği kontrol edilir, ürünler rezerve edilir.',
      'Mal çıkarken "İrsaliyeye Dönüştür" ile sevk belgesi oluşturun (kısmi miktar girebilirsiniz).',
      'Faturayı "Faturaya Dönüştür" ile (sevkten önce veya sonra) kesin. Kalan miktar kadar dönüştürme yapılabilir.',
    ],
    flow: {
      title: 'Siparişin yaşam döngüsü',
      steps: [
        { label: 'Taslak', note: 'Düzenlenebilir' },
        { label: 'Onay Bekliyor', note: 'Tutara göre çok kademeli onay olabilir' },
        { label: 'Onaylandı', note: 'Stok REZERVE edilir' },
        { label: 'Kısmen Karşılandı', note: 'Bir kısmı sevk/fatura' },
        { label: 'Tamamlandı', note: 'Tamamı sevk ve fatura edildi', tone: 'ok' },
      ],
    },
    buttons: [
      { name: '+ Yeni Sipariş', effect: 'Boş sipariş formunu açar.' },
      { name: 'Kaydet (satırda)', effect: 'Taslak siparişi onaya gönderir. Tutar bazlı onay kademesi tanımlıysa ilgili yöneticiler onay bekleyenler listesinde görür.' },
      { name: 'Onayla', effect: 'Siparişi onaylar: müşterinin risk limitini kontrol eder, depodaki kullanılabilir stoğu kontrol edip siparişteki miktarı REZERVE eder. Kademeli onay varsa tüm kademeler onaylanmadan onaylanmaz.' },
      { name: 'Reddet (Taslağa Al)', effect: 'Onay bekleyen siparişi gerekçeyle Taslağa geri gönderir; revize edip yeniden gönderilir.' },
      { name: 'İrsaliyeye Dönüştür', effect: 'Sipariş kalemlerini sevk belgesine (irsaliye) çevirir. Araç plakası, taşıyıcı VKN ve fiili sevk tarihi/saati gibi bilgiler sorulur. Aynı müşteri ve depodaki birden çok sipariş birleştirilebilir.' },
      { name: 'Faturaya Dönüştür', effect: 'Kalan (faturalanmamış) miktarları satış faturası taslağına çevirir. Farklı müşteri, depo veya para birimindeki siparişler tek faturada birleştirilemez.' },
      { name: 'İptal Et', effect: 'Siparişi iptal eder; henüz sevk edilmemiş miktarların rezervasyonu serbest kalır; bağlı teklifler tekrar "Kabul" durumuna döner.' },
      { name: 'Sil', effect: 'Yalnızca Taslak veya İptal siparişte; bağlı irsaliye/faturası olan sipariş silinemez.' },
    ],
    fields: [
      { name: 'Sipariş No', meaning: 'Sistemin verdiği numara.' },
      { name: 'Müşteri, Plasiyer', meaning: 'Sipariş sahibi cari ve satış temsilcisi.' },
      { name: 'Tarih, Vaat Edilen Teslim', meaning: 'Sipariş tarihi ve müşteriye verdiğiniz teslim sözü.' },
      { name: 'Tutar', meaning: 'KDV dahil genel toplam.' },
      { name: 'Durum', meaning: 'Taslak / Onay Bekliyor / Onaylandı / Kısmen Karşılandı / Tamamlandı / İptal.' },
      { name: 'Sevk Durumu', meaning: 'Siparişteki miktarın ne kadarının irsaliyeyle gönderildiği.' },
      { name: 'Fatura Durumu', meaning: 'Siparişteki miktarın ne kadarının faturalandığı.' },
      { name: 'Bağlı Belgeler', meaning: 'Sipariş → irsaliye → fatura zinciri.' },
    ],
    tables: [
      {
        title: 'İşlem yapınca nereler etkilenir? Ne artar, ne azalır?',
        headers: ['İşlem', 'Depodaki stok', 'Kullanılabilir stok', 'Müşteri bakiyesi', 'Muhasebe'],
        rows: [
          ['Kaydet / Reddet', '—', '—', '—', '—'],
          ['Onayla', 'Değişmez', 'Sipariş miktarı kadar AZALIR (rezerve)', '—', '—'],
          ['İrsaliye onaylanınca (sevk)', 'Sevk miktarı kadar AZALIR', 'Değişmez (rezervasyon irsaliyeye devredilir)', '—', '—'],
          ['Fatura onaylanınca (irsaliye yoksa)', 'Faturalanan miktar kadar AZALIR', 'Rezervasyon tüketilir', 'Fatura toplamı kadar ARTAR', 'Satış ve KDV yevmiyesi'],
          ['Siparişi iptal et', 'Değişmez', 'Sevk edilmemiş miktar kadar ARTAR (rezerv serbest)', '—', '—'],
        ],
      },
    ],
    settings: [
      { name: 'Risk Limiti Aşıldığında', where: 'Kontrol Paneli > Satış & Pazarlama', effect: 'Onay sırasında müşterinin limitinin aşılması durumunda izin / uyarı / engel.' },
      { name: 'Negatif Stok Politikası', where: 'Kontrol Paneli > Stok & Depo', effect: 'Kullanılabilir stok yetersizse onayın engellenmesi veya izin verilmesi.' },
    ],
    links: [
      {
        title: 'Akıştaki komşu ekranlar',
        items: [
          { label: 'Teklif Listesi', to: '/sales/offers', note: 'Sipariş tekliften "Belge Çağır" ile veya teklifte "Siparişe Dönüştür" ile gelir.' },
          { label: 'İrsaliye Listesi', to: '/sales/delivery-notes', note: 'Sevk belgesi; sipariş buraya dönüşür.' },
          { label: 'Giden Faturalar', to: '/sales/invoices', note: 'Fatura; siparişten veya irsaliyeden gelir.' },
          { label: 'Anlık Stok Durumu', to: '/inventory/reports/current-status', note: 'Fiili stok, taahhüt (rezerve) ve kullanılabilir stok burada görülür.' },
        ],
      },
    ],
    glossary: [
      { term: 'Rezervasyon (taahhüt)', meaning: 'Siparişteki ürünün depoda tutulup başka satışa kapatılması. Fiili stok değişmez, kullanılabilir stok = fiili stok − rezerve.' },
      { term: 'Kısmi sevk / fatura', meaning: 'Siparişin bir bölümünün önce gönderilip faturalanması; kalan miktar için ayrı irsaliye/fatura kesilir.' },
    ],
    warnings: ['Onaylanan sipariş elle düzenlenemez; değişiklik için iptal edip yeniden oluşturun.', 'Sevk edilen veya faturalanan miktar sipariş miktarını aşamaz.'],
  },
  {
    route: '/sales/orders/new',
    alsoRoutes: ['/sales/orders/:id/edit', '/sales/orders/:id'],
    title: 'Sipariş Formu (Yeni / Düzenle / İncele)',
    summary: [
      'Müşteri siparişini kaydettiğiniz formdur. Ürünleri, miktarları, fiyatları ve teslim tarihini girersiniz. Yalnızca Taslak sipariş düzenlenebilir. Kaydedince sipariş onaya gönderilir; stok rezervasyonu siparişi ONAYLADIĞINIZDA (listeden) başlar.',
      'Ürün satırında "Fiili Stok / Taahhüt / Kullanılabilir / Beklenen Tedarik" sütunlarını görürsünüz: o ürünün depoda ne kadar olduğunu, başka siparişlere ne kadarının ayrıldığını ve yeni sipariş için ne kadarının kaldığını gösterir.',
    ],
    steps: [
      'Müşteriyi seçin (plasiyer, ödeme tipi ve para birimi müşteriden gelir). Çıkış deposunu seçin (zorunlu).',
      'Sipariş Tarihini ve Vaat Edilen Teslim Tarihini girin (teslim tarihi sipariş tarihinden önce olamaz). Müşterinin kendi sipariş numarası varsa "Müşteri Sipariş / PO No"ya yazın.',
      'Ürünleri ekleyin: ürünü seçince stok durumu görünür; miktarı, fiyatı ve iskontoları girin. "Belge Çağır (Onaylı Teklifler)" ile onaylı bir teklifin kalemlerini de alabilirsiniz.',
      'Kaydedin. Sipariş onaya gönderilir; onay ve rezervasyon listeden yapılır.',
    ],
    buttons: [
      { name: 'Kaydet', effect: 'Siparişi kaydeder ve onaya gönderir; onaya gönderme başarısız olursa Taslak olarak güvende kalır.' },
      { name: '🔗 Belge Çağır (Onaylı Teklifler)', effect: 'Bu müşterinin onaylı tekliflerinden kalemleri siparişe aktarır; teklif siparişe bağlanır.' },
      { name: '+ Kalem Ekle', effect: 'Yeni ürün satırı ekler.' },
    ],
    fields: [
      { name: 'Müşteri *, Depo *', meaning: 'Siparişin sahibi ve rezervasyonun yapılacağı depo.' },
      { name: 'Sipariş Tarihi *, Vaat Edilen Teslim Tarihi', meaning: 'Teslim tarihi sipariş tarihinden önce olamaz.' },
      { name: 'Müşteri Sipariş / PO No', meaning: 'Müşterinin kendi belge numarası; faturada referans olarak kullanılabilir.' },
      { name: 'Fiili Stok', meaning: 'Depoda şu an fiziksel olarak bulunan miktar.' },
      { name: 'Taahhüt', meaning: 'Onaylı başka siparişlere ayrılmış miktar.' },
      { name: 'Kullanılabilir', meaning: 'Fiili stok − taahhüt: yeni siparişe verebileceğiniz miktar.' },
      { name: 'Beklenen Tedarik', meaning: 'Satın alma siparişiyle yolda olan miktar.' },
      { name: 'Sipariş Mik., Birim Fiyat, KDV %, İsk.', meaning: 'Sipariş edilen miktar ve fiyat bilgileri; net tutar iskontolar düşülerek hesaplanır.' },
    ],
    warnings: ['Depo seçmeden sipariş kaydedilemez.', 'Kullanılabilir stoktan fazla sipariş girerseniz onay aşamasında (ayara göre) engellenebilir.'],
  },
  {
    route: '/sales/delivery-notes',
    title: 'İrsaliye Listesi (Giden / Gelen İrsaliyeler)',
    summary: [
      'İrsaliye, malın bir yerden bir yere fiilen taşındığını gösteren sevk belgesidir. Giden irsaliye satışta malın müşteriye gönderildiğini, gelen irsaliye alışta tedarikçiden mal geldiğini kaydeder. İrsaliye ONAYLANDIĞINDA stok hareketi oluşur: giden irsaliyede depodaki stok azalır, gelen irsaliyede artar.',
      'e-İrsaliye mükellefiyseniz irsaliye GİB’e gönderilir ve alıcının kabulü izlenir. Sonradan irsaliye/irsaliyeler faturaya çevrilir; bu sırada stok ikinci kez düşmez.',
    ],
    whenToUse: [
      'Sipariş edilen malı müşteriye göndermeden önce sevk belgesi kesmek için.',
      'Faturadan önce malı çıkarıp faturayı dönem sonunda toplu kesmek istediğinizde.',
      'e-İrsaliyenin GİB ve alıcı tarafındaki durumunu izlemek için.',
    ],
    steps: [
      '"+ İrsaliye Oluştur" ile formu açın (veya siparişten "İrsaliyeye Dönüştür" yapın); müşteri, depo, ürün, miktar ile araç ve şoför bilgilerini girin.',
      'Satırdaki "Kaydet" ile onaya gönderin, sonra "Onayla" deyin: stok bu anda düşer.',
      'e-İrsaliye mükellefiyseniz "GİB’e Gönder", ardından "Sorgula" ile sonucu alın. Alıcı teslimde eksik/kırık bildirirse durum "Kısmi Onaylandı" olabilir; "Eksik/Hata Listesini Gör" ile nedenini okuyun.',
      'Faturayı "Faturalaştır" ile kesin; birden çok irsaliyeyi "Tek Faturada Birleştir" veya "Her Birini Ayrı Faturalandır" diyerek seçebilirsiniz. Dönem sonunda toplu faturalama için "Dönem Sonu Toplu Faturalama".',
    ],
    flow: {
      title: 'İrsaliye durumları',
      steps: [
        { label: 'Taslak', note: 'Düzenlenebilir' },
        { label: 'Kaydedildi', note: 'Onay bekler (stok etkisiz)' },
        { label: 'Onaylandı', note: 'Stok düşer/artar' },
        { label: 'GİB’e Gönder', note: 'e-İrsaliye XML’i' },
        {
          label: 'GİB / Alıcı sonucu',
          alt: [
            { label: 'GİB Onayladı', tone: 'ok' },
            { label: 'Kısmi Onaylandı', note: 'Alıcı eksik/kırık bildirdi', tone: 'warn' },
            { label: 'GİB Reddetti', tone: 'end' },
          ],
        },
        { label: 'Faturalaştırıldı', note: 'Faturaya çevrildi' },
      ],
    },
    buttons: [
      { name: '+ İrsaliye Oluştur', effect: 'Boş irsaliye formu açar (Giden veya Gelen sekmesine göre).' },
      { name: 'Kaydet (satırda)', effect: 'Taslağı onaya gönderir; stok henüz değişmez.' },
      { name: 'Onayla', effect: 'İrsaliyeyi onaylar ve stok hareketini uygular. Bağlı sipariş varsa rezervasyon çözülür ve "sevk edilen miktar" artar.' },
      { name: 'Reddet / Taslağa Geri Al', effect: 'Onay bekleyen veya onaylanmış irsaliyeyi Taslağa döndürür; onaylanmışsa stok ters kayıtla geri alınır.' },
      { name: 'GİB’e Gönder / Tekrar Gönder', effect: 'e-İrsaliye XML’ini entegratöre iletir; hata olursa "Hata Alındı" görünür ve yeniden denenir.' },
      { name: 'Sorgula', effect: 'GİB/alıcı sonucunu entegratörden çeker.' },
      { name: 'Faturalaştır / Kabul Edileni Faturalaştır', effect: 'İrsaliyeyi satış (veya alış) faturasına çevirir. Kısmi kabul varsa yalnızca alıcının kabul ettiği miktar faturalanır.' },
      { name: 'Dönem Sonu Toplu Faturalama', effect: 'Seçtiğiniz dönemdeki faturalanmamış irsaliyeleri toplu olarak faturalar.' },
      { name: 'İptal Et', effect: 'Yalnızca açık (faturalanmamış) irsaliye iptal edilir; stok geri alınır. Kısmen bile faturalanmış irsaliye tamamen iptal edilemez.' },
      { name: 'Kopyala / Yenile', effect: 'İrsaliyeden yeni bir taslak üretir.' },
      { name: 'e-Belge Gör', effect: 'GİB onaylı irsaliyenin resmî görünümü.' },
    ],
    fields: [
      { name: 'İrsaliye No / GİB Belge No', meaning: 'Sistem numarası ve GİB’in verdiği resmî numara.' },
      { name: 'Cari, Tarih, Fiili Sevk', meaning: 'Alıcı/satıcı, düzenleme tarihi ve malın fiilen yola çıktığı tarih.' },
      { name: 'Araç Plakası', meaning: 'Taşıyıcı araç; e-İrsaliyede zorunludur.' },
      { name: 'Durum', meaning: 'Yukarıdaki akıştaki aşama.' },
      { name: 'Fatura Durumu', meaning: 'İrsaliyenin faturalanıp faturalanmadığı.' },
    ],
    tables: [
      {
        title: 'İşlem yapınca nereler etkilenir? Ne artar, ne azalır?',
        headers: ['İşlem', 'Stok', 'Diğer'],
        rows: [
          ['Kaydet', '—', 'Sadece durum'],
          ['Onayla (giden irsaliye)', 'Depoda AZALIR', 'Bağlı siparişte rezervasyon çözülür, "sevk edilen" artar; müşteri bakiyesi/muhasebe değişmez (fatura kesilince oluşur)'],
          ['Onayla (gelen irsaliye)', 'Depoda ARTAR', 'Bağlı satın alma siparişinde "yolda" azalır, "teslim alınan" artar'],
          ['Taslağa geri al / İptal', 'Stok ters kayıtla geri döner', 'Sipariş bağlantısı geri alınır'],
          ['Faturalaştır', 'Değişmez (ikinci kez düşmez)', 'İrsaliye "Faturalaştırıldı" olur; fatura onayında bakiye ve muhasebe oluşur'],
        ],
      },
    ],
    settings: [
      { name: 'Stok Düşme Anı', where: 'Kontrol Paneli > Satış & Pazarlama', effect: '"İrsaliye kesildiğinde" seçiliyse stoğu irsaliye düşürür, fatura düşürmez.' },
      { name: 'Açık İrsaliye Aktif mi?', where: 'Kontrol Paneli > Satış & Pazarlama', effect: 'Faturasız (açık) irsaliye kesme akışını açar/kapatır.' },
      { name: 'İrsaliye Faturalandırma Süresi', where: 'Kontrol Paneli > Satış & Pazarlama', effect: 'Açık bir irsaliyenin en geç kaç günde faturaya dönüştürülmesi gerektiği.' },
    ],
    links: [
      {
        title: 'Akıştaki komşu ekranlar',
        items: [
          { label: 'Sipariş Listesi', to: '/sales/orders', note: 'İrsaliye siparişten üretilir.' },
          { label: 'Giden Faturalar', to: '/sales/invoices', note: 'İrsaliyeler faturaya dönüşür.' },
          { label: 'Stok Hareketleri', to: '/inventory/reports/movements', note: 'Onayda stok hareketi burada görünür.' },
          { label: 'Şoför ve Araç Listesi', to: '/inventory/drivers', note: 'Formda seçilebilen şoför/araç kayıtları.' },
        ],
      },
    ],
    glossary: [
      { term: 'e-İrsaliye', meaning: 'İrsaliyenin elektronik ortamda GİB’e iletilmesi; belirli ciro üstü mükellefler için zorunludur.' },
      { term: 'Faturalaştırıldı', meaning: 'İrsaliyenin bir faturaya bağlandığı durum; artık iptal edilemez.' },
    ],
    warnings: ['Faturalanmış irsaliyeyi iptal edemezsiniz; önce ilgili faturayı iptal edin.', 'Farklı müşteri, para birimi veya depodaki irsaliyeler birleştirilerek faturalanamaz.'],
  },
  {
    route: '/sales/delivery-notes/form',
    title: 'İrsaliye Formu (Yeni / Düzenle)',
    summary: [
      'Malın sevkini kaydettiğiniz formdur. Müşteri (veya gelen irsaliyede tedarikçi), depo, ürünler ve taşıma bilgilerini (araç, şoför, taşıyıcı) girersiniz. Bu bilgiler e-İrsaliye XML’ine aynen taşınır. Yalnızca Açık (onaylanmamış) irsaliye düzenlenebilir.',
    ],
    steps: [
      'Müşteriyi ve depoyu seçin; sevkiyat adresini belirleyin.',
      '"Lojistik, Araç ve Sürücü Bilgileri"nde şoförü seçin (veya adını yazın), araç plakasını, taşıyıcı firma adını ve VKN/TCKN\'sini girin.',
      'Ürün satırlarını ekleyin; lot/seri takipli ürünlerde parti veya seri numarasını seçin.',
      'Gerekiyorsa "e-Belge / Gelişmiş Bilgiler"i açıp dorse plakası, kap adedi, taşıma şekli ve teslim alan bilgilerini girin.',
      '"İrsaliyeyi Kaydet" deyin. Onay ve stok hareketi listeden yapılır.',
    ],
    buttons: [
      { name: 'İrsaliyeyi Kaydet / Değişiklikleri Kaydet', effect: 'İrsaliyeyi kaydeder ve onaya gönderir; stok henüz değişmez.' },
      { name: '🔗 Belge Çağır', effect: 'Siparişlerden kalemleri irsaliyeye aktarır.' },
      { name: '+ 2. Şoför Ekle', effect: 'İkinci şoför bilgisi ekler (e-İrsaliye gerektiriyorsa).' },
    ],
    fields: [
      { name: 'Müşteri / Tedarikçi *', meaning: 'Belgenin tarafı (giden irsaliyede müşteri, gelen irsaliyede tedarikçi). Şirketler için 10 haneli VKN girmelisiniz.' },
      { name: 'Depo *', meaning: 'Stoğun düşeceği (giden) veya gireceği (gelen) depo.' },
      { name: 'Şoför, Araç Plakası, Taşıyıcı', meaning: 'Taşıma bilgisi; e-İrsaliyede zorunlu alanlar.' },
      { name: 'Konsinye Sevkiyat', meaning: 'İşaretlenirse mal müşteride emanet stok olarak izlenir; satışı sonradan "Konsinye Sat" ile faturalanır.' },
      { name: 'Ürün, Miktar, Birim Fiyat, İskonto, KDV', meaning: 'Sevk edilen mal ve bedeli; fatura bu bilgilerden oluşturulur.' },
      { name: 'Lot / Seri / SKT', meaning: 'Takipli ürünlerde partiler; son kullanma tarihi.' },
    ],
    warnings: ['Onaylandıktan sonra düzenlenemez; değişiklik için taslağa geri alın.'],
  },
  {
    route: '/sales/returns',
    title: 'Satış İadeleri',
    summary: ['Müşterinin size geri gönderdiği mallar için iade kayıtları. Müşteri iade faturasını kendisi düzenler: e-fatura olarak geliyorsa Gelen e-Belgeler ekranından içe aktarınca burada taslak iade oluşur. Yeni iade Giden Faturalar listesinde "İade Et" ile de açılır.'],
    steps: ['Taslak iadeyi kontrol edip "Onayla": stok geri girer, müşteri bakiyesi azalır, satış yevmiyesinin tersi atılır.'],
    buttons: [{ name: 'Onayla', effect: 'Stok girişi ve 610/KDV/120 muhasebe kaydı.' }],
    warnings: ['İADE tipli giden fatura düzenlenemez/onaylanamaz; iade işlemleri bu ekranda yapılır.'],
  },
  {
    route: '/sales/returns/form',
    title: 'Satış İade Formu (İade Oluştur)',
    summary: [
      'Müşterinin daha önce aldığı ve GİB’de kesinleşmiş bir faturadaki malı geri verdiğini kaydettiğiniz formdur. Bu ekrana faturayı açıp "İade Et" simgesiyle gelinir; orijinal fatura ve kalemleri hazır gelir. İade ONAYLANDIĞINDA stok geri artar, müşterinin bakiyesi düşer ve satış ile maliyet yevmiyesinin tersi otomatik atılır.',
    ],
    whenToUse: ['Müşteri malı iade ettiğinde.', 'Hasarlı, hatalı veya eksik teslim nedeniyle kısmi iade yapıldığında.'],
    steps: [
      'Giden Faturalar listesinde ilgili faturanın satırında "İade Et"e basın; bu form orijinal faturayla açılır.',
      'İade tarihini ve nedenini girin. Her kalemde "İade Edilecek Miktar"ı yazın (en fazla satılan miktar − önceki iadeler).',
      'Lot/seri takipli ürünlerde iade edilen parti/seriyi seçin.',
      '"İadeyi Kaydet" deyin (iade Taslak olur), ardından "Onayla (Muhasebe Kaydı Oluştur)" ile onaylayın.',
    ],
    buttons: [
      { name: 'İadeyi Kaydet', effect: 'İadeyi Taslak olarak kaydeder; stok ve muhasebe henüz değişmez.' },
      { name: 'Onayla (Muhasebe Kaydı Oluştur)', effect: 'İadeyi kesinleştirir: stoğa giriş, cari bakiye düşüşü ve yevmiye kaydı tek işlemde yapılır.' },
    ],
    fields: [
      { name: 'Orijinal Fatura No / Tarih / Cari / VKN', meaning: 'İade edilen faturanın bilgileri; değiştirilemez.' },
      { name: 'İade Tarihi, Neden', meaning: 'İadenin tarihi ve gerekçesi.' },
      { name: 'Satılan Miktar / Önceki İade', meaning: 'Faturada satılan miktar ve daha önce iade edilenler; kalan iade hakkını hesaplar.' },
      { name: 'İade Edilecek Miktar', meaning: 'Şimdi iade edilen miktar; satılan miktardan fazla olamaz.' },
      { name: 'Birim Fiyat, KDV %, İade Tutarı', meaning: 'Orijinal faturadan gelir, değiştirilemez; iade tutarı buna göre hesaplanır.' },
    ],
    tables: [
      {
        title: 'İade onaylanınca ne olur? Ne artar, ne azalır?',
        headers: ['Nereye bakıyoruz', 'Etki'],
        rows: [
          ['Stok', 'İade edilen miktar kadar ARTAR (ürünün gerçek maliyetiyle girer, satış fiyatıyla değil)'],
          ['Müşteri bakiyesi', 'İade tutarı kadar AZALIR'],
          ['Yevmiye', 'Satış (600) ve KDV (391) kaydının tersi; maliyet (621/153) tersi de atılır'],
        ],
      },
    ],
    settings: [
      { name: 'Satış İade Belge Modu', where: 'Kontrol Paneli > Satış & Pazarlama', effect: 'İadenin ayrı bir iade belgesi mi (Alacak Dekontu) yoksa negatif fatura mı olarak işleneceğini belirler.' },
    ],
    links: [
      {
        title: 'İlgili ekranlar',
        items: [
          { label: 'Giden Faturalar', to: '/sales/invoices', note: 'İade buradan başlatılır; iade sonrası satırda iade satırı görünür.' },
          { label: 'Stok Hareketleri', to: '/inventory/reports/movements', note: 'İade girişi burada görünür.' },
          { label: 'Yevmiye Fiş Listesi', to: '/accounting/journal-entries', note: 'İade yevmiyesi burada görünür.' },
        ],
      },
    ],
    warnings: ['Satılan miktardan fazla iade yapılamaz.', 'Onaylanan iade geri alınamaz; hata varsa ilgili belgeyi muhasebe ile birlikte düzeltin.'],
  },
]
