package com.serp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.parameter.NumeratorObjectType;
import com.serp.domain.storefront.ChannelOrder;
import com.serp.repository.ChannelOrderRepository;
import com.serp.repository.StorefrontRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §3 (kavram 15) - Faz S / S2d. Kanal Siparişleri ara kaydı ve durum makinesi.
 *
 * <p>Durum geçişleri YALNIZCA {@link #TRANSITIONS} tablosuna göre yapılır, her geçiş {@code channel_order_events}'e yazılır.
 * Sipariş oluşturma ve işlendi/hata/stok-bekliyor işaretleri sistem tarafından (vitrin hattı, S4-S5) çağrılır; kurum
 * çalışanı yalnız onay/ret/iptal/yeniden dene işlemlerini yapar.
 */
@Service
public class ChannelOrderService {

    public record CreateRequest(Long storefrontId, String sourceChannel, String externalRef, Long customerId, String currency,
            BigDecimal netTotal, BigDecimal vatTotal, BigDecimal shippingFee, BigDecimal grandTotal, String paymentMethod,
            String paymentReference, String payload) {}

    public record EventDto(String fromStatus, String toStatus, String reason, Long actorUserId, LocalDateTime createdAt) {}

    public record OrderDto(Long id, Long storefrontId, String sourceChannel, String channelOrderNo, String externalRef, Long customerId,
            String status, String statusReason, LocalDateTime statusChangedAt, Boolean isTest, String currency, BigDecimal netTotal,
            BigDecimal vatTotal, BigDecimal shippingFee, BigDecimal grandTotal, String paymentMethod, String paymentStatus,
            String paymentReference, Long salesOrderId, String errorMessage, LocalDateTime createdAt, List<EventDto> events) {}

    /** Satış Siparişleri ekranındaki sekmeler: ödeme bekleyenler (havale/çek) ve sorunlular (hata, stok bekliyor). */
    static final Set<String> AWAITING_PAYMENT = Set.of("PAYMENT_PENDING", "PAYMENT_VERIFYING");
    static final Set<String> PROBLEM = Set.of("ERROR", "STOCK_WAITING");

    public record Attention(long awaitingPayment, long problem, String latestProblemNo, String latestProblemReason) {}

    static final Map<String, Set<String>> TRANSITIONS = Map.of(
            "RECEIVED", Set.of("PAYMENT_PENDING", "PAYMENT_VERIFYING", "STOCK_WAITING", "PROCESSED", "ERROR", "CANCELLED"),
            "PAYMENT_PENDING", Set.of("RECEIVED", "CANCELLED"),
            "PAYMENT_VERIFYING", Set.of("RECEIVED", "CANCELLED"),
            "STOCK_WAITING", Set.of("RECEIVED", "PROCESSED", "CANCELLED"),
            "ERROR", Set.of("RECEIVED", "CANCELLED"),
            "PROCESSED", Set.of("CANCELLED"), // yalnız müşteri iptali (cancelByCustomer): ERP siparişi çağıran tarafından iptal edilir
            "CANCELLED", Set.of());

    private static final Set<String> CHANNELS = Set.of("B2B", "B2C");
    private static final Set<String> PAYMENT_METHODS = Set.of("CREDIT_CARD", "BANK_TRANSFER", "ON_ACCOUNT", "CHEQUE_NOTE");
    private static final int MAX_PAYLOAD = 200_000;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ChannelOrderRepository repository;
    private final StorefrontRepository storefronts;
    private final DocumentNumberGenerator numbers;
    private final JdbcTemplate jdbc;

    public ChannelOrderService(ChannelOrderRepository repository, StorefrontRepository storefronts, DocumentNumberGenerator numbers,
            JdbcTemplate jdbc) {
        this.repository = repository;
        this.storefronts = storefronts;
        this.numbers = numbers;
        this.jdbc = jdbc;
    }

    // ───────────────────────────── sistem (vitrin hattı) ─────────────────────────────

    /** Siparişi ara kayda alır. Aynı (kanal, dış kimlik) ile tekrar gelirse mevcut kaydı döndürür (idempotent). */
    @Transactional
    public OrderDto create(Long companyId, CreateRequest r) {
        if (r.sourceChannel() == null || !CHANNELS.contains(r.sourceChannel())) {
            throw new BusinessRuleViolationException("Kanal B2B veya B2C olmalıdır.");
        }
        if (r.externalRef() != null && !r.externalRef().isBlank()) {
            var existing = repository.findByCompanyIdAndSourceChannelAndExternalRef(companyId, r.sourceChannel(), r.externalRef().trim());
            if (existing.isPresent()) {
                return toDto(existing.get(), true);
            }
        }
        boolean test = false;
        if (r.storefrontId() != null) {
            var sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(r.storefrontId(), companyId)
                    .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı: id=" + r.storefrontId()));
            test = "TEST".equals(sf.getStatus());
        }
        if (r.paymentMethod() != null && !PAYMENT_METHODS.contains(r.paymentMethod())) {
            throw new BusinessRuleViolationException("Ödeme yöntemi geçersiz.");
        }
        BigDecimal net = money(r.netTotal(), "Net tutar");
        BigDecimal vat = money(r.vatTotal(), "KDV tutarı");
        BigDecimal shipping = money(r.shippingFee(), "Kargo ücreti");
        BigDecimal grand = money(r.grandTotal(), "Genel toplam");
        if (net.add(vat).add(shipping).compareTo(grand) != 0) {
            throw new BusinessRuleViolationException("Genel toplam, net + KDV + kargo toplamına eşit olmalıdır.");
        }
        String payload = validPayload(r.payload());

        ChannelOrder o = new ChannelOrder();
        o.setCompanyId(companyId);
        o.setStorefrontId(r.storefrontId());
        o.setSourceChannel(r.sourceChannel());
        o.setExternalRef(r.externalRef() == null || r.externalRef().isBlank() ? null : r.externalRef().trim());
        o.setCustomerId(r.customerId());
        o.setIsTest(test);
        o.setCurrency(r.currency() == null || r.currency().isBlank() ? "TRY" : r.currency().trim().toUpperCase(java.util.Locale.ROOT));
        o.setNetTotal(net);
        o.setVatTotal(vat);
        o.setShippingFee(shipping);
        o.setGrandTotal(grand);
        o.setPaymentMethod(r.paymentMethod());
        o.setPaymentReference(r.paymentReference());
        o.setPayload(payload);
        o.setChannelOrderNo(nextNumber(companyId, r.sourceChannel()));
        // havale → ödeme bekliyor; diğerleri ERP'ye işlenmeye hazır (kart ödemesi başarıyla alınmış, cari kurum riskinde)
        if ("BANK_TRANSFER".equals(r.paymentMethod()) || "CHEQUE_NOTE".equals(r.paymentMethod())) {
            o.setStatus("PAYMENT_PENDING");
            o.setPaymentStatus("PENDING");
        } else if ("CREDIT_CARD".equals(r.paymentMethod())) {
            o.setPaymentStatus("PAID");
        }
        ChannelOrder saved = repository.saveAndFlush(o);
        event(saved, null, saved.getStatus(), "Sipariş alındı", null);
        return toDto(saved, true);
    }

    /** Kart ödemesi fraud incelemesine düştüğünde. */
    @Transactional
    public OrderDto markPaymentVerifying(Long companyId, Long id, String reason) {
        ChannelOrder o = load(companyId, id);
        move(o, "PAYMENT_VERIFYING", reason, null);
        o.setPaymentStatus("VERIFYING");
        return toDto(repository.saveAndFlush(o), true);
    }

    /** Ödemesi alınmış sipariş için ERP siparişi (taslak) açıldı ama stok yetmediği için onaylanamadı. */
    /** Açık hesap siparişi risk limitini aştı: sipariş alınır ama kurum onayı (Ödeme Bekleyenler) beklenir. */
    @Transactional
    public OrderDto holdForLimitReview(Long companyId, Long id, String reason) {
        ChannelOrder o = load(companyId, id);
        move(o, "PAYMENT_PENDING", reason, null);
        o.setPaymentStatus("PENDING");
        return toDto(repository.saveAndFlush(o), true);
    }

    @Transactional
    public OrderDto markStockWaiting(Long companyId, Long id, String reason, Long salesOrderId) {
        ChannelOrder o = load(companyId, id);
        move(o, "STOCK_WAITING", reason, null);
        o.setSalesOrderId(salesOrderId);
        return toDto(repository.saveAndFlush(o), true);
    }

    @Transactional
    public OrderDto markProcessed(Long companyId, Long id, Long salesOrderId) {
        if (salesOrderId == null) {
            throw new BusinessRuleViolationException("İşlendi durumu için ERP sipariş numarası zorunludur.");
        }
        ChannelOrder o = load(companyId, id);
        move(o, "PROCESSED", "ERP siparişi oluşturuldu", null);
        o.setSalesOrderId(salesOrderId);
        o.setErrorMessage(null);
        return toDto(repository.saveAndFlush(o), true);
    }

    @Transactional
    public OrderDto markError(Long companyId, Long id, String message) {
        ChannelOrder o = load(companyId, id);
        move(o, "ERROR", message, null);
        o.setErrorMessage(message == null ? null : message.substring(0, Math.min(message.length(), 1000)));
        return toDto(repository.saveAndFlush(o), true);
    }

    // ───────────────────────────── kurum çalışanı işlemleri ─────────────────────────────

    /** Havale ödemesini onaylar (PAYMENT_PENDING) ya da fraud incelemesini serbest bırakır (PAYMENT_VERIFYING) → işlenmeye hazır. */
    @Transactional
    public OrderDto approvePayment(Long companyId, Long id, Long actorUserId) {
        ChannelOrder o = load(companyId, id);
        if (!Set.of("PAYMENT_PENDING", "PAYMENT_VERIFYING").contains(o.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca ödeme bekleyen ya da doğrulanan sipariş onaylanabilir.");
        }
        move(o, "RECEIVED", "Ödeme onaylandı", actorUserId);
        o.setPaymentStatus("PAID");
        return toDto(repository.saveAndFlush(o), true);
    }

    @Transactional
    public OrderDto rejectPayment(Long companyId, Long id, String reason, Long actorUserId) {
        ChannelOrder o = load(companyId, id);
        if (!Set.of("PAYMENT_PENDING", "PAYMENT_VERIFYING").contains(o.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca ödeme bekleyen ya da doğrulanan sipariş reddedilebilir.");
        }
        move(o, "CANCELLED", required(reason, "Ret nedeni"), actorUserId);
        o.setPaymentStatus("FAILED");
        return toDto(repository.saveAndFlush(o), true);
    }

    /** İşlenmemiş siparişi iptal eder (işlenmiş sipariş ERP siparişinden iptal edilir). */
    @Transactional
    public OrderDto cancel(Long companyId, Long id, String reason, Long actorUserId) {
        ChannelOrder o = load(companyId, id);
        if ("PROCESSED".equals(o.getStatus())) {
            throw new BusinessRuleViolationException("Sipariş PROCESSED durumundan CANCELLED durumuna geçirilemez; işlenmiş sipariş ERP satış siparişinden iptal edilir.");
        }
        move(o, "CANCELLED", required(reason, "İptal nedeni"), actorUserId);
        return toDto(repository.saveAndFlush(o), true);
    }

    /** Müşteri iptali (vitrin): işlenmiş sipariş dahil; ERP siparişi ve ödeme iadesi çağıran tarafından (StoreOrderCancellationService) yapılır. */
    @Transactional
    public OrderDto cancelByCustomer(Long companyId, Long id, String reason) {
        ChannelOrder o = load(companyId, id);
        move(o, "CANCELLED", required(reason, "İptal nedeni"), null);
        return toDto(repository.saveAndFlush(o), true);
    }

    /** Hata ya da stok bekleyen siparişi yeniden işlenmeye alır. */
    @Transactional
    public OrderDto retry(Long companyId, Long id, Long actorUserId) {
        ChannelOrder o = load(companyId, id);
        if (!Set.of("ERROR", "STOCK_WAITING").contains(o.getStatus())) {
            throw new BusinessRuleViolationException("Yalnızca hatalı ya da stok bekleyen sipariş yeniden denenebilir.");
        }
        move(o, "RECEIVED", "Yeniden işleme alındı", actorUserId);
        o.setErrorMessage(null);
        return toDto(repository.saveAndFlush(o), true);
    }

    @Transactional(readOnly = true)
    public List<OrderDto> list(Long companyId, String status, Long storefrontId) {
        if (status != null && status.contains(",")) { // virgüllü: birden çok durum
            return repository.findByCompanyIdAndStatusInOrderByIdDesc(companyId, java.util.Arrays.stream(status.split(",")).map(String::trim).toList()).stream()
                    .filter(o -> storefrontId == null || storefrontId.equals(o.getStorefrontId())).map(o -> toDto(o, false)).toList();
        }
        return repository.search(companyId, status == null || status.isBlank() ? null : status, storefrontId).stream()
                .map(o -> toDto(o, false)).toList();
    }

    /** ERP satış siparişinin vitrin kaydı (yoksa boş): sevkiyat/ödeme bilgisi sipariş ekranında gösterilir. */
    @Transactional(readOnly = true)
    public java.util.Optional<OrderDto> bySalesOrder(Long companyId, Long salesOrderId) {
        return repository.findFirstByCompanyIdAndSalesOrderId(companyId, salesOrderId).map(o -> toDto(o, false));
    }

    @Transactional(readOnly = true)
    public Attention attention(Long companyId) {
        var latest = repository.findFirstByCompanyIdAndStatusInOrderByStatusChangedAtDesc(companyId, PROBLEM);
        return new Attention(repository.countByCompanyIdAndStatusIn(companyId, AWAITING_PAYMENT), repository.countByCompanyIdAndStatusIn(companyId, PROBLEM),
                latest.map(ChannelOrder::getChannelOrderNo).orElse(null), latest.map(o -> o.getErrorMessage() != null ? o.getErrorMessage() : o.getStatusReason()).orElse(null));
    }

    @Transactional(readOnly = true)
    public OrderDto get(Long companyId, Long id) {
        return toDto(load(companyId, id), true);
    }

    // ───────────────────────────── iç ─────────────────────────────

    private void move(ChannelOrder o, String to, String reason, Long actor) {
        String from = o.getStatus();
        if (!TRANSITIONS.getOrDefault(from, Set.of()).contains(to)) {
            throw new BusinessRuleViolationException("Sipariş " + from + " durumundan " + to + " durumuna geçirilemez.");
        }
        o.setStatus(to);
        o.setStatusReason(reason == null ? null : reason.substring(0, Math.min(reason.length(), 500)));
        o.setStatusChangedAt(LocalDateTime.now());
        o.setUpdatedAt(LocalDateTime.now());
        event(o, from, to, reason, actor);
    }

    private void event(ChannelOrder o, String from, String to, String reason, Long actor) {
        jdbc.update("INSERT INTO channel_order_events (company_id, channel_order_id, from_status, to_status, reason, actor_user_id) "
                + "VALUES (?, ?, ?, ?, ?, ?)", o.getCompanyId(), o.getId(), from, to,
                reason == null ? null : reason.substring(0, Math.min(reason.length(), 500)), actor);
    }

    private String nextNumber(Long companyId, String channel) {
        NumeratorObjectType type = switch (channel) {
            case "B2B" -> NumeratorObjectType.CHANNEL_ORDER_B2B;
            case "B2C" -> NumeratorObjectType.CHANNEL_ORDER_B2C;
            default -> throw new IllegalStateException("Kanal: " + channel);
        };
        String prefix = switch (channel) {
            case "B2B" -> "B2B";
            case "B2C" -> "WEB";
            default -> throw new IllegalStateException("Kanal: " + channel);
        };
        return numbers.generate(companyId, type, null, prefix, type.name());
    }

    private ChannelOrder load(Long companyId, Long id) {
        return repository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Kanal siparişi bulunamadı: id=" + id));
    }

    private static BigDecimal money(BigDecimal v, String label) {
        if (v == null || v.signum() < 0 || v.scale() > 2 && v.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleViolationException(label + " negatif olamaz ve en fazla 2 ondalık içerebilir.");
        }
        return v.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    private static String required(String v, String label) {
        if (v == null || v.isBlank()) {
            throw new BusinessRuleViolationException(label + " zorunludur.");
        }
        return v.trim();
    }

    private static String validPayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        if (payload.length() > MAX_PAYLOAD) {
            throw new BusinessRuleViolationException("Sipariş içeriği çok büyük.");
        }
        try {
            JSON.readTree(payload);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Sipariş içeriği geçerli bir JSON olmalıdır.");
        }
        return payload;
    }

    private OrderDto toDto(ChannelOrder o, boolean withEvents) {
        List<EventDto> events = withEvents
                ? jdbc.query("SELECT from_status, to_status, reason, actor_user_id, created_at FROM channel_order_events "
                        + "WHERE channel_order_id = ? AND company_id = ? ORDER BY id",
                        (rs, i) -> new EventDto(rs.getString(1), rs.getString(2), rs.getString(3),
                                rs.getObject(4) == null ? null : rs.getLong(4), rs.getTimestamp(5).toLocalDateTime()),
                        o.getId(), o.getCompanyId())
                : List.of();
        return new OrderDto(o.getId(), o.getStorefrontId(), o.getSourceChannel(), o.getChannelOrderNo(), o.getExternalRef(),
                o.getCustomerId(), o.getStatus(), o.getStatusReason(), o.getStatusChangedAt(), o.getIsTest(), o.getCurrency(),
                o.getNetTotal(), o.getVatTotal(), o.getShippingFee(), o.getGrandTotal(), o.getPaymentMethod(), o.getPaymentStatus(),
                o.getPaymentReference(), o.getSalesOrderId(), o.getErrorMessage(), o.getCreatedAt(), events);
    }
}
