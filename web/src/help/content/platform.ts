import type { HelpEntry } from '../types'

/** bkz. ISLETME_KURULUM_BULGULARI.md - şirket üstü (platform) paneli ekranları, ana uygulamanın
 * ekrana-özel yardım kuralına (bkz. types.ts yazım ilkesi) kadar hiç uymuyordu; hepsi COMMON_HELP
 * jenerik metnini gösteriyordu. Rotalar `App.tsx`teki `/platform/*` tanımlarıyla AYNI olmalı. */
export const PLATFORM_PAGES: HelpEntry[] = [
  {
    route: '/platform',
    title: 'Platform Panosu',
    summary: [
      'Platformdaki tüm şirketlerin (müşteri firmaların) tek bakışta durumunu gösteren özet panodur; yalnızca platform yöneticilerine (superadmin) açıktır. Bir şirketin İÇİNE girmeden sağlığını, kullanıcı etkinliğini ve e-Fatura kontör durumunu izlersiniz.',
      'SAĞLIK sütunu (Kritik/Riskli/İyi) o şirketin muhasebe hesap tanımları, KDV hesap bağlantısı ve entegrasyon durumuna göre otomatik hesaplanır; kırmızı bir satır o şirkette bir işlemin (fatura onayı vb.) tıkanabileceği anlamına gelir.',
    ],
    steps: ['Üstteki 5 kart sayısını genel sağlık taraması için kullanın (Kritik şirket, kullanmayan kullanıcı sayısı vb.).', 'Satıra tıklamadan önce "Sağlık" ve "Aktif·Pasif·Kullanmıyor" sütunlarına bakarak öncelik verin.', 'Ayrıntı ve düzenleme için Şirketler ekranına geçin (bu pano salt-okunurdur).'],
    fields: [
      { name: 'Şirketler (Aktif·Deneme·Askıda·Kapalı)', meaning: 'Yaşam döngüsü durumuna göre şirket sayıları.' },
      { name: 'Şu an aktif / Pasif / Kullanmıyor', meaning: 'Aktif = son 2 dakikada işlem yapan; Pasif = oturumu açık ama 2-30 dk hareketsiz; Kullanmıyor = hiç oturumu olmayan kullanıcı sayısı.' },
      { name: 'Sağlık', meaning: 'Kritik = temel muhasebe/KDV eşleştirmesi eksik; Riskli = kısmen eksik; İyi = tam yapılandırılmış.' },
      { name: 'Son 30 Gün Gönderilen', meaning: 'e-Fatura/e-Arşiv olarak GİB’e iletilen belge sayısı.' },
    ],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Şirketler', to: '/platform/companies', note: 'Şirket profili düzenleme ve yönetim buradadır.' }, { label: 'Platform Denetim İzi', to: '/platform/audit', note: 'Bu panodaki hareketlerin kaydı.' }] }],
  },
  {
    route: '/platform/companies',
    title: 'Şirketler (Platform Yönetimi)',
    summary: [
      'Platformdaki tüm müşteri şirketlerinin listesidir. Yeni bir şirket açıldığında sistem referans şirketinden (roller, hesap planı iskeleti, parametreler, numaratörler) otomatik kurulur ve ilk yöneticiye bir davet bağlantısı üretilir. Her şirketin verisi diğerlerinden tamamen ayrıdır (multi-tenant izolasyon).',
      'Bir satırdaki kalem simgesi o şirketin durum/paket/modül/kullanıcı/kontör ayarlarını yönettiğiniz "Yönet" ekranını açar; göz simgesi ise şirketin resmî profil bilgilerini (VKN, adres, IBAN, e-Defter bilgileri) düzenlediğiniz formu açar.',
    ],
    steps: ['"+ Yeni Şirket" ile kurulum sihirbazını başlatın (unvan, VKN, adres, ilk yönetici bilgisi).', 'Arama kutusu ve "e-Dönüşüm"/"Davet" süzgeçleriyle listeyi daraltın.', 'Profil düzenlemek için göz simgesine, durum/paket/kullanıcı yönetimi için kalem simgesine tıklayın.'],
    fields: [
      { name: 'E-DÖNÜŞÜM', meaning: 'Şirketin e-Fatura/e-Arşiv entegratör bağlantısının kurulu olup olmadığı (Yapılandırılmadı = hiçbir entegrasyon tanımlı değil).' },
      { name: 'DAVET', meaning: 'İlk yönetici davetinin durumu: Bekliyor, Kabul Edildi, Süresi Doldu.' },
      { name: 'KULLANICI', meaning: 'Şirkete üye kullanıcı sayısı.' },
    ],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Yeni Şirket Sihirbazı', to: '/platform/companies/new', note: 'Kurulum adımları.' }, { label: 'Şirket Yönet', note: 'Durum/paket/kullanıcı/kontör - satırdaki kalem simgesi.' }] }],
    warnings: ['Şirket verileri birbirinden bağımsızdır; bir şirketteki kullanıcı başka bir şirketin verisini göremez.', 'VKN/unvan gibi resmî bilgileri değiştirmeden önce mali müşavire danışın - bu bilgiler GİB belgelerinde kullanılır.'],
  },
  {
    route: '/platform/companies/new',
    title: 'Yeni Şirket Kurulumu',
    summary: 'Platforma yeni bir müşteri şirketi eklediğiniz çok adımlı sihirbazdır: Firma Kimliği, Adres & İletişim, Finansal, Paket & Şablon, İlk Yönetici, Özet ve Onay. Şirket, hesap planı hariç (bunu şirket kendisi Excel ile içe aktararak kurar) tüm standart rollerle, parametrelerle ve numaratörlerle hazır açılır; ayrıca kuruluş yılının Mali Yılı otomatik OPEN olarak açılır.',
    steps: ['Her adımı doldurup "İleri" ile ilerleyin; "Özet" adımında bilgileri kontrol edip "Şirketi Oluştur"a basın.', 'Oluşturma sonrası ekrana gelen davet bağlantısını kopyalayıp ilk yöneticiye iletin (SMTP kurulu değilse otomatik e-posta gitmez).'],
    fields: [
      { name: 'Şirket Türü', meaning: 'ŞAHIS/LİMİTED/ANONİM vb. - Mali Yıl kapanışında Kurumlar Vergisi karşılığının otomatik ayrılıp ayrılmayacağını belirler (ŞAHIS için ayrılmaz).' },
      { name: 'Sektör Ön Ayarı', meaning: 'Birkaç başlangıç parametresini (POS, açık irsaliye vb.) sektöre göre önceden ayarlar.' },
      { name: 'Paket', meaning: 'Şirketin erişebileceği modül setini belirler; boş bırakılırsa tüm modüller açık kurulur.' },
    ],
    warnings: ['Hesap planı bu sihirbazda kurulmaz - şirket ilk girişten sonra kendi hesap planını Muhasebe > Hesap Planı ekranından Excel ile içe aktarmalıdır.'],
  },
  {
    route: '/platform/companies/:id',
    title: 'Şirket Profili (Platform Yönetimi)',
    summary: 'Platform yöneticisinin, herhangi bir müşteri şirketinin resmî kimlik bilgilerini (unvan, VKN, vergi dairesi, MERSİS, adres, iletişim, IBAN, e-Defter/e-Fatura mükellefiyet bilgileri, mali müşavir bilgileri) görüntüleyip düzenlediği formdur. Aynı form şirketin kendi yöneticisine "Sistem > Şirket Profili" olarak da görünür.',
    steps: ['İlgili bölümü (Genel Bilgiler, Adres, İletişim, e-Defter Bilgileri, Finansal, Logo) düzenleyin.', '"Kaydet" ile onaylayın; bu bilgiler GİB’e giden tüm e-Fatura/e-Arşiv/e-İrsaliye belgelerinde SATICI olarak kullanılır.'],
    fields: [
      { name: 'Şirket Türü', meaning: 'ŞAHIS ise Mali Yıl kapanışında sabit oranlı Kurumlar Vergisi karşılığı ayrılmaz (artan oranlı Gelir Vergisine tabi olduğu için).' },
      { name: 'KEP Adresi / Mali Mühür', meaning: 'e-Tebligat ve e-Fatura başvurusu için bilgi amaçlı alanlar; sistem tarafından doğrulanmaz.' },
    ],
    warnings: ['VKN veya unvan değişikliği yapmadan önce müşteri şirketin mali müşavirine danışılmalı.'],
  },
  {
    route: '/platform/companies/:id/manage',
    title: 'Şirket Yönet',
    summary: 'Tek bir müşteri şirketinin yaşam döngüsünü (durum, paket, modül erişimi, kullanıcı aktifliği, e-Fatura kontörü) yönettiğiniz sekmeli ekrandır. Şirketin İÇİNE giriş yapmadan destek/yapılandırma işlemleri buradan yürütülür.',
    steps: ['"Durum & Paket" sekmesinden şirketi Aktif/Askıda/Kapalı yapın veya paket değiştirin.', '"Paket & Erişim"den tekil modülleri açıp kapatın (paket varsayılanının istisnası olarak).', '"Kullanıcılar"dan hesapları pasifleştirin, "e-Fatura Kontör"den Uyumsoft bakiyesini sorgulayın.', '"Standarttan Farklar" sekmesi bu şirketin parametrelerinin sistem varsayılanından nerede ayrıldığını gösterir.'],
    fields: [
      { name: 'Sağlık & Abonelik', meaning: 'Deneme/plan bitiş tarihi ve genel sağlık durumu.' },
      { name: 'Faaliyet', meaning: 'Kullanıcı bazlı son giriş/aktiflik kaydı.' },
      { name: 'Kapatma & Silme', meaning: 'Şirketi offboarding sürecine alır (30-90 gün saklama + dışa aktarma); kalıcı silme geri alınamaz.' },
    ],
    warnings: ['Kapatma & Silme sekmesindeki kalıcı silme işlemi GERİ ALINAMAZ; önce dışa aktarma yapılmalı.', 'Modül/paket değişikliği o şirketteki kullanıcıları anında etkiler.'],
  },
  {
    route: '/platform/users',
    title: 'Platform Ekibi',
    summary: 'Sizin (platform sağlayıcısı) destek/yönetim ekibinizin hesaplarıdır - herhangi bir müşteri şirketine değil, doğrudan platforma bağlıdır. Müşteri şirketlerin kendi kullanıcıları burada DEĞİL, her şirketin kendi "Kullanıcılar" ekranından yönetilir.',
    steps: ['"Yeni platform personeli" formuyla kullanıcı adı, ad-soyad, geçici parola ve rol (bkz. Ekip Rolleri) girip "Ekle"ye basın.', '"Yönet" ile rolünü değiştirin veya hesabı pasifleştirin.'],
    fields: [{ name: '2FA', meaning: 'İki adımlı doğrulamanın (TOTP) bu hesapta açık olup olmadığı; platform hesaplarında zorunludur.' }, { name: 'ROL', meaning: 'Ekip Rolleri ekranında tanımlı yetki paketi; boşsa hesap bir platform rolüne atanmamış demektir.' }],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Ekip Rolleri', to: '/platform/staff-roles', note: 'Bu ekrandaki hesaplara atanabilecek yetki paketleri.' }] }],
    warnings: ['Platform hesapları TÜM şirketlerin verisine erişebilir; yalnızca güvenilir personele açın.'],
  },
  {
    route: '/platform/staff-roles',
    title: 'Platform Ekip Rolleri',
    summary: 'Yalnızca sizin destek ekibiniz için geçerli yetki paketleridir - müşteri şirketlere kopyalanan "Şirket Rol Şablonları" ile KARIŞTIRILMAMALIDIR, ikisi tamamen ayrı listedir. Bir rolün "destek oturumu" (şirket adına giriş) açıp açamayacağı burada belirlenir.',
    steps: ['"+ Rol Oluştur" ile yeni bir platform rolü tanımlayın, hangi yetkilere (Şirketleri Görüntüle, Şirket Yönetimi vb.) sahip olacağını ve destek oturumu açıp açamayacağını seçin.', 'Var olan rolü kalem simgesiyle düzenleyin.'],
    fields: [{ name: 'Destek Oturumu', meaning: '"Açabilir" ise bu roldeki kişi bir müşteri şirketin içine, o şirketin kullanıcısı gibi girebilir (süreli, denetim izi bırakır).' }],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Platform Ekibi', to: '/platform/users', note: 'Bu rollerin atandığı hesaplar.' }] }],
    warnings: ['Destek oturumu açabilen roller hassastır; yalnızca gerçekten destek verecek personele verin.'],
  },
  {
    route: '/platform/plans',
    title: 'Paketler',
    summary: 'Şirketlere uygulanan ticari modül setleridir (Temel, Profesyonel, Kurumsal gibi). Bir pakete atanan modüller, o pakete sahip TÜM şirketleri aynı anda etkiler; tek bir şirkete özel istisna için Şirketler > Yönet > "Paket & Erişim" kullanılır.',
    steps: ['"+ Paket Oluştur" ile kod, ad ve dahil edilecek modülleri seçin.', 'Bir şirkete paket uygulamak için Şirketler ekranından o şirketin "Yönet" sayfasına gidin.'],
    fields: [{ name: 'KOD', meaning: 'Şirket kurulum sihirbazında ve API’de kullanılan sabit anahtar; oluşturduktan sonra değiştirilmemesi önerilir.' }],
    warnings: ['Bir paketten modül kaldırmak, o paketi kullanan tüm şirketlerde o modülü anında kapatır.'],
  },
  {
    route: '/platform/roles',
    alsoRoutes: ['/platform/companies/roles'],
    title: 'Şirket Rol Şablonları',
    summary: 'Yeni bir şirket kurulduğunda otomatik kopyalanan varsayılan rol ve yetki setleridir (Depo Sorumlusu, Muhasebeci, Yönetici vb.) - bunlar PLATFORM EKİBİ için değil, müşteri şirketlerin KENDİ kullanıcıları içindir. Bir şablonu değiştirmek yalnızca BUNDAN SONRA kurulacak şirketleri etkiler; var olan şirketlerin rolleri geriye dönük değişmez.',
    steps: ['Soldaki listeden bir şablonu seçin; sağda o rolün izin ağacı açılır.', 'İzinleri işaretleyip kaydedin veya "+ Rol Şablonu Oluştur" ile yeni bir şablon tanımlayın.'],
    fields: [{ name: 'Parantez içindeki sayı', meaning: 'O şablona tanımlı izin (permission) sayısı.' }],
    warnings: ['Var olan şirketlerdeki roller burada değil, her şirketin kendi "Roller" ekranından yönetilir - bu ekran yalnızca YENİ şirketler için şablondur.'],
  },
  {
    route: '/platform/announcements',
    title: 'Duyurular ve Bakım',
    summary: 'Tüm şirketlere veya seçili bir şirkete gösterilecek sistem duyurularını (bakım penceresi, yeni özellik, kesinti uyarısı) yönettiğiniz ekrandır. Başlangıç/bitiş tarihi verilen bir duyuru, o aralıkta hedeflenen kullanıcıların ekranında görünür.',
    steps: ['"+ Duyuru Ekle" ile tür, başlık, mesaj, hedef (tüm şirketler veya belirli şirket) ve tarih aralığını girin.', 'Süresi geçen duyurular otomatik gizlenir; elle de silinebilir.'],
    fields: [{ name: 'HEDEF', meaning: 'Duyurunun görüneceği kapsam: tüm platform veya tek bir şirket.' }],
  },
  {
    route: '/platform/audit',
    title: 'Platform Denetim İzi',
    summary: 'Son 300 platform işleminin (platform girişleri, şirket/paket/rol değişiklikleri, destek oturumları, yapılandırma değişiklikleri) değiştirilemez kaydıdır - yasal saklama süresi boyunca silinmez veya düzenlenmez.',
    steps: ['Arama kutusu ve "Önem" süzgeciyle listeyi daraltın.', 'Bir satırın "AÇIKLAMA" sütunu neyin, kim tarafından, hangi şirkette değiştirildiğini anlatır.'],
    fields: [{ name: 'ÖNEM', meaning: 'Bilgi = rutin işlem; Uyarı = yetki/erişim değişikliği gibi dikkat gerektiren işlem.' }, { name: 'YAPAN', meaning: 'İşlemi yapan kullanıcı adı (platform hesabı veya bir şirketin platform-yetkili admini olabilir).' }],
    warnings: ['Bu kayıtlar hiçbir şekilde düzenlenemez veya silinemez.'],
  },
]
