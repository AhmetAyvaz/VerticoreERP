# VertiCore ERP — ÇOK-ROLLÜ DENETİM SONUÇLARI (Ticari Hazırlık / Commercial Readiness)

**Kurul:** YMM/GİB · Kurumsal Satış/Satın Alma/Fiyat · Perakende(POS)/Saha/Depo · İK/Bordro Mevzuat · Senior Full-Stack/Backend Architect
**Yöntem:** Kod tabanı statik analizi + canlı API (`:8080`, `admin`) + DB (`5433`) + tarayıcı taraması. Madde 131 sonrası kod tabanı.
**Kapsam:** `deep_test_plan.md` (~1135 senaryo bandı). Aşağıda **doğrulanmış** bulgular; her biri kod/API kanıtıyla.

**DURUM NOTU (madde 132–134 sonrası):** Aşağıdaki liste yalnızca **AÇIK / kısmen açık** bulguları içerir.
Çözülen maddeler (KDV tevkifatı, e-Fatura senaryo alanları + UBL-TR 2.1, kur değerleme + kur farkı faturası,
gerçek stok maliyet motoru, amortisman, dönem sonu 7/A→7/B kapatma + VUK Mük.298, çok seviyeli birim,
catch-weight + per-warehouse maliyet, seri/lot/SKT + FEFO + izlenebilirlik matrisi, POS parçalı ödeme +
yemek çeki mutabakatı, çek/senet FX + senet reeskontu, alt defter ↔ mizan mutabakatı, yasal bordro motoru +
puantaj + kıdem/ihbar tazminatı + icra/nafaka + BES + engellilik + fazla mesai, DB performans index'leri)
`PROGRESS.md` madde 132/133/134 altında ve git geçmişinde kayıtlıdır; bu dosyadan çıkarılmıştır.

## Yönetici Özeti — Kalan Kritik Engeller

| # | Bulgu | Rol | Derece |
|---|---|---|---|
| 1 | **Nakit tevsik zorunluluğu (VUK 459 — 7.000 TL) kontrolü yok** — `ACCT_CASH_TEVSIK_LIMIT` hâlâ ölü | YMM | YÜKSEK |
| 2 | **Kalan "dekoratif" parametreler** — `SEC_SESSION_TIMEOUT_MINUTES`, `ACCT_CASH_TEVSIK_LIMIT`, iptal politikaları, entegratör seçimi vb. koda bağlı değil | Architect | YÜKSEK |
| 3 | **SGK teşvikleri, yemek/yol yardımı, yıl-bazlı bordro parametre versiyonlama** (motor var, bu kalemler bağlı değil) | İK | YÜKSEK |
| 4 | **Sunucu-taraflı sayfalama/arama yok** (DB index'leri eklendi; `page/size/q` hâlâ yok) | Architect | ORTA |

**BÖLÜM A (Vergi/YMM) — TAMAMEN ÇÖZÜLDÜ (madde 135):** ÖTV/Konaklama/ÖİV çoklu vergi motoru,
Ba/Bs + KDV1 + Muhtasar beyanname hazırlık ekranları, e-SMM + e-Müstahsil Makbuzu (GVK 94 stopajı),
yevmiye anı varsayılanı ON_APPROVE + e-Arşiv/kağıt zorlaması, hesap silme guard'ı.

**BÖLÜM B (Satış/Satın Alma/Fiyat) — TAMAMEN ÇÖZÜLDÜ (madde 135):** Ürün lojistik/ölçü alanları,
3+ kademeli bileşik iskonto, müşteri grubu/bölge/kanal fiyat listesi kapsamı + müşteri kartı KEP/MERSİS/
Sicil/e-Arşiv + VKN(10)/TCKN(11) checksum, ödeme koşulu (erken ödeme iskontosu/vade farkı),
çok kademeli onay akışı + "Onayımdaki Belgeler" + sipariş revizyon no, Satın Alma Talebi/RFQ/teklif
kıyaslama, konsinye stok takibi, TCMB 4'lü kur seti (döviz/efektif alış-satış).

**BÖLÜM C (Perakende/POS/Saha/Depo & Lojistik) — TAMAMEN ÇÖZÜLDÜ (madde 135):** Terazi barkodu (28/29
prefix ağırlık/fiyat gömülü) ayrıştırma, POS vardiya açılış/kapanış + kasa sayım/fark + Z raporu, ÖKC
cihaz kaydı + Z raporu içe aktarma + POS mutabakatı (GMP-3 canlı protokol Faz 2), e-İrsaliye eksik
alanları (2. şoför/dorse/kap adedi-cinsi/taşıma şekli/teslim alan), depo bazında negatif stok politikası,
adresli depo (raf/göz) + yerleştirme/toplama listesi, Fire/Zayi/İmha fişi + yevmiye (689.05/153.01) +
KDV 30/c düzeltmesi, ürün reçetesi (kit BOM) + satışta bileşen patlatma, yeniden sipariş öneri motoru
(önerilen miktar/tedarik süresi/MOQ). Not: ÖKC GMP-3 canlı protokolü ve mobil offline senkron dış
sistem bağımlılığı olarak Faz 2'ye bırakıldı (backend model + manuel/CSV içe aktarma + UI hazır).

---



# BÖLÜM D — İK / BORDRO / İŞ KANUNU BULGULARI

## [TC-BORDRO-014] SGK Teşvikleri Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** 5 puanlık indirim (5510/81-ı), ilave 6 puan (bölgesel), genç/kadın/engelli istihdam teşviki (7103, 6111), Ar-Ge/tasarım teşviki — hiçbiri yok. İşveren maliyeti **fazla** hesaplanır, teşvik takibi yapılamaz.
- **Yeni Alan İhtiyacı:** **EVET** — `employee.applicable_incentives` + bordroda teşvik tutarı satırı + teşvik bazlı işveren SGK.
- **Derece:** **YÜKSEK** (her işveren en az 5 puan indirimden yararlanır).

## [TC-BORDRO-012/013] Yemek/Yol Yardımı & Prim/İkramiye Yok
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Problem:** Yemek yardımı (nakit → günlük istisna 170 TL/2024; ayni → tamamı istisna), yol yardımı (toplu taşıma kartı istisna), prim/ikramiye (GV+SGK matrahına dahil, SGK'da aylık istisna oranları) — hiçbiri yok. (Not: `payroll_lines` kolonları madde 132 FAZ A'da eklendi ancak motora bağlanmadı.)
- **Yeni Alan İhtiyacı:** **EVET** — `payroll_lines` yardım/prim kolonlarının hesap motoruna + istisna hesabına bağlanması.
- **Derece:** **YÜKSEK.**

## [TC-OZLUK-001] Personel Kartı — SGK Sicil / Meslek Kodu / Medeni Durum / Öğrenim Eksik
- **İnceleyen Rol:** İK
- **Problem:** Canlı API: `Employee` = `employeeNo, fullName, tckn, iban, department, jobTitle, employmentType, hireDate, terminationDate, terminationReason, status, baseNetSalary, phone, email, addresses`. **Eksik:**
  - `sgk_sicil_no`, `sgk_meslek_kodu` (ISCO-08 6 hane — APHB zorunlu), `tehlike_sinifi`.
  - `medeni_durum`, `es_calisiyor_mu`, `cocuk_sayisi` (eski AGİ + bazı teşvikler).
  - `ogrenim_durumu`, `dogum_tarihi` (BES yaş, teşvik yaşı), `cinsiyet`, `uyruk` (yabancı istisna), `sakatlik_derecesi`.
  - `gider_yeri` / `masraf_merkezi` (770 vs 720 vs 730 ayrımı).
  - `sozlesme_turu` (belirli/belirsiz), `deneme_suresi_bitis`.
- **Yeni Alan İhtiyacı:** **EVET.**
- **Derece:** **YÜKSEK** (SGK sicil + meslek kodu APHB için yasal zorunlu). (Kısmen: madde 132 FAZ A `Employee` bordro alanlarının bir kısmını — engellilik derecesi, medeni durum, çocuk sayısı, doğum tarihi — ekledi; SGK sicil/meslek kodu/masraf merkezi hâlâ eksik.)

## [TC-OZLUK-021] Bordro Parametreleri Yıl-Bazlı Versiyonlanmıyor
- **İnceleyen Rol:** Bordro Mevzuat Uzmanı
- **Not:** madde 132 FAZ A `payroll_parameter_versions` tablosunu ekledi (asgari ücret / SGK tavanı / GV dilimleri / engellilik / kıdem tavanı yıl-bazlı; 2024+2025 seed). **Kalan:** tablo boşsa `SystemParameterService`'e düşüş var; tüm HR parametrelerinin (yemek/yol istisnası, teşvik oranları vb.) bu versiyon tablosuna taşınması ve UI'dan yıl-bazlı yönetimi.
- **Derece:** **ORTA** (çekirdek versiyonlama çözüldü; kapsam genişletme kaldı).

## [TC-PUANTAJ-006/007] İzin Hak Ediş & Yasal Gün Otomasyonu Zayıf
- **İnceleyen Rol:** İK
- **Problem:** `LeaveRequest` (leaveType parametrik, startDate/endDate, totalDays, netDays). Ancak: **yıllık izin hak edişi** (1-5 yıl: 14 gün, 5-15: 20, 15+: 26; 18 yaş altı / 50 yaş üstü min 20) otomatik hesaplanmıyor; **evlilik (3 gün), ölüm (3 gün), doğum (baba 5 gün), süt izni (1,5 saat/gün 1 yaş), refakat** gibi yasal izinlerin gün otomasyonu yok. `remainingAnnualLeaveDays` var ama hak ediş motoru belirsiz.
- **Yeni Alan İhtiyacı:** **KISMEN** — hak ediş motoru + izin türü başına yasal gün/kural tablosu.
- **Derece:** **ORTA.**

---

# BÖLÜM E — MİMARİ / UI-UX / BACKEND / CONCURRENCY / GÜVENLİK BULGULARI

## [TC-UI-050 / TC-DATA-030] "Dekoratif Parametreler" — Kontrol Paneli'nde Kalan Ölü Parametreler
- **İnceleyen Rol:** Senior Backend Architect & YMM & Security
- **Durum:** madde 132/133 ile `INV_VALUATION_METHOD` (stok maliyet motoru), `INV_TRACK_SERIAL_LOT_NUMBER` (seri/lot), `INV_COST_PER_WAREHOUSE` (yeni, madde 134) koda bağlandı. **Hâlâ ölü / doğrulanmalı olanlar:**
  | Parametre | Kullanıcıya vaadi | Gerçek | Etki |
  |---|---|---|---|
  | `INV_MULTI_WAREHOUSE_ENABLED` | Çoklu depo | Ölü (madde 131 `warehouse_stock` param'a bağlanmadı) | Depo raporu belirsiz |
  | `ACCT_CASH_TEVSIK_LIMIT` | Nakit ödeme tevsik sınırı (VUK 459 — 7.000 TL) | Ölü — sınırsız nakit işlem | **Yasal kontrol yok** (bkz. TC-VERGI-171) |
  | `SEC_SESSION_TIMEOUT_MINUTES` | Oturum zaman aşımı | Ölü — JWT sabit 480 dk | **Güvenlik politikası uygulanmıyor** |
  | `SALES_INV_CANCEL_POLICY` / `PURCH_INV_CANCEL_POLICY` | Fatura iptal politikası | Ölü | İptal davranışı sabit |
  | `EFATURA_PROVIDER` / `E_INTEGRATION_IS_TEST_MODE` | e-Fatura entegratör seçimi / test modu | Ölü | Entegratör değiştirilemez |
  | `SYS_COMPANY_MODE` / `SYS_DELETE_POLICY` / `SYS_DEFAULT_CURRENCY` | Şirket modu / silme politikası / varsayılan para birimi | Ölü | — |
  | `INV_CRITICAL_STOCK_ALERT_ENABLED` | Kritik stok uyarısı aç/kapa | Ölü — daima açık | — |
  | `INV_AUTO_EAN13_BARCODE` | Otomatik EAN-13 barkod | Ölü | — |
  | `POS_PRINT_AUTO` | POS otomatik yazdırma | Ölü | — |
  | `ACCT_SUB_ACCOUNT_LENGTH_RULE` | Alt hesap kod uzunluğu kuralı | Ölü | — |
  | `EDEFTER_SUBMIT_MAX_RETRY` | e-Defter gönderim tekrar sayısı | Ölü | — |
  | `PURCH_DN_INVOICING_DEADLINE_DAYS` | Satın alma irsaliye faturalama süresi | Ölü (satışta var, alışta yok) | — |
  | `SALES_TX_DEFAULT_DATE_RANGE` / `SALES_CUST_BALANCE_DISPLAY_MODE` / `SALES_REP_*` | Görünüm/rapor ayarları | Ölü | — |
- **Yeni Ekran / Alan İhtiyacı:** HAYIR — ya parametreler **koda bağlanmalı** ya da Kontrol Paneli'nden **kaldırılmalı** (kullanıcıyı yanıltmamak için).
- **Ticari Satışa Engel Derecesi:** **YÜKSEK** (`ACCT_CASH_TEVSIK_LIMIT`, `SEC_SESSION_TIMEOUT_MINUTES` yasal/güvenlik; diğerleri kredibilite/UX).

## [TC-VERGI-171] Nakit Tevsik Zorunluluğu (VUK 459) Kontrolü Yok
- **İnceleyen Rol:** YMM
- **Problem Açıklaması:** VUK 459 sıra no'lu tebliğ: **7.000 TL üzeri** tahsilat/ödemeler banka/PTT/finans kurumu üzerinden yapılmalı; nakit yapılırsa **özel usulsüzlük cezası** (işlem tutarının %10'u). `ACCT_CASH_TEVSIK_LIMIT` parametresi var ama **ölü**. Sistemde 7.000 TL üzeri nakit tahsilat/ödeme girişinde uyarı/blok yok.
- **Yeni Alan İhtiyacı:** HAYIR (parametre var) — `PaymentController.create`'te nakit + tutar > limit → uyarı/blok (WARN_AND_ALLOW deseni).
- **Derece:** **YÜKSEK.**

## [TC-UI-011] Backend↔UI Alan Senkron Envanteri (Kısmi)
- **İnceleyen Rol:** Senior Full-Stack Architect
- **Problem/Durum:** Canlı API karşılaştırması sonucu **UI'da görünmediği tespit edilen / doğrulanması gereken** backend alanları:
  | Varlık | Alan | Durum |
  |---|---|---|
  | Invoice | `contractNumber`, `waybillNumber`, `waybillDate` | Form görünürlüğü doğrulanmalı |
  | Invoice | `retailCustomer` | Kullanım doğrulanmalı |
  | Product | `kitPricingStrategy`, `quarantineStock`, `shelfLocationCode` | Form görünürlüğü doğrulanmalı |
  | Customer | `specialCode`, `communicationChannels`, `bankAccounts` | Form yönetimi doğrulanmalı |
  | DeliveryNote | `carrierTitle`, `driverId`, `originalDeliveryNoteId` | Form görünürlüğü doğrulanmalı |
  | PayrollLine | tüm kesinti/kazanç bileşenleri | Satır detay modalı doğrulanmalı |
  | CommercialAgreementRule | `tierEvaluationScope` | Anlaşma formunda doğrulanmalı |
  | PostingContext | `fxRateDate` (madde 131) | Manuel fiş/storno ekranında görünmüyor |
- **Yeni Alan İhtiyacı:** Alan-alan tarama tamamlanmalı (20 DTO × form).
- **Derece:** **ORTA** (envanter tamamlanmalı).

## [TC-EKRAN-020] Toplu Fatura Kesme — Kısmen Var
- **İnceleyen Rol:** Kurumsal Satış & Muhasebe
- **Problem/Durum:** `BulkInvoiceActionsBar` (seçili faturalarda toplu aksiyon) + sipariş/irsaliye "merge-to-invoice" var. Ancak **"N açık irsaliyeden / N siparişten tek tıkla N ayrı fatura üret"** (her cari için 1 fatura, dönem sonu toplu faturalama) modalı net değil.
- **Yeni Ekran İhtiyacı:** **KISMEN** — "Dönem Sonu Toplu Faturalama" sihirbazı (tarih aralığı → faturalanmamış irsaliye/POS fişi → cari bazında grupla → toplu üret + toplu onay).
- **Derece:** **ORTA** (toptan/dağıtım — ay sonu 100+ fatura).

## [TC-SEC-001] Çapraz-Şirket İzolasyon (IDOR) — Tek Şirket, Test Edilemedi
- **İnceleyen Rol:** Security Architect
- **Problem/Durum:** `companyId` JWT'den geliyor, istemci `companyId`'ye güvenilmiyor (iyi). Ancak sistemde **tek şirket** olduğu için gerçek IDOR testi yapılamadı. 2. şirket + kullanıcı kurulup her `GET/PUT /api/**/{id}` çapraz denenmeli. Repo metotlarının çoğu `findByIdAndCompanyId` kullanıyor mu tam taranmalı (madde 131 ile 16 controller `findByCompanyId`'ye çevrildi — olumlu).
- **Yeni Alan İhtiyacı:** HAYIR — test kapsamı.
- **Derece:** **KRİTİK** (çok-kiracıya geçişte; şimdilik tek şirket = düşük risk).

## [TC-PERF-006] ✅ KISMEN ÇÖZÜLDÜ (madde 134 FAZ C — DB index + N+1) — Liste Ekranı / Sorgu Performansı
- **İnceleyen Rol:** UI Architect
- **Çözülen (madde 134 FAZ C — V114):** PostgreSQL FK'leri otomatik indekslemediğinden en sık join/filter edilen sütunlara index eklendi: **`journal_entry_lines(journal_entry_id)` / `(account_code)`** (mizan/gelir tablosu/bilanço aggregasyonlarının kalbi — indekssizdi), `journal_entries` source/date, belge kalemleri parent FK + `product_id` + `(product_id, lot_no)`, `stock_movements` product/source/warehouse, `checks_notes(company_id, status)` / party, `pos_receipt_payments` yemek çeki. **N+1:** Yevmiye liste sorgusu `@EntityGraph(lines)` ile tek sorguya indirgendi. **Transaction safety:** çek/senet durum geçişi `findByIdForUpdate` (PESSIMISTIC_WRITE) ile kilitlendi (stok eşzamanlılığı zaten korunuyordu). Test: `Madde134PerfIndexTest`.
- **KALAN:** liste API'leri **sayfalama yapmıyor** — `GET /api/sales/customers` 223 kaydın hepsini gönderir; 10.000+ kayıtta ölçeklenmez. Sunucu-taraflı sayfalama + arama (`page`, `size`, `q`) tüm liste endpoint'lerine eklenmeli. Ayrıca geniş yayılımlı N+1 taraması (invoice/order/delivery-note listeleri).
- **Derece:** **ORTA** (küçük veride sorun yok, büyümede engel).

## [TC-DATA-026] Parametre Kombinasyon Matrisi — Test Kapsamı
- **İnceleyen Rol:** QA / Architect
- **Problem/Durum:** madde 130-131 ile parametre sayısı arttı: `INV_ALLOW_NEGATIVE_STOCK` × `SALES_INV_STOCK_DEDUCT_MOMENT` × `SALES_INV_JOURNAL_MOMENT` × `PRICING_ENGINE_DOCUMENT_ENFORCEMENT` × `WARN_AND_ALLOW_CHANNEL` × `SALES_OFFER_EXPIRED_CONVERT_POLICY` × `ACCT_ALLOW_ZERO_AMOUNT_JOURNAL`. Kombinasyonlar arası çelişkili durumlar (ör. `DEDUCT_MOMENT=ON_DELIVERY_NOTE` + doğrudan fatura + `JOURNAL_MOMENT=ON_APPROVE`) sistematik test edilmeli.
- **Derece:** **YÜKSEK** (regresyon riski).

## [TC-SEC-021] Serbest Metin Alanlarda XSS / Enjeksiyon — Test Kapsamı
- **İnceleyen Rol:** Security Architect
- **Problem/Durum:** `notes`, `description`, `reason`, `approvalRejectionReason` gibi alanlar `columnDefinition="TEXT"`. React JSX varsayılan kaçışı XSS'i büyük ölçüde önler ama `dangerouslySetInnerHTML` / PDF şablonları / e-posta gönderimleri taranmalı. Native query parametreleri (`@Query nativeQuery=true` — madde 131 `warehouse_stock`, `idempotency`, madde 134 `traceability`) parametrik binding kullanıyor (iyi).
- **Derece:** **YÜKSEK** (test edilmeli).

## [TC-EKRAN-036] Yazdırma / Belge Şablonu Özelleştirme
- **İnceleyen Rol:** UI/UX & Operasyon
- **Problem/Durum:** Fatura/irsaliye/teklif/sipariş resmi şablonları var (`EInvoiceOfficialTemplate`, `OfferOfficialTemplate`). Ancak **kullanıcı düzeyinde şablon özelleştirme** (logo, renk, ek alan, KVKK aydınlatma metni, banka bilgileri, kaşe/imza alanı, dil) yok. GAP-08 (madde 131) rapor Excel/PDF ekledi ama belge şablonları sabit.
- **Yeni Ekran İhtiyacı:** **ORTA** — şablon tasarım/ayar ekranı.
- **Derece:** **ORTA.**

---

# BÖLÜM F — DOĞRULANAN / SORUN OLMAYAN ALANLAR (Regresyon Notu)

| Alan | Durum |
|---|---|
| Belge numarası eşzamanlılığı | `NumeratorRepository.incrementAndGet` atomik native UPDATE — **sağlam** |
| Kasa/banka bakiye eşzamanlılığı | madde 131: atomik `applyBalanceDelta` — **sağlam** (2 kasiyer 409 vermez) |
| Stok çıkış eşzamanlılığı | `findByIdForUpdate` pessimistic lock — **sağlam** |
| Çek/senet durum geçişi eşzamanlılığı | madde 134: `findByIdForUpdate` pessimistic lock — **sağlam** |
| Optimistic locking | V98 belgeler + madde 131 (JournalEntry/Employee/PriceList/CommercialAgreement) — **sağlam** (@Version null-default tuzağı çözüldü) |
| Idempotency-Key | madde 131: sipariş/fatura POST — **çalışıyor** |
| Fiyat motoru belge entegrasyonu | madde 131: sözleşme/liste fiyatı sunucuda zorlanıyor, override gerekçe+yetki — **çalışıyor** (POS terminali doğrulanmalı) |
| KDV oran beyaz listesi | `ORDER_ALLOWED_VAT_RATES` + oran-bazlı alt hesap (600.xx) — **çalışıyor** |
| Risk limiti / overdue politikası | BLOCK / WARN_AND_ALLOW (madde 131 audit izi) — **çalışıyor** |
| e-Defter dönem kilidi | `EdefterJournalLockService` + madde 131 (ödeme/çek iptalinde kilit kontrolü) — **çalışıyor** |
| Kademe [min,max] çakışma validasyonu | madde 131 — **çalışıyor** |
| Aging (yaşlandırma) raporu | `AgingAnalysisPage` + `SupplierAgingAnalysisPage` — **var** |
| Nakit akış projeksiyonu | `FinanceReportsPage` — **var** |
| Rapor Excel/PDF dışa aktarım | madde 131: 6 muhasebe raporu + mevcut raporlar — **var** (CSV + window.print) |
| Domain event afterCommit tutarlılığı | madde 131 (`serp.events.afterCommit`) — **çözüldü** |
| Bordro çift-finansa-aktarma guard | `POSTED_TO_FINANCE` statü kontrolü — **var** |
| Dövizli storno kuru | madde 131: orijinal belge tarihli kur — **çözüldü** |
| DB index kapsamı (yevmiye/kalem/stok hareketi) | madde 134 V114 — **eklendi** |

---

# EK — KALAN YOL HARİTASI (Ticari Lansmana Kadar)

## Öncelik 1 — Yasal / Beyanname
1. **Ba/Bs + KDV Beyanname (KDV1) + Muhtasar (MUHSGK)** hazırlık ekranları.
2. **ÖTV / Konaklama Vergisi / OtherTax** çoklu vergi motoru + UBL `TaxSubtotal`.
3. **Nakit tevsik (VUK 459)** kontrolü — `ACCT_CASH_TEVSIK_LIMIT` koda bağlanır.
4. **e-SMM / e-Müstahsil Makbuzu** modülü + GVK 94 stopajı.

## Öncelik 2 — Sektör / Operasyon
5. **Fire / Zayi / İmha Fişi** + KDV 30/c düzeltmesi.
6. **e-İrsaliye eksik alanları** (2. şoför, dorse, kap adedi/cinsi, taşıma şekli) + `UblXmlBuilder` Shipment.
7. **ÖKC / Yeni Nesil Yazarkasa** entegrasyonu + Z raporu mutabakatı.
8. **3+ kademeli bileşik iskonto** zinciri.
9. **Müşteri grubu → fiyat listesi** kapsamı + KEP/MERSİS/TCKN-VKN checksum validasyonu.
10. **SGK teşvikleri** + yemek/yol yardımı motora bağlama + yıl-bazlı HR parametre kapsamı.
11. **Depo bazlı eksi stok** ezme + adresli depo (koridor-raf-göz) + toplama listesi.
12. **Ürün boyut/ağırlık/hacim** (lojistik/ölçü) alanları.

## Öncelik 3 — Rekabet / Konfor
13. Sunucu-taraflı sayfalama/arama (tüm liste endpoint'leri) · Çok kademeli onay akışı · Satın alma talebi/RFQ · Konsinye · Sipariş revizyonu · Set/paket ürün BOM · Bölge/kanal fiyatlandırma · Ödeme koşulu → fiyat/vade farkı · Belge şablonu özelleştirme · İzin hak ediş motoru · Parametre kombinasyon matrisi + XSS test kapsamı.

---

*Bu dosya yalnızca AÇIK bulguları içerir. Çözülen 30+ bulgu için `PROGRESS.md` madde 132/133/134 ve git geçmişi.*
*Kanıt yöntemi: kod tabanı statik analiz (`grep -rn`), canlı REST API (`:8080`), canlı DB (`5433`), `system_parameters` envanteri.*
