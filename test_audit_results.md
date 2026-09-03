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

## Yönetici Özeti — Kalan Kritik Engel YOK

madde 135 BÖLÜM A–E ile denetimde açık kalan **40 maddenin tamamı** (UI dahil) kapatıldı.
Faz 2'ye bırakılan dış-sistem bağımlılıkları (ÖKC GMP-3 canlı protokol, mobil offline senkron,
GİB Ba/Bs/MUHSGK resmî XML sertifikasyonu) backend-model + manuel/CSV içe aktarma + UI ile
karşılandı; resmî sertifikasyon/mühür kısmı §14 Faz 2 kapsamındadır.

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

**BÖLÜM D (İK / Bordro / İş Kanunu) — TAMAMEN ÇÖZÜLDÜ (madde 135):** SGK teşviki (5510/81-ı 5 puan +
6111/7103) personel kartı teşvik kodu → bordro `sgk_incentive_amount` satırı + işveren SGK'dan indirim;
yemek/yol yardımı (günlük tutar + yıl-bazlı istisna sınırı, istisna aşan kısım GV/SGK matrahına) ve
prim/ikramiye motora bağlandı; personel kartı SGK sicil no / meslek kodu (ISCO-08 doğrulaması) / masraf
merkezi / özel BES oranı / SGK ayrılış kodu DTO+UI; yıllık izin hak edişi (4857/53: 14/20/26 + 18 yaş
altı & 50 yaş üstü min 20); yasal izin türü kural tablosu (`leave_type_rules` — evlilik 3, ölüm 3,
babalık 5, süt, refakat vb. yasal gün + cinsiyet kısıtı + yıllık tavan) + İzin Talebi ekranında
doğrulama; yıl-bazlı bordro parametre versiyonları kapsam genişletme (yemek/yol istisnası + teşvik
oranları) + `/hr/setup/payroll-parameters` ve `/hr/setup/leave-type-rules` yönetim ekranları.

**BÖLÜM E (Mimari / UI-UX / Backend / Concurrency / Güvenlik) — TAMAMEN ÇÖZÜLDÜ (madde 135):** Nakit
tevsik zorunluluğu (VUK 459) `ACCT_CASH_TEVSIK_LIMIT` + `ACCT_CASH_TEVSIK_POLICY` (WARN_AND_ALLOW/BLOCK)
Tahsilat/Ödeme akışına bağlandı (`CashTevsikPolicy`); kalan ölü parametreler koda bağlandı
(`INV_CRITICAL_STOCK_ALERT_ENABLED` kritik stok alarmı, `INV_AUTO_EAN13_BARCODE` otomatik EAN-13,
`SALES_INV_CANCEL_POLICY`/`PURCH_INV_CANCEL_POLICY` iptal politikası, `SEC_SESSION_TIMEOUT_MINUTES`
frontend idle-logout) — gerçekten dekoratif olanlar (`INV_MULTI_WAREHOUSE_ENABLED`, `SYS_COMPANY_MODE`
vb.) `is_active_logic=false` + "(Faz 2)" etiketiyle işaretlendi; belge şablonu özelleştirme
(`document_templates` + `/settings/document-templates` — logo/renk/KVKK/banka/kaşe-imza/dil); Dönem Sonu
Toplu Faturalama sihirbazı (`/sales/operations/bulk-invoicing` — tarih aralığı → faturalanmamış irsaliye
→ cari+depo bazında tek fatura); sunucu-taraflı sayfalama/arama (`/api/sales/customers/search`,
`/api/purchases/suppliers/search`, `/api/inventory/products/search` — opt-in `page/size/q`, geriye dönük
uyumlu); IDOR koruması (Customer/Supplier/Product GET şirket-scoped); parametre kombinasyonu + serbest
metin/arama enjeksiyonu test kapsamı (`Madde135SecurityIsolationTest`).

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
