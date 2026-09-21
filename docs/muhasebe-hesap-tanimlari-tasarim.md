# Muhasebe Hesap Tanımları — Envanter ve Tasarım Önerisi

> Durum: **TASARIM (kod yazılmadı).** Kullanıcı talebi: "Muhasebeye ilişkin tanımlanması gereken ne varsa,
> tanımlanmamışsa engelle; varsayılan veya hardcode bir yapı istemiyorum." Bu belge bugünkü durumu çıkarır,
> hedef yapıyı ve aşamaları önerir. Onay sonrası aşama aşama uygulanır.

## 1. Bugünkü durum — hesap kodu nereden geliyor?

Yevmiye satırlarının hesap kodu 4 kaynaktan birinden gelir:

| Tür | Örnek | Kullanıcı tanımlar mı? | Tanımsızsa ne oluyor? |
|---|---|---|---|
| **A. Kullanıcı tanımlı** | Cari hesap (`{PARTY_ACCOUNT}`), Kasa/Banka (`{SELECTED_CASH_ACCOUNT}`), komisyon/masraf hesapları, bordro hesap eşleştirme | Evet (formda/bağlantı sayfasında) | Cari ve kasa/banka formunda zorunlu |
| **B. Tanımlı ama sessiz varsayılanlı** | Ürün 153/600/621, KDV alt hesapları 391/191/610, ÖTV 360, Cari (120.01/320.01 tabanı) | Evet (bağlantı sayfaları) | **Formülle/varsayılanla devam eder**, ürün için uyarı bile yok |
| **C. Tamamen kodda sabit** | 500.01, 679.02, 689.05, 631.01, 621.01 (iade), 600.01 (ÖTV), 646.01/656.01, 770.xx, 335/360/361.xx, 191.20, 153.01 (müstahsil) | **Hayır** | Hep sabit hesap |
| **D. Parametre ama varsayılanlı** | `FIN_ROUNDING_GAIN/LOSS_ACCOUNT` (679.01/689.01), `FX_REVAL_AR/AP_ACCOUNT` (120.01/320.01) | Evet (Sistem Parametreleri) | Kod varsayılanı kullanılır |

Şablonlar `PostingBlueprintRegistry` (Java) içinde; **40 yevmiye olayı** var. Motor önce bu kod şablonuna bakar;
veritabanındaki `posting_rules` yalnızca kodda karşılığı olmayan olaylar için eski motora düşülürse kullanılır.
Yani ekrandan değiştirilebilir sanılan bazı şablonlar aslında **etkisizdir** (bkz. §4).

## 2. Envanter — C ve B türü hesaplar (olay bazında)

### 2.1 Stok fişleri
| Olay | Satırlar | Kodda sabit olan |
|---|---|---|
| Açılış (giriş) / iptal | 153(ürün) B ↔ **500.01** A | 500.01 |
| Sayım fazlası / iptal | 153(ürün) B ↔ **679.02** A | 679.02 |
| Fire/zayi / iptal | **689.05** B ↔ 153(ürün) A; KDV: **689.05** B ↔ **391.20** A | 689.05, 391.20 |

### 2.2 Satış / Alış / İade / COGS
| Olay | Kodda sabit / varsayılanlı |
|---|---|
| Satış faturası (vadeli) | 120 (cari override, taban **120.01**), 600 (ürün alt hesabı; KDV formülü), 391 (KDV formülü) |
| Satış faturası (peşin) | **`100.01` sabit token**, 600, 391 |
| Satış iade | **610** (formül), 391, 120, 153, **621.01** (STMM sabit) |
| Alış faturası | 153 (ürün), 191 (KDV formülü), 320 (cari, taban **320.01**), **360.03** (tevkifat KDV) |
| Alış iade | 320, 153, 191 |
| COGS (satış maliyeti) | 621 (ürün alt hesabı) ↔ 153 (ürün alt hesabı) |
| Promosyon/hediye maliyeti | **631.01** sabit ↔ 153 |
| ÖTV / konaklama vergisi | **600.01** sabit, 360.xx (ÖTV bağlantı ekranı), **360.06** sabit |

### 2.3 Finans
| Olay | Kodda sabit |
|---|---|
| Tahsilat/Ödeme (POS komisyonlu, masraflı) | **770.03** (banka masrafı) sabit; kasa/cari/komisyon token ile (A türü) |
| Kur değerleme | **646.01 / 656.01** sabit; cari hesap token |
| Mahsup, İç transfer | Token (A türü) — sabit yok |

### 2.4 İK / Serbest meslek / Müstahsil
| Olay | Kodda sabit |
|---|---|
| Bordro | **770.01, 335.01, 361.01, 360.01** |
| Kıdem/ihbar tazminatı | **770.10, 335.01, 360.01** (bordro hesap eşleştirme sayfası kısmen var) |
| Serbest meslek makbuzu (SMM) | **770.30, 191.20, 360.09** |
| Müstahsil makbuzu | **153.01, 360.09** |

### 2.4b Servislerde (blueprint dışı) sabit hesaplar
Çek/Senet, Senet reeskontu, Yemek çeki, Amortisman, Varlık satış/yeniden değerleme, POS fişi ve Fire servisi
(`100.01`, `101.01`, `590/591`, `690.01`, `653.02` vb.) hesap kodlarını `posting_rules` (V migration'larıyla
seed) veya servis içinde sabit taşır. Bu grubun **tam listesi Aşama 3'te olay olay çıkarılacak**.

## 3. Hedef yapı

### 3.1 Tek merkez: "Muhasebe Hesap Tanımları" (rol → hesap)
- Kodda sabit yazılı her hesap **bir rol anahtarına** dönüşür: örn. `STOCK_OPENING_COUNTERPART` (Stok Açılış Karşı
  Hesabı), `STOCK_SURPLUS_INCOME`, `STOCK_SCRAP_EXPENSE`, `STOCK_SCRAP_VAT_TRANSFER`, `PROMO_GIFT_COST`,
  `SALES_RETURN_COGS`, `FX_GAIN`, `FX_LOSS`, `BANK_FEE_EXPENSE`, `PAYROLL_*` …
- Rol kataloğu **kodda** durur (rolün adı, açıklaması, hangi olaylarda kullanıldığı); **hesap kodu** ise şirket
  başına veritabanında (`accounting_account_roles`: company_id, role_key, account_code).
- Yevmiye motoru rolü hesaba çözer. **Tanımsızsa fiş üretilmez, belge onayı engellenir** ve hata şunu söyler:
  *"Muhasebe Hesap Tanımları'nda 'Stok Açılış Karşı Hesabı' tanımlı değil."*
- Tek ekranda tüm roller listelenir; tanımsız olanlar kırmızı "TANIMSIZ" rozetiyle görünür.
- Hesap planında olmayan/pasif hesap tanımlanamaz (mevcut cari/ürün bağlantılarındaki doğrulama gibi).

### 3.2 Ürün / Cari / Kasa-Banka (varlık başına)
- **Ürün formu:** "Muhasebe Hesap Kodu" alanları — Stok (153), Satış Geliri (600), STMM (621); hepsi **opsiyonel**
  (ürün bağlantısız kaydedilebilir). Doldurulunca *Stok Hesap Bağlantısı* listesine `URUN` boyutunda satır yazılır
  (Cari formundaki "vitrin" deseni). Sonradan ürün güncellenerek ya da bağlantı sayfasından eklenebilir; iki yerde
  aynı kayıt güncellenir. Ürün kategorisi bağlantısı da geçerli sayılır (ürün özel > kategori).
- Ürün bağlantısı **(ne ürün ne kategori)** yoksa, o ürünü 153/600/621 ile kullanan belgenin onayı **engellenir**.
- **Cari:** zaten zorunlu; `120.01/320.01` tabanına sessiz düşme kalkar (bağlantı yoksa engel).
- **Kasa/Banka:** hesap kodu zorunlu; peşin satıştaki sabit `100.01` token'ı kalkar, seçilen kasa hesabı kullanılır.
- **KDV:** her oran için Vergi Hesap Bağlantısı zorunlu; oran formülüne (`391.20` …) sessiz düşme kalkar.

### 3.3 Yeni şirket ve mevcut şirketler
- **Mevcut şirketler (canlı dahil):** migration bugünkü etkin hesapları **açık kayıt olarak** yazar (rol tablosu
  bugünkü sabit değerlerle dolar; mevcut ürünlere varsayılan bağlantı satırı yazılır). Hiçbir işlem durmaz; fark,
  artık her şeyin ekranda görünür ve değiştirilebilir olmasıdır.
- **Yeni şirket:** roller **boş** başlar. Ekranda "Tek Düzen önerilen değerlerle doldur" düğmesi (kullanıcı eylemi,
  sessiz varsayılan değil) bulunur. Tanımlanmadan ilgili belge onaylanamaz.

## 4. Doğrulanması gereken bulgu
`posting_rules` (Yevmiye Otomasyonu) tablosundaki bazı satırlar (`V125` stok fişi kuralları gibi) kodda karşılığı
olduğu için **fiilen kullanılmıyor**; ekrandan değiştirilse etki etmeyebilir. Bu, rol tablosuna geçişle
kendiliğinden ortadan kalkar (tek doğruluk kaynağı).

## 5. Aşamalar (her biri bağımsız deploy edilir)

| Aşama | Kapsam | Risk |
|---|---|---|
| **1** | Ürün formu 3 alan + otomatik bağlantı + bağlantısız ürünle belge engeli + mevcut ürünlere migration | Orta: çok sayıda test ürün oluşturup bağlantısız fiş onaylıyor → testlerin bağlantı ile güncellenmesi gerekir |
| **2** | Rol tablosu + Muhasebe Hesap Tanımları ekranı; §2.1–2.3 (stok fişi, satış/alış/iade/COGS, finans) sabitleri; cari/kasa/KDV sessiz varsayılanların kalkması | Yüksek: 40 olayın çoğuna dokunur |
| **3** | İK/SMM/müstahsil ve servis içi sabitler (Çek/Senet, reeskont, yemek çeki, amortisman, varlık, POS) | Orta-yüksek |

Her aşamada: migration (mevcut şirket = bugünkü değerler), engelleme testleri, mevcut test paketinin baseline'a
göre yeni hata üretmediğinin karşılaştırmalı doğrulaması.

## 6. Karar bekleyen noktalar
1. Yeni şirkette roller boş mu başlasın, yoksa "Tek Düzen ile doldur" düğmesi yeterli mi? (öneri: boş + düğme)
2. Aşama 2'de rol kataloğunun kapsamı: yalnızca envanterdeki sabit hesaplar mı, yoksa bunlara ek "yuvarlama/kur
   farkı" gibi parametre-varsayılanlar (§1 D türü) da rol ekranına taşınsın mı? (öneri: taşınsın, tek yer)
3. Engelleme yerine bazı olaylarda (ör. iptal/ters kayıt) esneklik gerekir mi? (öneri: iptalde de aynı rol;
   asıl fiş üretilmişken iptalin engellenmemesi için, rol sonradan silinse bile o fişin kullandığı hesap saklanır)
