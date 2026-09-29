# Nihai Rapor — 5 İşletmenin UI Üzerinden Kurulumu ve Test Bulguları

Tarih: 2026-09-28/29. Kapsam: Bereket Süpermarket (666), Anadolu Demir Çelik (667),
Işık Elektrik (668), Deniz Gayrimenkul (669), Pusula Danışmanlık (670) — hepsi
sıfırdan, yalnızca UI üzerinden kuruldu ve ~5 aylık (Nisan-Eylül 2026) gerçekçi
veriyle dolduruldu. Ayrıntılı, kronolojik bulgu listesi: `ISLETME_KURULUM_BULGULARI.md`
(48 madde). Bu rapor onun kritiklik sıralı özetidir.

## 1. Ne yapıldı (özet)

| Şirket | Sektör | Personel | Kullanıcı | Alış F. | Satış F. | Bordro | Duran Varlık | Çek/Senet |
|---|---|---|---|---|---|---|---|---|
| 666 Bereket | Market | 2 | 3 | – | 24 | 5 ay | – | – |
| 667 Anadolu Demir Çelik | Demir-çelik üretim | 60 | 61 | 10 | 10 | 5 ay | 4 | 1 (senet) |
| 668 Işık Elektrik | Elektrik al-sat | 35 | 36 | 10 | 10 (1 bloklu) | 5 ay | 3 | 1 (çek) |
| 669 Deniz Gayrimenkul | Gayrimenkul | 1 | 2 | 8 | 10 | 5 ay | – | – |
| 670 Pusula Danışmanlık | Danışmanlık | 2 | 3 | 0* | 10 | 5 ay | – | – |

\* 670'te alış faturası girilemedi — bkz. madde 3 (kritik eksiklikler).

Ayrıca: 63 hesap rolü × 5 şirket, stok/KDV hesap bağlantıları, birimler, vergi
daireleri, kategori/grup/depo/kasa-banka/müşteri/tedarikçi/ürün ana verileri hepsi
UI'dan (form veya Excel içe aktarma) girildi.

## 2. Kritik / bloklayıcı bulgular (öncelikli düzeltme)

1. **Hesap planı sızıntısı (madde 13, açık).** "Standart kurulum" ile açılan yeni
   şirketin hesap planında **başka bir firmaya ait cari/banka alt hesapları**
   geliyor (120.02–120.19, 320.02–320.09, 100.02, 102.02–102.04 — gerçek görünen
   isimlerle: "Yıldız Süpermarket", "Doğuş Zincir Marketler" vb.). Şablon şirketin
   hesap planı olduğu gibi klonlanıyor. Bu 5 şirkette de tekrarladı; UI'dan temizlik
   yapılmadı (kapsam dışı bırakıldı, düzeltme koda gerektiriyor).
2. **Muhasebe Hesap Tanımları tohumlanmıyor (madde 27).** Yeni şirkette 63 hesap
   rolünün hiçbiri atanmamış geliyor; ilk fatura onayında 409. 5 şirket için 315
   modal işlemiyle elle atandı. **Öneri: provisioning'de standart plana göre
   varsayılan atama yapılmalı.**
3. **Saf hizmet şirketinde alış faturası girilemiyor (madde 42).** Pusula
   Danışmanlık gibi ürün kataloğu olmayan bir şirkette, satın alma faturasının
   "ürün" seçimi zorunlu olması ofis kirası/kırtasiye gibi tek seferlik giderlerin
   girilmesini engelliyor. Serbest kalem (ürünsüz, doğrudan tutar) seçeneği yok.
4. **KDV/Vergi Hesap Bağlantısı hazır gelmiyor (madde 19, 20, 25).** Her yeni
   şirkette 5 taban × 4 oran = 20 kayıt elle girilmeden hiçbir fatura onaylanamıyor;
   standart hesap planındaki 191.xx/391.xx/600.xx alt hesapları otomatik
   kullanılmıyor. %1 KDV için alt hesap hiç yok (temel gıda gibi yaygın bir oran).
5. **Platform hesapları şablon şirkete kilitli (madde 10).** `superadmin` gibi
   platform kullanıcıları `company_id=1`'e bağlı; şablon şirket bu yüzden hiç
   silinemiyor. Platform hesapları şirketten bağımsız olmalı.

## 3. Önemli ürün/güvenlik hataları (düzeltildi bu oturumda)

- GİB sabit kimlikleri (11111111111, 2222222222) doğrulamaya takılıyordu; POS'un
  kendi oluşturduğu perakende müşteri bile oluşamıyordu (madde 22) — **düzeltildi**.
- Şirket kalıcı silme 500 dönüyordu (Integer/Long uyuşmazlığı, madde 1) — **düzeltildi**.
- Excel ile ana veri yükleme "yalnızca platform ekibi" hatası veriyordu (madde 12) — **düzeltildi**.
- Sektör ön ayarı, elle seçilen paketi sessizce eziyordu (madde 7) — bulgu net,
  düzeltme kapsam dışı bırakıldı.
- Kurulum sihirbazında e-posta girilince kullanıcı adı sessizce e-postaya
  dönüşüyordu (madde 2) — açık.

## 4. UX eksiklikleri (kullanıcı deneyimini zorlaştıran ama engellemeyen)

- Personel Listesi'nde Excel içe/dışa aktarma yok; 30 alanlı tekil form (madde 43).
  60-35 kişilik şirketlerde bu, ciddi bir zaman kaybı.
- Depo seçilmeden kaydedilen alış faturası ancak onay anında 409 veriyor (madde 35).
- Ürün arama kutusu depo/müşteri seçilmeden boş liste dönüyor, neden belirsiz (madde 40).
- Muhasebe Hesap Tanımları arama kısmi eşleşme döndürüyor; yanlış satıra atama
  riski yüksek (madde 30 — otomasyonda gerçekten yanlış atama yapıldı, sonradan
  düzeltildi).
- Satış faturası formu boş kalem satırıyla açılıyor, "Kaydet" sessizce engelleniyor (madde 26).
- Excel şablonlarında sütun format uyumsuzlukları: Birim kodu vs isim (madde 18),
  Risk Limiti sayısal alanı (madde 31).
- Çek/Senet, "Çek/Senet Portföyü" ekranından değil "Tahsilat/Ödeme Giriş
  Listesi"nden giriliyor; isimlendirme kafa karıştırıcı (madde 48).

## 5. Doğru çalışan / olumlu bulgular

- Görev ayrılığı kuralı (fatura oluşturan onaylayamaz) 667'de doğru çalıştı (madde 34).
- Müşteri risk limiti aşımı 668'de bir satış faturasını doğru şekilde bloke etti (madde 39).
- Mamul stoksuz satılamıyor, stok açılışında maliyet sıfır olamıyor — doğru kural (madde 37).
- `SALES_INV_MAX_BACKDATE_DAYS` parametresi ile geçmiş tarihli satış girişi başarıyla açıldı (madde 24, 29).
- 667-670'te Excel içe aktarma ve hesap rolü ataması ikinci turda hatasız tamamlandı (madde 32-33).
- Bordro toplu dönem oluşturma ve tahakkuk akışı 5 şirkette sorunsuz çalıştı (madde 46).

## 6. Kapsam dışı bırakılanlar / sizin kararınızı bekleyenler

- Hesap planındaki yabancı cari/banka sızıntısının UI'dan temizlenmesi (madde 13) — koda müdahale gerektiriyor.
- Şablon şirketin (Demo Ticaret A.Ş.) silinmesi — platform hesapları sorunu çözülmeden mümkün değil (madde 10).
- 590/591/370 hesaplarının plana eklenmesi — dönem sonu kapanışını etkiliyor (madde 28).

## 7. Öneri sıralaması (etki × emek)

1. Provisioning'de hesap rolleri + KDV/stok hesap bağlantısı otomatik tohumlansın (madde 27, 19-20, 25) — en yüksek etki.
2. Hesap planı klonlamasından yabancı cari/banka alt hesapları çıkarılsın (madde 13).
3. Personel için Excel içe/dışa aktarma eklensin (madde 43).
4. Saf hizmet şirketlerinde ürünsüz/serbest kalemli satın alma faturası desteklensin (madde 42).
5. Platform hesapları şirketten bağımsızlaştırılsın (madde 10).

## 8. Gece yapılan düzeltme turu (2026-09-29) — kullanıcı onayıyla kodda kalıcı çözüm

Kullanıcının 4 açık soruya verdiği onaylarla ("Sil", "Yap ve şablonu sil", "Ekle", "Ekle") aşağıdaki
kalıcı düzeltmeler yapıldı, backend derlendi ve tam test paketi (1083 test, 0 hata) geçti. Ayrıntı:
`docs/ISLETME_KURULUM_BULGULARI.md` madde 49-62.

**Çözüldü:**
- Kurulum sihirbazı: kullanıcı adı/e-posta karışması (m.2), paket seçimi artık gerçekten uygulanıyor (m.3, m.7), `ON_CONFIRM` Türkçe etiket (m.9).
- Provisioning: 63 hesap rolünden hesap planında var olanlar otomatik atanıyor (m.27); KDV hesap bağlantısı 5 taban × 4 oran otomatik tohumlanıyor (m.19/20/25); yeni kategori açılışında stok hesap bağlantısı otomatik tohumlanıyor (m.19/26). **Not:** Katılık kuralı (açık eşleştirme zorunluluğu) kaldırılmadı, yalnızca varsayılan tohumlama eklendi.
- Veri temizliği: 5 şirkette şablondan sızmış 150 yabancı cari/banka hesabı, sıfır referans doğrulandıktan sonra silindi (m.13).
- Platform mimarisi: platform-only hesaplar (superadmin vb.) artık ayrı, kapalı "Platform Ekibi" şirketine bağlı (V300 migration); şablon şirket artık teknik olarak silinebilir (m.10).
- Personel Listesi'ne Excel içe/dışa aktarma eklendi (m.43).
- Madde 23 ve 3, incelemede zaten çözülü/geçersiz olduğu doğrulandı (m.61-62).

**Bilinçli olarak kod değişikliği yapılmadı (risk yönetimi):**
- Madde 42 (saf hizmet şirketinde ürünsüz kalem): yevmiye kural motoruna (PostingRuleEngine/ProductAccountRouter) dokunan yeni bir kod yolu gece yarısı, kapsamlı test kapsamı doğrulanmadan yazılmadı. Bunun yerine 669'da zaten çalışan "Giderler kategorisi + hizmet ürünü" deseni Pusula'ya da uygulandı - aynı sonuç, sıfır regresyon riski.
- Madde 28 (590/591/370 hesapları): ayrı bir hesap planı tasarım kararı gerektiriyor, kapsam dışı bırakıldı.

**Tek kalan manuel adım:** Şablon şirketin (id=1, "Demo Ticaret A.Ş.") platform panelinden TOTP ile kalıcı silinmesi. Artık hiçbir platform hesabı ona bağlı değil, engel ortadan kalktı - yalnızca TOTP girişi bir insan gerektirdiği için tamamlanmadı.

---
Tüm maddelerin ayrıntısı, tarihi ve teknik bağlamı için: `docs/ISLETME_KURULUM_BULGULARI.md`.
