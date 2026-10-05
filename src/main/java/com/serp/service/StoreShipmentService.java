package com.serp.service;

import com.serp.service.ChannelOrderService.OrderDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1/§6.2 - Faz S / S6b. Vitrin siparişinin gönderisi ve kapıda ödeme tahsilat mutabakatı. Gönderi yalnız ERP'ye işlenmiş
 * (PROCESSED), kargo ile teslim edilecek siparişe açılır; sipariş başına tek sevk. Kapıda ödeme tutarı kanal siparişinin genel toplamıdır; kargo firması tahsil edip
 * kuruma yatırdığında "tahsil edildi" işaretlenir (ERP satış siparişi ve kanal siparişi ödemesi PAID olur). Kasa/cari fişi mevcut tahsilat ekranlarından kesilir.
 */
@Service
public class StoreShipmentService {

    public record Shipment(Long id, Long channelOrderId, String carrier, String trackingNo, String trackingUrl, String status, LocalDateTime shippedAt, LocalDateTime deliveredAt,
            BigDecimal codAmount, LocalDateTime codCollectedAt, String codReference) {}

    public record CodPending(Long channelOrderId, String orderNo, BigDecimal amount, String carrier, String trackingNo, LocalDateTime deliveredAt) {}

    private static final String COLUMNS = "id, channel_order_id, carrier, tracking_no, tracking_url, status, shipped_at, delivered_at, cod_amount, cod_collected_at, cod_reference";

    private final JdbcTemplate jdbc;
    private final ChannelOrderService channelOrders;
    private final StoreNotificationService notifications;
    private final StoreInvoiceService invoices;

    public StoreShipmentService(JdbcTemplate jdbc, ChannelOrderService channelOrders, StoreNotificationService notifications, StoreInvoiceService invoices) {
        this.notifications = notifications;
        this.invoices = invoices;
        this.jdbc = jdbc;
        this.channelOrders = channelOrders;
    }

    @Transactional(readOnly = true)
    public Optional<Shipment> get(Long companyId, Long channelOrderId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM store_shipments WHERE company_id = ? AND channel_order_id = ?", (rs, i) -> map(rs), companyId, channelOrderId).stream().findFirst();
    }

    /** Gönderiyi açar; varsa firma/takip bilgisini günceller (teslim edilmiş gönderi değiştirilemez). */
    @Transactional
    public Shipment save(Long companyId, Long channelOrderId, String carrier, String trackingNo, String trackingUrl, Long userId) {
        OrderDto o = channelOrders.get(companyId, channelOrderId);
        Map<String, Object> row = jdbc.queryForMap("SELECT delivery_method FROM channel_orders WHERE id = ? AND company_id = ?", channelOrderId, companyId);
        if (!"PROCESSED".equals(o.status()) || !"SHIPMENT".equals(row.get("delivery_method"))) {
            throw new BusinessRuleViolationException("Gönderi yalnızca ERP'ye işlenmiş ve kargo ile teslim edilecek siparişe açılır.");
        }
        String c = required(carrier, "Kargo firması", 60);
        String no = optional(trackingNo, "Takip no", 100);
        String url = optional(trackingUrl, "Takip adresi", 500);
        if (url != null && !url.matches("(?i)https?://\\S+")) {
            throw new BusinessRuleViolationException("Takip adresi http:// veya https:// ile başlamalıdır.");
        }
        Optional<Shipment> existing = get(companyId, channelOrderId);
        if (existing.isPresent()) {
            if (!"SHIPPED".equals(existing.get().status())) {
                throw new BusinessRuleViolationException("Teslim edilmiş ya da iade dönen gönderi değiştirilemez.");
            }
            jdbc.update("UPDATE store_shipments SET carrier = ?, tracking_no = ?, tracking_url = ?, updated_at = now() WHERE id = ?", c, no, url, existing.get().id());
        } else {
            notifications.orderEvent(companyId, channelOrderId, "SHIPPED");
            invoices.afterShipment(companyId, channelOrderId); // vitrin ayarı ON_SHIPMENT ise TASLAK fatura (onay çalışanda)
            BigDecimal cod = "COD".equals(o.paymentMethod()) ? o.grandTotal() : null;
            jdbc.update("INSERT INTO store_shipments (company_id, channel_order_id, carrier, tracking_no, tracking_url, cod_amount, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    companyId, channelOrderId, c, no, url, cod, userId);
        }
        if (o.salesOrderId() != null) {
            jdbc.update("UPDATE sales_orders SET shipping_carrier = ? WHERE id = ? AND company_id = ?", c, o.salesOrderId(), companyId);
        }
        return get(companyId, channelOrderId).orElseThrow();
    }

    /** SHIPPED → DELIVERED | RETURNED. */
    @Transactional
    public Shipment setStatus(Long companyId, Long channelOrderId, String status) {
        Shipment s = get(companyId, channelOrderId).orElseThrow(() -> new BusinessRuleViolationException("Bu sipariş için gönderi yok."));
        if (!"SHIPPED".equals(s.status()) || (!"DELIVERED".equals(status) && !"RETURNED".equals(status))) {
            throw new BusinessRuleViolationException("Yalnızca yoldaki gönderi 'Teslim edildi' ya da 'İade döndü' yapılabilir.");
        }
        jdbc.update("UPDATE store_shipments SET status = ?, delivered_at = CASE WHEN ? = 'DELIVERED' THEN now() ELSE NULL END, updated_at = now() WHERE id = ?", status, status, s.id());
        if ("DELIVERED".equals(status)) {
            notifications.orderEvent(companyId, channelOrderId, "DELIVERED");
        }
        return get(companyId, channelOrderId).orElseThrow();
    }

    /** Kapıda ödeme tutarının kargo firmasından tahsil edildiğini işaretler (yalnız teslim edilmiş COD gönderisi; bir kez). */
    @Transactional
    public Shipment collectCod(Long companyId, Long channelOrderId, String reference) {
        Shipment s = get(companyId, channelOrderId).orElseThrow(() -> new BusinessRuleViolationException("Bu sipariş için gönderi yok."));
        if (s.codAmount() == null || !"DELIVERED".equals(s.status())) {
            throw new BusinessRuleViolationException("Yalnızca teslim edilmiş kapıda ödemeli gönderi tahsil edildi işaretlenebilir.");
        }
        if (s.codCollectedAt() != null) {
            throw new BusinessRuleViolationException("Bu gönderinin tahsilatı zaten işaretlenmiş.");
        }
        jdbc.update("UPDATE store_shipments SET cod_collected_at = now(), cod_reference = ?, updated_at = now() WHERE id = ?", optional(reference, "Tahsilat referansı", 100), s.id());
        jdbc.update("UPDATE channel_orders SET payment_status = 'PAID', updated_at = now() WHERE id = ? AND company_id = ?", channelOrderId, companyId);
        jdbc.update("UPDATE sales_orders SET payment_status = 'PAID' WHERE id = (SELECT sales_order_id FROM channel_orders WHERE id = ?) AND company_id = ?", channelOrderId, companyId);
        return get(companyId, channelOrderId).orElseThrow();
    }

    /** Mutabakat listesi: teslim edilmiş ama tahsili işaretlenmemiş kapıda ödemeli gönderiler. */
    @Transactional(readOnly = true)
    public List<CodPending> codPending(Long companyId) {
        return jdbc.query("SELECT s.channel_order_id, o.channel_order_no, s.cod_amount, s.carrier, s.tracking_no, s.delivered_at FROM store_shipments s JOIN channel_orders o ON o.id = s.channel_order_id "
                + "WHERE s.company_id = ? AND s.status = 'DELIVERED' AND s.cod_amount IS NOT NULL AND s.cod_collected_at IS NULL ORDER BY s.delivered_at",
                (rs, i) -> new CodPending(rs.getLong(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toLocalDateTime()), companyId);
    }

    private static Shipment map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Shipment(rs.getLong("id"), rs.getLong("channel_order_id"), rs.getString("carrier"), rs.getString("tracking_no"), rs.getString("tracking_url"), rs.getString("status"),
                rs.getTimestamp("shipped_at").toLocalDateTime(), rs.getTimestamp("delivered_at") == null ? null : rs.getTimestamp("delivered_at").toLocalDateTime(), rs.getBigDecimal("cod_amount"),
                rs.getTimestamp("cod_collected_at") == null ? null : rs.getTimestamp("cod_collected_at").toLocalDateTime(), rs.getString("cod_reference"));
    }

    private static String required(String v, String label, int max) {
        if (v == null || v.isBlank()) {
            throw new BusinessRuleViolationException(label + " zorunludur.");
        }
        return optional(v, label, max);
    }

    private static String optional(String v, String label, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        if (v.trim().length() > max) {
            throw new BusinessRuleViolationException(label + " en fazla " + max + " karakter olabilir.");
        }
        return v.trim();
    }
}
