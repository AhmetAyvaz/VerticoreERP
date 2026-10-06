package com.serp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.storefront.Storefront;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. Faz S / S5d - müşterinin sipariş geçmişi. B2C üye yalnız kendi hesabının siparişlerini; B2B bayi kullanıcısı bayinin (cari) tüm siparişlerini görür.
 * İç durumlar müşteriye çevrilir ("Hata" dışarıya "İşleniyor" olarak yansır); ERP numarası, hata metni, ödeme referansı gibi iç alanlar verilmez.
 */
@Service
public class StoreOrderQueryService {

    public record Summary(String orderNo, String status, String statusText, String paymentMethod, String paymentStatus, BigDecimal net, BigDecimal vat, BigDecimal shippingFee,
            BigDecimal total, String currency, LocalDateTime createdAt) {}

    public record TransferAccount(String bankName, String accountName, String iban, String currency, String reference) {}

    public record Tracking(String carrier, String trackingNo, String trackingUrl, String status) {}

    public record Detail(Summary summary, String deliveryMethod, JsonNode lines, JsonNode shipTo, Tracking shipment, boolean cancellable, String returnStatus, boolean returnable, List<TransferAccount> transferAccounts, LocalDateTime payBy) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> TEXT = Map.of("RECEIVED", "Siparişiniz alındı", "PAYMENT_PENDING", "Ödeme bekleniyor", "PAYMENT_VERIFYING", "Ödeme doğrulanıyor",
            "STOCK_WAITING", "Stok bekleniyor", "PROCESSED", "Hazırlanıyor", "CANCELLED", "İptal edildi");
    private static final String COLUMNS = "channel_order_no, status, payment_method, payment_status, net_total, vat_total, shipping_fee, grand_total, currency, created_at";

    private final JdbcTemplate jdbc;
    private final StoreTransferHoldService transferHold;

    public StoreOrderQueryService(JdbcTemplate jdbc, StoreTransferHoldService transferHold) {
        this.jdbc = jdbc;
        this.transferHold = transferHold;
    }

    @Transactional(readOnly = true)
    public List<Summary> list(Storefront sf, SessionPrincipal who) {
        return jdbc.query("SELECT " + COLUMNS + " FROM channel_orders WHERE company_id = ? AND storefront_id = ? AND " + owner(sf) + " ORDER BY id DESC LIMIT 100",
                (rs, i) -> summary(rs), sf.getCompanyId(), sf.getId(), ownerId(sf, who));
    }

    @Transactional(readOnly = true)
    public Detail get(Storefront sf, SessionPrincipal who, String orderNo) {
        List<Detail> rows = jdbc.query("SELECT " + COLUMNS + ", id, delivery_method, payload FROM channel_orders WHERE company_id = ? AND storefront_id = ? AND channel_order_no = ? AND " + owner(sf),
                (rs, i) -> {
                    JsonNode payload = parse(rs.getString("payload"));
                    return new Detail(summary(rs), rs.getString("delivery_method"), payload == null ? null : payload.get("lines"), payload == null ? null : payload.get("shipTo"), tracking(rs.getLong("id")), !"CANCELLED".equals(rs.getString("status")) && !shipped(rs.getLong("id")), returnStatus(rs.getLong("id")), returnable(rs.getLong("id")), transferAccounts(sf, rs.getLong("id"), rs.getString("channel_order_no")), payBy(sf, rs));
                }, sf.getCompanyId(), sf.getId(), orderNo, ownerId(sf, who));
        return rows.stream().findFirst().orElseThrow(() -> new BusinessRuleViolationException("Sipariş bulunamadı."));
    }

    /** Sahibi doğrulanmış sipariş kimliği (başkasının siparişi için 'bulunamadı'). */
    public Long idOf(Storefront sf, SessionPrincipal who, String orderNo) {
        return jdbc.queryForList("SELECT id FROM channel_orders WHERE company_id = ? AND storefront_id = ? AND channel_order_no = ? AND " + owner(sf), Long.class, sf.getCompanyId(), sf.getId(), orderNo,
                ownerId(sf, who)).stream().findFirst().orElseThrow(() -> new BusinessRuleViolationException("Sipariş bulunamadı."));
    }

    /** Havale ödemesi beklenen siparişte son ödeme zamanı (diğerlerinde boş). */
    private LocalDateTime payBy(Storefront sf, java.sql.ResultSet rs) throws java.sql.SQLException {
        return "PAYMENT_PENDING".equals(rs.getString("status")) && "BANK_TRANSFER".equals(rs.getString("payment_method"))
                ? transferHold.payBy(sf.getCompanyId(), rs.getTimestamp("created_at").toLocalDateTime()) : null;
    }

    /** Havale ile ödeme bekleyen siparişte, vitrinde seçili kurum banka hesapları; açıklamaya sipariş no yazılması istenir. */
    private List<TransferAccount> transferAccounts(Storefront sf, long orderId, String orderNo) {
        Integer pending = jdbc.queryForObject("SELECT COUNT(*) FROM channel_orders WHERE id = ? AND payment_method = 'BANK_TRANSFER' AND status = 'PAYMENT_PENDING'", Integer.class, orderId);
        if (pending == null || pending == 0 || sf.getTransferAccountIds() == null || sf.getTransferAccountIds().isBlank()) {
            return List.of();
        }
        List<TransferAccount> out = new java.util.ArrayList<>();
        for (String id : sf.getTransferAccountIds().split(",")) {
            jdbc.query("SELECT bank_name, account_name, iban, currency FROM cash_bank_accounts WHERE id = ? AND company_id = ? AND is_deleted = FALSE",
                    rs -> { out.add(new TransferAccount(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), orderNo)); }, Long.valueOf(id), sf.getCompanyId());
        }
        return out;
    }

    private String returnStatus(long id) {
        return jdbc.queryForList("SELECT status FROM store_return_requests WHERE channel_order_id = ? ORDER BY id DESC", String.class, id).stream().findFirst().orElse(null);
    }

    /** Teslim edilmiş, cayma süresi içinde ve aktif talebi olmayan sipariş. */
    private boolean returnable(long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM store_shipments s WHERE s.channel_order_id = ? AND s.status = 'DELIVERED' AND s.delivered_at > now() - make_interval(days => ?) "
                + "AND NOT EXISTS (SELECT 1 FROM store_return_requests r WHERE r.channel_order_id = s.channel_order_id AND r.status IN ('REQUESTED', 'APPROVED', 'REFUNDED'))", Integer.class, id, StoreReturnService.WITHDRAWAL_DAYS);
        return n != null && n > 0;
    }

    private boolean shipped(long channelOrderId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM store_shipments WHERE channel_order_id = ?", Integer.class, channelOrderId) > 0;
    }

    private Tracking tracking(long channelOrderId) {
        return jdbc.query("SELECT carrier, tracking_no, tracking_url, status FROM store_shipments WHERE channel_order_id = ?",
                (rs, i) -> new Tracking(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), channelOrderId).stream().findFirst().orElse(null);
    }

    private static String owner(Storefront sf) {
        return "B2B".equals(sf.getStorefrontType()) ? "customer_id = ?" : "account_id = ?";
    }

    private static Long ownerId(Storefront sf, SessionPrincipal who) {
        Long id = "B2B".equals(sf.getStorefrontType()) ? who.customerId() : who.accountId();
        if (id == null) {
            throw new BusinessRuleViolationException("Hesabınız bir cariye bağlı değil.");
        }
        return id;
    }

    private static Summary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
        String status = "ERROR".equals(rs.getString("status")) ? "RECEIVED" : rs.getString("status");
        return new Summary(rs.getString("channel_order_no"), status, "PAYMENT_PENDING".equals(status) && "ON_ACCOUNT".equals(rs.getString("payment_method")) ? "Onay bekleniyor" : TEXT.get(status), rs.getString("payment_method"), rs.getString("payment_status"), rs.getBigDecimal("net_total"),
                rs.getBigDecimal("vat_total"), rs.getBigDecimal("shipping_fee"), rs.getBigDecimal("grand_total"), rs.getString("currency"), rs.getTimestamp("created_at").toLocalDateTime());
    }

    private static JsonNode parse(String s) {
        try {
            return s == null ? null : JSON.readTree(s);
        } catch (Exception e) {
            return null;
        }
    }
}
