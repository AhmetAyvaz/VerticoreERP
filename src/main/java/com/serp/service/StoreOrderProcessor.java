package com.serp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreCartService.Cart;
import com.serp.service.StoreCartService.Line;
import com.serp.service.StoreCheckoutService.Address;
import com.serp.service.StoreCheckoutService.Invoice;
import com.serp.service.StoreCheckoutService.Prepared;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * bkz. Faz S / S5d - ödemesi onaylanmış (RECEIVED) vitrin siparişini kilit anı görüntüsünden (kanal siparişi payload'ı) ERP satış siparişine çevirir:
 * havale onayı, fraud incelemesinin serbest bırakılması ve "Hata" siparişinin yeniden denenmesi bu yoldan geçer. Fiyatlar yeniden hesaplanmaz.
 * Bilerek işlemsizdir (@Transactional yok): ERP siparişi üretilemezse o işlem geri alınır, kanal siparişi ayrı işlemde "Hata" olarak işaretlenir ve kaybolmaz.
 */
@Service
public class StoreOrderProcessor {

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    private final JdbcTemplate jdbc;
    private final ChannelOrderService channelOrders;
    private final StoreCheckoutService checkout;
    private final StorefrontRepository storefronts;
    private final com.serp.service.marketplace.MarketplaceOrderProcessor marketplace;

    public StoreOrderProcessor(JdbcTemplate jdbc, ChannelOrderService channelOrders, StoreCheckoutService checkout, StorefrontRepository storefronts,
            com.serp.service.marketplace.MarketplaceOrderProcessor marketplace) {
        this.marketplace = marketplace;
        this.jdbc = jdbc;
        this.channelOrders = channelOrders;
        this.checkout = checkout;
        this.storefronts = storefronts;
    }

    /** RECEIVED durumundaki vitrin siparişini işler; başka sipariş (pazaryeri, zaten işlenmiş) olduğu gibi döner. */
    public OrderDto process(Long companyId, Long id) {
        OrderDto co = channelOrders.get(companyId, id);
        if ("RECEIVED".equals(co.status()) && "MARKETPLACE".equals(co.sourceChannel())) {
            return marketplace.process(companyId, id); // 'Yeniden dene' pazaryeri siparişi için de çalışır
        }
        if (!"RECEIVED".equals(co.status()) || co.storefrontId() == null) {
            return co;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT payload, delivery_method FROM channel_orders WHERE id = ? AND company_id = ? AND account_id IS NOT NULL", id, companyId);
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(co.storefrontId(), companyId).orElse(null);
        if (rows.isEmpty() || rows.get(0).get("payload") == null || sf == null) {
            return co;
        }
        try {
            return checkout.processErp(sf, co, fromPayload(co, (String) rows.get(0).get("payload"), (String) rows.get(0).get("delivery_method")));
        } catch (RuntimeException e) {
            return channelOrders.markError(companyId, id, e.getMessage() == null ? "ERP siparişi oluşturulamadı." : e.getMessage());
        }
    }

    private static Prepared fromPayload(OrderDto co, String payload, String delivery) {
        try {
            JsonNode n = JSON.readTree(payload);
            List<Line> lines = new ArrayList<>();
            for (JsonNode l : n.get("lines")) {
                BigDecimal net = l.get("lineNet").decimalValue();
                BigDecimal vat = l.get("lineVat").decimalValue();
                lines.add(new Line(null, l.get("productId").asLong(), l.get("slug").asText(), l.get("name").asText(), l.get("quantity").decimalValue(), l.get("unitNet").decimalValue(),
                        co.currency(), l.get("vatRate").decimalValue(), net, vat, net.add(vat), null));
            }
            Cart cart = new Cart(lines, co.netTotal(), co.vatTotal(), co.netTotal().add(co.vatTotal()), co.currency(), List.of(), true);
            Address ship = n.hasNonNull("shipTo") ? JSON.treeToValue(n.get("shipTo"), Address.class) : null;
            Invoice invoice = n.hasNonNull("invoice") ? JSON.treeToValue(n.get("invoice"), Invoice.class) : null;
            return new Prepared("B2B".equals(co.sourceChannel()), co.paymentMethod(), delivery, cart, ship, co.customerId(), n.get("lockedAt").asText(), invoice, co.shippingFee(),
                    n.hasNonNull("cheque") ? JSON.treeToValue(n.get("cheque"), StoreCheckoutService.Cheque.class) : null);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Sipariş görüntüsü okunamadı: " + e.getMessage());
        }
    }
}
