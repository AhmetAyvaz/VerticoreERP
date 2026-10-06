package com.serp.service;

import com.serp.web.CheckNoteController;
import com.serp.web.dto.CheckNoteDto;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS Faz T / T6 - Finans tarafı çek/senet teyidi. Bayi vitrinde çek/senet + fotoğraf bildirir (SUBMITTED, sipariş "Ödeme Bekliyor"); finansçı fotoğrafla
 * karşılaştırıp tutar HARİÇ alanları düzeltir ve siparişi onaylar (APPROVED → ERP siparişi düşer, ödemesi alınmış sayılır). Evrak fiziksel gelince ERP çek/senet portföyüne
 * alınması T6b'dedir.
 */
@Service
public class StoreChequeService {

    public record Image(Long id, String side, String contentType) {}

    public record Submission(Long id, Long channelOrderId, String orderNo, String customerName, String type, String number, String bankName, String branchName, String accountNo,
            String drawerName, String drawerTaxNo, LocalDate issueDate, String issuePlace, String guarantorName, LocalDate dueDate, BigDecimal amount, String status, String note,
            Long checkNoteId, LocalDateTime createdAt, List<Image> images) {}

    /** Finansçının düzeltebildiği alanlar (tutar bilerek yok). */
    public record Edit(String number, String bankName, String branchName, String accountNo, String drawerName, String drawerTaxNo, LocalDate issueDate, String issuePlace,
            String guarantorName, LocalDate dueDate) {}

    private static final String SELECT = "SELECT s.id, s.channel_order_id, o.channel_order_no, c.company_name, s.instrument_type, s.instrument_number, s.bank_name, s.branch_name, s.account_no, "
            + "s.drawer_name, s.drawer_tax_no, s.issue_date, s.issue_place, s.guarantor_name, s.due_date, s.amount, s.status, s.note, s.check_note_id, s.created_at "
            + "FROM store_cheque_submissions s JOIN channel_orders o ON o.id = s.channel_order_id LEFT JOIN customers c ON c.id = o.customer_id ";

    private final JdbcTemplate jdbc;
    private final ChannelOrderService channelOrders;
    private final StoreOrderProcessor processor;
    private final StoreNotificationService notifications;
    private final CheckNoteController checkNotes;
    private final SystemParameterService params;
    private final StoreOrderCancellationService cancellations;

    private static final Logger log = LoggerFactory.getLogger(StoreChequeService.class);

    /** Finans üst çubuk bildirimi: teyit bekleyen ve teslim süresi geçmiş evrak sayıları. */
    public record Attention(long awaitingReview, long overdue, String oldestOverdueOrderNo) {}

    public StoreChequeService(JdbcTemplate jdbc, ChannelOrderService channelOrders, StoreOrderProcessor processor, StoreNotificationService notifications, CheckNoteController checkNotes,
            SystemParameterService params, StoreOrderCancellationService cancellations) {
        this.params = params;
        this.cancellations = cancellations;
        this.checkNotes = checkNotes;
        this.jdbc = jdbc;
        this.channelOrders = channelOrders;
        this.processor = processor;
        this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public List<Submission> list(Long companyId, String status) {
        return jdbc.query(SELECT + "WHERE s.company_id = ? AND s.status = ? ORDER BY s.channel_order_id DESC, s.id", (rs, i) -> map(rs), companyId, status);
    }

    @Transactional(readOnly = true)
    public List<Submission> byOrder(Long companyId, Long channelOrderId) {
        return jdbc.query(SELECT + "WHERE s.company_id = ? AND s.channel_order_id = ? ORDER BY s.id", (rs, i) -> map(rs), companyId, channelOrderId);
    }

    int deliveryDays(Long companyId) {
        return Math.max(1, params.getInteger(companyId, "STORE_CHEQUE_DELIVERY_DAYS", 7));
    }

    /** Onaylanmış ama fiziksel teslimi {@code STORE_CHEQUE_DELIVERY_DAYS} günü aşmış evrakı olan siparişler (sipariş no, şirket, kanal sipariş kimliği). */
    private List<Map<String, Object>> overdueOrders(Long companyId) {
        int days = deliveryDays(companyId);
        return jdbc.queryForList("SELECT DISTINCT s.channel_order_id AS id, o.channel_order_no AS no, MIN(s.reviewed_at) AS since FROM store_cheque_submissions s JOIN channel_orders o ON o.id = s.channel_order_id "
                + "WHERE s.company_id = ? AND s.status = 'APPROVED' AND s.reviewed_at < now() - make_interval(days => ?) GROUP BY s.channel_order_id, o.channel_order_no ORDER BY since", companyId, days);
    }

    @Transactional(readOnly = true)
    public Attention attention(Long companyId) {
        Integer waiting = jdbc.queryForObject("SELECT COUNT(DISTINCT channel_order_id) FROM store_cheque_submissions WHERE company_id = ? AND status = 'SUBMITTED'", Integer.class, companyId);
        List<Map<String, Object>> overdue = overdueOrders(companyId);
        return new Attention(waiting == null ? 0 : waiting, overdue.size(), overdue.isEmpty() ? null : (String) overdue.get(0).get("no"));
    }

    /** Teslim süresi dolan siparişlerde parametreye göre: CANCEL ise sipariş iptal edilir (bayiye bildirilir); WARN ise yalnız {@link #attention} uyarısı kalır. */
    @Scheduled(initialDelay = 240_000, fixedDelay = 3_600_000)
    public void enforceDeliveryDeadline() {
        try {
            for (Long companyId : jdbc.queryForList("SELECT DISTINCT company_id FROM store_cheque_submissions WHERE status = 'APPROVED'", Long.class)) {
                if (!"CANCEL".equals(params.getString(companyId, "STORE_CHEQUE_OVERDUE_ACTION", "WARN"))) {
                    continue;
                }
                for (Map<String, Object> o : overdueOrders(companyId)) {
                    try {
                        cancellations.cancelByStore(companyId, ((Number) o.get("id")).longValue(), "Çek/senet evrakları " + deliveryDays(companyId) + " gün içinde teslim edilmedi");
                    } catch (RuntimeException e) {
                        log.warn("Çek teslim süresi dolan sipariş {} iptal edilemedi: {}", o.get("no"), e.getMessage());
                    }
                }
            }
        } catch (RuntimeException e) {
            log.warn("Çek/senet teslim süresi kontrolü başarısız: {}", e.getClass().getSimpleName());
        }
    }

    /**
     * Çek karşılıksız çıktı (bkz. PROGRESS Faz T / T6c): borç ERP'nin ters kaydıyla cariye geri döner. Vitrin siparişi henüz sevk edilmediyse sipariş iptal edilir;
     * sevk edilmişse sipariş olduğu gibi kalır (bayi yeni sipariş vermeye devam eder, tahsilat cari borçtan izlenir).
     */
    @EventListener
    public void onCheckBounced(CheckBouncedEvent e) {
        for (Long orderId : jdbc.queryForList("SELECT channel_order_id FROM store_cheque_submissions WHERE check_note_id = ? AND company_id = ?", Long.class, e.checkNoteId(), e.companyId())) {
            Integer shipped = jdbc.queryForObject("SELECT COUNT(*) FROM store_shipments WHERE channel_order_id = ?", Integer.class, orderId);
            if (shipped != null && shipped > 0) {
                continue;
            }
            cancellations.cancelByStore(e.companyId(), orderId, "Çek/senet karşılıksız çıktı");
        }
    }

    /** Vitrin siparişi çek/senet ödemeli mi (genel "Ödemeyi onayla" yolu bu siparişte kullanılamaz). */
    public boolean isChequeOrder(Long companyId, Long channelOrderId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM channel_orders WHERE id = ? AND company_id = ? AND payment_method = 'CHEQUE_NOTE'", Integer.class, channelOrderId, companyId);
        return n != null && n > 0;
    }

    /** Teyit bekleyen çek/senetteki alanları düzeltir (tutar değiştirilemez; sipariş toplamıyla eşleşme bozulmasın). */
    @Transactional
    public Submission update(Long companyId, Long id, Edit e) {
        if (e.number() == null || e.number().isBlank() || e.dueDate() == null || e.drawerName() == null || e.drawerName().isBlank()) {
            throw new BusinessRuleViolationException("Çek/senet no, keşideci/borçlu ve vade tarihi zorunludur.");
        }
        Map<String, Object> row = jdbc.queryForMap("SELECT instrument_type, status FROM store_cheque_submissions WHERE id = ? AND company_id = ?", id, companyId);
        if (!"SUBMITTED".equals(row.get("status"))) {
            throw new BusinessRuleViolationException("Yalnızca teyit bekleyen çek/senet düzeltilebilir.");
        }
        if ("CEK".equals(row.get("instrument_type")) && (e.bankName() == null || e.bankName().isBlank())) {
            throw new BusinessRuleViolationException("Çek için banka zorunludur.");
        }
        jdbc.update("UPDATE store_cheque_submissions SET instrument_number = ?, bank_name = ?, branch_name = ?, account_no = ?, drawer_name = ?, drawer_tax_no = ?, issue_date = ?, issue_place = ?, "
                + "guarantor_name = ?, due_date = ? WHERE id = ?", clip(e.number(), 50), clip(e.bankName(), 100), clip(e.branchName(), 100), clip(e.accountNo(), 40), clip(e.drawerName(), 200),
                clip(e.drawerTaxNo(), 20), e.issueDate(), clip(e.issuePlace(), 100), clip(e.guarantorName(), 200), e.dueDate(), id);
        return jdbc.query(SELECT + "WHERE s.id = ? AND s.company_id = ?", (rs, i) -> map(rs), id, companyId).get(0);
    }

    /** Siparişin tüm çek/senetlerini onaylar ("sisteme işle"): ödeme alınmış sayılır, ERP siparişi üretilir, bayiye bildirim gider. */
    @Transactional
    public ChannelOrderService.OrderDto approveOrder(Long companyId, Long channelOrderId, Long userId) {
        List<Submission> all = byOrder(companyId, channelOrderId);
        if (all.isEmpty() || all.stream().anyMatch(s -> !"SUBMITTED".equals(s.status()))) {
            throw new BusinessRuleViolationException("Sipariş için teyit bekleyen çek/senet bulunamadı.");
        }
        BigDecimal total = jdbc.queryForObject("SELECT grand_total FROM channel_orders WHERE id = ? AND company_id = ?", BigDecimal.class, channelOrderId, companyId);
        if (all.stream().map(Submission::amount).reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(total) != 0) {
            throw new BusinessRuleViolationException("Çek/senet tutarları toplamı sipariş tutarına eşit değil.");
        }
        jdbc.update("UPDATE store_cheque_submissions SET status = 'APPROVED', reviewed_by = ?, reviewed_at = now() WHERE channel_order_id = ? AND company_id = ?", userId, channelOrderId, companyId);
        channelOrders.approvePayment(companyId, channelOrderId, userId);
        var done = processor.process(companyId, channelOrderId);
        notifications.orderEvent(companyId, channelOrderId, "CHEQUE_APPROVED");
        return done;
    }

    /**
     * Evrak fiziksel olarak teslim alındı: ERP çek/senet portföyüne ALINAN olarak girer (cari alacağı kapanır, yevmiye atılır) ve vitrin siparişinin sevki açılır.
     * Aynı evrak ikinci kez işlenmez (idempotent anahtar + durum).
     */
    @Transactional
    public Submission receive(Long companyId, Long id, Long userId) {
        Map<String, Object> s = jdbc.queryForMap("SELECT s.*, o.customer_id, o.currency FROM store_cheque_submissions s JOIN channel_orders o ON o.id = s.channel_order_id WHERE s.id = ? AND s.company_id = ?", id, companyId);
        if (!"APPROVED".equals(s.get("status"))) {
            throw new BusinessRuleViolationException("Yalnızca onaylanmış (teslim bekleyen) evrak teslim alınabilir.");
        }
        CheckNoteDto dto = new CheckNoteDto();
        dto.setInstrumentType((String) s.get("instrument_type"));
        dto.setDirection("ALINAN");
        dto.setPartyType("CUSTOMER");
        dto.setPartyId(((Number) s.get("customer_id")).longValue());
        dto.setInstrumentNumber((String) s.get("instrument_number"));
        dto.setBankName((String) s.get("bank_name"));
        dto.setBranchName((String) s.get("branch_name"));
        dto.setAccountNo((String) s.get("account_no"));
        dto.setDrawerName((String) s.get("drawer_name"));
        dto.setDrawerTaxNo((String) s.get("drawer_tax_no"));
        dto.setIssueDate(s.get("issue_date") == null ? null : ((java.sql.Date) s.get("issue_date")).toLocalDate());
        dto.setIssuePlace((String) s.get("issue_place"));
        dto.setGuarantorName((String) s.get("guarantor_name"));
        dto.setDueDate(((java.sql.Date) s.get("due_date")).toLocalDate());
        dto.setAmount((BigDecimal) s.get("amount"));
        dto.setCurrency((String) s.get("currency"));
        CheckNoteDto created = checkNotes.create(dto, "WEB-CHEQ-" + id);
        jdbc.update("UPDATE store_cheque_submissions SET status = 'RECEIVED', received_by = ?, received_at = now(), check_note_id = ? WHERE id = ?", userId, created.getId(), id);
        return jdbc.query(SELECT + "WHERE s.id = ? AND s.company_id = ?", (rs, i) -> map(rs), id, companyId).get(0);
    }

    /** Siparişin çek/senetlerini reddeder ve ödemeyi reddeder (gerekçe bayiye iptal bildirimiyle gider). */
    @Transactional
    public ChannelOrderService.OrderDto rejectOrder(Long companyId, Long channelOrderId, String reason, Long userId) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleViolationException("Ret nedeni zorunludur.");
        }
        int n = jdbc.update("UPDATE store_cheque_submissions SET status = 'REJECTED', note = ?, reviewed_by = ?, reviewed_at = now() WHERE channel_order_id = ? AND company_id = ? AND status = 'SUBMITTED'",
                clip(reason, 300), userId, channelOrderId, companyId);
        if (n == 0) {
            throw new BusinessRuleViolationException("Sipariş için teyit bekleyen çek/senet bulunamadı.");
        }
        var o = channelOrders.rejectPayment(companyId, channelOrderId, reason, userId);
        notifications.orderEvent(companyId, channelOrderId, "CANCELLED");
        return o;
    }

    /** Sipariş reddedilir/iptal edilirse teslim alınmamış tüm çek/senet bildirimleri kapanır. */
    public void closeOpen(Long companyId, Long channelOrderId, String status, String note) {
        jdbc.update("UPDATE store_cheque_submissions SET status = ?, note = COALESCE(note, ?) WHERE channel_order_id = ? AND company_id = ? AND status IN ('SUBMITTED', 'APPROVED')",
                status, clip(note, 300), channelOrderId, companyId);
    }

    /** Fotoğraf: içerik türü + bayt (yalnız kendi şirketinin çek/senedi). */
    @Transactional(readOnly = true)
    public Map.Entry<String, byte[]> image(Long companyId, Long imageId) {
        return jdbc.query("SELECT content_type, data FROM store_cheque_images WHERE id = ? AND company_id = ? AND submission_id IS NOT NULL", (rs, i) -> Map.entry(rs.getString(1), rs.getBytes(2)),
                imageId, companyId).stream().findFirst().orElseThrow(() -> new BusinessRuleViolationException("Fotoğraf bulunamadı."));
    }

    private Submission map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Long id = rs.getLong(1);
        List<Image> images = jdbc.query("SELECT id, side, content_type FROM store_cheque_images WHERE submission_id = ? ORDER BY side, id", (r, i) -> new Image(r.getLong(1), r.getString(2), r.getString(3)), id);
        return new Submission(id, rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11),
                rs.getDate(12) == null ? null : rs.getDate(12).toLocalDate(), rs.getString(13), rs.getString(14), rs.getDate(15).toLocalDate(), rs.getBigDecimal(16), rs.getString(17), rs.getString(18),
                (Long) rs.getObject(19), rs.getTimestamp(20).toLocalDateTime(), images);
    }

    private static String clip(String v, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        return t.substring(0, Math.min(t.length(), max));
    }
}
