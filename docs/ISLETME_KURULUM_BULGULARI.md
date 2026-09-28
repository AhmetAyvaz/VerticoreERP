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
