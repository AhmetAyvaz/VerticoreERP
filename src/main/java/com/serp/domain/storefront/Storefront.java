package com.serp.domain.storefront;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §4 - Faz S / S2b. Bir kurumun vitrini: B2B bayi portalı ya da B2C mağaza.
 * Durum: DRAFT/TEST kurum tarafından, LIVE/SUSPENDED yalnız platform ekibi tarafından değiştirilir.
 */
@Entity
@Table(name = "storefronts")
@Getter
@Setter
@NoArgsConstructor
public class Storefront {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_id", nullable = false)
    private Long companyId;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    /** B2B | B2C. */
    @Column(name = "storefront_type", nullable = false, length = 3)
    private String storefrontType;

    /** DRAFT | TEST | LIVE | SUSPENDED. */
    @Column(nullable = false, length = 10)
    private String status = "DRAFT";

    @Column(length = 253)
    private String domain;

    /** bkz. PROGRESS Faz T / T10 - vitrin iadesinde ürün önce bu depoya girer (kontrol sonrası ana depoya Stok Transferi ile aktarılır); boşsa stok hareketi yapılmaz. */
    @Column(name = "return_warehouse_id")
    private Long returnWarehouseId;

    /** bkz. PROGRESS Faz T / T8 - alan adı alınana kadar geçici adres (IP:port, örn. 130.61.11.155:3100). Alan adı girilince bu alan boşaltılabilir; kod değişmez. */
    @Column(name = "temp_address", length = 60)
    private String tempAddress;

    /** Vitrinin dışarıdan açılış adresi: alan adı varsa https, yoksa geçici adres (http); ikisi de yoksa null. */
    public String publicBaseUrl() {
        if (domain != null && !domain.isBlank()) {
            return "https://" + domain;
        }
        return tempAddress == null || tempAddress.isBlank() ? null : "http://" + tempAddress;
    }

    @Column(name = "warehouse_id")
    private Long warehouseId;

    /** Ödeme için Entegrasyon Merkezi kaydı (iyzico); şirketin tüm vitrinleri aynı hesabı kullanabilir. */
    @Column(name = "payment_integration_id")
    private Long paymentIntegrationId;

    @Column(name = "customer_group_id")
    private Long customerGroupId;

    @Column(name = "price_list_id")
    private Long priceListId;

    @Column(name = "payment_term_id")
    private Long paymentTermId;

    @Column(name = "default_risk_limit", nullable = false, precision = 18, scale = 2)
    private BigDecimal defaultRiskLimit = BigDecimal.ZERO;

    @Column(name = "show_prices", nullable = false)
    private Boolean showPrices = true;

    /** NONE | STATUS (var/yok) | QUANTITY (adet). */
    @Column(name = "stock_display", nullable = false, length = 10)
    private String stockDisplay = "STATUS";

    /** CLOSE_SALE | HIDE | PREORDER. */
    @Column(name = "out_of_stock_action", nullable = false, length = 10)
    private String outOfStockAction = "CLOSE_SALE";

    @Column(name = "preorder_lead_days")
    private Integer preorderLeadDays;

    /** INCLUDED | EXCLUDED (KDV dahil/hariç gösterim). */
    @Column(name = "vat_display", nullable = false, length = 10)
    private String vatDisplay = "INCLUDED";

    /** AUTO | MANUAL (B2B sipariş onayı). */
    @Column(name = "order_approval", nullable = false, length = 10)
    private String orderApproval = "AUTO";

    /** ORDER | QUOTE (B2B: sepet doğrudan sipariş mi, teklif talebi mi). */
    @Column(name = "checkout_mode", nullable = false, length = 10)
    private String checkoutMode = "ORDER";

    @Column(name = "cart_retention_days", nullable = false)
    private Integer cartRetentionDays = 30;

    /** KDV dahil sepet tutarı bu eşiğe ulaşınca kargo ücretsiz (boş = eşik yok). */
    @Column(name = "free_shipping_threshold", precision = 18, scale = 2)
    private java.math.BigDecimal freeShippingThreshold;

    /** [{city, maxDesi, fee}] - bkz. StoreShippingService; boş = kargo ücretsiz. */
    @Column(name = "shipping_rates_json", columnDefinition = "TEXT")
    private String shippingRatesJson;

    /** B2B: bayi yöneticileri iki adımlı doğrulamayı (TOTP) kurmadan yalnız hesap güvenliği uçlarını kullanabilir. */
    @Column(name = "require_dealer_totp", nullable = false)
    private Boolean requireDealerTotp = false;

    /** Analitik kimlikleri (sır değildir; biçimleri StorefrontService'te doğrulanır). */
    @Column(name = "ga4_id", length = 30)
    private String ga4Id;

    @Column(name = "gtm_id", length = 30)
    private String gtmId;

    @Column(name = "pixel_id", length = 30)
    private String pixelId;

    /** Havale/EFT için müşteriye gösterilecek ERP banka hesabı kimlikleri (virgülle ayrık). */
    @Column(name = "transfer_account_ids", length = 200)
    private String transferAccountIds;

    /** NONE | ON_SHIPMENT: sevkte ERP'de TASLAK satış faturası üretilir (onay/GİB çalışanındır). */
    @Column(name = "invoice_moment", nullable = false, length = 12)
    private String invoiceMoment = "NONE";

    @Column(name = "logo_data_uri", columnDefinition = "TEXT")
    private String logoDataUri;

    @Column(name = "primary_color", length = 7)
    private String primaryColor;

    @Column(name = "secondary_color", length = 7)
    private String secondaryColor;

    @Column(name = "font_key", length = 30)
    private String fontKey;

    /** Google OAuth istemci kimliği (sır değildir); boş = Google ile giriş kapalı. */
    @Column(name = "google_client_id", length = 150)
    private String googleClientId;

    /** Yalnız platform ekibi değiştirir; vitrin bakım sayfası gösterir. */
    @Column(name = "maintenance_mode", nullable = false)
    private Boolean maintenanceMode = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Version
    @Column(name = "row_version", nullable = false)
    private Long rowVersion;

    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted = false;
}
