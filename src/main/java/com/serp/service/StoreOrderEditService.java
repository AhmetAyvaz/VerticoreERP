package com.serp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serp.domain.storefront.Storefront;
import com.serp.service.StoreCheckoutService.Address;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S7b. Kargoya verilmeden teslimat adresi/telefon düzenleme: adres defterinden başka bir adres seçilir. Kargo ücreti kilitli
 * olduğundan il DEĞİŞEMEZ (ücret farkı oluşmaz); il değişecekse siparişi iptal edip yeniden vermek gerekir. Kanal siparişi görüntüsü ve ERP siparişi birlikte güncellenir.
 */
@Service
public class StoreOrderEditService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final StoreOrderQueryService orders;
    private final StoreCheckoutService checkout;

    public StoreOrderEditService(JdbcTemplate jdbc, StoreOrderQueryService orders, StoreCheckoutService checkout) {
        this.jdbc = jdbc;
        this.orders = orders;
        this.checkout = checkout;
    }

    @Transactional
    public void changeAddress(Storefront sf, SessionPrincipal who, String orderNo, Long addressId) {
        Long id = orders.idOf(sf, who, orderNo);
        var row = jdbc.queryForMap("SELECT status, delivery_method, payload, sales_order_id FROM channel_orders WHERE id = ?", id);
        if ("CANCELLED".equals(row.get("status")) || !"SHIPMENT".equals(row.get("delivery_method"))) {
            throw new BusinessRuleViolationException("Bu siparişin teslimat adresi değiştirilemez.");
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM store_shipments WHERE channel_order_id = ?", Integer.class, id) > 0) {
            throw new BusinessRuleViolationException("Kargoya verilmiş siparişin adresi değiştirilemez.");
        }
        Address a = checkout.addresses(sf, who).stream().filter(x -> x.id().equals(addressId)).findFirst().orElseThrow(() -> new BusinessRuleViolationException("Adres bulunamadı."));
        try {
            ObjectNode payload = (ObjectNode) JSON.readTree((String) row.get("payload"));
            String oldCity = payload.path("shipTo").path("city").asText("");
            if (!StoreShippingService.fold(oldCity).equals(StoreShippingService.fold(a.city()))) {
                throw new BusinessRuleViolationException("Kargo ücreti kilitli olduğu için il değiştirilemez; siparişi iptal edip yeniden verin.");
            }
            payload.set("shipTo", JSON.valueToTree(a));
            jdbc.update("UPDATE channel_orders SET payload = ?, updated_at = now() WHERE id = ?", payload.toString(), id);
        } catch (BusinessRuleViolationException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Sipariş görüntüsü güncellenemedi.");
        }
        if (row.get("sales_order_id") != null) {
            jdbc.update("UPDATE sales_orders SET ship_to_name = ?, ship_to_phone = ?, ship_to_address = ?, ship_to_city = ?, ship_to_district = ?, ship_to_postal_code = ? WHERE id = ? AND company_id = ?",
                    a.fullName(), a.phone(), a.addressLine(), a.city(), a.district(), a.postalCode(), row.get("sales_order_id"), sf.getCompanyId());
        }
    }
}
