package com.serp.domain.parameter.catalog;

import static com.serp.domain.parameter.ParameterDataType.BOOLEAN;
import static com.serp.domain.parameter.ParameterDataType.ENUM;
import static com.serp.domain.parameter.ParameterDataType.INTEGER;
import static com.serp.domain.parameter.ParameterDataType.STRING;
import static com.serp.domain.parameter.catalog.ParameterDefinition.of;
import static com.serp.domain.parameter.catalog.ParameterModule.INVENTORY;

import java.util.List;

/** bkz. test.md FP-01 - INVENTORY modülü parametre kataloğu. */
final class InventoryParameters {

    private InventoryParameters() {}

    private static final String DELETE_ACTION = "BLOCK,WARN_AND_ALLOW,ALLOW";

    static final List<ParameterDefinition> LIST = List.of(
        of("WMS_CAPACITY_POLICY", INVENTORY, ENUM, "WARN_AND_ALLOW").enumOpts("BLOCK,WARN_AND_ALLOW,OFF")
            .title("Lokasyon Kapasite Politikası").scopes(ScopeType.COMPANY, ScopeType.WAREHOUSE)
            .desc("Lokasyon kapasitesi aşıldığında yerleştirme: engelle (BLOCK), uyarıp izin ver (WARN_AND_ALLOW) veya kontrol yok (OFF). Depo bazında ezilebilir.")
            .consumedBy("service.wms.WmsInboundService").build(),

        of("WMS_PICK_REQUIRED", INVENTORY, BOOLEAN, "false").title("Toplama Zorunlu mu?").scopes(ScopeType.COMPANY, ScopeType.WAREHOUSE)
            .desc("Açıksa sevkiyat önce toplama (pick list) sonra sevk edilir; kapalıysa doğrudan sevk edilir.")
            .consumedBy("service.wms.WmsPickingService", "service.wms.WmsOutboundService").build(),

        of("WMS_SHORT_PICK_POLICY", INVENTORY, ENUM, "BLOCK").enumOpts("BLOCK,ALLOW_PARTIAL")
            .title("Eksik Toplama Politikası").scopes(ScopeType.COMPANY, ScopeType.WAREHOUSE)
            .desc("Toplamada eksik bulunan miktar için: BLOCK = eksikle tamamlanamaz, ALLOW_PARTIAL = toplanan kadarı sevk edilir.")
            .consumedBy("service.wms.WmsPickingService").build(),

        of("WMS_PICK_STRATEGY", INVENTORY, ENUM, "FEFO").enumOpts("FEFO,FIFO,LIFO")
            .title("Toplama Stratejisi").scopes(ScopeType.COMPANY, ScopeType.WAREHOUSE)
            .desc("Toplama sırası: FEFO/FIFO = en eski girişli raftan başla, LIFO = en yeni girişli raftan başla. Lot tüketimi her durumda SKT'ye göre (FEFO) yapılır.")
            .consumedBy("service.wms.WmsPickingService").build(),

        of("WMS_PACK_REQUIRED", INVENTORY, BOOLEAN, "false").title("Paketleme Zorunlu mu?").scopes(ScopeType.COMPANY, ScopeType.WAREHOUSE)
            .desc("Açıksa toplanan mal paketlenmeden (koli/etiket) sevk edilemez.")
            .consumedBy("service.wms.WmsPickingService", "service.wms.WmsOutboundService").build(),

        of("INV_ALLOW_NEGATIVE_STOCK", INVENTORY, ENUM, "WARN_AND_ALLOW").enumOpts("ALLOW,WARN_AND_ALLOW,BLOCK")
            .title("Negatif Stok Politikası").scopes(ScopeType.COMPANY, ScopeType.WAREHOUSE)
            .desc("Stokta yeterli ürün olmadığında satış/çıkış işlemine: izin ver, uyarıp izin ver, ya da tamamen engelle. Depo bazında ezilebilir.")
            .consumedBy("service.StockReservationService", "service.StockMovementService", "service.SalesInvoiceService").build(),

        of("INV_AUTO_EAN13_BARCODE", INVENTORY, BOOLEAN, "false").title("Otomatik Barkod Üretilsin mi?")
            .desc("Yeni ürün kaydında barkod girilmezse sistem otomatik bir EAN-13 barkod üretsin mi?")
            .consumedBy("web.ProductController").build(),

        of("INV_BLOCK_EXPIRED_SALE", INVENTORY, BOOLEAN, "true").title("SKT Geçmiş Parti Satışını Engelle")
            .desc("SKT'si geçmiş parti satış/çıkış engellensin mi (gıda/ilaç sektörü için zorunlu).")
            .consumedBy("service.StockLotService").build(),

        of("INV_COST_PER_WAREHOUSE", INVENTORY, BOOLEAN, "false").title("Depo Bazlı Stok Maliyeti")
            .desc("Stok maliyeti depo bazında mı izlensin (açık = her deponun kendi ortalaması; kapalı = şirket geneli).")
            .consumedBy("service.StockCostService").build(),

        of("INV_CRITICAL_STOCK_ALERT_ENABLED", INVENTORY, BOOLEAN, "true").title("Kritik Stok Uyarısı")
            .desc("Stok kritik seviyenin altına düştüğünde uyarı gösterilsin mi?")
            .consumedBy("service.InventoryAnalyticsService").build(),

        of("INV_EXPIRY_WARN_DAYS", INVENTORY, INTEGER, "60").title("SKT Uyarı Eşiği").unit("gün").range("0", "3650")
            .desc("Kaç gün kala 'SKT Yaklaşan Stok' raporunda uyarı verilsin.")
            .consumedBy("service.StockLotService").build(),

        of("INV_FEFO_ENFORCE", INVENTORY, BOOLEAN, "true").title("FEFO Otomatik Lot Seçimi")
            .desc("Çıkış kaleminde lot seçilmezse FEFO (ilk biten ilk çıkar) otomatik uygulansın mı.")
            .consumedBy("service.StockLotService").build(),

        of("INV_MULTI_WAREHOUSE_ENABLED", INVENTORY, BOOLEAN, "false").title("Çoklu Depo")
            .desc("Birden fazla depo arasında bağımsız stok takibi. (Henüz iş mantığına bağlı değil - çoklu depo her zaman açık.)")
            .consumedBy().build(),

        of("INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION", INVENTORY, ENUM, "WARN_AND_ALLOW").enumOpts(DELETE_ACTION)
            .title("Hareketli Ürün Silinmek İstendiğinde")
            .desc("Stok hareketi olan bir ürün silinmek istendiğinde davranış.")
            .consumedBy("web.ProductController").build(),

        of("INV_TRACK_SERIAL_LOT_NUMBER", INVENTORY, BOOLEAN, "false").title("Seri/Lot Takibi Aktif mi?")
            .desc("Ürünlerde seri numarası veya lot/parti takibi yapılabilsin mi?")
            .consumedBy("web.ProductController").build(),

        of("INV_TX_ALLOW_MANUAL_ADJUSTMENT", INVENTORY, BOOLEAN, "true").title("Manuel Stok Düzeltme Girilebilir mi?")
            .desc("Kullanıcılar elle stok artış/azalış (düzeltme) fişi girebilsin mi?")
            .consumedBy("service.StockVoucherService").build(),

        of("INV_VALUATION_METHOD", INVENTORY, ENUM, "WEIGHTED_AVERAGE").enumOpts("FIFO,WEIGHTED_AVERAGE,LAST_PURCHASE_PRICE")
            .title("Değerleme Yöntemi").desc("Stok maliyeti hesaplanırken hangi değerleme yöntemi kullanılsın?")
            .consumedBy("service.StockCostService").build(),

        of("INV_WAREHOUSE_DELETE_WITH_MOVEMENT_ACTION", INVENTORY, ENUM, "WARN_AND_ALLOW").enumOpts(DELETE_ACTION)
            .title("Hareketli Depo Silinmek İstendiğinde")
            .desc("Stok hareketi olan bir depo silinmek istendiğinde davranış.")
            .consumedBy("service.WarehouseService").build()
    );
}
