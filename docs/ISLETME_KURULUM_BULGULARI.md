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
