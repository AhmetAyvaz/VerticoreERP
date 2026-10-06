package com.serp.service;

import com.serp.domain.inventory.Product;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductTypeRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 116 bölüm 6-9, 16-19 - Stok rezervasyonu ({@code qty_reserved}) ve
 * beklenen tedarik ({@code qty_on_way}) sayaçlarının TEK yönetim noktası.
 *
 * <p><b>Eşzamanlılık (bölüm 7 KRİTİK):</b> tüm artış/azalışlar {@link ProductRepository}
 * üzerindeki TEK bir native {@code UPDATE} ile yapılır - Postgres bu ifadeyi satır bazında
 * kilitler, "oku-değiştir-yaz" arası yarış penceresi YOKTUR ({@code
 * NumeratorRepository.incrementAndGet} / {@code DocumentSequenceService} ile AYNI ilke). Aynı
 * ürün için eşzamanlı iki sipariş onayı → biri diğerini bekler, ikisi birden kullanılabilir
 * stoğu AŞAMAZ.
 *
 * <p><b>current_stock'a DOKUNMAZ.</b> Fiziksel stok hareketi (ve {@code stock_movements}
 * denetim kaydı) DAİMA {@link StockMovementService} üzerinden yapılır; bu servis yalnızca
 * "taahhüt"/"beklenen" sayaçlarını yönetir.
 */
@Service
public class StockReservationService {

    private final ProductRepository productRepository;
    private final ProductTypeRepository productTypeRepository;
    private final SystemParameterService systemParameterService;

    public StockReservationService(
            ProductRepository productRepository,
            ProductTypeRepository productTypeRepository,
            SystemParameterService systemParameterService) {
        this.productRepository = productRepository;
        this.productTypeRepository = productTypeRepository;
        this.systemParameterService = systemParameterService;
    }

    /** bkz. PROGRESS madde 125 bölüm 1 - "Hizmet" tipli ürünler taahhüt (qty_reserved) / beklenen
     * tedarik (qty_on_way) sayaçlarını da hareket ettirmez. */
    private boolean isServiceProduct(Long productId) {
        if (productId == null) {
            return false;
        }
        Product p = productRepository.findById(productId).orElse(null);
        if (p == null || p.getProductType() == null || p.getProductType().isBlank()) {
            return false;
        }
        return productTypeRepository
                .findByCompanyIdAndCodeIgnoreCaseAndIsDeletedFalse(p.getCompanyId(), p.getProductType())
                .map(pt -> Boolean.TRUE.equals(pt.getIsService()))
                .orElse(false);
    }

    /** bkz. bölüm 6 - kullanılabilir stok = {@code current_stock - qty_reserved}. */
    public BigDecimal availableStock(Product product) {
        return nz(product.getCurrentStock()).subtract(nz(product.getQtyReserved()));
    }

    /**
     * bkz. PROGRESS Faz T / T5 - {@code INV_ALLOW_NEGATIVE_STOCK = BLOCK} iken talebin kullanılabilir stoğu aştığı miktar (0: yeterli, politika engellemiyor ya da hizmet ürünü).
     * Onay denemeden önce sorulur; böylece vitrin gibi ödemesi alınmış siparişler hata yerine "stok bekliyor" kalır.
     */
    public BigDecimal shortage(Long companyId, Long productId, BigDecimal qty) {
        if (productId == null || !isPositive(qty) || isServiceProduct(productId)
                || !"BLOCK".equals(systemParameterService.getString(companyId, "INV_ALLOW_NEGATIVE_STOCK", "ALLOW"))) {
            return BigDecimal.ZERO;
        }
        Product p = productRepository.findById(productId).orElse(null);
        return p == null ? BigDecimal.ZERO : qty.subtract(availableStock(p)).max(BigDecimal.ZERO);
    }

    /**
     * bkz. bölüm 7 - Satış Siparişi APPROVED: kullanılabilir stok yeterliyse rezervasyonu
     * artırır. {@code INV_ALLOW_NEGATIVE_STOCK} politikası {@code BLOCK} DEĞİLSE yetersiz stok
     * da kabul edilir (mevcut stok davranışıyla tutarlı). Yetersiz + BLOCK → {@link
     * InsufficientStockException}.
     */
    @Transactional
    public void reserve(Long companyId, Long productId, BigDecimal qty, String productLabel) {
        if (productId == null || !isPositive(qty) || isServiceProduct(productId)) {
            return;
        }
        boolean enforce = "BLOCK".equals(
                systemParameterService.getString(companyId, "INV_ALLOW_NEGATIVE_STOCK", "ALLOW"));
        if (!enforce) {
            productRepository.reserveUnconditional(productId, qty);
            return;
        }
        int updated = productRepository.reserveIfAvailable(productId, qty);
        if (updated == 0) {
            Product p = productRepository.findById(productId).orElse(null);
            BigDecimal available = p == null ? BigDecimal.ZERO : availableStock(p);
            throw new InsufficientStockException(
                    "Yetersiz Kullanılabilir Stok!"
                            + (productLabel != null ? " Ürün: " + productLabel + "." : "")
                            + " Kullanılabilir Stok: " + strip(available)
                            + ", Talep Edilen: " + strip(qty));
        }
    }

    /**
     * bkz. PROGRESS madde 129 BUG-4 - bir İrsaliye/Fatura GERİ ALINDIĞINDA (iptal, GİB reddi)
     * sipariş satırının rezervasyonu YENİDEN kurulur. Bu bir "yeni talep" değil, daha önce
     * GEÇERLİ olan bir taahhüdün geri yüklenmesidir → {@code INV_ALLOW_NEGATIVE_STOCK=BLOCK}
     * olsa bile KOŞULSUZ artırılır (aksi halde tetikleyen webhook/iptal işlemi hata alıp
     * rollback olurdu). Servis ürünü yine atlanır.
     */
    @Transactional
    public void reserveForReversal(Long productId, BigDecimal qty) {
        if (productId == null || !isPositive(qty) || isServiceProduct(productId)) {
            return;
        }
        productRepository.reserveUnconditional(productId, qty);
    }

    /** bkz. bölüm 9 - iptalde YALNIZCA henüz sevk edilmemiş rezervasyon çözülür; negatife düşmez. */
    @Transactional
    public void release(Long productId, BigDecimal qty) {
        if (productId == null || !isPositive(qty)) {
            return;
        }
        productRepository.releaseReservation(productId, qty);
    }

    /** bkz. bölüm 17 - Satın Alma Siparişi APPROVED: beklenen tedariki artırır. */
    @Transactional
    public void addOnWay(Long productId, BigDecimal qty) {
        if (productId == null || !isPositive(qty) || isServiceProduct(productId)) {
            return;
        }
        productRepository.addOnWay(productId, qty);
    }

    /** bkz. bölüm 18/19 - mal kabul veya satın alma sipariş iptali: beklenen tedariki azaltır. */
    @Transactional
    public void releaseOnWay(Long productId, BigDecimal qty) {
        if (productId == null || !isPositive(qty)) {
            return;
        }
        productRepository.releaseOnWay(productId, qty);
    }

    private static boolean isPositive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String strip(BigDecimal v) {
        return nz(v).stripTrailingZeros().toPlainString();
    }
}
