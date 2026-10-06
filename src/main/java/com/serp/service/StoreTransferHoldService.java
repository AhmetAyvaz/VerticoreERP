package com.serp.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS Faz T / T4a - havale bekleme süresi. Havale ile verilen vitrin siparişi para gelene kadar ERP siparişi değildir; bu sürede ürün
 * miktarı vitrinde ayrılmış sayılır (yalnız vitrin stoğundan düşülür, ERP rezervi oluşmaz). Süre ({@code STORE_TRANSFER_HOLD_DAYS}) dolunca sipariş iptal edilir.
 */
@Service
public class StoreTransferHoldService {

    private static final Logger log = LoggerFactory.getLogger(StoreTransferHoldService.class);

    private final JdbcTemplate jdbc;
    private final SystemParameterService params;
    private final ChannelOrderService channelOrders;
    private final StoreNotificationService notifications;

    public StoreTransferHoldService(JdbcTemplate jdbc, SystemParameterService params, ChannelOrderService channelOrders, StoreNotificationService notifications) {
        this.jdbc = jdbc;
        this.params = params;
        this.channelOrders = channelOrders;
        this.notifications = notifications;
    }

    public int holdDays(Long companyId) {
        return Math.max(1, params.getInteger(companyId, "STORE_TRANSFER_HOLD_DAYS", 3));
    }

    /** Havalenin en geç yapılması gereken zaman. */
    public LocalDateTime payBy(Long companyId, LocalDateTime createdAt) {
        return createdAt.plusDays(holdDays(companyId));
    }

    /** Ödemesi beklenen havale siparişlerinin bu ürün için tuttuğu miktar. */
    public BigDecimal pendingQty(Long companyId, Long productId) {
        BigDecimal q = jdbc.queryForObject("SELECT COALESCE(SUM((l->>'quantity')::numeric), 0) FROM channel_orders o, jsonb_array_elements(o.payload::jsonb -> 'lines') l "
                + "WHERE o.company_id = ? AND o.status = 'PAYMENT_PENDING' AND o.payment_method = 'BANK_TRANSFER' AND (l->>'productId')::bigint = ?", BigDecimal.class, companyId, productId);
        return q == null ? BigDecimal.ZERO : q;
    }

    @Scheduled(initialDelay = 180_000, fixedDelay = 3_600_000)
    public void scheduled() {
        try {
            int n = expireOverdue();
            if (n > 0) {
                log.info("Havale süresi dolan {} vitrin siparişi iptal edildi", n);
            }
        } catch (RuntimeException e) {
            log.warn("Havale süresi kontrolü başarısız: {}", e.getClass().getSimpleName());
        }
    }

    /** Süresi dolan bekleyen havale siparişlerini iptal eder ve müşteriye bildirir. @return iptal edilen sayısı */
    public int expireOverdue() {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, company_id, created_at FROM channel_orders WHERE status = 'PAYMENT_PENDING' AND payment_method = 'BANK_TRANSFER'");
        int n = 0;
        for (Map<String, Object> r : rows) {
            Long companyId = ((Number) r.get("company_id")).longValue();
            Long id = ((Number) r.get("id")).longValue();
            if (!payBy(companyId, ((java.sql.Timestamp) r.get("created_at")).toLocalDateTime()).isBefore(LocalDateTime.now())) {
                continue;
            }
            try {
                channelOrders.cancel(companyId, id, "Havale süresi doldu (" + holdDays(companyId) + " gün)", null);
                notifications.orderEvent(companyId, id, "TRANSFER_EXPIRED");
                n++;
            } catch (RuntimeException e) {
                log.warn("Havale siparişi {} iptal edilemedi: {}", id, e.getMessage());
            }
        }
        return n;
    }
}
