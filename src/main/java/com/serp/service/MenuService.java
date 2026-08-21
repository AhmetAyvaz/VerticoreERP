package com.serp.service;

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

    private static final List<MenuEntryDefinition> ENTRIES = List.of(
            // SATIS (SS5)
            // bkz. PROGRESS.md madde 39 - "Musteri Tanimlama"/"Satis Faturasi"/"Irsaliye Olusturma"
            // gibi dogrudan form acan menu kalemleri KALDIRILDI; tum ekleme/olusturma islemleri
            // ilgili Liste ekraninin (Musteri Listesi'ndeki "+ Ekle", Fatura Listesi'ndeki
            // "+ Fatura Olustur", Irsaliye Listesi'ndeki "+ Irsaliye Olustur") butonlari uzerinden
            // yapilir - route'lar (App.tsx) DEGISMEDI, yalnizca sidebar'dan kaldirildi.
            MenuEntryDefinition.always("/sales/customers", "Musteri Listesi", "SALES"),
            MenuEntryDefinition.always("/sales/invoices", "Fatura Listesi", "SALES"),
            MenuEntryDefinition.booleanGated("/sales/pos", "Hizli Satis (POS)", "SALES", "POS_ENABLED"),
            MenuEntryDefinition.always("/sales/transactions", "Satis Hareketleri", "SALES"),
            MenuEntryDefinition.always("/sales/reports", "Satis Raporlari", "SALES"),
            MenuEntryDefinition.booleanGated(
                    "/sales/delivery-notes", "Irsaliye Listesi", "SALES", "SALES_OPEN_DELIVERY_NOTE_ENABLED"),
            MenuEntryDefinition.booleanGated(
                    "/sales/vehicles/form", "Arac/Rota Tanimlama", "SALES", "SALES_VAN_SALES_ENABLED"),
            MenuEntryDefinition.booleanGated(
                    "/sales/vehicle-loading/form", "Arac Stok Yukleme", "SALES", "SALES_VAN_SALES_ENABLED"),
            // bkz. PROGRESS.md madde 39 - "Sicak Satis" KALDIRILMADI, istisna olarak korunup
            // yeniden adlandirildi.
            MenuEntryDefinition.booleanGated(
                    "/sales/van-sales", "Sicak / Hizli Satis (POS)", "SALES", "SALES_VAN_SALES_ENABLED"),
            MenuEntryDefinition.booleanGated(
                    "/sales/vehicle-reconciliation", "Gun Sonu Arac Mutabakati", "SALES", "SALES_VAN_SALES_ENABLED"),
            MenuEntryDefinition.enumGated(
                    "/sales/returns/form", "Iade Olusturma", "SALES", "SALES_RETURN_DOCUMENT_MODE", "CREDIT_NOTE"),
            MenuEntryDefinition.always("/sales/settings", "Satis Kurulumu", "SALES"),

            // SATIN ALMA (SS6)
            MenuEntryDefinition.always("/purchases/suppliers", "Tedarikci Listesi", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/invoices", "Fatura Listesi", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/transactions", "Satin Alma Hareketleri", "PURCHASE"),
            MenuEntryDefinition.always("/purchases/reports", "Satin Alma Raporlari", "PURCHASE"),
            MenuEntryDefinition.booleanGated(
                    "/purchases/delivery-notes", "Irsaliye Listesi", "PURCHASE", "PURCH_OPEN_DELIVERY_NOTE_ENABLED"),
            MenuEntryDefinition.enumGated(
                    "/purchases/returns/form", "Iade Olusturma", "PURCHASE", "PURCH_RETURN_DOCUMENT_MODE", "CREDIT_NOTE"),
            MenuEntryDefinition.always("/purchases/settings", "Satin Alma Kurulumu", "PURCHASE"),

            // STOK (SS7)
            // bkz. PROGRESS.md madde 40 - "Urun Karti Tanimlama" menu kaleminden
            // KALDIRILDI; ekleme yalnizca Stok/Urun Listesi'ndeki "+ Yeni Ekle"
            // uzerinden yapilir (Musteri/Tedarikci listesindeki desenle ayni).
            MenuEntryDefinition.always("/inventory/products", "Stok/Urun Listesi", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/warehouses", "Depo Listesi", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/stock-opening", "Stok Acilis Fisi", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/transactions", "Stok Hareketleri", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/reports", "Stok Raporlari", "INVENTORY"),
            MenuEntryDefinition.always("/inventory/settings", "Stok Kurulumu", "INVENTORY"),

            // FINANS (SS8)
            MenuEntryDefinition.always("/finance/accounts/form", "Kasa/Banka Kart Tanimlama", "FINANCE"),
            MenuEntryDefinition.always("/finance/transactions/form", "Tahsilat/Odeme Girisi", "FINANCE"),
            MenuEntryDefinition.always("/finance/transactions", "Finans Hareketleri", "FINANCE"),
            MenuEntryDefinition.always("/finance/reports", "Finans Raporlari", "FINANCE"),
            MenuEntryDefinition.booleanGated(
                    "/finance/checks/form", "Cek/Senet Kayit", "FINANCE", "FIN_CHECK_NOTE_TRACKING_ENABLED"),
            MenuEntryDefinition.booleanGated(
                    "/finance/checks", "Cek/Senet Hareketleri", "FINANCE", "FIN_CHECK_NOTE_TRACKING_ENABLED"),
            MenuEntryDefinition.always("/finance/settings", "Finans Kurulumu", "FINANCE"),

            // MUHASEBE (SS9)
            MenuEntryDefinition.always("/accounting/chart-of-accounts", "Tek Duzen Hesap Plani", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/journal-entries/form", "Yevmiye Fisi Olusturma", "ACCOUNTING"),
            MenuEntryDefinition.always(
                    "/accounting/posting-rules", "Otomatik Yevmiye Entegrasyon Kurallari", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/transactions", "Muhasebe Hareketleri", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/reports", "Muhasebe Raporlari", "ACCOUNTING"),
            MenuEntryDefinition.always("/accounting/settings", "Muhasebe Kurulumu", "ACCOUNTING"),

            // SISTEM (SS10)
            MenuEntryDefinition.always("/settings/system", "Sistem Kurulumu", "SYSTEM"),
            MenuEntryDefinition.always("/settings/preset-wizard", "Sektorel Profil Sihirbazi", "SYSTEM"),

            // SISTEM TANIMLAMALARI / MASTER DATA (bkz. PROGRESS.md madde 38)
            MenuEntryDefinition.always("/settings/crm-parameters", "Cari Tanimlari", "MASTER_DATA"),
            MenuEntryDefinition.always("/settings/finance-parameters", "Finans & Vergi Tanimlari", "MASTER_DATA"),
            MenuEntryDefinition.always("/settings/invoicing-parameters", "Fatura & Satis Tanimlari", "MASTER_DATA"));

    public MenuService(SystemParameterService systemParameterService) {
        this.systemParameterService = systemParameterService;
    }

    public List<MenuItemDto> getMenu(Long companyId) {
        return ENTRIES.stream().map(entry -> entry.toDto(companyId, systemParameterService)).toList();
    }

    private record MenuEntryDefinition(
            String route, String label, String module, String booleanParamKey, String enumParamKey, String expectedEnumValue) {

        static MenuEntryDefinition always(String route, String label, String module) {
            return new MenuEntryDefinition(route, label, module, null, null, null);
        }

        static MenuEntryDefinition booleanGated(String route, String label, String module, String booleanParamKey) {
            return new MenuEntryDefinition(route, label, module, booleanParamKey, null, null);
        }

        static MenuEntryDefinition enumGated(
                String route, String label, String module, String enumParamKey, String expectedEnumValue) {
            return new MenuEntryDefinition(route, label, module, null, enumParamKey, expectedEnumValue);
        }

        MenuItemDto toDto(Long companyId, SystemParameterService systemParameterService) {
            boolean enabled = true;
            if (booleanParamKey != null) {
                enabled = systemParameterService.getBoolean(companyId, booleanParamKey, false);
            } else if (enumParamKey != null) {
                enabled = expectedEnumValue.equals(
                        systemParameterService.getString(companyId, enumParamKey, expectedEnumValue));
            }
            return new MenuItemDto(route, label, module, enabled);
        }
    }
}
