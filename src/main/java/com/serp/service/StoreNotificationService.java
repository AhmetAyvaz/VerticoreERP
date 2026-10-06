package com.serp.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.HtmlUtils;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1/§6.3 - Faz S / S7c. Sipariş durumu bildirimleri (işlemsel ileti: sipariş alındı, kargoya verildi, teslim, iptal, iade kararı) müşterinin
 * hesap e-postasına ve DOĞRULANMIŞ telefonuna gider; ticari ileti DEĞİLDİR (İYS izni gerekmez, rıza defterine bakılmaz). Gönderim işlem BAŞARIYLA kaydedildikten sonra yapılır
 * (geri alınan işlem için ileti çıkmaz). Gönderim hatası siparişi bozmaz; loga yalnız sipariş no yazılır (e-posta/telefon/ad yazılmaz).
 */
@Service
public class StoreNotificationService {

    private static final Logger log = LoggerFactory.getLogger(StoreNotificationService.class);

    private final JdbcTemplate jdbc;
    private final EmailService email;
    private final SmsGateway sms;

    public StoreNotificationService(JdbcTemplate jdbc, EmailService email, SmsGateway sms) {
        this.jdbc = jdbc;
        this.email = email;
        this.sms = sms;
    }

    /** Olayı işlem kaydedildikten sonra bildirir (aktif işlem yoksa hemen). */
    public void orderEvent(Long companyId, Long channelOrderId, String event) {
        Runnable send = () -> sendNow(companyId, channelOrderId, event);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    public void sendNow(Long companyId, Long channelOrderId, String event) {
        String orderNo = null;
        try {
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT o.channel_order_no, o.status, o.payment_method, o.grand_total, o.currency, a.email, a.phone, a.phone_verified_at, a.status AS account_status, "
                    + "f.name AS store, s.carrier, s.tracking_no FROM channel_orders o JOIN storefront_accounts a ON a.id = o.account_id JOIN storefronts f ON f.id = o.storefront_id "
                    + "LEFT JOIN store_shipments s ON s.channel_order_id = o.id WHERE o.id = ? AND o.company_id = ?", channelOrderId, companyId);
            if (rows.isEmpty() || !"ACTIVE".equals(rows.get(0).get("account_status"))) {
                return; // hesap yok/silinmiş (anonimleştirilmiş)
            }
            Map<String, Object> r = rows.get(0);
            orderNo = (String) r.get("channel_order_no");
            String text = text(event, orderNo, (BigDecimal) r.get("grand_total"), (String) r.get("currency"), "PAYMENT_PENDING".equals(r.get("status")) && "ON_ACCOUNT".equals(r.get("payment_method")) ? "LIMIT_REVIEW" : (String) r.get("status"), (String) r.get("carrier"), (String) r.get("tracking_no"));
            if (text == null) {
                return;
            }
            String store = (String) r.get("store");
            String to = (String) r.get("email");
            if (to != null && !to.isBlank()) {
                email.send(companyId, to, store + " - Sipariş " + orderNo, "<p>" + HtmlUtils.htmlEscape(text) + "</p><p>" + HtmlUtils.htmlEscape(store) + "</p>");
            }
            String phone = digits((String) r.get("phone"));
            if (phone != null && r.get("phone_verified_at") != null) {
                sms.send(companyId, phone, store + ": " + text);
            }
        } catch (RuntimeException e) {
            log.warn("Sipariş bildirimi gönderilemedi (sipariş {}, olay {}): {}", orderNo, event, e.getClass().getSimpleName());
        }
    }

    public static String text(String event, String orderNo, BigDecimal total, String currency, String status, String carrier, String trackingNo) {
        String amount = total == null ? "" : " Tutar: " + total.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + " " + currency + ".";
        return switch (event) {
            case "PLACED" -> "LIMIT_REVIEW".equals(status) ? "Siparişiniz alındı (" + orderNo + ")." + amount + " Risk limitiniz nedeniyle satış ekibimizin onayı bekleniyor."
                    : "PAYMENT_PENDING".equals(status) ? "Siparişiniz alındı (" + orderNo + ")." + amount + " Havale/EFT ödemeniz onaylandığında işleme alınacaktır."
                    : "Siparişiniz alındı (" + orderNo + ")." + amount;
            case "SHIPPED" -> "Siparişiniz (" + orderNo + ") kargoya verildi" + (carrier == null ? "." : ": " + carrier + (trackingNo == null ? "" : ", takip no " + trackingNo) + ".");
            case "DELIVERED" -> "Siparişiniz (" + orderNo + ") teslim edildi.";
            case "CANCELLED" -> "Siparişiniz (" + orderNo + ") iptal edildi.";
            case "TRANSFER_EXPIRED" -> "Havale/EFT ödemeniz süresi içinde alınamadığı için siparişiniz (" + orderNo + ") iptal edildi.";
            case "CHEQUE_APPROVED" -> "Çek/senet bildiriminiz onaylandı; siparişiniz (" + orderNo + ") oluşturuldu. Evrakları kurumumuza ulaştırın; sevkiyat evrak tesliminden sonra yapılır." + amount;
            case "PAYMENT_RECEIVED" -> "Havale/EFT ödemeniz alındı; siparişiniz (" + orderNo + ") oluşturuldu ve işleme alındı." + amount;
            case "RETURN_APPROVED" -> "İade talebiniz onaylandı (" + orderNo + "). Ürünü bize ulaştırın; teslim alınınca geri ödemeniz yapılacaktır.";
            case "RETURN_REJECTED" -> "İade talebiniz (" + orderNo + ") kabul edilmedi.";
            case "RETURN_REFUNDED" -> "İade tutarı geri ödendi (" + orderNo + ").";
            default -> null;
        };
    }

    /** SMS için ülke kodlu rakam dizisi (05xx → 905xx); geçersizse null. */
    public static String digits(String phone) {
        if (phone == null) {
            return null;
        }
        String d = phone.replaceAll("\\D", "");
        if (d.startsWith("0")) {
            d = "90" + d.substring(1);
        } else if (d.length() == 10) {
            d = "90" + d;
        }
        return d.length() >= 11 && d.length() <= 15 ? d : null;
    }
}
