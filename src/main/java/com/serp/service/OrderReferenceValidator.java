package com.serp.service;

import com.serp.domain.inventory.Warehouse;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SupplierRepository;
import com.serp.repository.WarehouseRepository;
import org.springframework.stereotype.Component;

/**
 * bkz. PROGRESS madde 129 - Satış/Satın Alma Siparişi referans bütünlüğü ve iş-kuralı
 * doğrulamalarının ORTAK noktası. Hem {@link SalesOrderService} hem {@link PurchaseOrderService}
 * kullanır (kod tekrarı yok, mesajlar tutarlı).
 *
 * <ul>
 *   <li><b>BUG-1:</b> müşteri/tedarikçi/ürün/depo yalnızca {@code != null} değil; DB'den
 *       {@code company_id} + {@code is_deleted=false} filtresiyle çözülür.</li>
 *   <li><b>BUG-2:</b> onay anında deponun {@code is_active} olduğu da doğrulanır.</li>
 *   <li><b>BUG-6:</b> kalem KDV oranları {@code ORDER_ALLOWED_VAT_RATES} beyaz listesine
 *       (varsayılan {@code 0,1,10,20}) göre doğrulanır.</li>
 * </ul>
 *
 * <p>Tüm ihlaller {@link BusinessRuleViolationException} (HTTP 409) fırlatır → çağıran servisin
 * {@code @Transactional} metodunda tüm işlem rollback olur (kısmi sipariş/rezervasyon oluşmaz).
 */
@Component
public class OrderReferenceValidator {

    static final String ALLOWED_VAT_PARAM = "ORDER_ALLOWED_VAT_RATES";
    static final String DEFAULT_ALLOWED_VAT = "0,1,10,20";

    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final SystemParameterService systemParameterService;

    public OrderReferenceValidator(
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            WarehouseRepository warehouseRepository,
            SystemParameterService systemParameterService) {
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.warehouseRepository = warehouseRepository;
        this.systemParameterService = systemParameterService;
    }

    // ── BUG-1: cari + ürün referans bütünlüğü ─────────────────────────────────

    public void requireCustomer(Long companyId, Long customerId) {
        if (customerId == null
                || customerRepository.findByIdAndCompanyIdAndIsDeletedFalse(customerId, companyId).isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Müşteri bulunamadı, mantıksal olarak silinmiş ya da bu şirkete ait değil (id=" + customerId + ").");
        }
    }

    public void requireSupplier(Long companyId, Long supplierId) {
        if (supplierId == null
                || supplierRepository.findByIdAndCompanyIdAndIsDeletedFalse(supplierId, companyId).isEmpty()) {
            throw new BusinessRuleViolationException(
                    "Tedarikçi bulunamadı, mantıksal olarak silinmiş ya da bu şirkete ait değil (id=" + supplierId + ").");
        }
    }

    public void requireProducts(Long companyId, Collection<Long> productIds) {
        Set<Long> distinct = productIds.stream().filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        for (Long pid : distinct) {
            com.serp.domain.inventory.Product product = productRepository
                    .findByIdAndCompanyIdAndIsDeletedFalse(pid, companyId)
                    .orElseThrow(() -> new BusinessRuleViolationException(
                            "Ürün bulunamadı, mantıksal olarak silinmiş ya da bu şirkete ait değil (id=" + pid + ")."));
            // bkz. PROGRESS madde 130 (test.md BUG-C-005) - pasif (is_active=false) ama silinmemiş
            // ürün sipariş/fatura kalemine eklenemez (fiyatı/stoğu güncel olmayabilir).
            if (!Boolean.TRUE.equals(product.getIsActive())) {
                throw new BusinessRuleViolationException(
                        "Pasif ürün sipariş/fatura kalemine eklenemez: " + product.getProductName()
                                + " (id=" + pid + "). Ürün kartını yeniden aktifleştirin.");
            }
        }
    }

    /** Deponun varlığı + şirketi + mantıksal-silinme (BUG-1). Aktiflik için {@link #requireActiveWarehouse}. */
    public Warehouse requireWarehouse(Long companyId, Long warehouseId) {
        return warehouseRepository.findByIdAndCompanyIdAndIsDeletedFalse(warehouseId, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException(
                        "Depo bulunamadı, mantıksal olarak silinmiş ya da bu şirkete ait değil (id=" + warehouseId + ")."));
    }

    // ── BUG-2 / BUG-C-005: deponun aktifliği (hem oluşturma hem onay) ─────────

    public void requireActiveWarehouse(Long companyId, Long warehouseId) {
        Warehouse w = requireWarehouse(companyId, warehouseId);
        if (!Boolean.TRUE.equals(w.getIsActive())) {
            throw new BusinessRuleViolationException(
                    "Pasif depoya sipariş/fatura işlenemez (oluşturma/onay/rezervasyon): "
                            + w.getWarehouseName() + " (id=" + w.getId() + ").");
        }
    }

    // ── BUG-6: KDV oranı beyaz listesi ──────────────────────────────────────

    public void requireAllowedVatRates(Long companyId, Collection<BigDecimal> vatRates) {
        Set<BigDecimal> allowed = allowedVatRates(companyId);
        for (BigDecimal raw : vatRates) {
            BigDecimal v = raw == null ? BigDecimal.ZERO : raw;
            boolean ok = allowed.stream().anyMatch(a -> a.compareTo(v) == 0);
            if (!ok) {
                throw new BusinessRuleViolationException(
                        "Geçersiz KDV oranı: %" + strip(v) + ". İzin verilen oranlar: "
                                + allowed.stream().map(OrderReferenceValidator::strip).collect(Collectors.joining(", "))
                                + " (Sistem > Parametreler: " + ALLOWED_VAT_PARAM + ").");
            }
        }
    }

    /**
     * bkz. PROGRESS madde 130 (test.md BUG-C-001 / BUG-L-001) - Fatura kalemleri için KDV
     * doğrulaması: sipariş yolundan farklı olarak {@code null} oran da REDDEDİLİR (geçersiz
     * master-data seçimi frontend'de {@code null} göndererek sessizce 0-KDV'li fatura
     * oluşturuyordu). Açık %0 için kullanıcı "0" oranını seçmelidir.
     */
    public void requireExplicitAllowedVatRates(Long companyId, Collection<BigDecimal> vatRates) {
        for (BigDecimal raw : vatRates) {
            if (raw == null) {
                throw new BusinessRuleViolationException(
                        "Fatura kalemi için geçerli bir KDV oranı seçilmedi. İzin verilen oranlar: "
                                + allowedVatRates(companyId).stream().map(OrderReferenceValidator::strip)
                                        .collect(Collectors.joining(", ")) + ".");
            }
        }
        requireAllowedVatRates(companyId, vatRates);
    }

    Set<BigDecimal> allowedVatRates(Long companyId) {
        String raw = systemParameterService.getString(companyId, ALLOWED_VAT_PARAM, DEFAULT_ALLOWED_VAT);
        if (raw == null || raw.isBlank()) {
            raw = DEFAULT_ALLOWED_VAT;
        }
        Set<BigDecimal> set = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            String t = token.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                set.add(new BigDecimal(t));
            } catch (NumberFormatException ignore) {
                // bozuk parametre → o token atlanır; en kötü ihtimalle koddaki varsayılana düşülür.
            }
        }
        return set.isEmpty() ? defaultSet() : set;
    }

    private static Set<BigDecimal> defaultSet() {
        Set<BigDecimal> set = new LinkedHashSet<>();
        for (String t : DEFAULT_ALLOWED_VAT.split(",")) {
            set.add(new BigDecimal(t.trim()));
        }
        return set;
    }

    private static String strip(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).stripTrailingZeros().toPlainString();
    }
}
