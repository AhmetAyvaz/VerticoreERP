package com.serp.service;

import com.serp.domain.storefront.Storefront;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S7a. Müşteri, siparişi KARGOYA VERİLMEDEN iptal edebilir. Tek işlemde: ERP satış siparişi iptal edilir (rezerv çözülür),
 * kanal siparişi iptal olur, kartlı ödeme iade edilir. Ödeme iadesi en son yapılır: reddedilirse tüm işlem geri alınır, sipariş aktif kalır.
 * Havale ile ödenmiş sipariş iptalinde para iadesi kurum tarafından elle yapılır (sipariş geçmişine not düşülür). Kargoya verilmiş sipariş için iade talebi (S7b) açılır.
 */
@Service
public class StoreOrderCancellationService {

    private static final Set<String> ERP_CANCELLABLE = Set.of("DRAFT", "PENDING_APPROVAL", "APPROVED");

    private final JdbcTemplate jdbc;
    private final ChannelOrderService channelOrders;
    private final SalesOrderService salesOrders;
    private final StorePaymentService payments;
    private final StoreOrderQueryService orders;
    private final StoreSystemActor systemActor;
    private final StoreNotificationService notifications;

    public StoreOrderCancellationService(JdbcTemplate jdbc, ChannelOrderService channelOrders, SalesOrderService salesOrders, StorePaymentService payments, StoreOrderQueryService orders,
            StoreSystemActor systemActor, StoreNotificationService notifications) {
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.channelOrders = channelOrders;
        this.salesOrders = salesOrders;
        this.payments = payments;
        this.orders = orders;
        this.systemActor = systemActor;
    }

    @Transactional
    public OrderDto cancel(Storefront sf, SessionPrincipal who, String orderNo, String reason, String clientIp) {
        Long id = orders.idOf(sf, who, orderNo);
        Map<String, Object> o = jdbc.queryForMap("SELECT status, payment_method, payment_status, sales_order_id FROM channel_orders WHERE id = ? AND company_id = ?", id, sf.getCompanyId());
        if ("CANCELLED".equals(o.get("status"))) {
            throw new BusinessRuleViolationException("Sipariş zaten iptal edilmiş.");
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM store_shipments WHERE channel_order_id = ?", Integer.class, id) > 0) {
            throw new BusinessRuleViolationException("Kargoya verilmiş sipariş iptal edilemez; teslimden sonra iade talebi oluşturabilirsiniz.");
        }
        String why = reason == null || reason.isBlank() ? "Müşteri iptali" : "Müşteri iptali: " + reason.trim().substring(0, Math.min(reason.trim().length(), 200));
        if (o.get("sales_order_id") != null) {
            Long salesOrderId = ((Number) o.get("sales_order_id")).longValue();
            String erpStatus = jdbc.queryForObject("SELECT status FROM sales_orders WHERE id = ? AND company_id = ?", String.class, salesOrderId, sf.getCompanyId());
            if (!ERP_CANCELLABLE.contains(erpStatus)) {
                throw new BusinessRuleViolationException("Sipariş hazırlığa alındığı için iptal edilemez; lütfen mağaza ile iletişime geçin.");
            }
            systemActor.run(sf.getCompanyId(), () -> salesOrders.cancel(sf.getCompanyId(), salesOrderId));
        }
        channelOrders.cancelByCustomer(sf.getCompanyId(), id, why);
        closeChequeSubmissions(sf.getCompanyId(), id, why);
        boolean paid = "PAID".equals(o.get("payment_status")) || "VERIFYING".equals(o.get("payment_status"));
        if ("CREDIT_CARD".equals(o.get("payment_method")) && paid) {
            payments.refund(sf, id, clientIp);
            jdbc.update("UPDATE channel_orders SET payment_status = 'REFUNDED', updated_at = now() WHERE id = ?", id);
            jdbc.update("UPDATE sales_orders SET payment_status = 'REFUNDED' WHERE id = ? AND company_id = ?", o.get("sales_order_id"), sf.getCompanyId());
        } else if ("BANK_TRANSFER".equals(o.get("payment_method")) && "PAID".equals(o.get("payment_status"))) {
            jdbc.update("INSERT INTO channel_order_events (company_id, channel_order_id, from_status, to_status, reason) VALUES (?, ?, 'CANCELLED', 'CANCELLED', ?)", sf.getCompanyId(), id,
                    "Havale/EFT ödemesinin müşteriye iadesi kurum tarafından yapılmalıdır");
        }
        notifications.orderEvent(sf.getCompanyId(), id, "CANCELLED");
        return channelOrders.get(sf.getCompanyId(), id); // iade sonrası güncel ödeme durumu
    }

    /**
     * Kurum tarafı iptal (bkz. PROGRESS Faz T / T6c: çek teslim süresi dolması, karşılıksız çek): kargoya verilmemiş siparişin ERP siparişi iptal edilir (rezerv çözülür),
     * kanal siparişi iptal olur, teslim alınmamış çek/senet bildirimleri kapanır, müşteriye bildirim gider. Ödeme iadesi yapılmaz (çek/senet siparişinde para alınmamıştır).
     */
    @Transactional
    public OrderDto cancelByStore(Long companyId, Long id, String reason) {
        Map<String, Object> o = jdbc.queryForMap("SELECT status, sales_order_id FROM channel_orders WHERE id = ? AND company_id = ?", id, companyId);
        if ("CANCELLED".equals(o.get("status"))) {
            return channelOrders.get(companyId, id);
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM store_shipments WHERE channel_order_id = ?", Integer.class, id) > 0) {
            throw new BusinessRuleViolationException("Kargoya verilmiş sipariş iptal edilemez.");
        }
        if (o.get("sales_order_id") != null) {
            Long salesOrderId = ((Number) o.get("sales_order_id")).longValue();
            String erpStatus = jdbc.queryForObject("SELECT status FROM sales_orders WHERE id = ? AND company_id = ?", String.class, salesOrderId, companyId);
            if (!ERP_CANCELLABLE.contains(erpStatus)) {
                throw new BusinessRuleViolationException("ERP siparişi hazırlığa alındığı için iptal edilemez.");
            }
            systemActor.run(companyId, () -> salesOrders.cancel(companyId, salesOrderId));
        }
        channelOrders.cancelByCustomer(companyId, id, reason);
        closeChequeSubmissions(companyId, id, reason);
        notifications.orderEvent(companyId, id, "CANCELLED");
        return channelOrders.get(companyId, id);
    }

    private void closeChequeSubmissions(Long companyId, Long channelOrderId, String note) {
        jdbc.update("UPDATE store_cheque_submissions SET status = 'CANCELLED', note = COALESCE(note, ?) WHERE channel_order_id = ? AND company_id = ? AND status IN ('SUBMITTED', 'APPROVED')",
                note == null ? null : note.substring(0, Math.min(note.length(), 300)), channelOrderId, companyId);
    }
}
