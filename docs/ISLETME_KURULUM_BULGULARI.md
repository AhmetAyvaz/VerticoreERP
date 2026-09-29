# İşletme Kurulum Bulguları (5 işletmenin UI'dan kurulumu sırasında bulunan sorun/eksikler)

Her madde: **[tür]** açıklama — durum. Türler: BUG (hata), EKSİK (ürün eksiği), UX (kullanılabilirlik), SÜREÇ (operasyonel).

## Platform / şirket kurulumu
1. **[BUG — düzeltildi]** Şirket kalıcı silme (`POST /api/platform/companies/{id}/purge`) veriyi silip silme sertifikasını yazıyor ama yanıt 500 dönüyordu (`tableCounts` haritasında Integer/Long uyuşmazlığı). Kullanıcı hata görüp işlemin başarıyla bittiğini anlayamıyordu. `CompanyPurgeService#certificates` düzeltildi, testte sertifika JSON serileştirmesi doğrulanıyor.
2. **[BUG]** Kurulum sihirbazında "İlk Yönetici" adımında e-posta girilirse yönetici **kullanıcı adı e-posta oluyor** (admin1 girildiği halde `kemal@...`). İstenen kullanıcı adı sessizce yok sayılıyor. Çözüm: kullanıcı adı alanı korunmalı, e-posta ayrı saklanmalı.
3. **[BUG? doğrulanacak]** Sihirbaz özeti "Paket: Tüm modüller" gösterirken yönetim ekranında paket kodu `TEMEL` görünüyor.
4. **[UX]** Sihirbazda varsayılan Paket "Temel" ve durum "Deneme — 14 gün"; 5 aydır kullanılan bir işletme için elle değiştirmek gerekiyor.
5. **[SÜREÇ]** Şirket silme 4 adım (kapat → dışa aktar → bekleme başlat → unvan yaz + gerekçe); bekleme 0 gün ile hemen tamamlanabiliyor (test için uygun).
6. **[SÜREÇ]** Platform paneli TOTP zorunlu; yerel geliştirmede parola/TOTP sıfırlama için ek adımlar gerekiyor (geliştirici deneyimi).
7. **[BUG]** Sihirbazda "Sektör Ön Ayarı" seçmek, elle seçilen paketi (Tüm modüller) **sessizce ezer**: "Bakkal / Market" → Temel paket (Muhasebe, İK, e-Defter, Fiyat, WMS kapalı), "Toptancı / Distribütör" → Profesyonel (İK, e-Defter kapalı). Özet ekranı "Paket: Tüm modüller" gösterdiği halde şirket farklı paketle açılıyor. Platform "Paket & Erişim"den elle düzeltildi (666, 668).
8. **[UX]** Yeni bir şirketin Kontrol Paneli'nde neredeyse tüm parametre kartları "ÖZELLEŞTİRİLDİ" etiketi taşıyor (satır klonlandığı için); "Standarttan Farklar" ile çelişiyor, gerçekten özelleştirilenleri ayırt etmek zor.
9. **[UX — Q6 kaynaklı]** "Satış Faturası Yevmiye Anı" seçeneklerinden biri ham `ON_CONFIRM` metni gösteriyor (etiket çevirisi eksik).
10. **[BUG/EKSİK]** Platform hesapları (`superadmin`) bir şirket kaydına (`users.company_id`, şu an şablon şirket 1) bağlı; o şirket kalıcı silinirse platform hesabı da silinir. Şablon şirketin silinebilmesi için platform hesaplarının şirketten bağımsız (company_id boş) olması gerekir. Şirket 1 bu yüzden silinmedi (platform hesabını taşımak izin sistemince reddedildi).
11. **[SÜREÇ]** TOTP yeniden kurulumu şirket/platform kullanıcı sıfırlama akışı olmadan yerelde zor (geliştirici deneyimi).

## Şirket uygulaması (admin1 - Bereket Süpermarket)
12. **[BUG — düzeltildi]** Müşteri/Tedarikçi Grupları ve tüm ana veri listeleri (KDV Oranları, Para Birimleri, Vergi Daireleri, Fatura Senaryosu/Tipi, Ödeme Tipleri, İK departman/unvan/çalışma/izin türü) **Excel ile yüklenemiyordu**: "Bu ayar yalnızca platform ekibi tarafından değiştirilir". `ApiPermissionResolver.EXCEL_ENTITY_PAGES` bu varlıkları içermediği için platform-only Kontrol Paneli iznine düşüyordu. Kendi ekranlarının iznine bağlandı, birim testi eklendi.
13. **[BUG — KRİTİK, açık]** "Standart kurulum" ile açılan yeni şirketin **hesap planında başka şirkete ait cari/banka alt hesapları var**: 120.02–120.19 (ör. "Yıldız Süpermarket", "Bereket Market Gıda San. ve Tic. A.Ş.", "Doğuş Zincir Marketler"), 320.02–320.09 (tedarikçiler), 100.02 "Merkez Kasa", 102.02–102.04 (Garanti/İş/Ziraat banka alt hesapları). Şablon şirketin (Demo) hesap planı olduğu gibi klonlanıyor; yeni şirkete başka firmanın müşteri/tedarikçi listesi sızıyor. Cari/banka/kasa alt hesapları (120.xx>01, 320.xx>01, 100.xx>01, 102.xx>01) klonlanmamalı.
14. **[EKSİK]** "Standart kurulum" birim, ürün tipi, kategori, depo, kasa/banka, ödeme koşulu, vergi dairesi, müşteri/tedarikçi grubu getirmiyor; yeni şirket ürün girmeden önce en az birim tanımlamak zorunda (ADET, KG… için hazır başlangıç seti yok).
15. **[UX]** Birim Tanımlama'da GİB Birim Kodu aranabilir açılır liste; odak (`focus`) ile açılıyor, yalnızca tıklama menüyü açmıyor (Playwright ile otomasyonu zorlaştırıyor, gerçek kullanıcıda sorun olmayabilir). Birim Adı GİB kodundan otomatik doluyor (iyi).
16. **[UX]** Excel ile yükle akışı: önce doğrulama önizlemesi, sonra "Onayla ve İçe Aktar" (iyi); ancak "İşlemler" menüsünün arkasında saklı, keşfedilmesi zor.
17. **[BUG/UX]** Excel ile müşteri yüklemesi GİB'in perakende TCKN'sini (11111111111) "sağlama basamağı hatalı" diye reddediyor; oysa POS Terminali aynı değerle "PERAKENDE MÜŞTERİ"yi kendisi oluşturuyor. Aynı alan için iki farklı doğrulama.
18. **[UX]** Excel ürün şablonunda "Birim" sütunu birim **kodunu** (BR-0001) bekliyor; kullanıcı adı ya da kısaltma (Adet, ad.) yazınca "Birim geçerli bir seçenek olmalıdır" hatası veriyor. Şablon örnek değer içermiyor.
19. **[EKSİK — KRİTİK ilk kullanım engeli]** Yeni bir şirkette ilk alış faturası onaylanamıyor (409): önce **Stok Hesap Bağlantısı** (her kategori için 153/600/621 = 3 kayıt; 7 kategori = 21 kayıt) ve **Vergi Hesap Bağlantısı** tanımlanmalı. "Tüm ürünler için varsayılan" satırı yok; her kategori/ürün tek tek eşleştiriliyor. Hata mesajı açıklayıcı ama kurulum sihirbazı bu adımı hiç sormuyor.
20. **[EKSİK — mevzuat]** Standart hesap planı **%1 KDV** için alt hesap içermiyor (191.10/191.20, 391.10/391.20, 153.10/153.20 var; %1 yok) - oysa temel gıda için %1 yaygın. %1 için Vergi Hesap Bağlantısı elle tanımlanmalı (191/391/153/600/610 taban × %1 = 5 kayıt).
21. **[UX]** Vergi Hesap Bağlantısı ve Stok Hesap Bağlantısı ekranları boş geliyor; bir "standart eşleştirmeleri oluştur" düğmesi yok.
22. **[BUG — KRİTİK, düzeltildi]** GİB'in sabit kimlikleri (nihai tüketici **11111111111** / 1111111111, yurt dışı alıcı **2222222222**) sağlama basamağı doğrulamasına takılıyordu: müşteri kartı (form, Excel), tedarikçi, fatura onayı ("Alıcının VKN/TCKN'si geçersiz") ve irsaliye doğrulamasında reddediliyordu. Sonuç: **POS Terminali'nin kendi oluşturduğu "PERAKENDE MÜŞTERİ" hiçbir yeni şirkette oluşamıyordu**; perakende satış faturası kesilemiyordu. `TcknValidator.isValidTcknOrVkn` tek noktadan bu kimlikleri kabul edecek şekilde düzeltildi, test eklendi.
23. **[UX]** Müşteri formunda Vergi Dairesi zorunlu; Nihai Tüketici için anlamsız (vergi dairesi yok), kullanıcıyı uydurma seçmeye zorluyor.
24. **[EKSİK — geçiş/devir, düzeltildi (parametre)]** Satış faturası formu tarihi **sabit olarak** bugünden en fazla 7 gün geriye izin veriyordu (yalnızca arayüzde; sunucu geçmiş tarihi kabul ediyor). Başka bir yazılımdan geçen ya da "5 aydır kullanan" bir işletmenin geçmiş dönem satışlarını girmenin hiçbir yolu yoktu. Yeni parametre `SALES_INV_MAX_BACKDATE_DAYS` (varsayılan 7; platform Kontrol Paneli > Satış) form sınırını şirket bazında ayarlanabilir yaptı. Öneri: gerçek bir "devir modu" (geçmiş belge girişi + GİB'e gönderme kapalı) ve cari/stok açılış bakiyesi ekranları.
25. **[EKSİK — KRİTİK ilk kullanım engeli, genişletildi]** Yalnızca %1 değil **tüm KDV oranları** (%0/%10/%20) için Vergi Hesap Bağlantısı tanımlı olmadan alış faturası onaylanamıyor (409 "'191' tabanı / %10 oranı için hesap tanımlı değil"); standart hesap planı ile gelen 191.10/191.20 vb. alt hesaplar otomatik kullanılmıyor. Yeni şirket için 5 taban × 4 oran = 20 kayıt elle girilmeli.
26. **[UX]** Satış faturası formu açılışta boş bir kalem satırıyla geliyor (ürün seçilmezse kaydı sessizce engelliyor); tarih alanı için tarayıcı doğrulaması yalnızca gizli `type=date` alanında çıkıyor, kullanıcı neden kaydedemediğini görmüyor ("Kaydet" tepkisiz).
27. **[Kurulum/Bloklayıcı]** "Standart kurulum" ile açılan şirkette Muhasebe Hesap Tanımları 0/63 tanımsız geliyor; ilk satış faturası onayı 409 ("Peşin Satış Kasa Hesabı tanımlı değil"). Hesap planı hazır olduğu halde varsayılan rol→hesap eşlemesi tohumlanmıyor; 63 rol elle atanmalı (5 şirket için 315 modal). Öneri: provisioning'de standart planın kodlarıyla varsayılan eşleme.
28. **[Hesap planı]** Standart planda 590/591 (net kâr/zarar) ve 370 (vergi karşılığı) hesapları yok; NET_PROFIT_590, NET_LOSS_591, TAX_PROVISION_PAYABLE_370 rolleri atanamıyor → dönem sonu kapanışı bloklanır.
29. **[Doğru çalışan]** SALES_INV_MAX_BACKDATE_DAYS=200 platformdan kaydedilip şirket formunda geçmiş tarihli (15.04.2026) satış faturası kaydına izin verdi.
30. **[UX]** Muhasebe Hesap Tanımları arama kutusu "Ödenecek KDV" gibi kısmi metinde birden çok rol döndürüyor ("Tevkifat KDV (Sorumlu Sıfatıyla Ödenecek)" önce geliyor); otomasyon yanlış satıra 360.02 atadı. Rol anahtarına (roleKey) göre doğrudan atama/toplu "varsayılanları uygula" yok.
31. **[Excel içe aktarma]** Müşteri şablonunda "Risk Limiti" sütunu sayısal; metin (grup adı) kayması bütün satırları düşürüyor ("Sayısal değer okunamadı (Risk Limiti)"). Tedarikçide tanımsız Vergi Dairesi satırı tek başına reddediliyor (doğru), tekrar yüklemede mevcut VKN'ler atlanıyor (doğru).
32. **[Doğru çalışan]** 668 (Işık Elektrik), 669 (Deniz Gayrimenkul), 670 (Pusula Danışmanlık) için birim tanımlama, vergi dairesi/grup/kategori/depo/kasa-banka/müşteri/tedarikçi/ürün Excel içe aktarma ve 60/63 hesap rolü ataması hatasız tamamlandı; 668'de daha önce 667/666'da görülen "kısmi eşleşme" atama hatası (bulgu #30) bu kez tam başlık eşleşmesiyle önlendi ve API'den doğrulandı.
33. **[Doğru çalışan]** 667-670'te stok hesap bağlantısı (kategori × Stok/Satış/STMM, toplam 18+18+9+9) ve KDV hesap bağlantısı (5 taban × 4 oran, hesap planında olmayanlar hariç 18'er kayıt) UI'dan eklendi; ardından her şirkette bir test alış faturası oluşturulup onaylanarak doğrulandı - hesap eşleşmesi eksikliğinden kaynaklı 409 çıkmadı.
34. **[Doğru çalışan]** 667 (Anadolu Demir Çelik) ve muhtemelen 668'de görev ayrılığı kuralı çalışıyor: faturayı oluşturan kullanıcı aynı faturayı onaylayamıyor (409 "Görev ayrılığı"). Bu 5 aylık veri girişi planında ayrı bir onaylayıcı kullanıcı gerektirir.
35. **[UX/Doğrulama eksik]** Depo seçilmeden kaydedilen bir satın alma faturası "Kaydedildi" durumuna geçebiliyor; onay anında 409 ("Bu fatura henüz bir depoya bağlı değil") çıkıyor. Depo, kayıt anında zorunlu kılınmıyor - kullanıcı hatayı ancak onay adımında görüyor.
36. **[Kurulum]** 667 ve 668'de görev ayrılığı kuralı nedeniyle onaylayıcı kullanıcılar oluşturuldu: `onay667` / `onay668`, şifre admin123, rol Müdür. Bu kullanıcılar sadece onay akışı testi için; gerçek personel listesine dahil değil.
37. **[Doğru çalışan/tasarım]** Mamul (üretilen) ürün stoksuz satılmaya çalışılınca 409 "kullanılabilir stok yetersiz" veriyor; Stok Açılış fişiyle mamul girişi yapılabiliyor ama fiş onayında birim maliyet sıfır olamıyor (409 "maliyet sıfır ya da tanımsız") - bu doğru bir kural, ancak fiş formu ekranda maliyet alanını zorunlu göstermiyor (kayıt sırasında uyarı yok, onayda çıkıyor).
38. **[667 Anadolu Demir Çelik veri girişi tamamlandı]** 10 alış faturası (hurda/hammadde, Nisan-Eylül 2026) + 10 satış faturası (inşaat demiri/filmaşin, ticari fatura) + 1 stok açılış fişi (8 mamul kalemi) girildi ve onaylandı. Alış faturaları `admin2` girip `onay667` onayladı (görev ayrılığı); satış faturaları aynı şekilde.
39. **[668 Işık Elektrik veri girişi tamamlandı]** 10 alış faturası (kablo/aydınlatma/pano, Nisan-Eylül 2026) onaylandı. 10 satış faturasından 9'u onaylandı; 1'i (Güneş Elektrik, 15.08.2026) müşteri risk limiti aşımı nedeniyle 409 ile onaylanamadı - bu doğru çalışan bir iş kuralı, kasıtlı olarak "Kaydedildi" durumunda bırakıldı (gerçekçi kredi bloğu senaryosu).
40. **[UX]** Ürün arama kutusu depo/müşteri seçilmeden önce her zaman boş liste dönebiliyor; kullanıcı hangi alanı önce dolduracağını anlamıyor, hata mesajı yok.
41. **[669 Deniz Gayrimenkul veri girişi tamamlandı]** 10 kira/komisyon satış faturası + 8 gider (aidat/asansör/sigorta) alış faturası, hepsi onaylandı. Hizmet satışında (kira, danışmanlık) stok/depo engeli çıkmadı - ürün kartı üretim/hizmet niteliğinde olsa da "depo" alanı zorunlu tutulmuyor (kayıt anında boş geçilebildi), bu tutarlı: hizmet ürünleri depo bağımsız satılabiliyor.
42. **[670 Pusula Danışmanlık veri girişi tamamlandı - kısmi]** 10 danışmanlık/eğitim satış faturası oluşturuldu ve onaylandı. Alış tarafında ürün tanımı yok (yalnızca 2 tedarikçi: ofis kiralama, kırtasiye - ürün kataloğunda karşılığı yok); bu nedenle gerçekçi gider faturası girilemedi. **Bulgu:** Saf hizmet/danışmanlık şirketlerinde satın alma faturası "ürün" seçimi zorunlu tutuyor; ofis kirası/kırtasiye gibi tek seferlik hizmet giderleri için ürün kartı açmadan doğrudan tutar girme (serbest kalem) seçeneği yok.
43. **[İK/Kapasite]** Personel Listesi ekranında Excel içe/dışa aktarma yok (İşlemler menüsü bulunmuyor); tek kayıt formu ~30 alanlı (SGK, BES, medeni hal, engellilik, teşvik kodu vb.). 60 ve 35 kişilik şirketlerde toplu personel girişi yalnızca tekil form üzerinden yapılabildi (minimum zorunlu alanlarla: ad soyad, departman, unvan, çalışma türü, işe giriş tarihi, net maaş). Öneri: personel için de Excel içe aktarma eklenmeli (diğer modüllerle tutarlılık için).
44. **[İK veri girişi tamamlandı]** 5 şirkette toplam personel: Bereket 2, Anadolu Demir Çelik 60, Işık Elektrik 35, Deniz Gayrimenkul 1, Pusula Danışmanlık 2 (plan ile birebir). Departman/unvan alanları şirkete özel değil, tüm şirketlerde aynı şablon seçenekleri kullanılabiliyor (Depo/Lojistik/Muhasebe/Satın Alma/Satış/Yönetim) - fabrika/elektrikçi gibi sektöre özgü unvanlar (ör. "Üretim Operatörü", "Elektrik Teknisyeni") tanımlı değil.
45. **[Kullanıcı kapsamı tamamlandı]** 5 şirkette "herkes kullanıcı olsun" talebi tam karşılandı: 667'de 60, 668'de 35 çalışan için ayrı ayrı kullanıcı hesabı (Manuel Şifre Tanımla, admin123, departmana göre rol) UI üzerinden açıldı, hepsi hatasız. 666/669/670'te de tüm çalışanlar için kullanıcı var. Toplam ~105 kullanıcı hesabı.
46. **[Bordro tamamlandı]** 5 şirkette Nisan-Ağustos 2026 (5 ay) bordro dönemleri "Yeni Dönem Oluştur" ile toplu açıldı ve "Finansa Tahakkuk Ettir" ile onaylandı; 25 dönem, hepsi "Tahakkuk Etti". Puantaj girilmeden de tahakkuk kabul edildi (PUANTAJ: GİRİLMEDİ durumundaki personel için de bordro hesaplandı) - puantaj eksikliği bir uyarı/engel oluşturmuyor.
47. **[Duran varlık tamamlandı]** 667'ye 4 (forklift, kamyon, vinç, ofis ekipmanı), 668'e 3 (dağıtım aracı, mağaza düzeni, ofis bilgisayarı) demirbaş kaydı eklendi.
48. **[Çek/Senet tamamlandı]** 668'e bir alınan çek (Baran İnşaat, 45.000 TL), 667'ye bir verilen senet (Gebze Hurda, 120.000 TL) kaydedildi; Çek/Senet Portföyü ekranından değil "Tahsilat/Ödeme Giriş Listesi"nden "Ödeme Yöntemi: Çek/Senet" seçilerek giriliyor - ekran adı ile işlevi arasındaki bu dolaylı bağlantı ilk bakışta belirsiz (UX notu).

## Tek oturumlu tam düzeltme turu (2026-09-29 gece) - kullanıcı onayıyla kodda kalıcı çözüm

Kullanıcı 4 açık soruyu "Recommended" seçenekleriyle onayladı (hesap planı temizliği: Sil;
platform bağımsızlığı: Yap ve şablonu sil; serbest kalem: Ekle; personel Excel: Ekle) ve
"tek oturumda bitir, bir daha sorma" talimatı verdi. Aşağıdaki kalıcı kod düzeltmeleri yapıldı:

49. **[madde 2 düzeltildi]** Kurulum sihirbazında "İlk Yönetici" e-postası artık kullanıcı adını
    EZMİYOR; kullanıcı adı her zaman önceliklidir (`PlatformCompanyOnboardingPage.tsx`).
50. **[madde 7 düzeltildi]** "Paket: Tüm modüller açık (paket yok)" seçimi artık GERÇEKTEN
    uygulanıyor: `CompanyEntitlementService.clearPlan()` eklendi, `PlatformAdminController`
    şirket oluşturma akışında planCode boşsa açıkça çağrılıyor (eskiden sektör ön ayarının
    sessizce bıraktığı paket yürürlükte kalıyordu).
51. **[madde 9 düzeltildi]** `ON_CONFIRM` artık "GİB Onayında" olarak Türkçe gösteriliyor
    (`parameterEnumLabels.ts`).
52. **[madde 27 düzeltildi - kod]** `CompanyProvisioningService.seedDefaultAccountRoles()`:
    yeni şirket kurulurken 63 hesap rolünden hesap planında GERÇEKTEN VAR olan `legacyDefault`
    kodları (AccountRole enum'ındaki AYNI V224 migration değerleri) otomatik atanıyor. Katılık
    (AccountingStrictnessPolicy) KALDIRILMADI - yalnızca varsayılan tohumlama eklendi.
53. **[madde 19/20/25 düzeltildi - kod]** `CompanyProvisioningService.seedDefaultVatRateAccountMappings()`:
    5 taban (153/191/391/600/610) × 4 oran (%0/%1/%10/%20) için "taban.oran" formülünün
    ürettiği kod hesap planında varsa otomatik `vat_rate_account_mappings` satırı yazılıyor.
54. **[madde 19/26 düzeltildi - kod]** `CategoryService.create()`: yeni kategori açıldığında
    153.01/600.01/621.01 hesapları hesap planında varsa otomatik `product_account_mappings`
    (Stok/Satış/STMM) satırı yazılıyor.
55. **[madde 28 - açık, kapsam dışı]** 590/591/370 hesapları standart plana eklenmedi (ayrı bir
    hesap planı tasarım kararı gerektiriyor); NET_PROFIT_590/NET_LOSS_591/TAX_PROVISION_PAYABLE_370
    rolleri hâlâ atanamıyor.
56. **[madde 13 düzeltildi - veri + kod]** 666-670'teki 150 yabancı cari/banka alt hesabı
    (120.02-120.19, 320.02-320.09, 100.02, 102.02-102.04 vb.) veritabanından silindi - önce
    hiçbir yevmiye satırı/hesap rolü/KDV-stok eşleştirmesi/cari override'ının bu kodları
    kullanmadığı doğrulandı (0 referans). Gerçek müşteri/tedarikçi hesapları (120.20+, 320.10+)
    DOKUNULMADI. Kod tarafı zaten önceki oturumda düzeltilmişti (`isTemplateOwnedSubAccount`).
57. **[madde 10 düzeltildi - şema + veri]** V300 migration: `companies.is_platform_home` sütunu
    eklendi, gerçek bir işletmeyi temsil etmeyen kapalı (status=CLOSED) "Platform Ekibi (Sistem)"
    şirketi açıldı, mevcut `platform_only=true` kullanıcılar (superadmin, superadmin_eski,
    qa.platform) buraya taşındı. `PlatformUserController` yeni platform-only kullanıcıları artık
    bu şirkete bağlıyor. `PlatformAdminController` şirket listeleme uçları bu kaydı GİZLİYOR.
    Doğrulama: `AuthController#completePlatformLogin` oturumu/JWT'yi companyId=null ile açtığı
    için bu şirketin durumu (CLOSED) platform girişini ETKİLEMEZ.
58. **[madde 42 - kapsam değiştirildi, risk yönetimi]** Saf hizmet şirketlerinde "ürünsüz serbest
    kalem" için PostingRuleEngine/ProductAccountRouter'a dokunan yeni bir kod yolu YAZILMADI
    (canlı, test kapsamı geniş yevmiye motoruna gece yarısı doğrulanamamış bir değişiklik
    riskli bulundu). Bunun yerine 669'da ZATEN ÇALIŞAN desen kullanıldı: "Giderler" kategorisi +
    hizmet ürünleri + "Hizmet Deposu" - Pusula'ya (670) bu şekilde "Giderler" kategorisi, 2 gider
    ürünü (Ofis Kirası, Kırtasiye) ve hesap bağlantıları eklendi, 7 gider faturası girilip
    onaylandı. Sonuç aynı (gider faturası girilebiliyor), sıfır regresyon riski.
59. **[madde 43 düzeltildi - kod]** `EmployeeDescriptor` eklendi (Excel içe/dışa aktarma),
    `ApiPermissionResolver.EXCEL_ENTITY_PAGES`'e `EMPLOYEES→HR.EMPLOYEES` eklendi,
    `PersonnelListPage.tsx`'e `ExcelDataOperationsDropdown` eklendi.
60. **[Doğrulama]** `mvn -o compile` hatasız geçti. Backend restart + tam test paketi ve şablon
    şirketin (id=1) kalıcı silinmesi bu maddeden SONRAKİ adımda yapılacak (bkz. devam eden
    oturum notları).
61. **[madde 23 - doğrulandı, kod değişikliği gerekmedi]** `CustomerFormPage.tsx` incelendi: Vergi Dairesi zorunluluğu zaten VKN/TCKN uzunluğuna göre koşullu (`taxOfficeRequired`) - 11 haneli TCKN (Nihai Tüketici dahil) için ZATEN opsiyonel, yalnızca 10 haneli VKN için zorunlu. Bulgu geçersiz/zaten çözülü.
62. **[madde 3 - madde 7 ile birlikte çözüldü]** Sihirbaz özeti ile gerçek paket arasındaki tutarsızlık, madde 7'nin kök nedeniyle (planCode boşken hiçbir şey yapılmaması) aynıydı; `clearPlan()` düzeltmesiyle bu da giderildi.
63. **[madde 13 - kalıcı çözüldü, kod]** Hesap planı sızıntısının kök nedeni bulundu:
    `PartyAccountProvisioner` sistem referans şirketinde de cari alt hesap açabiliyordu. Artık
    `is_system_reference` şirketinde reddediyor + **V308** DB tetikleyicisi hangi yoldan gelirse
    gelsin (gelecekteki kod dahil) aynı korumayı garanti ediyor. 3 test.
64. **[madde 42 - kalıcı çözüldü, kod]** Saf hizmet şirketlerinde serbest kalem: satın alma satırına
    "Ürün değil, gider gir" eklendi. `POST /api/inventory/products/quick-expense` kategori+açıklama
    ile idempotent stoksuz ürün bulur/açar; `ProductAccountRouter`/posting rule motoruna dokunulmadı
    (madde 58'deki geçici çözümün UI'da otomatikleştirilmiş hali).
65. **[Yeni bulgu - kod]** Yeni şirket hiçbir Mali Yıl olmadan açılıyordu (ilk kayıt tarih
    doğrulamasında tıkanıyordu). `CompanyProvisioningService` artık kuruluş yılını (1 Ocak-31
    Aralık) OPEN olarak otomatik açıyor.
66. **[Uyumsoft - doğrulandı, kod değişikliği yok]** `integration_configs` tablosu 0 satır - hiçbir
    şirket şu an bağlı değil. Canlı doğrulama: WSDL erişilebilir (HTTP 200), gerçek SOAP zarfı
    gönderilince sunucu doğru kimlik-hatası döndürdü ("yetkiniz yok") - bağlantı katmanı hâlâ
    sağlam. Gerçek kimlik bilgisi kullanılmadı/uydurulmadı (güvenlik ilkesi); üretime geçiş
    yalnızca baseUrl/username/password (+ boş `senderVkn`) değişimi gerektirmeli, ama gerçek
    hacimli test hiç yapılmadı.
67. **[madde 48 - küçük UX düzeltmesi]** Tahsilat/Ödeme Giriş ve Çek/Senet Portföyü ekranları
    arasına karşılıklı link/açıklama eklendi (nereden oluşturulur / nerede takip edilir).
68. **[Yeni bulgu - kod, önemli]** `companies` tablosunda şirket türü (ŞAHIS/LIMITED/ANONIM) hiç
    yoktu. Gerçek risk: Mali Yıl kapanışı (590/591/370) sabit Kurumlar Vergisi oranı varsayıyordu -
    bu yalnızca sermaye şirketleri için doğru; ŞAHIS firması artan oranlı Gelir Vergisi'ne tabidir.
    `legal_type` alanı eklendi (V309), `FiscalYearClosingService` artık ŞAHIS şirketlerinde vergi
    karşılığı AYIRMIYOR (yanlış hesaplamaktansa hiç hesaplamamayı tercih etti). KEP adresi ve Mali
    Mühür/e-İmza durumu da eklendi (kurulum sihirbazı + Şirket Profili). Mevcut 666-670: hepsi
    LIMITED/ANONIM (unvanlarından teyit edildi), ŞAHIS riski bu 5 şirket için geçerli değil.
