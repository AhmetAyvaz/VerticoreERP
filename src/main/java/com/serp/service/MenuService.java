package com.serp.service;

import com.serp.domain.user.UserRole;
import com.serp.repository.UserRepository;
import com.serp.web.dto.MenuItemDto;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Parametre-tabanli menu gorunurlugu (bkz. serp-spec.md ilke #9 ve SS15
 * madde 5). Route'lar kod tarafinda sabittir; yalnizca gorunurluk (enabled)
 * ilgili _ENABLED sistem parametresine gore hesaplanir.
 */
@Service
public class MenuService {

    private final SystemParameterService systemParameterService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CompanyEntitlementService entitlementService;
    private final UserRepository userRepository;

    private static final List<MenuEntryDefinition> ENTRIES = List.of(
            // SATIS (SS5)
            // bkz. PROGRESS.md madde 39 - "Müşteri Tanımlama"/"Satış Faturası"/"İrsaliye Oluşturma"
            // gibi dogrudan form acan menu kalemleri KALDIRILDI; tum ekleme/olusturma islemleri
            // ilgili Liste ekraninin (Musteri Listesi'ndeki "+ Ekle", Fatura Listesi'ndeki
            // "+ Fatura Olustur", Irsaliye Listesi'ndeki "+ İrsaliye Oluştur") butonlari uzerinden
            // yapilir - route'lar (App.tsx) DEGISMEDI, yalnizca sidebar'dan kaldirildi.
            MenuEntryDefinition.always("/sales/customers", "Müşteri Listesi", "SALES"),
            // bkz. PROGRESS madde 117 - Plasiyer / Satış Temsilcisi master-data (SATIŞ >
            // TANIMLAMALAR). AppLayout.tsx categorize() "/sales/representatives" rotasını açık
            // özel-durumla SETUP (Tanımlamalar) akordiyonuna yerleştirir.
            MenuEntryDefinition.always("/sales/representatives", "Plasiyer Listesi", "SALES"),
            // bkz. PROGRESS madde 116 (VertiCore Teklif/Sipariş modülü) - SATIŞ > İŞLEMLER.
            // Rota "/reports"/"/settings" içermediğinden AppLayout.tsx categorize() otomatik
            // olarak "İşlemler" alt kategorisine yerleştirir.
            MenuEntryDefinition.always("/sales/offers", "Teklif Listesi", "SALES"),
            MenuEntryDefinition.always("/sales/orders", "Sipariş Listesi", "SALES"),
            // bkz. PROGRESS madde 156 - Satış = "Giden", Satın Alma = "Gelen" (e-Dönüşüm yön
            // terminolojisiyle hizalandı; gelen e-Belge çekme motoruyla birlikte).
            MenuEntryDefinition.always("/sales/invoices", "Giden Faturalar", "SALES"),
            MenuEntryDefinition.always("/sales/returns", "İadeler", "SALES"),
            // bkz. "POS TERMİNALİ, SICAK SATIŞ FİŞLERİ VE GÜN SONU (Z-RAPORU) MİMARİSİ" master
            // prompt bölüm 1 - eski tekil "Hızlı Satış (POS)" (/sales/pos) kaydı bu iki kayıtla
            // DEĞİŞTİRİLDİ. bkz. "POS MENÜ ELEMANLARININ SIDEBAR'DA GÖRÜNMESİ VE FEATURE TOGGLE
            // KALDIRILMASI" bugfix master promptu - ilk sürümde madde 42'nin Sektörel Profil
            // Sihirbazı toggle'ıyla (POS_ENABLED) korunan gate BİLİNÇLİ olarak TAMAMEN
            // KALDIRILDI; bu iki kayıt artık her şirkette KOŞULSUZ görünür (GÖREV'in kendi
            // talebi - `PresetWizardService`'in POS_ENABLED parametresinin KENDİSİ, sistem
            // parametresi olarak, DOKUNULMADAN kalır; yalnızca sidebar'ın ona bakması kaldırıldı).
            MenuEntryDefinition.always("/sales/pos/terminal", "POS Terminali", "SALES"),
            // bkz. PROGRESS madde 136 MODÜL 1 - eski 3 ayrı POS sayfası (Sıcak Satış Fişleri +
            // Vardiya/Z-Raporu + ÖKC Mutabakatı) TEK sekmeli konsolda birleştirildi. Eski rotalar
            // App.tsx'te bu rotaya <Navigate> ediyor.
            MenuEntryDefinition.always("/sales/pos-operations", "POS Operasyon & Kasa Yönetimi", "SALES"),
            // bkz. "SIDEBAR YENİDEN YAPILANDIRMASI VE HAREKET RAPORLARI REFACTORING" master
            // prompt bölüm 1 - Satış/Satın Alma/Stok Hareketleri İŞLEMLER'den RAPORLAR'a taşındı;
            // rota "/reports/movements" öneki aldığı için AppLayout.tsx'in categorize() otomatik
            // yerleştirmesiyle RAPORLAR altına düşer (menü sırası/gruplaması BURADA değil, orada
            // rota önekinden türetilir).
            MenuEntryDefinition.always("/sales/reports/movements", "Satış Hareketleri", "SALES"),
            // bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR
            // EKRANININ EKLENMESİ" (madde 69) - eski "/sales/reports" (Satis Raporlari, tek
            // sayfa, in-memory findAll() bazli) TAMAMEN kaldirildi; yerine asagidaki bagimsiz
            // "REPORTS" modulu geldi.
            MenuEntryDefinition.booleanGated(
                    "/sales/delivery-notes", "Giden İrsaliyeler", "SALES", "SALES_OPEN_DELIVERY_NOTE_ENABLED"),
            // bkz. "FATURA & İRSALİYE STATÜ SADELEŞTİRMESİ, TABLO SÜTUN REFACTORING, CARİ DETAY
            // VE İADE EKRANLARI TEMİZLİĞİ" master prompt bölüm 4 (madde 77) - madde 76'da eklenen
            // bağımsız "İadeler" LİSTESİ menü kalemi TEKRAR kaldırıldı: iadeler artık ayrı bir
            // ekranda değil, doğrudan Fatura Listesi içinde "Fatura Tipi = İade" filtresiyle
            // görünür (bkz. InvoiceListPage.tsx/PurchaseInvoiceListPage.tsx creditNoteToInvoiceRow
            // adaptörü). CreditNote motoru VE oluşturma formu (ReturnFormPage.tsx, route'ları
            // App.tsx'te KALDI - Fatura Listesi'ndeki "İade Et" hala bu route'a yönlendirir)
            // AYNEN korunur - yalnızca bağımsız LİSTE kaldırılır.
            // bkz. PROGRESS.md madde 41 - Arac/Rota Tanimlama, Arac Stok Yukleme, Gun Sonu Arac
            // Mutabakati VE Sicak/Hizli Satis (POS) menu kalemleri + route'lari + sayfalari
            // TAMAMEN kaldirildi (kullaniciyla teyit edildi - route'lar da silindiginden bu 4'u
            // birbirine bagimliydi, biri kalinca digerleri anlamsizlasirdi). "İade Oluşturma"
            // menu kalemi de kaldirildi (route'lar App.tsx'te KALDI - Fatura Listesi'ndeki
            // Akilli Islemler menusundeki "İade Et" hala bu route'lara yonlendirir).
            // bkz. GÖREV bölüm 2.A - Musteri/Tedarikci Grup Yonetimi (SATIS/SATIN ALMA > Kurulum).
            // Rota adi "settings/" iceriyor -> AppLayout.tsx'teki categorize() otomatik olarak
            // "Kurulum" alt kategorisine yerlestirir. adminManagerOnly=true -> menude yalnizca
            // ADMIN/MANAGER rolune GORUNUR (gercek yetkilendirme sunucuda PermissionService.
            // requireAdminOrManager ile ZATEN zorunlu kilinir - bu yalnizca UX: baska bir role
            // hemen 403 verecek bir linkin sidebar'da gorunmesini onler).
            MenuEntryDefinition.adminManagerOnly("/sales/settings/customer-groups", "Müşteri Grup Listesi", "SALES"),
            // bkz. "SİSTEM KONTROL PANELİ" master promptu bölüm 1 - "Satış Kurulumu" menü
            // kaydı KALDIRILDI (sayfa /system/control-panel'e tasindi, bkz. asagidaki YENİ
            // "Kontrol Paneli" kaydı SISTEM modulunde) - route hala /sales/settings'e
            // yonlendirme olarak App.tsx'te YASIYOR, sadece SIDEBAR kaydi kaldirildi.
            // bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt
            // bölüm 4 - madde 69'da bağımsız bir "RAPORLAR" üst modülü olarak eklenen 3 rapor
            // artık SATIŞ modülünün "Raporlar" alt kategorisine (module="SALES", route
            // "/reports/..." içerdiğinden AppLayout.tsx'teki categorize() otomatik olarak
            // buraya yerleştirir - diğer Satış Raporları'yla AYNI mekanizma) taşındı; eski
            // bağımsız "RAPORLAR" üst modülü bloğu TAMAMEN kaldırıldı.
            MenuEntryDefinition.always("/reports/b2b-sales-analysis", "Müşteri Bazlı Satış Analizi", "SALES"),
            // bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 3 - "Müşteri
            // Alacak ve Yaşlandırma Raporu" buradan (SATIŞ) KALDIRILDI, Finans modülüne taşındı
            // (bkz. aşağıdaki FİNANS bloğu). Eski rota App.tsx'te yeni rotaya yönlendiriyor.
            // bkz. kullanıcı talebi - "Sıcak Satış ve POS Kasa Raporu" TAMAMEN kaldırıldı
            // (PosSale/PosSalesAnalysis* hiçbir yerde yazılmayan, ölü bir veri modeliydi).

            // SATIN ALMA (SS6)
            MenuEntryDefinition.always("/purchases/suppliers", "Tedarikçi Listesi", "PURCHASE"),
            // bkz. PROGRESS madde 157 - RFQ / Tedarikçi Teklifleri / Kıyaslama Matrisi KALDIRILDI;
            // yerine bağımsız "Satınalma Talepleri" (İç Talep) listesi (mali verisiz).
            MenuEntryDefinition.always("/purchases/requisitions", "Satınalma Talepleri", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/orders", "Satın Alma Siparişleri", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/invoices", "Gelen Faturalar", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/returns", "İadeler", "PURCHASE"),
            // bkz. PROGRESS madde 156 - gelen e-Fatura/e-Arşiv/e-İrsaliye çekme (staging) ekranı.
            MenuEntryDefinition.always("/purchases/inbound-edocuments", "Gelen e-Belgeler", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/reports/movements", "Satın Alma Hareketleri", "PURCHASE"),
            // bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture"
            // master prompt bölüm 2 - eski, bağımsız "Satın Alma Raporları" (/purchases/
            // reports, PurchaseReportsPage.tsx) menü kaydı VE route'u TAMAMEN kaldırıldı;
            // Satın Alma raporlarına artık yalnızca aşağıdaki 2 ekran üzerinden erişilir
            // (madde 69'daki Satış tarafı 3 raporun BİREBİR aynı deseni - route "/reports/..."
            // içerdiğinden AppLayout.tsx categorize() otomatik yerleştirir).
            // bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 3 - "Tedarikçi
            // Borç ve Yaşlandırma Raporu" buradan (SATIN ALMA) KALDIRILDI, Finans modülüne
            // taşındı (bkz. aşağıdaki FİNANS bloğu). Eski rota App.tsx'te yeni rotaya yönlendiriyor.
            MenuEntryDefinition.always(
                    "/purchases/reports/supplier-purchase-analysis", "Tedarikçi Bazlı Satın Alma ve Ürün Analiz Raporu", "PURCHASE"),
            MenuEntryDefinition.booleanGated(
                    "/purchases/delivery-notes", "Gelen İrsaliyeler", "PURCHASE", "PURCH_OPEN_DELIVERY_NOTE_ENABLED"),
            // bkz. madde 77 - Satış tarafındaki "İadeler" liste kaldırmasıyla SİMETRİK (yukarıdaki
            // açıklamaya bakınız).
            MenuEntryDefinition.adminManagerOnly("/purchases/settings/supplier-groups", "Tedarikçi Grup Listesi", "PURCHASE"),
            // bkz. SATIS'taki AYNI yorum - "Satın Alma Kurulumu" menü kaydı KALDIRILDI.

            // STOK (SS7)
            // bkz. PROGRESS.md madde 40 - "Ürün Kartı Tanımlama" menu kaleminden
            // KALDIRILDI; ekleme yalnizca Stok/Urun Listesi'ndeki "+ Yeni Ekle"
            // uzerinden yapilir (Musteri/Tedarikci listesindeki desenle ayni).
            MenuEntryDefinition.always("/inventory/products", "Stok/Ürün Listesi", "INVENTORY"),
            // bkz. PROGRESS madde 142 - "Depo Listesi"/"Şoför Listesi"/"Stok Sayım" STOK
            // modülünden KALDIRILDI (bu 3 kayıt madde 141'den beri WMS modülünde de AYNI rotaya
            // İKİNCİ bir kısayol olarak vardı - artık TEK kısayol, aşağıdaki "DEPO & LOJİSTİK
            // YÖNETİMİ" (module="WMS") bloğunda kalır; route'lar/backend/sayfalar DEĞİŞMEDİ).
            MenuEntryDefinition.always("/inventory/reports/movements", "Stok Hareketleri", "INVENTORY"),
            // bkz. PROGRESS madde 137 - Merkezi Stok Fişleri Konsolu (Voucher Engine): dağınık
            // Fire/Zayi + Konsinye + Depo Transfer + Sayım Farkı + Açılış/Manuel Düzeltme buraya birleşti.
            // bkz. PROGRESS madde 142 - "Stok Fişleri" → "Stok Fiş Listesi" olarak yeniden adlandırıldı.
            MenuEntryDefinition.always("/inventory/vouchers", "Stok Fiş Listesi", "INVENTORY"),
            // bkz. PROGRESS madde 173 - "Konsinye Sat": müşteride bekleyen konsinye malının
            // (CONSIGNMENT/OUT ile sevk edilmiş, henüz faturalanmamış) faturalaşması. UI/UX
            // Yeniden Tasarım Paketi madde 5 ek düzeltme - iş akışı olarak SATIŞ işlemidir, bu
            // yüzden sidebar'da SATIŞ > İŞLEMLER altına taşındı (rota/veri hâlâ /inventory/** ve
            // INVENTORY RBAC'i altında - yalnızca menü GRUPLAMASI değişti, moduleKeyForPath
            // rota önekine göre çalıştığından erişim izni etkilenmedi).
            MenuEntryDefinition.always("/inventory/consignment-settlement", "Konsinye Sat", "SALES"),
            // bkz. PROGRESS madde 194 - "Konsinye Al": bizde bekleyen tedarikçi konsinyesinin
            // (CONSIGNMENT/IN ile fiilen depoya alınmış, henüz faturalanmamış) faturalaşması -
            // madde 173'ün simetriği. UI/UX Yeniden Tasarım Paketi madde 5 ek düzeltme - SATIN
            // ALMA işlemidir, sidebar'da SATIN ALMA > İŞLEMLER altına taşındı (yukarıdaki yorumla
            // aynı gerekçe - rota değişmedi, yalnızca menü grubu).
            MenuEntryDefinition.always("/inventory/consignment-settlement-purchase", "Konsinye Al", "PURCHASE"),
            // bkz. "ESKİ STOK RAPORLARI EKRANININ TEMİZLENMESİ VE 3 ADET YENİ GELİŞMİŞ STOK
            // ANALİZ & RAPORLAMA MODÜLÜNÜN EKLEMESİ" master prompt bölüm 1 - eski, tek "Stok
            // Raporlari" (`/inventory/reports`, InventoryReportsPage.tsx - Envanter Değeri/Stok
            // Devir Hızı/Ölü Stok) TAMAMEN kaldırıldı; yerine 3 AYRI, "/reports/" içeren rota
            // (categorize() otomatik "Raporlar" alt kategorisine yerleştirir - diğer modüllerdeki
            // AYNI desen).
            MenuEntryDefinition.always("/inventory/reports/current-status", "Anlık Stok Durumu", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/reports/reorder-alerts", "Kritik Stok Alarmı", "INVENTORY"),
            // bkz. UI/UX yeniden tasarım paketi madde 1 - konsinye bakiyelerinin (Konsinye Sat/Al)
            // parti-bazlı, tüm carileri kapsayan tek bir salt-okunur döküm raporu.
            MenuEntryDefinition.always("/inventory/reports/consignment-stock", "Konsinye Stok Durumu", "INVENTORY"),
            // bkz. PROGRESS madde 139 - "Stok Hareket Logu" sidebar kaydı KALDIRILDI; "Bakiye"
            // kolonu "Stok Hareketleri"ne taşındı, tekil takip ekranı olarak o kaldı.
            // bkz. PROGRESS madde 132 FAZ A ([TC-DEPO-002/003]).
            MenuEntryDefinition.always("/inventory/reports/expiring-lots", "SKT Yaklaşan / Geçen Stok", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/reports/stock-valuation", "Stok Değerleme Raporu", "INVENTORY"),
            // bkz. PROGRESS madde 134 FAZ C ([TC-DEPO-002 / TC-MIZAN-009]) - lot izlenebilirlik matrisi.
            MenuEntryDefinition.always("/inventory/reports/traceability", "Seri/Lot İzlenebilirlik Matrisi", "INVENTORY"),
            // bkz. GÖREV bölüm 3 - Kategori Iliski Listesi (sinirsiz hiyerarsi) - normal
            // INVENTORY RBAC'ine tabidir (adminManagerOnly DEGIL, bkz. CategoryController).
            MenuEntryDefinition.always("/inventory/settings/categories", "Kategori İlişki Listesi", "INVENTORY"),
            // bkz. PROGRESS madde 123 bölüm 3 - "Ürün Tip Listesi" (dinamik ürün tipi tanımı).
            // Route "/settings/" içerdiğinden categorize() otomatik "Tanımlamalar" alt kategorisine koyar.
            MenuEntryDefinition.always("/inventory/settings/product-types", "Ürün Tip Listesi", "INVENTORY"),
            // bkz. UI/UX Yeniden Tasarım Paketi madde 2 - "Birim Tanımlama": ürün formundaki
            // serbest-metin birim kodu girişleri yerine bu merkezi katalogdan seçim yapılır.
            MenuEntryDefinition.always("/inventory/settings/units", "Birim Tanımlama", "INVENTORY"),
            // bkz. SATIS'taki AYNI yorum - "Stok Kurulumu" menü kaydı KALDIRILDI.
            // bkz. PROGRESS madde 142 - eski "Depo Lokasyon Listesi" (madde 138) kaydı STOK >
            // TANIMLAMALAR'dan KALDIRILDI (aşağıdaki WMS bloğundaki AYNI rotaya TEK kısayol kaldı).

            // DEPO & LOJİSTİK YÖNETİMİ (WMS, bkz. PROGRESS madde 141) - STOK'a KARDEŞ yeni ana
            // modül. "Depo Listesi"/"Depo Lokasyon Listesi"/"Şoför ve Araç Listesi"/"Stok Sayım"
            // mevcut STOK sayfalarının AYNI rotalarına işaret eder - yeni bir sayfa/backend
            // YAZILMADI. bkz. PROGRESS madde 142 - bu 4 kaydın STOK modülündeki eski (module=
            // "INVENTORY") kopyaları KALDIRILDI, artık yalnızca burada (module="WMS") tek
            // kısayol olarak var.
            MenuEntryDefinition.always("/inventory/warehouses", "Depo Listesi", "WMS"),
            MenuEntryDefinition.always("/inventory/warehouse-locations", "Depo Lokasyon Listesi", "WMS"),
            MenuEntryDefinition.always("/inventory/drivers", "Şoför ve Araç Listesi", "WMS"),
            MenuEntryDefinition.always("/wms/inbound", "Mal Kabul Listesi", "WMS"),
            MenuEntryDefinition.always("/wms/outbound", "Sevkiyat Listesi", "WMS"),
            MenuEntryDefinition.always("/wms/putaway", "Lokasyon Yerleştirme", "WMS"),
            MenuEntryDefinition.always("/inventory/counting/list", "Stok Sayım", "WMS"),
            MenuEntryDefinition.always("/wms/reports/capacity", "Depo Doluluk Raporu", "WMS"),
            MenuEntryDefinition.always("/wms/reports/location-inventory", "Lokasyon Stok Raporu", "WMS"),

            // FİYAT VE ANLAŞMA YÖNETİMİ (bkz. PROGRESS madde 126 - Pricing & Contract Engine).
            // bkz. UI/UX Yeniden Tasarım Paketi madde 9 - PRICING artık AppLayout.tsx'teki
            // MODULES_WITH_SUBCATEGORIES setinde: bu 4 rota Tanımlamalar/Raporlar akordiyonuna
            // düşer (categorize() özel-durum satırları), İşlemler grubu hiç kullanılmadığından
            // otomatik gizlenir. bkz. madde 7 - "Grup Bazlı Anlaşmalar" artık ayrı bir menü öğesi
            // değil; "Cari Anlaşmalar" formunun kendi içindeki "Cari Türü" seçimiyle kapsanıyor.
            MenuEntryDefinition.always("/pricing/price-lists", "Fiyat Listeleri", "PRICING"),
            MenuEntryDefinition.always("/pricing/agreements", "Cari Anlaşmalar", "PRICING"),
            MenuEntryDefinition.always("/pricing/history", "Fiyat Override Geçmişi", "PRICING"),
            // bkz. PROGRESS madde 143 - Kampanya (kod-tabanlı/sepet-eşikli/hediye-ürünlü promosyon)
            // katmanı, mevcut Cari Anlaşma/Fiyat Listesi motoruna additive olarak eklendi.
            MenuEntryDefinition.always("/pricing/campaigns", "Kampanyalar", "PRICING"),

            // FINANS (SS8)
            // bkz. GÖREV bölüm 2/3/4 (madde 63) - Liste/Form ayrımı: "/form" uç noktaları
            // artık menüde AYRI birer madde DEĞİL (yalnızca ilgili listedeki "+ Yeni ... Ekle"
            // butonuyla erişilir, Stok Ekleme mimarisiyle AYNI ilke - bkz. IMPLEMENTED_ROUTES
            // içindeki "form" rotalarının menüde görünmediği önceki madde 60/61 kararları).
            MenuEntryDefinition.always("/finance/accounts", "Kasa/Banka Listesi", "FINANCE"),
            MenuEntryDefinition.always("/finance/transactions", "Tahsilat/Ödeme Giriş Listesi", "FINANCE"),
            MenuEntryDefinition.always("/finance/check-portfolio", "Çek/Senet Portföyü", "FINANCE"),
            MenuEntryDefinition.always("/finance/transfer-matching", "Havale Eşleştirme", "FINANCE"),
            MenuEntryDefinition.always("/finance/cheque-review", "Çek/Senet Teyit", "FINANCE"),
            // bkz. PROGRESS madde 144/11 - toplu "Finans Raporlari" giriş sayfası kaldırıldı;
            // finans raporlarına aşağıdaki bağımsız kayıtlardan erişilir.
            // bkz. "FİNANS MODÜLÜ RAPORLARI VE REFACTORING" master prompt bölüm 2/3 - 4 yeni
            // kurumsal rapor ekranı. İlk ikisi (Müşteri/Tedarikçi Yaşlandırma) Satış/Satın Alma
            // modüllerinden BURAYA taşındı (kod/hesaplama motoru DEĞİŞMEDİ, yalnızca menü
            // konumu/rota/breadcrumb) - bkz. AgingAnalysisPage.tsx/SupplierAgingAnalysisPage.tsx
            // yorumları.
            MenuEntryDefinition.always("/finance/reports/customer-aging", "Müşteri Alacak ve Yaşlandırma Raporu", "FINANCE"),
            MenuEntryDefinition.always("/finance/reports/supplier-aging", "Tedarikçi Borç ve Yaşlandırma Raporu", "FINANCE"),
            MenuEntryDefinition.always("/finance/reports/cash-bank-balances", "Kasa & Banka Anlık Bakiye Raporu", "FINANCE"),
            MenuEntryDefinition.always("/finance/reports/profit-loss-statement", "Gelir - Gider ve Özet Gelir Tablosu", "FINANCE"),
            // bkz. "MASTER PROMPT: UI/UX, TABLO, POPUP VE FİNANS MODÜLÜ SYSTEM REFACTORING" bölüm 4
            // - eski bağımsız "Çek/Senet Listesi" menü kaydı KALDIRILDI; Çek/Senet artık
            // Tahsilat/Ödeme Giriş Listesi'nin (yukarıdaki "/finance/transactions") İÇİNDE, ayrı
            // bir menü maddesi GEREKTİRMEDEN yönetilir (bkz. PaymentListPage.tsx/
            // PaymentFormPage.tsx) - `FIN_CHECK_NOTE_TRACKING_ENABLED` parametresi hala mevcut,
            // yalnızca kendi ayrı sayfası/menüsü yok.
            // bkz. SATIS'taki AYNI yorum - "Finans Kurulumu" menü kaydı KALDIRILDI.

            // MUHASEBE (SS9)
            MenuEntryDefinition.always("/accounting/chart-of-accounts", "Tek Düzen Hesap Planı", "ACCOUNTING"),
            // bkz. GÖREV bölüm 2 (madde 47) - bagimsiz "/form" olusturma sayfasi kaldirildi,
            // yerine Yevmiye Fiş Listesi + "+ Yeni Yevmiye Fişi" Drawer'i geldi (bkz.
            // JournalEntryListPage.tsx). Manuel olusturulanlarin YANI SIRA e-Fatura GİB
            // onayinda otomatik olusan fisler de (bkz. madde 46) bu AYNI listede gorunur.
            MenuEntryDefinition.always("/accounting/journal-entries", "Yevmiye Fiş Listesi", "ACCOUNTING"),
            // bkz. PROGRESS madde 128 - e-Defter Listesi, bağımsız "e-Dönüşüm Yönetimi" ana
            // modülünden Genel Muhasebe > İŞLEMLER'e (Yevmiye Fiş Listesi'nin hemen altına,
            // Mali Yıl'ın üstüne) taşındı. Rota "/accounting/operations/..." → AppLayout.tsx
            // categorize() otomatik olarak "İşlemler" alt kategorisine yerleştirir. Backend
            // enum/API/şema DEĞİŞMEDİ (API hâlâ /api/v1/edefter/**, RBAC hâlâ EDEFTER modülü).
            MenuEntryDefinition.always("/accounting/operations/e-defter", "e-Defter Listesi", "ACCOUNTING"),
            // Sayfaları/izinleri var ama menüde yoktu (yalnızca adresle açılıyordu)
            MenuEntryDefinition.always("/accounting/operations/fixed-assets", "Duran Varlık & Amortisman", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/operations/fx-revaluation", "Dönem Sonu Kur Değerleme", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/operations/note-rediscount", "Senet Reeskontu", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/operations/period-end-close", "Dönem Sonu Kapatma (7/A → 7/B)", "ACCOUNTING"),
            // bkz. PROGRESS madde 139 - Dönem Sonu Kur Değerleme / Duran Varlık & Amortisman /
            // Senet Reeskontu / Dönem Sonu Kapatma sidebar kayıtları KALDIRILDI; MUHASEBE ->
            // İŞLEMLER altında artık SADECE Yevmiye Fiş Listesi + e-Defter Listesi kalır. Bu 4
            // sayfaya artık Yevmiye Fiş Listesi'ndeki "İşlemler ▾" dropdown'ından erişilir
            // (bkz. JournalEntryListPage.tsx) - rotalar/backend DEĞİŞMEDİ, yalnızca sidebar
            // girişleri kaldırıldı.
            // bkz. PROGRESS madde 134 FAZ C ([TC-FIN-008] / [TC-POS-004]) - yemek çeki firması mutabakat.
            // bkz. "UI/UX Standardizasyonu" yönergesi madde F - Yemek Çeki modülü 2 sayfaya bölündü.
            MenuEntryDefinition.always("/finance/meal-tickets", "Yemek Çeki Firma Listesi", "FINANCE"),
            MenuEntryDefinition.always("/finance/meal-tickets/reconciliation", "Yemek Çeki Dönem Mutabakatı", "FINANCE"),
            // bkz. PROGRESS madde 134 FAZ C ([TC-MIZAN-009]) - alt defter ↔ mizan mutabakatı.
            MenuEntryDefinition.always("/accounting/reports/sub-ledger-reconciliation", "Alt Defter / Mizan Mutabakatı", "ACCOUNTING"),
            // bkz. PROGRESS madde 135 ([TC-VERGI-142/143]) - Ba/Bs + KDV1 + Muhtasar beyanname hazırlık.
            MenuEntryDefinition.always("/accounting/reports/tax-declarations", "Beyanname Hazırlık (Ba/Bs · KDV · Muhtasar)", "ACCOUNTING"),
            // bkz. PROGRESS madde 135 ([TC-VERGI-105/106]) - e-SMM / e-Müstahsil Makbuzu.
            MenuEntryDefinition.always("/accounting/operations/professional-receipts", "e-SMM / e-Müstahsil Makbuzu", "ACCOUNTING"),
            // bkz. PROGRESS madde 135 BÖLÜM B.
            MenuEntryDefinition.always("/settings/payment-terms", "Ödeme Koşulları", "FINANCE"),
            MenuEntryDefinition.always("/settings/exchange-rates", "Döviz Kurları", "ACCOUNTING"),
            // bkz. "UI/UX Standardizasyonu" yönergesi madde B - "Çok Kademeli Onay Akışı" sayfası
            // (/sales/approvals) menü + rota bağlantıları kaldırıldı (backend ApprovalController atıl).
            // bkz. PROGRESS madde 157 - eski "/purchases/requests-and-offers" konsolu (İç Talepler +
            // Tedarikçi Teklifleri + Kıyaslama Matrisi) KALDIRILDI; İç Talep artık SATIN ALMA >
            // İŞLEMLER altında bağımsız "Satınalma Talepleri" kaydı (yukarıda).
            // bkz. PROGRESS madde 136 MODÜL 1 - "/pos/shifts", "/pos/okc" ve
            // "/sales/operations/bulk-invoicing" sidebar kayıtları kaldırıldı: ilk ikisi POS
            // Operasyon Konsolu sekmelerine, üçüncüsü İrsaliye Listesi > İşlemler dropdown'ına taşındı.
            MenuEntryDefinition.always("/settings/document-templates", "Belge Şablonları", "SYSTEM"),
            // bkz. "TABLO, LİNK STİLLERİ VE SIDEBAR HİYERARŞİSİ DÜZELTMELERİ" master promptu
            // bkz. PROGRESS madde 241 FAZ 5 - "Yevmiye Otomasyonu" menü girdisi SİLİNDİ: statik
            // kural tablosu/ekranı, bileşen tabanlı dinamik yevmiye motoruyla DEĞİŞTİRİLDİ (motor
            // artık Hesap Bağlantısı ekranlarını kullanıyor, ayrı bir kural tanımlama ekranına
            // gerek kalmadı - bkz. `com.serp.engine.dynamic.PostingBlueprintRegistry`).
            // bkz. yukarıdaki GÖREV bölüm 4.A - "Muhasebe Hareketleri" MUHASEBE -> İŞLEMLER'den
            // MUHASEBE -> RAPORLAR'a taşındı; madde 90'ın Satış/Satın Alma/Stok Hareketleri'nde
            // kullandığı AYNI teknik (rota adına "/reports/" eklemek, AppLayout.tsx'teki
            // categorize()'ın "route.includes('/reports')" kuralı otomatik yerleştirir).
            MenuEntryDefinition.always("/accounting/reports/transactions", "Muhasebe Hareketleri", "ACCOUNTING"),
            // bkz. PHASE 1 (Muhasebe Altyapısı) - Mali Yıl (Fiscal Year) yönetimi.
            // bkz. PROGRESS madde 139 - İŞLEMLER'den TANIMLAMALAR'a taşındı (rota bilinçli
            // olarak korundu; AppLayout.tsx categorize() özel-durumu SETUP'a yönlendirir).
            MenuEntryDefinition.always("/accounting/fiscal-years", "Mali Yıl", "ACCOUNTING"),
            // bkz. AGENT_PROGRESS.md "Raporlarin Ayri Sayfalara Bolunmesi" (kullanici talebi) -
            // eskiden tek bir birlesik "Muhasebe Raporlari" (/accounting/reports) sayfasiydi;
            // artik her rapor kendi sayfasinda, hepsi "route.includes('/reports')" sayesinde
            // (bkz. AppLayout.tsx categorize()) otomatik olarak Muhasebe > Raporlar alt
            // kategorisinde gruplanir - digerleriyle (Satis/Satin Alma/Stok/Finans Raporlari)
            // AYNI mekanizma.
            MenuEntryDefinition.always("/accounting/reports/trial-balance", "Mizan", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/reports/balance-sheet", "Bilanço", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/reports/income-statement", "Gelir Tablosu", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/reports/ledger", "Muavin Defter", "ACCOUNTING"),
            // bkz. PHASE 8 (Muhasebe Altyapısı) - GÖREV'in yasal anlamdaki Yevmiye Defteri'i;
            // mevcut "Muhasebe Hareketleri" (/accounting/transactions) İLE KARIŞTIRILMASIN -
            // bkz. AccountingReportController sınıf yorumu (iki ekranın FARKLI amaçları).
            MenuEntryDefinition.always("/accounting/reports/journal-book", "Yevmiye Defteri", "ACCOUNTING"),
            // bkz. SATIS'taki AYNI yorum - "Muhasebe Kurulumu" menü kaydı KALDIRILDI.
            // bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING & SİSTEM TANIMLAMALARI MODÜLÜNÜN
            // KALDIRILMASI" master prompt bölüm 1 - eskiden "SISTEM TANIMLAMALARI / MASTER DATA"
            // modülü altında (aşağıda kaldırılan) 2 sekmeli sayfanın (Finans & Vergi Tanımları /
            // Fatura & Satış Tanımları) İÇİNDEKİ 6 sekme, artık MUHASEBE modülünün kendi Kurulum
            // alt kategorisinde (rota "/settings" İÇERMEDİĞİNDEN AppLayout.tsx'teki categorize()
            // güncellenip "/setup" da SETUP'a eşlendi) 6 BAĞIMSIZ sayfadır - iş mantığı/backend
            // (MasterDataController, category bazlı) DEĞİŞMEDİ, yalnızca menü konumu/rota.
            MenuEntryDefinition.always("/accounting/setup/tax-offices", "Vergi Daireleri", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/setup/currencies", "Para Birimleri", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/setup/vat-rates", "KDV Oranları", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/setup/invoice-scenarios", "Fatura Senaryoları", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/setup/invoice-types", "Fatura Tipleri", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/setup/payment-types", "Ödeme Tipleri", "ACCOUNTING"),
            // bkz. UI/UX Yeniden Tasarım Paketi madde 12 - "Özel Vergi Listesi": ürün formundaki
            // ÖTV/ÖİV serbest-metin alanları yerine bu tanım listesinden seçilir.
            MenuEntryDefinition.always("/accounting/setup/special-taxes", "Özel Vergi Listesi", "ACCOUNTING"),
            // bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu) - Otomatik Yevmiye
            // Kuralları'nın yanına, aynı ACCOUNTING > Kurulum akordiyonuna. Faz 3'te ("Vergi
            // Hesap Bağlantısı"/"Banka Kasa Hesap Bağlantısı" ile isim tutarlılığı için) "Hesap
            // Eşleştirme Kuralları" → "Cari Hesap Bağlantısı" olarak yeniden adlandırıldı - route
            // DEĞİŞMEDİ.
            MenuEntryDefinition.always("/accounting/setup/account-mappings", "Cari Hesap Bağlantısı", "ACCOUNTING"),
            // bkz. "Hesap Eşleştirme Kuralları" ÖTV/ÖİV - KDV (salt-okunur referans) + Özel Vergi
            // Tanımları (düzenlenebilir, Özel Vergi Listesi ekranıyla AYNI accountCode alanı).
            MenuEntryDefinition.always("/accounting/setup/tax-account-mappings", "Vergi Hesap Bağlantısı", "ACCOUNTING"),
            // bkz. aynı desen - Kasa/Banka/POS kartlarının accountCode'unu toplu görüntüler/
            // düzenler (CashBankAccountController'daki AYNI alan/uç, kartla senkron).
            MenuEntryDefinition.always("/accounting/setup/cash-bank-account-mappings", "Banka/Kasa Hesap Bağlantısı", "ACCOUNTING"),
            // bkz. PROGRESS madde 235 - aynı desen, Ürün/Ürün Kategorisi × 600/621/153.
            MenuEntryDefinition.always("/accounting/setup/account-roles", "Muhasebe Hesap Tanımları", "ACCOUNTING"),
            // bkz. "mali müşavir gözüyle e-Defter incelemesi" madde 6 - edefter_rule_versions
            // (GİB deadline/dosya boyutu/saklama süresi/XSD sürümü) artık SQL yerine buradan yönetilir.
            MenuEntryDefinition.always("/accounting/setup/edefter-rules", "e-Defter Kural Parametreleri", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/setup/product-account-mappings", "Stok Hesap Bağlantısı", "ACCOUNTING"),
            // bkz. PROGRESS madde 238 - aynı desen, Personel/Departman/Şirket Geneli × 15 bordro
            // hesap rolü (kullanıcı 2026-09-18'de İK > Kurulum'dan buraya taşınmasını istedi).
            MenuEntryDefinition.always("/accounting/setup/payroll-account-mappings", "Personel Hesap Bağlantısı", "ACCOUNTING"),

            // İNSAN KAYNAKLARI (bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING
            // GELİŞTİRME SPESİFİKASYONU" master prompt bölüm 1 - Sidebar Navigasyon Hiyerarşisi:
            // İŞLEMLER (Personel/İzin/Bordro) + RAPORLAR (Maliyet Analizi). Route'lar "/hr/
            // operations/..." ve "/hr/reports/..." içerdiğinden AppLayout.tsx'teki categorize()
            // bunları otomatik olarak sırasıyla "İşlemler"/"Raporlar" alt kategorilerine
            // yerleştirir (diğer modüllerdeki AYNI mekanizma).
            // bkz. Faz S / S2b - E-Ticaret (isteğe bağlı modül; şirkete açılmadıkça menüde görünmez)
            MenuEntryDefinition.always("/storefront/storefronts", "Vitrinler", "STOREFRONT"),
            MenuEntryDefinition.always("/storefront/products", "Vitrin Ürünleri", "STOREFRONT"),
            MenuEntryDefinition.always("/storefront/content", "Kategoriler ve İçerik", "STOREFRONT"),
            MenuEntryDefinition.always("/storefront/requests", "Vitrin Talepleri", "STOREFRONT"),
            MenuEntryDefinition.always("/storefront/applications", "Bayi Başvuruları", "STOREFRONT"),
            MenuEntryDefinition.always("/storefront/accounts", "Vitrin Hesapları", "STOREFRONT"),
            MenuEntryDefinition.always("/hr/operations/employees", "Personel Listesi", "HR"),
            MenuEntryDefinition.always("/hr/operations/leave-requests", "İzin Talepleri Listesi", "HR"),
            MenuEntryDefinition.always("/hr/operations/payroll", "Aylık Bordro & Maaş Tahakkuk Listesi", "HR"),
            // bkz. PROGRESS madde 132 FAZ A ([TC-PUANTAJ-001], [TC-BORDRO-017]).
            MenuEntryDefinition.always("/hr/operations/attendance", "Aylık Puantaj (Devam Cetveli)", "HR"),
            MenuEntryDefinition.always("/hr/operations/severance", "Kıdem & İhbar Tazminatı Hesaplama", "HR"),
            MenuEntryDefinition.always("/hr/operations/garnishments", "İcra / Nafaka Dosyaları", "HR"),
            MenuEntryDefinition.always("/hr/reports/cost-analysis", "Personel Maliyet & Departman Analizi", "HR"),
            // bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master
            // prompt bölüm 1 - YENİ "Kurulum" alt kategorisi. Rota "/hr/setup/..." içerdiğinden
            // AppLayout.tsx'teki categorize() (madde 84'te "/setup" da SETUP'a eklenmişti)
            // otomatik olarak buraya yerleştirir - Muhasebe > Kurulum ile AYNI mekanizma.
            MenuEntryDefinition.always("/hr/setup/departments", "Departman Listesi", "HR"),
            MenuEntryDefinition.always("/hr/setup/titles", "Unvan Listesi", "HR"),
            MenuEntryDefinition.always("/hr/setup/employment-types", "Çalışma Türü Listesi", "HR"),
            MenuEntryDefinition.always("/hr/setup/leave-types", "İzin Türü Listesi", "HR"),
            MenuEntryDefinition.always("/hr/setup/leave-type-rules", "İzin Hak Ediş Kuralları", "HR"),
            MenuEntryDefinition.always("/hr/setup/payroll-parameters", "Yıl Bazlı Bordro Parametreleri", "HR"),
            // bkz. PROGRESS madde 237 FAZ 3 - Genelleştirilmiş Kazanç/Kesinti Kalemi sistemi:
            // yeni bir yardım/ikramiye/kesinti TİPİ artık koda dokunmadan buradan tanımlanır.
            MenuEntryDefinition.always("/hr/setup/payroll-item-definitions", "Bordro Kalem Tanımları", "HR"),

            // KULLANICI YONETIMI (bkz. kullanicinin "MASTER PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE
            // LOGİN EKRANI YENİLEMESİ" talimati bolum 1 - bu 4 sayfa bir onceki turda GECICI
            // olarak SISTEM akordiyonuna tasinmisti; bu talimat ACIKCA "İNSAN KAYNAKLARI'nin
            // hemen altinda, SİSTEM'in hemen üstünde" AYRI bir ana modul istiyor - module="USERS"
            // ile GERI ayristirildi. Modul SIRASI (HR ile SISTEM arasinda) AppLayout.tsx'teki
            // `grouped` map'inin bu ENTRIES dizisindeki ILK-GORULME sirasini izlemesiyle saglanir
            // (bkz. o dosyanin yorumu) - bu blok HR'DAN SONRA, SISTEM'DEN ONCE yerlestirildi.
            // Alt kategori (TANIMLAMALAR/ISLEMLER/RAPORLAR) gruplamasi AppLayout.tsx'teki
            // categorize() fonksiyonuna eklenen 2 ozel-durum kontrolüyle saglanir (Sifre
            // Politikasi->SETUP, Denetim Izi->REPORTS; Kullanici Listesi/Rol Yonetimi zaten
            // varsayilan OPERATIONS'a duser).
            MenuEntryDefinition.adminManagerOnly("/security-settings", "Şifre Politikası ve Güvenlik Ayarları", "USERS"),
            MenuEntryDefinition.adminManagerOnly("/users", "Kullanıcı Listesi", "USERS"),
            MenuEntryDefinition.adminManagerOnly("/roles", "Rol ve İzin Yönetimi", "USERS"),
            MenuEntryDefinition.adminManagerOnly("/audit-logs", "Denetim İzi ve Güvenlik Hareket Logları", "USERS"),

            // SISTEM (SS10)
            // bkz. "SİSTEM KONTROL PANELİ" VE MERKEZİ İŞ KURALLARI MİMARİSİ (PHASE 2)" master
            // promptu bölüm 1 - eskiden 6 modülün her birinde AYRI bir "X Kurulumu" menü kaydı
            // vardı (Satis/Satin Alma/Stok/Finans/Muhasebe/Sistem Kurulumu); hepsi KALDIRILDI,
            // yerine TEK, SISTEM modülü altında "Kontrol Paneli" kaydı geldi - GÖREV'in kendi
            // "Sidebar Konumu: SİSTEM akordiyonu altında" talimatıyla BİREBİR.
            MenuEntryDefinition.always("/system/control-panel", "Kontrol Paneli", "SYSTEM"),
            // bkz. kullanicinin E-Donusum master promptu bolum 2 - "Sistem Modulu Altinda...
            // Entegrasyonlar" - E_INTEGRATION_* system_parameters (V66) icin dedike sayfa.
            MenuEntryDefinition.always("/system/integrations", "Entegrasyonlar", "SYSTEM"),
            // bkz. GÖREV bölüm 1 (madde 45) - Numaratör Yönetimi; NumeratorController sabit
            // ADMIN/MANAGER tabanı gerektirir (bkz. o sınıfın yorumu) - adminManagerOnly=true
            // burada da CustomerGroupListPage ile AYNI UX-kolaylığı gerekçesiyle kullanılır.
            MenuEntryDefinition.adminManagerOnly("/settings/numerators", "Numaratör Yönetimi", "SYSTEM"),
            // bkz. test.md §15 (RC-4) - belge durum-geçiş kuralları (workflow_transition) yönetimi.
            MenuEntryDefinition.adminManagerOnly("/settings/workflows", "İş Akışı (Durum Geçişleri)", "SYSTEM"),
            // bkz. kullanıcının "PARAMETRİK SMTP E-MAİL VE SMS Ayarları MODÜLÜ" talimatı bölüm 3
            // - SMTP/SMS parametrik ayar ekranları AYNI "Sistem" akordiyonuna, HİÇBİR bilgi koda
            // gömülmeden eklendi (bkz. EmailSmsSettingsController/V68 migration -
            // system_parameters tablosunda saklanır). Kullanıcı Yönetimi ekranları (Kullanıcı
            // Listesi/Rol Yönetimi/Güvenlik Ayarları/Denetim İzi) ARTIK BURADA DEĞİL - "MASTER
            // PROMPT: KULLANICI YÖNETİMİ MODÜLÜ VE LOGİN EKRANI YENİLEMESİ" talimatıyla yukarıdaki
            // ayrı "Kullanıcı YONETIMI" (module="USERS") bloğuna taşındı.
            MenuEntryDefinition.adminManagerOnly("/system/email-settings", "E-Mail (SMTP) Ayarları", "SYSTEM"),
            MenuEntryDefinition.adminManagerOnly("/system/sms-settings", "SMS Ayarları", "SYSTEM"),
            // bkz. madde 159 (kullanıcı direktifi) - Çoklu Şirket FAZ 1: Şirket Profili artık
            // düzenlenebilir (V42'de "Kurulum ekranı kapsam dışı" notuyla salt-okunur bırakılmıştı).
            MenuEntryDefinition.adminManagerOnly("/system/company-profile", "Şirket Profili", "SYSTEM")

            // bkz. "MUHASEBE KURULUM SEKMELERİ REFACTORING & SİSTEM TANIMLAMALARI MODÜLÜNÜN
            // KALDIRILMASI" master prompt bölüm 2.3 - eski "SISTEM TANIMLAMALARI / MASTER DATA"
            // modülü (PROGRESS.md madde 38) BURADAN TAMAMEN KALDIRILDI: onu oluşturan yalnızca 2
            // menü kaydı (Finans & Vergi Tanımları / Fatura & Satış Tanımları) idi, ikisi de
            // yukarıda MUHASEBE > Kurulum altına 6 bağımsız sayfa olarak taşındı (bkz. yukarıdaki
            // "/accounting/setup/..." blok) - modülün kendisi artık BOŞ/işlevsiz olduğundan
            // (GÖREV'in "işlevi kalmayan Sistem Tanımlamaları modülü" gerekçesi) sidebar'dan da
            // silindi (bkz. AppLayout.tsx MODULE_LABELS/MODULE_ICONS).

            // bkz. kullanicinin E-Donusum master promptu bolum 1 - "Mevcut 'e-Dönüşüm' bağımsız
            // modülünü ve yan sayfalarını (GİB yönlendirme sayfaları dahil) tamamen sistemden
            // kaldır." Eski EFATURA modülü (E-Fatura Yönetimi/e-İrsaliye - Gelen/Giden 4 sayfa,
            // bkz. git geçmişi) BURADAN TAMAMEN SİLİNDİ; tüm GİB gönderim/sorgu/onay akışı artık
            // ilgili Fatura/İrsaliye Listesi ekranının KENDİSİNDE (in-place, yönlendirmesiz).
            );

    private final UserPermissionService userPermissionService;

    public MenuService(SystemParameterService systemParameterService, UserRepository userRepository,
            UserPermissionService userPermissionService) {
        this.systemParameterService = systemParameterService;
        this.userRepository = userRepository;
        this.userPermissionService = userPermissionService;
    }

    /** madde 242 adım 4 (test.md SIS-02) - her girdi kullanıcının o ekranı GÖRÜNTÜLEME iznine göre gösterilir
     * (API ile AYNI izin: {@code PermissionCatalog}). Eskiden yalnızca `adminManagerOnly` girdiler role göre
     * gizleniyor, geri kalan ~100 girdi izinden bağımsız herkese görünüyordu. `userId`, `platformAdminOnly`
     * girdilerin görünürlüğü için `users.is_platform_admin`i taze okur (JWT'de DEĞİL). */
    public List<MenuItemDto> getMenu(Long companyId, UserRole role, Long userId, boolean support) {
        boolean isPlatformAdmin = userId != null
                && userRepository.findById(userId).map(u -> Boolean.TRUE.equals(u.getIsPlatformAdmin())).orElse(false);
        java.util.Set<String> keys = userId == null ? java.util.Set.of() : userPermissionService.effectivePermissionKeys(userId);
        java.util.Set<String> disabledModules = entitlementService == null ? java.util.Set.of() : entitlementService.disabledModules(companyId);
        return ENTRIES.stream()
                .map(entry -> entry.toDto(companyId, isPlatformAdmin, keys, systemParameterService))
                // Sistem modülü (Şirket Profili hariç) yalnızca platform ekibinin destek oturumunda görünür.
                .map(item -> "SYSTEM".equals(item.module()) && !support && !"/system/company-profile".equals(item.route())
                        ? new MenuItemDto(item.route(), item.label(), item.module(), false, item.permissionKey()) : item)
                .map(item -> item.permissionKey() != null && entitlementService != null
                        && entitlementService.isScreenDisabled(companyId, item.permissionKey())
                        ? new MenuItemDto(item.route(), item.label(), item.module(), false, item.permissionKey()) : item)
                .map(item -> disabledModules.contains(item.module())
                        ? new MenuItemDto(item.route(), item.label(), item.module(), false, item.permissionKey()) : item)
                .toList();
    }

    /** Menü girdisinin rotasına karşılık gelen izin anahtarı (katalogda yoksa null - MenuPermissionCoverageTest yakalar). */
    public static String permissionKeyFor(String route) {
        return com.serp.security.rbac.PermissionCatalog.pageForRoute(route)
                .map(com.serp.security.rbac.PermissionCatalog.Page::key).orElse(null);
    }

    /** Tüm menü girdilerinin rotaları (kapsama testi için). */
    public static List<String> allRoutes() {
        return ENTRIES.stream().map(MenuEntryDefinition::route).toList();
    }

    private record MenuEntryDefinition(
            String route,
            String label,
            String module,
            String booleanParamKey,
            String enumParamKey,
            String expectedEnumValue,
            boolean adminManagerOnly,
            boolean platformAdminOnly) {

        static MenuEntryDefinition always(String route, String label, String module) {
            return new MenuEntryDefinition(route, label, module, null, null, null, false, false);
        }

        static MenuEntryDefinition adminManagerOnly(String route, String label, String module) {
            return new MenuEntryDefinition(route, label, module, null, null, null, true, false);
        }

        /** bkz. madde 160 devam (kullanıcı direktifi) - normal (company_id bazlı) `role`
         * matrisinin TAMAMEN DIŞINDA (bkz. PlatformAdminController sınıf yorumu) - yalnızca
         * `users.is_platform_admin=true` işaretli kullanıcılara görünür. */
        static MenuEntryDefinition platformAdminOnly(String route, String label, String module) {
            return new MenuEntryDefinition(route, label, module, null, null, null, false, true);
        }

        static MenuEntryDefinition booleanGated(String route, String label, String module, String booleanParamKey) {
            return new MenuEntryDefinition(route, label, module, booleanParamKey, null, null, false, false);
        }

        static MenuEntryDefinition enumGated(
                String route, String label, String module, String enumParamKey, String expectedEnumValue) {
            return new MenuEntryDefinition(route, label, module, null, enumParamKey, expectedEnumValue, false, false);
        }

        MenuItemDto toDto(Long companyId, boolean isPlatformAdmin, java.util.Set<String> permissionKeys,
                SystemParameterService systemParameterService) {
            boolean enabled = true;
            if (booleanParamKey != null) {
                enabled = systemParameterService.getBoolean(companyId, booleanParamKey, false);
            } else if (enumParamKey != null) {
                enabled = expectedEnumValue.equals(
                        systemParameterService.getString(companyId, enumParamKey, expectedEnumValue));
            }
            String permissionKey = permissionKeyFor(route);
            if (platformAdminOnly) {
                // Şirketler - normal izin ağacının dışında, yalnızca platform yöneticileri.
                enabled = enabled && isPlatformAdmin;
            } else if (permissionKey == null || !permissionKeys.contains(permissionKey)) {
                enabled = false;
            }
            return new MenuItemDto(route, label, module, enabled, permissionKey);
        }
    }
}
