package com.serp.service.marketplace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.ChannelOrderService;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.SalesOrderService;
import com.serp.service.StoreSystemActor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §6.6 - Faz S / S10b. İçe aktarılmış (RECEIVED) pazaryeri siparişini ERP satış siparişine çevirir: cari ve depo kurumun {@code marketplace_settings}
 * kararıdır; satırlar pazaryeri ilan kimliği → ERP ürünü eşlemesiyle bulunur ve pazaryerinin fiyatı AYNEN yazılır (motor yeniden hesaplamaz, fiyat kilitli). Ödeme pazaryerinde alındığı için
 * sipariş ödemesi PAID'dir; komisyon kanal siparişi görüntüsünde tutulur. Başarısızlık (eşlenmemiş ürün, ayar yok, stok) kanal siparişini "Hata" yapar, kurum düzeltip yeniden dener.
 * {@link #process} bilerek işlemsizdir: ERP işlemi geri alınsa bile hata durumu ayrı işlemde yazılır.
 */
@Service
public class MarketplaceOrderProcessor {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ChannelOrderService channelOrders;
    private final StoreSystemActor systemActor;
    private final MarketplaceOrderCreator creator;

    public MarketplaceOrderProcessor(ChannelOrderService channelOrders, StoreSystemActor systemActor, MarketplaceOrderCreator creator) {
        this.channelOrders = channelOrders;
        this.systemActor = systemActor;
        this.creator = creator;
    }

    public OrderDto process(Long companyId, Long channelOrderId) {
        OrderDto co = channelOrders.get(companyId, channelOrderId);
        if (!"RECEIVED".equals(co.status()) || !"MARKETPLACE".equals(co.sourceChannel())) {
            return co;
        }
        try {
            Long salesOrderId = systemActor.run(companyId, () -> creator.create(companyId, co));
            return channelOrders.markProcessed(companyId, channelOrderId, salesOrderId);
        } catch (RuntimeException e) {
            return channelOrders.markError(companyId, channelOrderId, e.getMessage() == null ? "ERP siparişi oluşturulamadı." : e.getMessage());
        }
    }

    /** ERP siparişini tek işlemde üretir (kısmi yazım kalmaz). */
    @Service
    public static class MarketplaceOrderCreator {

        private final JdbcTemplate jdbc;
        private final SalesOrderService salesOrders;
        private final StoreSystemActor systemActor;

        public MarketplaceOrderCreator(JdbcTemplate jdbc, SalesOrderService salesOrders, StoreSystemActor systemActor) {
            this.jdbc = jdbc;
            this.salesOrders = salesOrders;
            this.systemActor = systemActor;
        }

        @Transactional
        public Long create(Long companyId, OrderDto co) {
            JsonNode payload;
            try {
                payload = JSON.readTree(jdbc.queryForObject("SELECT payload FROM channel_orders WHERE id = ?", String.class, co.id()));
            } catch (Exception e) {
                throw new BusinessRuleViolationException("Pazaryeri sipariş görüntüsü okunamadı.");
            }
            String provider = payload.path("provider").asText();
            List<Map<String, Object>> st = jdbc.queryForList("SELECT customer_id, warehouse_id FROM marketplace_settings WHERE company_id = ? AND provider_code = ?", companyId, provider);
            if (st.isEmpty()) {
                throw new BusinessRuleViolationException("Pazaryeri ayarı yok (" + provider + "): sipariş carisi ve deposu tanımlanmalı.");
            }
            SalesOrder o = new SalesOrder();
            o.setCustomerId(((Number) st.get(0).get("customer_id")).longValue());
            o.setWarehouseId(((Number) st.get(0).get("warehouse_id")).longValue());
            o.setOrderDate(LocalDate.now());
            o.setCurrency(co.currency());
            o.setSourceChannel("MARKETPLACE");
            o.setChannelOrderNo(co.channelOrderNo());
            o.setPaymentStatus("PAID"); // tahsilat pazaryerinde
            o.setPaymentReference(co.externalRef());
            o.setShippingFee(co.shippingFee());
            o.setPriceLockedAt(LocalDateTime.now());
            o.setPriceLockSnapshot(co.channelOrderNo());
            for (JsonNode l : payload.path("lines")) {
                String externalId = l.path("externalProductId").asText();
                List<Long> pid = jdbc.queryForList("SELECT product_id FROM marketplace_listings WHERE company_id = ? AND provider_code = ? AND external_id = ?", Long.class, companyId, provider, externalId);
                if (pid.isEmpty()) {
                    throw new BusinessRuleViolationException("Eşlenmemiş pazaryeri ürünü: " + externalId);
                }
                SalesOrderItem it = new SalesOrderItem();
                it.setProductId(pid.get(0));
                it.setQuantity(l.path("quantity").decimalValue());
                it.setUnit(jdbc.queryForObject("SELECT unit FROM products WHERE id = ?", String.class, pid.get(0)));
                it.setUnitPrice(l.path("unitNet").decimalValue());
                it.setVatRate(l.path("vatRate").decimalValue());
                it.setDiscountRate(BigDecimal.ZERO);
                it.setPriceSource("MARKETPLACE");
                o.getItems().add(it);
            }
            SalesOrder saved = salesOrders.create(companyId, systemActor.userId(companyId), o);
            if (saved.getNetTotal().compareTo(co.netTotal()) != 0 || saved.getVatTotal().compareTo(co.vatTotal()) != 0) {
                throw new BusinessRuleViolationException("ERP sipariş tutarı pazaryeri tutarıyla uyuşmadı (net/KDV); sipariş oluşturulmadı.");
            }
            salesOrders.approveFromAnyState(companyId, saved.getId());
            return saved.getId();
        }
    }
}
