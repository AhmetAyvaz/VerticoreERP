package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S7b. Cayma/iade: müşteri teslim edilmiş siparişi teslimden itibaren {@link #WITHDRAWAL_DAYS} gün içinde iade talep eder;
 * kurum onaylar/reddeder; ürün teslim alınınca "iade edildi" işaretlenir ve kartlı ödeme iyzico ile geri ödenir (diğer ödemelerde para iadesi kurumca elle yapılır).
 * ERP tarafındaki iade belgesi (satış iadesi/stok girişi) mevcut iade ekranlarından kesilir.
 */
@Service
public class StoreReturnService {

    public record Request(Long id, Long channelOrderId, String orderNo, String status, String reason, String decisionNote, LocalDateTime requestedAt) {}

    static final int WITHDRAWAL_DAYS = 14;

    private final JdbcTemplate jdbc;
    private final StoreOrderQueryService orders;
    private final StorePaymentService payments;
    private final StorefrontRepository storefronts;
    private final StoreNotificationService notifications;
    private final StockMovementService stockMovements;

    public StoreReturnService(JdbcTemplate jdbc, StoreOrderQueryService orders, StorePaymentService payments, StorefrontRepository storefronts,
            StoreNotificationService notifications, StockMovementService stockMovements) {
        this.stockMovements = stockMovements;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.orders = orders;
        this.payments = payments;
        this.storefronts = storefronts;
    }

    @Transactional
    public Request request(Storefront sf, SessionPrincipal who, String orderNo, String reason) {
        Long id = orders.idOf(sf, who, orderNo);
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new BusinessRuleViolationException("İade nedeni zorunludur (en fazla 500 karakter).");
        }
        List<LocalDateTime> delivered = jdbc.queryForList("SELECT delivered_at FROM store_shipments WHERE channel_order_id = ? AND status = 'DELIVERED'", LocalDateTime.class, id);
        if (delivered.isEmpty() || delivered.get(0) == null) {
            throw new BusinessRuleViolationException("İade talebi yalnızca teslim edilmiş siparişler için açılabilir.");
        }
        if (delivered.get(0).plusDays(WITHDRAWAL_DAYS).isBefore(LocalDateTime.now())) {
            throw new BusinessRuleViolationException("Cayma süresi (teslimden itibaren " + WITHDRAWAL_DAYS + " gün) dolmuş.");
        }
        if (find(id).isPresent()) {
            throw new BusinessRuleViolationException("Bu sipariş için zaten bir iade talebi var.");
        }
        jdbc.update("INSERT INTO store_return_requests (company_id, channel_order_id, reason) VALUES (?, ?, ?)", sf.getCompanyId(), id, reason.trim());
        return find(id).orElseThrow();
    }

    /** Müşteri görünümü: siparişin aktif/son iade talebi. */
    @Transactional(readOnly = true)
    public Optional<Request> find(Long channelOrderId) {
        return jdbc.query(SELECT + " WHERE r.channel_order_id = ? ORDER BY r.id DESC", (rs, i) -> map(rs), channelOrderId).stream().findFirst();
    }

    @Transactional(readOnly = true)
    public List<Request> list(Long companyId, String status) {
        return jdbc.query(SELECT + " WHERE r.company_id = ? AND (?::text IS NULL OR r.status = ?) ORDER BY r.id DESC", (rs, i) -> map(rs), companyId, status, status);
    }

    @Transactional
    public Request decide(Long companyId, Long requestId, boolean approve, String note, Long userId) {
        Request r = load(companyId, requestId);
        if (!"REQUESTED".equals(r.status())) {
            throw new BusinessRuleViolationException("Yalnızca bekleyen talep sonuçlandırılabilir.");
        }
        if (!approve && (note == null || note.isBlank())) {
            throw new BusinessRuleViolationException("Ret nedeni zorunludur.");
        }
        jdbc.update("UPDATE store_return_requests SET status = ?, decision_note = ?, decided_at = now(), decided_by = ? WHERE id = ?", approve ? "APPROVED" : "REJECTED",
                note == null || note.isBlank() ? null : note.trim(), userId, requestId);
        notifications.orderEvent(companyId, r.channelOrderId(), approve ? "RETURN_APPROVED" : "RETURN_REJECTED");
        return load(companyId, requestId);
    }

    /** Ürün teslim alındı: kartlı ödeme iade edilir, diğer ödemelerde kurum parayı elle iade eder; sipariş ödemesi REFUNDED olur. */
    @Transactional
    public Request refund(Long companyId, Long requestId) {
        Request r = load(companyId, requestId);
        if (!"APPROVED".equals(r.status())) {
            throw new BusinessRuleViolationException("Yalnızca onaylanmış iade talebi için geri ödeme yapılır.");
        }
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(
                jdbc.queryForObject("SELECT storefront_id FROM channel_orders WHERE id = ?", Long.class, r.channelOrderId()), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        String method = jdbc.queryForObject("SELECT payment_method FROM channel_orders WHERE id = ?", String.class, r.channelOrderId());
        if ("CREDIT_CARD".equals(method)) {
            payments.refund(sf, r.channelOrderId(), null);
        }
        jdbc.update("UPDATE channel_orders SET payment_status = 'REFUNDED', updated_at = now() WHERE id = ?", r.channelOrderId());
        jdbc.update("UPDATE sales_orders SET payment_status = 'REFUNDED' WHERE id = (SELECT sales_order_id FROM channel_orders WHERE id = ?) AND company_id = ?", r.channelOrderId(), companyId);
        receiveIntoReturnWarehouse(sf, r.channelOrderId());
        jdbc.update("UPDATE store_return_requests SET status = 'REFUNDED', refunded_at = now() WHERE id = ?", requestId);
        notifications.orderEvent(companyId, r.channelOrderId(), "RETURN_REFUNDED");
        return load(companyId, requestId);
    }

    /** İade edilen ürünler vitrinin iade deposuna girer (maliyet etkisiz); kontrol sonrası ana depoya Stok Transferi yapılır. İade deposu tanımsızsa stok hareketi yapılmaz. */
    private void receiveIntoReturnWarehouse(Storefront sf, Long channelOrderId) {
        if (sf.getReturnWarehouseId() == null) {
            return;
        }
        String payload = jdbc.queryForObject("SELECT payload FROM channel_orders WHERE id = ?", String.class, channelOrderId);
        try {
            for (var line : new com.fasterxml.jackson.databind.ObjectMapper().readTree(payload).path("lines")) {
                stockMovements.recordInCostNeutral(sf.getCompanyId(), line.path("productId").asLong(), sf.getReturnWarehouseId(), com.serp.domain.inventory.StockMovementType.IADE_GIRIS, null,
                        line.path("quantity").decimalValue(), null);
            }
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new BusinessRuleViolationException("Sipariş görüntüsü okunamadı; iade stoğa alınamadı.");
        }
    }

    private Request load(Long companyId, Long id) {
        return jdbc.query(SELECT + " WHERE r.company_id = ? AND r.id = ?", (rs, i) -> map(rs), companyId, id).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("İade talebi bulunamadı."));
    }

    private static final String SELECT = "SELECT r.id, r.channel_order_id, o.channel_order_no, r.status, r.reason, r.decision_note, r.requested_at FROM store_return_requests r JOIN channel_orders o ON o.id = r.channel_order_id";

    private static Request map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Request(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toLocalDateTime());
    }
}
