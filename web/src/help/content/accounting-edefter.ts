import type { HelpEntry } from '../types'

export const ACCOUNTING_EDEFTER_PAGES: HelpEntry[] = [
  {
    route: '/accounting/operations/e-defter',
    title: 'e-Defter Listesi (Aylık e-Defter Süreci)',
    summary: [
      'e-Defter, yasal defterlerinizin (yevmiye ve defter-i kebir) elektronik ortamda tutulması ve her ay GİB’e (Gelir İdaresi Başkanlığı) yüklenmesidir. Bu ekran, mali yılın 12 ayını kart olarak gösterir ve her ay için sırasıyla şu adımları yönetir: ön kontrol → numaralandırma ve kilitleme → XML/berat üretimi → imzalama → GİB’e gönderme → GİB durumunu kontrol → arşivleme.',
      'Ay kartındaki renk ve yazı, o ayın hangi aşamada olduğunu ve yükleme son tarihini gösterir. Sağdaki panelde seçili ayın ayrıntısı ve bir sonraki adım için tek bir ana düğme bulunur; sistem sırayı zorlar, adım atlayamazsınız.',
    ],
    whenToUse: ['Ay bittiğinde o ayın yasal defterini oluşturup GİB’e yüklemek için.', 'Yükleme son tarihlerini takip etmek için.', 'Yüklenmiş bir defterde hata bulunduğunda düzeltme vakası açmak için.'],
    steps: [
      'Defter ve berat GİB biçiminde (XBRL-GL) üretilir; imzalamak için Sistem > Entegrasyonlar > "e-Defter Yerel İmza (PKCS#12)" tanımlayın ve Şirket Profili > e-Defter Bilgileri alanlarını (bina no, faaliyet kodu, mali müşavir) doldurun. İmzalanınca "İmzalı Dosyaları İndir" ile resmî adlı zip alıp GİB e-Defter Uygulamasına yükleyin.',
      'İlk kez kullanıyorsanız mali yıl için "e-Defter’i Etkinleştir" deyin: Yükleme Tercihi (Aylık veya Vergilendirme Dönemine Göre), İmza Yöntemi (yerel nitelikli e-imza, yerel mali mühür, bulut HSM veya entegratör) ve başlangıç tarihini seçin. 12 aylık dönem oluşur.',
      'Ay bittikten ve o ayın tüm fişleri kesinleştikten sonra ay kartını seçip "Ön Kontrol"e basın. Sistem fişlerin dengeli olduğunu, eksik hesap/belge bilgisi bulunmadığını ve teknik kuralları denetler. "Önizle" ile hangi fişlerin hangi numarayla defterde yer alacağını görebilirsiniz.',
      '"Numaralandır ve Kilitle": fişler müteselsil (kesintisiz) numara alır ve o ayın fişleri artık değiştirilemez. Önceki aylar numaralandırılmadan sonraki ay numaralandırılamaz.',
      '"XML / Berat Üret": yevmiye ve kebir XML dosyaları ile berat dosyaları üretilir.',
      '"İmzala": beratlar seçtiğiniz yöntemle (mali mühür/e-imza) imzalanır ve zaman damgası alınır.',
      '"GİB’e Gönder": dosyalar ve beratlar birlikte yüklenir. "GİB Durumunu Kontrol Et" ile sonucu izleyin.',
      '"Arşivle": GİB onaylı dosyalar saklama süresince arşivlenir. Bütün bekleyen ayları sırayla ilerletmek için "Bekleyen Ayları Sırayla İşlet"i kullanabilirsiniz (bir adım başarısız olursa durur).',
    ],
    flow: {
      title: 'Bir ayın e-Defter aşamaları',
      steps: [
        { label: 'Taslak', note: 'Ay açık' },
        { label: 'Ön Kontrol', note: 'Fişler denetlenir' },
        { label: 'Numaralandır ve Kilitle', note: 'Fişler değişmez olur' },
        { label: 'XML / Berat Üret' },
        { label: 'İmzala', note: 'Mali mühür / e-imza' },
        { label: 'GİB’e Gönder' },
        { label: 'GİB Sonucu', alt: [{ label: 'GİB Onayladı', tone: 'ok' }, { label: 'GİB Reddetti', note: 'Hatayı düzeltip yeniden', tone: 'end' }] },
        { label: 'Arşivle', note: 'Saklama süresi boyunca' },
      ],
    },
    buttons: [
      { name: 'e-Defter’i Etkinleştir', effect: 'Mali yıl için 12 aylık e-Defter dönemlerini oluşturur ve yükleme son tarihlerini hesaplar. Yükleme tercihi ve imza yöntemi burada seçilir.' },
      { name: 'Ön Kontrol', effect: 'Ayın fişlerini ve teknik kuralları denetler; sonucu bulgu listesiyle gösterir. Bu adım hiçbir şeyi değiştirmez.' },
      { name: 'Önizle', effect: 'Numaralandırmadan önce fişlerin hangi sırayla ve numarayla dahil edileceğinin tahmini önizlemesini gösterir.' },
      { name: 'Numaralandır ve Kilitle', effect: 'Fişleri müteselsil numaralandırır ve ayı kilitler. GERİ ALINAMAZ: kilitli ayın fişleri artık düzenlenemez; düzeltme yalnızca "Düzeltme Vakası" ile yapılır.' },
      { name: 'XML / Berat Üret, İmzala, GİB’e Gönder', effect: 'Sırayla dosyaları üretir, imzalar ve GİB’e iletir. Her adım bir sonrakinin ön koşuludur.' },
      { name: 'GİB Durumunu Kontrol Et', effect: 'Gönderilen beratın GİB’deki durumunu sorgular.' },
      { name: 'Düzeltme Vakası Oluştur / Düzelt ve Yeniden Üret', effect: 'Kilitli veya gönderilmiş bir ayda hata varsa resmî düzeltme sürecini başlatır (ters kayıt, düzeltme kaydı, unutulan fiş vb.); onaylandıktan sonra uygulanır.' },
      { name: 'Bekleyen Ayları Sırayla İşlet', effect: 'Bekleyen ayları, durumun izin verdiği bir sonraki adıma göre sırayla ilerletir; başarısız adımda durur.' },
      { name: 'Yenile', effect: 'Dönem listesini ve durumları tazeler.' },
    ],
    fields: [
      { name: 'Ay kartı: fiş sayısı ve Son tarihi', meaning: 'O ayın kesinleşmiş fiş sayısı ve GİB’e yükleme için son gün. Süre geçmişse kart kırmızı görünür ve "SÜRESİ GEÇTİ" yazar.' },
      { name: 'Muhasebe Dönemi', meaning: 'O ayın muhasebe durumu (Açık, Kapalı, Kilitli).' },
      { name: 'e-Defter Kilidi', meaning: 'Fişlerin numaralandırılıp kilitlenip kilitlenmediği.' },
      { name: 'Fiş Sayısı, Borç / Alacak', meaning: 'Ayın kesinleşmiş fiş sayısı ve toplamları (eşit olmalıdır).' },
      { name: 'Müteselsil No', meaning: 'Numaralandırmada verilen ilk-son sıra numarası; aylar arasında kesintisiz devam eder.' },
      { name: 'Yükleme Son Tarihi', meaning: 'GİB’e berat yükleme için son gün; aşağıdaki tabloya bakın.' },
      { name: 'İşlem Geçmişi', meaning: 'Her adımın (ön kontrol, numaralandırma, üretim, imza, gönderim, sorgu, arşiv) sonucu ve süresi.' },
    ],
    tables: [
      {
        title: 'Yükleme son tarihi nasıl hesaplanır?',
        intro: 'Kurallar GİB takvimine göredir. Son gün tatile veya hafta sonuna denk gelirse izleyen ilk iş gününe uzar. GİB zaman zaman sirkülerle süreleri uzatır; böyle tek seferlik uzatmalar formülde yer almaz.',
        headers: ['Durum', 'Kurumlar vergisi mükellefi', 'Gelir vergisi mükellefi'],
        rows: [
          ['Aylık yükleme (normal ay)', 'Ayı izleyen 4. ayın 14’ü', 'Ayı izleyen 4. ayın 10’u'],
          ['Vergilendirme dönemine (3 aylık) göre yükleme', 'Çeyrek sonunu izleyen 3. ayın 14’ü', 'Çeyrek sonunu izleyen 3. ayın 10’u'],
          ['Hesap dönemi son ayı (Aralık)', 'Nisan beyanını izleyen ayın 14’ü (ertesi yıl 14 Mayıs)', 'Mart beyanını izleyen ayın 10’u (ertesi yıl 10 Nisan)'],
        ],
      },
    ],
    example: {
      title: 'Örnek: Haziran 2026 e-Defteri (kurumlar vergisi, aylık yükleme)',
      steps: [
        '30 Haziran’da ay biter; Haziran’ın tüm fişleri kesinleşir. Yükleme son tarihi: Haziran + 4 ay = 14 Ekim 2026 (Çarşamba).',
        'Temmuz’da Haziran kartını seçip Ön Kontrol yaparsınız; bulgu yoksa "Numaralandır ve Kilitle" ile fişleri numaralandırırsınız (Mayıs numaralandırılmış olmalıdır).',
        'XML/Berat üretir, imzalar ve GİB’e gönderirsiniz; durum "GİB Onaylandı" olunca "Arşivle" dersiniz.',
      ],
    },
    settings: [
      { name: 'e-Defter Mükellef Tipi (Kurumlar / Gelir Vergisi)', where: 'Sistem parametreleri > e-Defter', effect: 'Yükleme son tarihi günü (14 mı 10 mu) buna göre hesaplanır.' },
      { name: 'Yükleme Tercihi', where: 'e-Defter Etkinleştirme', effect: 'Aylık veya vergilendirme dönemine (3 aylık) göre yükleme takvimini belirler. Tercih her yıl ocak sonuna kadar bildirilir; bildirilmezse aylık yükleme geçerlidir.' },
      { name: 'İmza yöntemi, entegratör ve GİB adresleri', where: 'Sistem > Entegrasyonlar', effect: 'İmzalama ve gönderim için gerekli bağlantılar.' },
    ],
    links: [
      {
        title: 'Komşu ekranlar',
        items: [
          { label: 'Yevmiye Fiş Listesi', to: '/accounting/journal-entries', note: 'Aylık fişler e-Defter’in içeriğidir.' },
          { label: 'Mali Yıl', to: '/accounting/fiscal-years', note: 'e-Defter mali yıl bazında etkinleştirilir.' },
          { label: 'e-Defter Kural Parametreleri', to: '/accounting/setup/edefter-rules', note: 'Son tarih formülü, saklama süresi gibi GİB kuralları (yönetici).' },
          { label: 'Yevmiye Defteri', to: '/accounting/reports/journal-book', note: 'Defterin ekran görünümü.' },
        ],
      },
    ],
    glossary: [
      { term: 'Berat', meaning: 'Defterin GİB’e onaylatılan imzalı özet belgesi; defter dosyasıyla birlikte yüklenir.' },
      { term: 'Müteselsil numara', meaning: 'Defter kayıtlarına kesintisiz artan sıra numarası; aylar arasında devam eder.' },
      { term: 'Mali mühür / e-imza', meaning: 'Defteri imzalamak için kullanılan yasal dijital imza araçları.' },
    ],
    warnings: [
      'Numaralandırıp kilitlediğiniz ayın fişleri artık değiştirilemez. Kilitlemeden önce ayın tüm kayıtlarının tamamlandığından emin olun.',
      'Süresi geçen ayı yine de yükleyebilirsiniz ama gecikme usulsüzlük olarak kayda geçer.',
      'Gerçek GİB şema (XSD) dosyaları tanımlanmadıkça sistem yalnızca dosyanın biçimsel geçerliliğini kontrol eder; resmî şema doğrulaması yapılmaz. Yüklemeden önce mali müşavirinizin GİB e-Defter uygulamasındaki kontrolünden geçirmeniz önerilir.',
      'Boş bir ayda (fiş yokken) ön kontrol "başarılı" görünebilir; bu ayı gerçekten boş kilitlemek istediğinizden emin olun.',
    ],
  },
  {
    route: '/accounting/setup/edefter-rules',
    title: 'e-Defter Kural Parametreleri',
    summary: [
      'e-Defter’in dayandığı GİB kurallarının (yükleme son tarihi formülü, en büyük dosya boyutu, saklama süresi, imzalanacak belge seti, XSD/Schematron sürümü, tercih değiştirme penceresi) saklandığı kayıt defteridir. Kurallar kod içine gömülü değildir; burada tarihe göre geçerli sürümler tutulur. GİB bir kuralı değiştirdiğinde eski satır silinmez, yeni bir sürüm eklenir ve hangi dönemin hangi kuralla üretildiği korunur.',
      'Bu sayfa teknik/yasal bir kayıttır: yalnızca yetkili yöneticiler ve mali müşavir denetiminde kullanılmalıdır. Yanlış değer yanlış son tarih göstermesine veya reddedilen dosyalara yol açar.',
    ],
    whenToUse: ['GİB duyurusuyla bir kural (ör. son tarih) değiştiğinde yeni sürüm eklemek için.', 'Hangi kural sürümünün kullanıldığını görmek için.'],
    steps: ['"+ Yeni Kural Versiyonu"na basın; kural kodunu (ör. DEADLINE_FORMULA), sürüm etiketini (ör. v1-gib-2026), geçerlilik başlangıcını ve değerini (JSON) girin.', 'Kaynak referansına dayandığınız GİB duyurusunu/tebliği yazın (zorunlu).', 'Eski sürüm gerekirse "Pasife Al" ile devre dışı bırakılır (silinmez).'],
    buttons: [{ name: '+ Yeni Kural Versiyonu', effect: 'Yeni bir kural sürümü ekler; belirtilen tarihten itibaren geçerli olur.' }, { name: 'Pasife Al', effect: 'Sürümü devre dışı bırakır; kayıt geçmişte kalır.' }],
    fields: [{ name: 'Kural Kodu', meaning: 'DEADLINE_FORMULA (son tarih), MAX_FILE_SIZE_BYTES, RETENTION_YEARS (saklama), SUBMITTABLE_ARTIFACTS, XSD_VERSION, PREFERENCE_CHANGE_WINDOW vb.' }, { name: 'Versiyon, Geçerlilik Başlangıcı/Bitişi', meaning: 'Sürümün etiketi ve çalıştığı tarih aralığı.' }, { name: 'Kapsam', meaning: 'Küresel (tüm şirketler) veya yalnızca bu şirket; şirket kuralı küreseli ezer.' }, { name: 'Değer', meaning: 'Kuralın JSON değeri.' }, { name: 'Kaynak', meaning: 'Değerin dayandığı GİB duyurusu; "PENDING_VERIFICATION" doğrulanmamış demektir.' }],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'e-Defter Listesi', to: '/accounting/operations/e-defter', note: 'Kurallar buradaki son tarihleri ve kontrolleri belirler.' }] }],
    warnings: ['Kaynak referansı "PENDING_VERIFICATION" olan değerler henüz mevzuatla doğrulanmamıştır; mali müşavirinizle teyit edin.', 'Bu değerlerin yanlış girilmesi son tarih hesabını bozar.'],
  },
]
