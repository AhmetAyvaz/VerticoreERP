package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.inventory.Product;
import com.serp.domain.order.OfferStatus;
import com.serp.domain.order.PurchaseOffer;
import com.serp.domain.purchase.PurchaseRequisition;
import com.serp.domain.purchase.PurchaseRequisitionItem;
import com.serp.domain.purchase.Supplier;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseOfferRepository;
import com.serp.repository.PurchaseRequisitionRepository;
import com.serp.repository.SupplierRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 136 MODÜL 3 - RFQ → kıyaslama matrisi → seç & sipariş et akışı. */
@SpringBootTest
@Transactional
class Madde136PurchaseComparisonTest {

    private static final Long COMPANY = 1L;

    @Autowired PurchaseRequisitionService requisitionService;
    @Autowired PurchaseOfferService offerService;
    @Autowired PurchaseRequisitionRepository requisitionRepository;
    @Autowired PurchaseOfferRepository offerRepository;
    @Autowired ProductRepository productRepository;
    @Autowired SupplierRepository supplierRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void rfqFlow_createsOffers_comparison_selectAndOrder() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M136PC-" + (seq++));
        p.setProductName("Kıyas Ürün");
        p.setUnit("ADET");
        p.setPurchasePrice(new BigDecimal("10"));
        p.setPurchaseVatRate(new BigDecimal("20"));
        p.setCurrentStock(BigDecimal.ZERO);
        p = productRepository.save(p);

        Supplier s1 = supplier("A");
        Supplier s2 = supplier("B");

        PurchaseRequisition r = new PurchaseRequisition();
        r.setCompanyId(COMPANY);
        r.setRequesterDept("Satın Alma");
        PurchaseRequisitionItem it = new PurchaseRequisitionItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal("100"));
        it.setUnit("ADET");
        it.setEstimatedUnitPrice(new BigDecimal("12"));
        PurchaseRequisition req = requisitionService.create(COMPANY, r, List.of(it), 1L);
        requisitionService.submit(COMPANY, req.getId());
        requisitionService.setStatus(COMPANY, req.getId(), "APPROVED");

        List<PurchaseOffer> offers = requisitionService.sendRfq(COMPANY, req.getId(), List.of(s1.getId(), s2.getId()), 1L);
        assertThat(offers).hasSize(2);
        assertThat(requisitionRepository.findById(req.getId()).orElseThrow().getStatus()).isEqualTo("RFQ_SENT");

        // teklif fiyatları/teslim süreleri: s1 daha ucuz + daha hızlı
        PurchaseOffer o1 = priceOffer(offers.get(0).getId(), "10", 5);
        PurchaseOffer o2 = priceOffer(offers.get(1).getId(), "14", 12);

        assertThat(offerRepository.findById(o1.getId()).orElseThrow().getGrandTotal()).isEqualByComparingTo("1200.00");
        assertThat(offerRepository.findById(o2.getId()).orElseThrow().getGrandTotal()).isEqualByComparingTo("1680.00");

        var matrix = requisitionService.comparison(COMPANY, req.getId());
        assertThat(matrix.items()).hasSize(1);
        assertThat(matrix.offers()).hasSize(2);
        var cheap = matrix.offers().stream().filter(c -> c.offerId().equals(o1.getId())).findFirst().orElseThrow();
        assertThat(cheap.lowestPrice()).isTrue();
        assertThat(cheap.fastestDelivery()).isTrue();
        assertThat(cheap.evaluation()).isEqualTo("CHEAP");

        var order = requisitionService.selectAndOrder(COMPANY, o1.getId(), 1L, null);
        assertThat(order.getId()).isNotNull();
        assertThat(order.getSupplierId()).isEqualTo(s1.getId());
        assertThat(requisitionRepository.findById(req.getId()).orElseThrow().getStatus()).isEqualTo("COMPLETED");
        assertThat(offerRepository.findById(o1.getId()).orElseThrow().getStatus()).isEqualTo(OfferStatus.CONVERTED_TO_ORDER);
    }

    /** teklif kalemini fiyatla + teslim süresi ata + toplamları yeniden hesapla (qty×price×1.2). */
    private PurchaseOffer priceOffer(Long offerId, String unitPrice, int deliveryDays) {
        PurchaseOffer o = offerRepository.findById(offerId).orElseThrow();
        var item = o.getItems().get(0);
        BigDecimal price = new BigDecimal(unitPrice);
        BigDecimal net = item.getQuantity().multiply(price).setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal grand = net.multiply(new BigDecimal("1.20")).setScale(2, java.math.RoundingMode.HALF_UP);
        item.setUnitPrice(price);
        item.setLineTotal(net);
        o.setNetTotal(net);
        o.setVatTotal(grand.subtract(net));
        o.setGrandTotal(grand);
        o.setDeliveryDays(deliveryDays);
        return offerRepository.saveAndFlush(o);
    }

    private Supplier supplier(String tag) {
        Supplier s = new Supplier();
        s.setCompanyId(COMPANY);
        s.setSupplierCode("M136PC-" + tag + "-" + (seq++));
        s.setCompanyName("Tedarikçi " + tag);
        return supplierRepository.save(s);
    }
}
