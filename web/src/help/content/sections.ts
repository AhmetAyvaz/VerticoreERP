import type { HelpEntry } from '../types'

/** Form bölümlerinin (FormSectionCard helpKey) yardım kayıtları; sayfa üstündeki açıklama yazılarının yerini alır. */
export const FORM_SECTIONS: HelpEntry[] = [
  {
    key: 'party.communication',
    title: 'İletişim Kanalları',
    summary: ['Bu cariyle iletişim kuracağınız e-posta ve telefon kanallarıdır. Her kanal amacına göre sınıflandırılır: Genel, Fatura, Muhasebe veya Lojistik. Böylece fatura e-postası muhasebe adresine, sevkiyat bildirimi lojistik adresine gider.'],
    steps: ['"Ekle" ile kanal türünü (e-posta/telefon) ve amacını seçip değeri yazın.', 'Aynı amaç için birden çok kanal girebilirsiniz.'],
    links: [{ title: 'Kullanıldığı yerler', items: [{ label: 'Giden Faturalar', to: '/sales/invoices', note: 'Faturayı e-posta ile gönderirken fatura amaçlı adres kullanılır.' }] }],
    warnings: ['Hatalı e-posta adresi, fatura ve mutabakat maillerinin ulaşmamasına yol açar.'],
  },
  {
    key: 'party.addresses',
    title: 'Adres Bilgileri',
    summary: ['Bir cari için birden fazla adres tanımlayabilirsiniz (merkez, şube, depo…). Fatura ve sevkiyat için ayrı ayrı varsayılan adres seçilebilir; e-Fatura ve e-İrsaliye XML’ine ilgili adres yazılır.'],
    steps: ['"Ekle" ile adres başlığı, ülke, il, ilçe ve açık adresi girin (başlık ve açık adres zorunludur).', 'Fatura için ve sevkiyat için "varsayılan" kutularından birini işaretleyin.'],
    links: [{ title: 'Kullanıldığı yerler', items: [{ label: 'Satış Faturası Formu', to: '/sales/invoices/form', note: 'Fatura adresi seçimi.' }, { label: 'İrsaliye Formu', to: '/sales/delivery-notes/form', note: 'Sevkiyat adresi seçimi.' }] }],
    warnings: ['Adres bilgisi GİB’e giden belgelerde yer alır; eksik veya yanlış adres reddedilmeye neden olabilir.'],
  },
  {
    key: 'party.contacts',
    title: 'İletişim Kişileri',
    summary: ['Bu firmada muhatap olduğunuz kişilerdir (Finans Sorumlusu, Satın Alma, Depo, Genel Müdür vb.). Ad, unvan/görev, telefon ve e-posta bilgileri tutulur; tahsilat, sipariş veya sevkiyat konusunda kime ulaşacağınızı bilmenizi sağlar.'],
    steps: ['"Ekle" ile kişinin ad soyadını (zorunlu) ve görevini, telefon ve e-postasını girin.'],
  },
  {
    key: 'party.banks',
    title: 'Banka Hesapları / IBAN',
    summary: ['Cariye ait banka hesapları ve IBAN’lar. Biri "Varsayılan Hesap" olarak işaretlenir; havale/EFT ödemesi yaparken (tedarikçide) veya tahsilat eşleştirirken bu IBAN görünür. IBAN doğrulama algoritmasından geçmelidir.'],
    steps: ['"Ekle" ile banka adı, IBAN ve para birimini girin; birini varsayılan yapın.'],
    links: [{ title: 'Kullanıldığı yerler', items: [{ label: 'Tahsilat/Ödeme Formu', to: '/finance/transactions/form', note: 'Kayıtlı IBAN karşı taraf olarak gösterilir.' }] }],
    warnings: ['Yanlış IBAN, ödemenin yanlış hesaba gitmesine yol açar; girişten sonra kontrol edin.'],
  },
  {
    key: 'employee.payroll',
    title: 'Bordro Bilgileri (Yasal)',
    summary: ['Bordro motorunun brüt/net hesabı yapabilmesi için gereken yasal bilgiler: maaş tipi (net sözleşme veya brüt sözleşme), brüt maaş, engellilik derecesi, BES durumu, medeni hal ve çocuk sayısı. Bu bilgiler gelir vergisi, SGK ve diğer kesintilerin doğru hesaplanması için doğru olmalıdır.'],
    links: [{ title: 'Kullanıldığı yerler', items: [{ label: 'Aylık Bordro', to: '/hr/operations/payroll', note: 'Bordro bu bilgilerle hesaplanır.' }] }],
    warnings: ['Yanlış bilgi yanlış net maaş ve yanlış SGK/vergi bildirimi demektir.'],
  },
  {
    key: 'employee.addresses',
    title: 'İletişim ve Adres Bilgileri (Personel)',
    summary: ['Personelin ikametgâh, iş veya acil durum adresleri; birden fazla adres eklenebilir. Acil durum adresi/kişisi iş kazası veya beklenmedik durumda ulaşmak içindir.'],
    steps: ['"+ Yeni Adres/İletişim Ekle" ile türü (ikametgâh, iş, acil durum) ve adres bilgilerini girin.'],
  },
  {
    key: 'employee.documents',
    title: 'Ekli Dosyalar (Personel)',
    summary: ['Personelin ehliyet, kimlik fotokopisi, iş sözleşmesi, adli sicil kaydı gibi belgelerini yüklediğiniz bölümdür. Hem yeni kayıt sırasında hem düzenlerken yüklenebilir; yeni kayıtta dosyalar "Kaydet"e basıldığında yüklenir. Önizleme, indirme ve silme yapılabilir.'],
    steps: ['Belge türünü seçin, "Dosya Seç" ile dosyayı ekleyin; kayıttan sonra listede "Yüklendi" görünür.'],
    warnings: ['Bu belgeler kişisel veridir (KVKK); yalnızca yetkili kişilere erişim verin.'],
  },
  {
    key: 'pricing.agreementRules',
    title: 'Anlaşma Kuralları',
    summary: ['Her satır bir fiyat veya iskonto kuralıdır. KAPSAM, kuralın hangi ürünlere uygulanacağını; KURAL TİPİ, nasıl bir fiyat etkisi yapacağını belirler. Kapsam boş bırakılırsa kural TÜM ürünlere uygulanır. Birden çok kural uyuyorsa en dar kapsam (tek ürün) önce, sonra öncelik değeri geçerlidir.'],
    steps: ['"Kural Ekle" ile kapsamı (Tüm Ürünler, Ürün, Kategori, Kategori + Alt Kategoriler) ve kural tipini (Sabit Fiyat, Yüzde İskonto, Tutar İskonto, Miktar Kademesi, Bedelsiz) seçin.', 'Değeri girin; miktar kuralında Min./Maks. aralığını da yazın.'],
    warnings: ['Aynı kapsam ve öncelikte çakışan iki kural kaydedilemez.'],
  },
  {
    key: 'pricing.priceListTiers',
    title: 'Fiyat Listesi Satırları ve Kademeler',
    summary: ['Varsayılan kademe (Min 1 – Maks ∞) tüm miktarlar için geçerlidir. Miktara göre farklı fiyat vermek için satırın yanındaki kademe simgesinden Min./Maks. miktar aralığını açıp "Bu Ürüne Kademe Ekle" ile aynı ürüne ayrı birim fiyatlı ek aralıklar tanımlarsınız (örn. 1-5 → 100, 6-10 → 90, 11-50 → 80). Son aralığın Maks. miktarı boş (∞) bırakılırsa aralığın ötesindeki tüm miktarlar o fiyattan gider.'],
    warnings: ['Aralıklar birbiriyle çakışmamalı ve boşluk bırakmamalıdır.'],
  },
  {
    key: 'product.accounts',
    title: 'Ürün Muhasebe Hesap Bağlantısı',
    summary: ['Bu ürünün yevmiye kayıtlarında hangi hesaplarla hareket edeceğini belirler: stok (153), satış geliri (600) ve satılan malın maliyeti (621). Kaydedince Muhasebe > Kurulum > Stok Hesap Bağlantısı listesine otomatik yazılır. Boş bırakabilirsiniz; ancak ürün veya kategori düzeyinde bir bağlantı yoksa, hesap gerektiren bir belge (fatura gibi) ONAYLANAMAZ. Bağlantıyı sonradan buradan veya Stok Hesap Bağlantısı ekranından ekleyebilirsiniz.'],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Stok Hesap Bağlantısı', to: '/accounting/setup/product-account-mappings', note: 'Ürün ve kategori bazlı hesap kuralları.' }] }],
    warnings: ['Hesap bağlantısı eksik üründe fatura onayı "kayıt şablonu/hesap yok" hatasıyla durabilir.'],
  },
  {
    key: 'cashbank.accounts',
    title: 'Kasa/Banka Muhasebe Hesap Bağlantısı',
    summary: ['Bu kartın yevmiye kayıtlarında kullanılacağı muhasebe hesapları: TDHP hesap kodu (kasa 100.xx, banka 102.xx, POS 108.xx) ve POS kartıysa komisyon gider ve komisyon KDV hesapları. Tahsilat ve ödeme fişleri bu hesaplara yazılır. Toplu görünüm için Muhasebe > Kurulum > Banka/Kasa Hesap Bağlantısı ekranı vardır.'],
    links: [{ title: 'İlgili ekranlar', items: [{ label: 'Banka/Kasa Hesap Bağlantısı', to: '/accounting/setup/cash-bank-account-mappings', note: 'Tüm hesapları topluca düzenleyin.' }] }],
  },
  {
    key: 'company.address',
    title: 'Şirket Adresi (GİB)',
    summary: ['GİB UBL-TR PostalAddress alanlarına (sokak/açık adres, ilçe, il, ülke) yazılan adres bilgisidir. Bu adres, gönderdiğiniz tüm e-belgelerde satıcı adresi olarak yer alır; ülke alanı GİB XML’inde Country olarak gönderilir.'],
    warnings: ['Adres eksik veya hatalıysa e-belgeler GİB tarafından reddedilebilir.'],
  },
  {
    key: 'company.logo',
    title: 'Şirket Logosu',
    summary: ['e-Belgelerin resmî görsel/PDF çıktısında kullanılır; yüklemezseniz VertiCore ürün logosu kullanılır. Logo en fazla ~1,4 MB olabilir (PNG/JPG).'],
  },
]
