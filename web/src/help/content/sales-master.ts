import type { HelpEntry } from '../types'

export const SALES_MASTER_PAGES: HelpEntry[] = [
  {
    route: '/sales/customers',
    title: 'Müşteri Listesi',
    summary: [
      'Bu sayfa, mal veya hizmet sattığınız tüm müşterilerin (cari hesapların) listesidir. Satış sürecinin başlangıcıdır: teklif, sipariş, irsaliye ve fatura hep bir müşteriye kesilir. Müşterinin bakiyesi, risk limiti, vadesi ve muhasebe hesabı burada tutulur.',
      'Listeden bir müşterinin ne kadar borçlu olduğunu, ne kadar daha satış yapabileceğinizi (kullanılabilir limit) ve en son ne zaman işlem yaptığını görürsünüz.',
    ],
    whenToUse: [
      'Yeni bir müşteriyle çalışmaya başladınız ve onu sisteme kaydetmek istiyorsunuz.',
      'Bir müşterinin bakiyesine, limitine veya vadesine bakmak istiyorsunuz.',
      'Müşteri bilgilerini (adres, vergi dairesi, iletişim) güncellemek veya artık çalışmadığınız müşteriyi pasife almak istiyorsunuz.',
    ],
    steps: [
      'Yeni müşteri için sağ üstteki "+ Ekle" düğmesine basın (form için o sayfanın başlığındaki (i)\'ye bakın).',
      'Aramak için üstteki kutuya ünvan, cari kodu veya VKN yazın. "E-Fatura Tipi", "Varsayılan Para Birimi", "Durum" süzgeçleriyle listeyi daraltın; daha fazlası için "Diğer Filtreler".',
      'Satırdaki kalem simgesiyle müşteriyi düzenleyin, çöp kutusuyla silin. Bakiyesi veya hareketi olan müşteri silinirken sistem sizden onay ister veya şirket ayarınıza göre engeller.',
    ],
    buttons: [
      { name: '+ Ekle', effect: 'Boş müşteri formunu açar. Kaydedilince müşteri hemen fatura, sipariş ve tahsilat ekranlarında seçilebilir olur.' },
      { name: 'İşlemler (üstte)', effect: 'Listeyi Excel\'e aktarma, Excel\'den toplu müşteri yükleme ve örnek şablon indirme menüsü.' },
      { name: 'Düzenle / Sil (satırda)', effect: 'Düzenle formu açar. Sil, müşteriyi kalıcı kaldırır; faturası veya bakiyesi olan müşteri için önce onay sorulur (Kontrol Paneli\'ndeki "Bakiyeli Müşteri Silinmek İstendiğinde" ayarına göre uyarı, izin veya engel).' },
      { name: 'Sütun ayarı (⚙) ve sabitleme (📌)', effect: 'Hangi sütunların görüneceğini seçer; sabitlenen sütunlar yatay kaydırmada sabit kalır.' },
    ],
    fields: [
      { name: 'Cari Kodu', meaning: 'Müşterinin benzersiz kodu. Boş bırakırsanız sistem numaratöre göre (ör. MUS-000001) kendisi verir.' },
      { name: 'Ünvan', meaning: 'Faturada görünen ticari ünvan veya ad soyad.' },
      { name: 'E-Fatura Tipi', meaning: 'E-FATURA (e-Fatura mükellefi) veya E-ARŞİV. Faturanın hangi senaryoyla kesileceğini belirler.' },
      { name: 'VKN/TCKN, Vergi Dairesi', meaning: 'Vergi kimliği; faturada zorunludur. Sistem VKN (10 hane) ve TCKN (11 hane) geçerliliğini kontrol eder.' },
      { name: 'Güncel Bakiye (TL)', meaning: 'Müşterinin size olan güncel borcu. Fatura onaylanınca artar, tahsilat girilince azalır.' },
      { name: 'Kredi Limiti / Kullanılabilir Limit', meaning: 'Müşteriye en fazla ne kadar vadeli satış yapabileceğiniz ve bunun ne kadarının henüz kullanılmadığı.' },
      { name: 'Ödeme Vadesi', meaning: 'Standart ödeme gün sayısı. Faturada vade tarihi bu güne göre önerilir.' },
      { name: 'Müşteri Grubu', meaning: 'Müşterinin segmenti; fiyat listeleri, raporlar ve muhasebe hesabı eşleştirmesi grup bazında çalışabilir.' },
      { name: 'Satış Temsilcisi', meaning: 'Bu müşteriden sorumlu plasiyer; prim ve performans raporlarında kullanılır.' },
      { name: 'Durum', meaning: 'Aktif / Pasif. Pasif müşteri yeni belgelerde seçilemez.' },
      { name: 'Son İşlem Tarihi', meaning: 'Müşteriyle yapılan en son ticari işlemin tarihi.' },
    ],
    tables: [
      {
        title: 'Hangi işlem müşteri bakiyesini nasıl etkiler?',
        headers: ['İşlem', 'Müşteri bakiyesi'],
        rows: [
          ['Satış faturası onaylanır', 'Fatura toplamı kadar ARTAR'],
          ['Tahsilat girilir (Finans)', 'Tahsilat tutarı kadar AZALIR'],
          ['Fatura iptal edilir veya GİB reddeder', 'Fatura tutarı kadar AZALIR (geri alınır)'],
          ['İade faturası onaylanır', 'İade tutarı kadar AZALIR'],
          ['Peşin fatura', 'Onayda artar, aynı anda tahsilat girildiği için net değişmez'],
        ],
      },
    ],
    settings: [
      { name: 'Risk Limiti Aşıldığında', where: 'Kontrol Paneli > Satış & Pazarlama', effect: 'Sipariş veya fatura onayında müşterinin borcu limiti aşarsa izin verilir, uyarılır veya engellenir.' },
      { name: 'Bakiyeli Müşteri Silinmek İstendiğinde', where: 'Kontrol Paneli > Satış & Pazarlama', effect: 'Bakiyesi olan müşterinin silinmesine izin verme / uyarma / engelleme.' },
    ],
    links: [
      {
        title: 'Bu ekrandaki müşteriler nerede kullanılır?',
        items: [
          { label: 'Teklif Listesi', to: '/sales/offers', note: 'Teklif bir müşteriye hazırlanır.' },
          { label: 'Sipariş Listesi', to: '/sales/orders', note: 'Sipariş onayında risk limiti kontrol edilir.' },
          { label: 'Giden Faturalar', to: '/sales/invoices', note: 'Fatura onayında bakiye artar.' },
          { label: 'Tahsilat/Ödeme Giriş Listesi', to: '/finance/transactions', note: 'Tahsilat müşteri bakiyesini düşürür.' },
          { label: 'Müşteri Alacak ve Yaşlandırma Raporu', to: '/finance/reports/customer-aging', note: 'Bakiyelerin vade durumuna göre dökümü.' },
          { label: 'Müşteri Grup Listesi', to: '/sales/settings/customer-groups', note: 'Müşterileri gruplandırdığınız kurulum ekranı.' },
        ],
      },
    ],
    warnings: [
      'VKN/TCKN yanlış girilirse e-Fatura GİB tarafından reddedilebilir; kaydetmeden önce kontrol edin.',
      'Pasife aldığınız müşterinin geçmiş belgeleri ve bakiyesi silinmez; sadece yeni işlem yapılamaz.',
    ],
  },
  {
    route: '/sales/customers/new',
    alsoRoutes: ['/sales/customers/:id/edit'],
    title: 'Müşteri Formu (Yeni / Düzenle)',
    summary: [
      'Bu form, bir müşterinin tüm bilgilerini girdiğiniz veya güncellediğiniz yerdir: ünvan, vergi kimliği, e-Fatura durumu, adresler, iletişim kişileri, banka hesapları, risk limiti, vade ve muhasebe hesabı. Burada girdiğiniz bilgiler faturalara, e-Fatura XML\'ine ve muhasebe kayıtlarına otomatik taşınır.',
      'Kırmızı yıldızlı (*) alanlar zorunludur. Bölüm başlıklarının yanındaki (i) simgeleri o bölümü ayrıca açıklar.',
    ],
    whenToUse: [
      'Yeni bir müşteriyi sisteme eklerken.',
      'Müşterinin adresi, vergi dairesi, limiti veya vadesi değiştiğinde.',
      'Müşteriyi e-Fatura mükellefi olarak işaretlemek veya kaldırmak için.',
    ],
    steps: [
      '"Genel Bilgiler"de ünvanı, VKN/TCKN\'yi ve vergi dairesini girin; müşteri e-Fatura mükellefi ise "e-Fatura Mükellefi"ni, değilse e-Arşiv\'i işaretleyin. Müşteri Grubu ve Plasiyer\'i seçin.',
      '"Muhasebe Hesap Bağlantısı"nda müşterinin 120\'li muhasebe hesabını seçin (grup için eşleştirme tanımlıysa otomatik gelir).',
      '"Finans & Banka"da Risk Limiti, Para Birimi ve Ödeme Vadesi (gün) girin.',
      '"Adres Bilgileri"ne en az bir adres ekleyin; Fatura ve Sevkiyat için ayrı varsayılan adres seçebilirsiniz.',
      'İsterseniz iletişim kişilerini ve banka hesaplarını ekleyin, ardından "Kaydet" deyin.',
    ],
    buttons: [
      { name: 'Kaydet', effect: 'Müşteriyi kaydeder ve listeye döner. Zorunlu alan eksikse hangisi olduğunu bildirir. Hesap kodu, cari hesap eşleştirmesine de işlenir.' },
      { name: 'Vazgeç', effect: 'Hiçbir değişiklik kaydetmeden listeye döner.' },
      { name: 'Adres / Kişi / Banka ekle', effect: 'İlgili bölüme yeni satır ekler. Adres için başlık ve açık adres zorunludur; kişi için ad soyad zorunludur.' },
    ],
    fields: [
      { name: 'Ticaret Ünvanı / Ad Soyad *', meaning: 'Faturada görünen ad. "<" veya ">" karakteri içeremez.' },
      { name: 'VKN / TCKN *', meaning: 'Vergi no (10 hane) veya TC kimlik no (11 hane); doğrulama algoritmasına uymayan numara kabul edilmez.' },
      { name: 'Vergi Dairesi *', meaning: 'Muhasebe > Kurulum > Vergi Daireleri listesinden seçilir.' },
      { name: 'e-Fatura / e-Arşiv Mükellefi', meaning: 'Bu iki seçim faturanın senaryosunu belirler: e-Fatura mükellefine Temel/Ticari fatura, değilse e-Arşiv fatura kesilir.' },
      { name: 'Müşteri Grubu', meaning: 'Müşteriyi segmentler; fiyat listesi ve raporlarda grup bazlı çalışılır.' },
      { name: 'Plasiyer Kodu *', meaning: 'Bu müşteriden sorumlu satış temsilcisi (Satış > Plasiyer Listesi).' },
      { name: 'Muhasebe Hesap Kodu *', meaning: 'Cari bakiyenin muhasebedeki karşılığı (120.xx). Bölüm (i)\'sine bakın.' },
      { name: 'KEP, MERSİS, Ticaret Sicil, Bölge, Satış Kanalı', meaning: 'İsteğe bağlı resmî ve sınıflandırma bilgileri; e-Dönüşüm belgelerinde ve raporlarda kullanılır.' },
      { name: 'Risk Limiti', meaning: 'En fazla vadeli satış tutarı. Negatif olamaz. Aşılırsa sipariş/fatura onayı şirket ayarına göre engellenir veya uyarılır.' },
      { name: 'Para Birimi', meaning: 'Müşterinin varsayılan işlem para birimi.' },
      { name: 'Ödeme Vadesi (Gün)', meaning: 'Faturada vade tarihi bu gün sayısına göre otomatik önerilir.' },
      { name: 'Aktif', meaning: 'Kapatırsanız müşteri yeni belgelerde seçilemez.' },
    ],
    links: [
      {
        title: 'Bu forma veri getiren ekranlar',
        items: [
          { label: 'Müşteri Grup Listesi', to: '/sales/settings/customer-groups', note: 'Grup seçenekleri.' },
          { label: 'Plasiyer Listesi', to: '/sales/representatives', note: 'Plasiyer seçenekleri.' },
          { label: 'Vergi Daireleri', to: '/accounting/setup/tax-offices', note: 'Vergi dairesi listesi.' },
          { label: 'Tek Düzen Hesap Planı', to: '/accounting/chart-of-accounts', note: 'Muhasebe hesap kodu seçenekleri.' },
        ],
      },
      {
        title: 'Kaydedilen müşteriden etkilenen ekranlar',
        items: [
          { label: 'Müşteri Listesi', to: '/sales/customers', note: 'Müşteri listede görünür.' },
          { label: 'Fatura, Sipariş, Teklif formları', to: '/sales/invoices', note: 'Müşteri bu belgelerde seçilebilir olur; adres, vade, limit oradan okunur.' },
        ],
      },
    ],
    warnings: [
      'Kayıt sırasında sunucu tarafında da doğrulama yapılır: VKN/TCKN geçersizse, ünvan yasak karakter içeriyorsa veya hesap kodu boşsa kayıt reddedilir.',
      'Aynı VKN ile ikinci müşteri açmadan önce listede aratın; mükerrer müşteri bakiyeleri ikiye böler.',
    ],
  },
  {
    route: '/sales/representatives',
    title: 'Plasiyer Listesi (Satış Temsilcileri)',
    summary: [
      'Plasiyer, müşteri ziyaret edip satış yapan satış temsilcisidir. Bu liste plasiyerleri tutar; müşterilere, tekliflere, siparişlere ve faturalara atanır, prim hesabı ve performans raporları buna göre çalışır.',
    ],
    whenToUse: ['Yeni bir satış temsilcisi eklemek veya çalışmayan birini pasife almak için.', 'Bir plasiyerin kodunu, bölgesini, prim oranını görmek için.'],
    steps: [
      '"+ Yeni Plasiyer Ekle" ile forma girin (form için o sayfanın (i)\'sine bakın).',
      'Ad, soyad, telefon veya bölgeye göre aratın; satırdan düzenleyin veya silin.',
    ],
    buttons: [
      { name: '+ Yeni Plasiyer Ekle', effect: 'Boş plasiyer formunu açar.' },
      { name: 'Düzenle / Sil', effect: 'Plasiyeri günceller veya kaldırır. Müşteri/belgede kullanılan plasiyer silinmek yerine pasife alınmalıdır.' },
    ],
    fields: [
      { name: 'Plasiyer Kodu', meaning: 'Benzersiz kod (ör. PLS-001).' },
      { name: 'Ad Soyad', meaning: 'Temsilcinin adı.' },
      { name: 'Tip', meaning: 'Bordrolu (şirket çalışanı) veya Acente (dışarıdan çalışan).' },
      { name: 'Telefon, E-posta, Bölge', meaning: 'İletişim ve sorumlu bölge.' },
      { name: 'Durum', meaning: 'Aktif / Pasif; pasif plasiyer yeni belgelerde seçilemez.' },
    ],
    links: [
      {
        title: 'Plasiyerler nerede kullanılır?',
        items: [
          { label: 'Müşteri Listesi', to: '/sales/customers', note: 'Her müşterinin bir plasiyeri vardır (zorunlu alan).' },
          { label: 'Teklif ve Sipariş', to: '/sales/orders', note: 'Belgelerde plasiyer seçilir; performans raporuna girer.' },
          { label: 'Müşteri Bazlı Satış Analizi', to: '/reports/b2b-sales-analysis', note: 'Plasiyer bazlı net ciro burada görülür.' },
        ],
      },
    ],
    warnings: ['Plasiyer kodu bir kez verildikten sonra değiştirilemez.'],
  },
  {
    route: '/sales/representatives/new',
    alsoRoutes: ['/sales/representatives/:id/edit'],
    title: 'Plasiyer Formu (Yeni / Düzenle)',
    summary: ['Satış temsilcisinin kimlik, iletişim ve prim bilgilerini girdiğiniz formdur. Kaydettiğinizde plasiyer müşteri kartlarında ve satış belgelerinde seçilebilir olur.'],
    steps: [
      '"Genel Bilgiler"de ad ve soyadı yazın (zorunlu; yalnızca harf ve boşluk). Plasiyer Kodunu boş bırakırsanız PLS-001 gibi otomatik verilir.',
      'Çalışma Statüsü olarak Bordrolu veya Acente seçin; TC/VKN girecekseniz 11 haneli TC (doğrulanır) veya 10 haneli VKN olmalı.',
      '"İletişim ve Bölge"de telefon, e-posta ve sorumlu bölgeyi girin.',
      '"Finans & Durum"da Prim Oranı (0-100 arası %) ve Aktif seçeneğini ayarlayıp kaydedin.',
    ],
    buttons: [
      { name: 'Kaydet', effect: 'Plasiyeri kaydeder ve listeye döner.' },
      { name: 'Vazgeç', effect: 'Kaydetmeden listeye döner.' },
    ],
    fields: [
      { name: 'Plasiyer Kodu', meaning: 'Boşsa otomatik üretilir; kayıttan sonra kimlik alanıdır, değiştirilemez. Aynı kod ikinci kez kullanılamaz.' },
      { name: 'Ad / Soyad *', meaning: 'Yalnızca harf ve boşluk içerebilir.' },
      { name: 'TC / VKN No', meaning: '11 haneli TC (MOD11 doğrulaması) veya 10 haneli VKN.' },
      { name: 'E-posta', meaning: 'Geçerli e-posta biçiminde olmalı.' },
      { name: 'Prim Oranı (%)', meaning: 'Satış performansına göre prim hesabında kullanılan oran; 0 ile 100 arasında.' },
    ],
    warnings: ['Ad, soyad, e-posta ve prim oranı sunucuda da doğrulanır; hatalıysa kayıt reddedilir ve nedeni ekranda görünür.'],
  },
  {
    route: '/sales/settings/customer-groups',
    title: 'Müşteri Grup Listesi',
    summary: [
      'Müşterilerinizi segmentlere ayırdığınız kurulum ekranıdır (ör. Toptan, Perakende, Kurumsal). Ana grup ve alt grup tanımlayabilirsiniz. Gruplar; müşteri kartında, fiyat listelerinde, raporlarda ve cari hesap eşleştirmesinde (hangi müşteri hangi 120 hesabına yazılacak) kullanılır.',
    ],
    whenToUse: ['Yeni bir müşteri segmenti eklemek istediğinizde.', 'Gruplara göre fiyat veya muhasebe hesabı ayırmak istediğinizde.'],
    steps: [
      'Yeni grup için ekleme düğmesini kullanın; "Grup Adı"nı yazın. Alt grup ise "Ana Grup Mu?" kutusunu kapatıp bağlı olduğu ana grubu seçin.',
      'Grup No kaydedince otomatik verilir. Satırdan düzenleyebilir veya silebilirsiniz.',
    ],
    fields: [
      { name: 'Grup No', meaning: 'Sistemin verdiği numara.' },
      { name: 'Grup Adı *', meaning: 'Grubun adı; zorunludur.' },
      { name: 'Tip', meaning: 'Ana Grup veya Alt Grup.' },
      { name: 'Üst Grup', meaning: 'Alt grubun bağlı olduğu ana grup (alt grup için zorunlu).' },
    ],
    links: [
      {
        title: 'Gruplar nerede kullanılır?',
        items: [
          { label: 'Müşteri Formu', to: '/sales/customers/new', note: 'Müşteriye grup atanır.' },
          { label: 'Cari Hesap Bağlantısı', to: '/accounting/setup/account-mappings', note: 'Gruba göre varsayılan 120 hesabı tanımlanır.' },
          { label: 'Müşteri Bazlı Satış Analizi', to: '/reports/b2b-sales-analysis', note: 'Segment bazlı ciro dağılımı.' },
        ],
      },
    ],
    warnings: ['Müşterisi olan bir grubu silmeden önce müşterileri başka gruba taşıyın.'],
  },
]
