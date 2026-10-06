package com.serp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.storefront.Storefront;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StoreCartService.Cart;
import com.serp.service.StoreCartService.Line;
import com.serp.service.StoreCheckoutService.CheckoutRequest;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8f. Bayi içi iç onay: sipariş veren (ORDERER) limitini aşan sipariş doğrudan verilmez; istek (sepet satırları + ödeme/teslimat seçimi) kaydedilir ve
 * sepet boşalır. Bayi YÖNETİCİSİ onaylarsa istek, sipariş verenin adına AYNI sipariş akışından (fiyat/stok/limit kuralları dahil, onay anındaki güncel fiyatla) geçer; reddederse not zorunludur.
 * Yönetici kendi siparişlerinde ve limitsiz kullanıcılarda onaya tabi değildir.
 */
@Service
public class StoreApprovalService {

    public record Approval(Long id, String requester, String status, BigDecimal total, String decisionNote, String orderNo, LocalDateTime createdAt, List<Map<String, Object>> lines) {}

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final JdbcTemplate jdbc;
    private final StoreCartService carts;
    private final StoreCheckoutService checkout;

    public StoreApprovalService(JdbcTemplate jdbc, StoreCartService carts, StoreCheckoutService checkout) {
        this.jdbc = jdbc;
        this.carts = carts;
        this.checkout = checkout;
    }

    /** Bu sipariş limiti aşıyor mu (yalnız B2B ORDERER + tanımlı limit). */
    @Transactional(readOnly = true)
    public boolean needsApproval(Storefront sf, SessionPrincipal who, CheckoutRequest req) {
        if (!"B2B".equals(sf.getStorefrontType()) || !"ORDERER".equals(who.dealerRole())) {
            return false;
        }
        BigDecimal limit = jdbc.queryForObject("SELECT order_limit FROM storefront_accounts WHERE id = ?", BigDecimal.class, who.accountId());
        return limit != null && checkout.quote(sf, who, req).total().compareTo(limit) > 0;
    }

    @Transactional
    public Long request(Storefront sf, SessionPrincipal who, CheckoutRequest req) {
        Cart cart = carts.priced(sf, who);
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Line l : cart.lines()) {
            lines.add(Map.of("slug", l.slug(), "name", l.name(), "quantity", l.quantity()));
        }
        BigDecimal total = checkout.quote(sf, who, req).total();
        try {
            Long id = jdbc.queryForObject("INSERT INTO store_order_approvals (company_id, storefront_id, requester_account_id, customer_id, request_json, lines_json, total) VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id",
                    Long.class, sf.getCompanyId(), sf.getId(), who.accountId(), who.customerId(), JSON.writeValueAsString(req), JSON.writeValueAsString(lines), total);
            carts.clear(sf, who);
            return id;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new BusinessRuleViolationException("Onay isteği kaydedilemedi.");
        }
    }

    /** Yönetici bayinin tüm isteklerini, sipariş veren yalnız kendininkini görür. */
    @Transactional(readOnly = true)
    public List<Approval> list(Storefront sf, SessionPrincipal who) {
        boolean admin = "ADMIN".equals(who.dealerRole());
        if (!"B2B".equals(sf.getStorefrontType()) || who.customerId() == null) {
            throw new BusinessRuleViolationException("Onay akışı yalnızca bayi portalında kullanılabilir.");
        }
        return jdbc.query("SELECT a.id, r.full_name, a.status, a.total, a.decision_note, a.channel_order_no, a.created_at, a.lines_json FROM store_order_approvals a JOIN storefront_accounts r ON r.id = a.requester_account_id "
                + "WHERE a.company_id = ? AND a.customer_id = ? AND (? OR a.requester_account_id = ?) ORDER BY a.id DESC LIMIT 100", (rs, i) -> new Approval(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getBigDecimal(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toLocalDateTime(), lines(rs.getString(8))), sf.getCompanyId(), who.customerId(), admin, who.accountId());
    }

    @Transactional
    public Approval decide(Storefront sf, SessionPrincipal admin, Long id, boolean approve, String note) {
        if (!"B2B".equals(sf.getStorefrontType()) || !"ADMIN".equals(admin.dealerRole()) || admin.customerId() == null) {
            throw new BusinessRuleViolationException("Yalnızca bayi yöneticisi onaylayabilir.");
        }
        Map<String, Object> a = jdbc.queryForList("SELECT * FROM store_order_approvals WHERE id = ? AND company_id = ? AND customer_id = ?", id, sf.getCompanyId(), admin.customerId()).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Onay isteği bulunamadı."));
        if (!"PENDING".equals(a.get("status"))) {
            throw new BusinessRuleViolationException("Bu istek zaten sonuçlandırılmış.");
        }
        String orderNo = null;
        if (approve) {
            SessionPrincipal requester = requester(sf, ((Number) a.get("requester_account_id")).longValue(), admin);
            try {
                for (Map<String, Object> l : lines((String) a.get("lines_json"))) {
                    carts.add(sf, requester, (String) l.get("slug"), new BigDecimal(String.valueOf(l.get("quantity"))));
                }
                CheckoutRequest req = JSON.readValue((String) a.get("request_json"), CheckoutRequest.class);
                OrderDto o = checkout.place(sf, requester, new CheckoutRequest("ap" + id, req.deliveryMethod(), req.addressId(), req.paymentMethod(), req.invoice(), req.cheques()));
                orderNo = o.channelOrderNo();
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new BusinessRuleViolationException("Onay isteği okunamadı.");
            }
        } else if (note == null || note.isBlank()) {
            throw new BusinessRuleViolationException("Ret nedeni zorunludur.");
        }
        jdbc.update("UPDATE store_order_approvals SET status = ?, decision_note = ?, decided_by = ?, decided_at = now(), channel_order_no = ? WHERE id = ?", approve ? "APPROVED" : "REJECTED",
                note == null || note.isBlank() ? null : note.trim(), admin.accountId(), orderNo, id);
        return list(sf, admin).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow();
    }

    /** İstek sahibinin oturum kimliği (sipariş onun adına, onun carisi ve adresleriyle verilir). */
    private SessionPrincipal requester(Storefront sf, Long accountId, SessionPrincipal admin) {
        Map<String, Object> r = jdbc.queryForMap("SELECT account_type, dealer_role, customer_id, email, full_name, status FROM storefront_accounts WHERE id = ? AND company_id = ?", accountId, sf.getCompanyId());
        if (!"ACTIVE".equals(r.get("status")) || ((Number) r.get("customer_id")).longValue() != admin.customerId()) {
            throw new BusinessRuleViolationException("İstek sahibi artık etkin değil.");
        }
        return new SessionPrincipal(null, accountId, sf.getCompanyId(), sf.getId(), (String) r.get("account_type"), (String) r.get("dealer_role"), ((Number) r.get("customer_id")).longValue(),
                (String) r.get("email"), (String) r.get("full_name"), null);
    }

    private static List<Map<String, Object>> lines(String json) {
        try {
            return JSON.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }
}
