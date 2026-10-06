package com.serp.service;

import com.serp.service.BankStatementParser.Line;
import com.serp.web.PaymentController;
import com.serp.web.dto.PaymentDto;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * bkz. PROGRESS Faz T / T4b - havale eşleştirme. Banka ekstresindeki hesaba giren satır, açıklamasında sipariş numarası geçen ve TUTARI sipariş toplamına eşit
 * tek bir ödeme-bekleyen havale siparişiyle otomatik eşleşir. Eşleşince: banka hesabına tahsilat kaydı (cari alacak), ödemenin onayı, ERP siparişinin üretimi ve
 * müşteriye bildirim tek adımda yapılır. Tutar farkı olan ya da numarası bulunamayan satır "eşleşmeyen"de kalır; muhasebe öneriden elle eşleştirir ya da yok sayar.
 */
@Service
public class StoreTransferMatchService {

    public record ImportResult(int total, int imported, int duplicates, int matched, int unmatched) {}

    public record StatementLine(Long id, Long accountId, String accountName, LocalDate txDate, BigDecimal amount, String description, String senderName, String reference,
            String status, Long channelOrderId, String channelOrderNo, String matchMethod, String note, LocalDateTime createdAt) {}

    public record Suggestion(Long channelOrderId, String orderNo, BigDecimal total, String customerName, int nameScore, LocalDateTime createdAt) {}

    private record Pending(Long id, String orderNo, BigDecimal total, String currency, Long customerId, String name, LocalDateTime createdAt) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final PaymentController payments;
    private final ChannelOrderService channelOrders;
    private final StoreOrderProcessor processor;
    private final StoreNotificationService notifications;

    public StoreTransferMatchService(JdbcTemplate jdbc, PlatformTransactionManager txManager, PaymentController payments, ChannelOrderService channelOrders,
            StoreOrderProcessor processor, StoreNotificationService notifications) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.payments = payments;
        this.channelOrders = channelOrders;
        this.processor = processor;
        this.notifications = notifications;
    }

    // ───────────────────────────── yükleme ─────────────────────────────

    /** Ekstreyi okur, yeni satırları kaydeder (aynı satır ikinci kez eklenmez) ve otomatik eşleştirmeyi dener. */
    public ImportResult importStatement(Long companyId, Long accountId, Long userId, String filename, byte[] data) {
        String currency = accountCurrency(companyId, accountId);
        List<Line> parsed = BankStatementParser.parse(filename, data);
        String batch = UUID.randomUUID().toString().substring(0, 8);
        Map<String, Integer> seen = new HashMap<>();
        List<Long> newIds = new ArrayList<>();
        int dup = 0;
        for (Line l : parsed) {
            String key = l.date() + "|" + l.amount().toPlainString() + "|" + norm(l.description()) + "|" + norm(l.reference());
            int occurrence = seen.merge(key, 1, Integer::sum); // aynı dosyada birebir aynı iki satır ayrı hareket sayılır
            List<Long> ids = jdbc.queryForList("INSERT INTO bank_statement_lines (company_id, cash_bank_account_id, import_batch, tx_date, amount, description, sender_name, bank_reference, line_hash, created_by) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (company_id, cash_bank_account_id, line_hash) DO NOTHING RETURNING id", Long.class, companyId, accountId, batch, l.date(), l.amount(),
                    l.description(), l.sender(), l.reference(), sha256(key + "#" + occurrence), userId);
            if (ids.isEmpty()) {
                dup++;
            } else {
                newIds.add(ids.get(0));
            }
        }
        int matched = 0;
        List<Pending> pending = pending(companyId);
        for (Long id : newIds) {
            if (autoMatch(companyId, id, currency, pending, userId)) {
                matched++;
                pending = pending(companyId); // eşleşen sipariş listeden düşsün
            }
        }
        return new ImportResult(parsed.size(), newIds.size(), dup, matched, newIds.size() - matched);
    }

    private boolean autoMatch(Long companyId, Long lineId, String accountCurrency, List<Pending> pending, Long userId) {
        Map<String, Object> line = jdbc.queryForMap("SELECT amount, description, cash_bank_account_id FROM bank_statement_lines WHERE id = ? AND company_id = ?", lineId, companyId);
        BigDecimal amount = (BigDecimal) line.get("amount");
        String desc = norm((String) line.get("description"));
        List<Pending> named = pending.stream().filter(p -> mentions(desc, norm(p.orderNo()))).toList();
        if (named.isEmpty()) {
            return false;
        }
        List<Pending> exact = named.stream().filter(p -> p.total().compareTo(amount) == 0 && p.currency().equalsIgnoreCase(accountCurrency)).toList();
        if (exact.size() != 1) {
            setNote(lineId, named.size() > 1 ? "Açıklamada birden çok sipariş numarası var; elle eşleştirin."
                    : "Sipariş no bulundu (" + named.get(0).orderNo() + ") ama tutar/para birimi uyuşmuyor: sipariş " + named.get(0).total().toPlainString() + " " + named.get(0).currency() + ".");
            return false;
        }
        try {
            match(companyId, lineId, exact.get(0).id(), userId, "AUTO");
            return true;
        } catch (RuntimeException e) {
            setNote(lineId, "Otomatik eşleştirme yapılamadı: " + e.getMessage());
            return false;
        }
    }

    // ───────────────────────────── listeleme ─────────────────────────────

    public List<StatementLine> lines(Long companyId, String status) {
        return jdbc.query("SELECT l.id, l.cash_bank_account_id, a.account_name, l.tx_date, l.amount, l.description, l.sender_name, l.bank_reference, l.status, l.channel_order_id, o.channel_order_no, "
                + "l.match_method, l.note, l.created_at FROM bank_statement_lines l JOIN cash_bank_accounts a ON a.id = l.cash_bank_account_id LEFT JOIN channel_orders o ON o.id = l.channel_order_id "
                + "WHERE l.company_id = ? AND l.status = ? ORDER BY l.tx_date DESC, l.id DESC LIMIT 500",
                (rs, i) -> new StatementLine(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getBigDecimal(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                        (Long) rs.getObject(10), rs.getString(11), rs.getString(12), rs.getString(13), rs.getTimestamp(14).toLocalDateTime()), companyId, status);
    }

    /** Eşleşmeyen satır için aynı tutarlı bekleyen siparişler; gönderen adı benzerliğine göre sıralı. */
    public List<Suggestion> suggestions(Long companyId, Long lineId) {
        Map<String, Object> line = lineRow(companyId, lineId);
        BigDecimal amount = (BigDecimal) line.get("amount");
        String currency = accountCurrency(companyId, ((Number) line.get("cash_bank_account_id")).longValue());
        String sender = (String) line.get("sender_name");
        return pending(companyId).stream().filter(p -> p.total().compareTo(amount) == 0 && p.currency().equalsIgnoreCase(currency))
                .map(p -> new Suggestion(p.id(), p.orderNo(), p.total(), p.name(), similarity(sender, p.name()), p.createdAt()))
                .sorted(Comparator.comparingInt(Suggestion::nameScore).reversed().thenComparing(Suggestion::createdAt)).limit(10).toList();
    }

    // ───────────────────────────── eşleştirme ─────────────────────────────

    /** Satırı siparişle eşleştirir: tahsilat + ödeme onayı + ERP siparişi + bildirim (tek işlem). Tutar ve para birimi birebir aynı olmalıdır. */
    public void match(Long companyId, Long lineId, Long channelOrderId, Long userId, String method) {
        tx.executeWithoutResult(status -> {
            Map<String, Object> line = lineRow(companyId, lineId);
            if (!"UNMATCHED".equals(line.get("status"))) {
                throw new BusinessRuleViolationException("Bu satır zaten işlenmiş.");
            }
            Pending order = pending(companyId).stream().filter(p -> p.id().equals(channelOrderId)).findFirst()
                    .orElseThrow(() -> new BusinessRuleViolationException("Sipariş ödeme bekleyen havale siparişi değil (iptal/ödenmiş olabilir)."));
            Long accountId = ((Number) line.get("cash_bank_account_id")).longValue();
            BigDecimal amount = (BigDecimal) line.get("amount");
            if (order.total().compareTo(amount) != 0) {
                throw new BusinessRuleViolationException("Havale tutarı (" + amount.toPlainString() + ") sipariş tutarıyla (" + order.total().toPlainString() + ") aynı değil; fark için tahsilatı elle girin.");
            }
            if (!order.currency().equalsIgnoreCase(accountCurrency(companyId, accountId))) {
                throw new BusinessRuleViolationException("Banka hesabının para birimi sipariş para biriminden farklı.");
            }
            PaymentDto p = new PaymentDto();
            p.setPaymentType("TAHSILAT");
            p.setPaymentMethod("HAVALE_EFT");
            p.setPartyType("CUSTOMER");
            p.setPartyId(order.customerId());
            p.setCashBankAccountId(accountId);
            p.setAmount(amount);
            p.setPaymentDate(((java.sql.Date) line.get("tx_date")).toLocalDate());
            p.setReferenceNo(order.orderNo());
            PaymentDto paid = payments.create(p, "TRANSFER-LINE-" + lineId);
            channelOrders.approvePayment(companyId, channelOrderId, userId);
            processor.process(companyId, channelOrderId);
            jdbc.update("UPDATE bank_statement_lines SET status = 'MATCHED', channel_order_id = ?, payment_id = ?, match_method = ?, matched_at = now(), matched_by = ?, note = NULL WHERE id = ?",
                    channelOrderId, paid.getId(), method, userId, lineId);
            notifications.orderEvent(companyId, channelOrderId, "PAYMENT_RECEIVED");
        });
    }

    public void ignore(Long companyId, Long lineId, String note, Long userId) {
        if (note == null || note.isBlank()) {
            throw new BusinessRuleViolationException("Yok sayma nedeni zorunludur.");
        }
        int n = jdbc.update("UPDATE bank_statement_lines SET status = 'IGNORED', note = ?, matched_by = ?, matched_at = now() WHERE id = ? AND company_id = ? AND status = 'UNMATCHED'",
                note.trim().substring(0, Math.min(note.trim().length(), 300)), userId, lineId, companyId);
        if (n == 0) {
            throw new BusinessRuleViolationException("Satır bulunamadı ya da zaten işlenmiş.");
        }
    }

    // ───────────────────────────── iç ─────────────────────────────

    private List<Pending> pending(Long companyId) {
        return jdbc.query("SELECT o.id, o.channel_order_no, o.grand_total, o.currency, o.customer_id, COALESCE(a.full_name, c.company_name) AS name, o.created_at FROM channel_orders o "
                + "LEFT JOIN storefront_accounts a ON a.id = o.account_id LEFT JOIN customers c ON c.id = o.customer_id "
                + "WHERE o.company_id = ? AND o.status = 'PAYMENT_PENDING' AND o.payment_method = 'BANK_TRANSFER'",
                (rs, i) -> new Pending(rs.getLong(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), (Long) rs.getObject(5), rs.getString(6), rs.getTimestamp(7).toLocalDateTime()), companyId);
    }

    private Map<String, Object> lineRow(Long companyId, Long lineId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM bank_statement_lines WHERE id = ? AND company_id = ?", lineId, companyId);
        if (rows.isEmpty()) {
            throw new BusinessRuleViolationException("Ekstre satırı bulunamadı.");
        }
        return rows.get(0);
    }

    private String accountCurrency(Long companyId, Long accountId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT currency, account_type FROM cash_bank_accounts WHERE id = ? AND company_id = ? AND is_deleted = FALSE", accountId, companyId);
        if (rows.isEmpty() || !"BANKA".equals(rows.get(0).get("account_type"))) {
            throw new BusinessRuleViolationException("Banka hesabı seçin.");
        }
        Object c = rows.get(0).get("currency");
        return c == null ? "TRY" : c.toString();
    }

    private void setNote(Long lineId, String note) {
        jdbc.update("UPDATE bank_statement_lines SET note = ? WHERE id = ?", note.substring(0, Math.min(note.length(), 300)), lineId);
    }

    /** Büyük harf, yalnız harf/rakam: "web-2026 000123" → "WEB2026000123". */
    static String norm(String s) {
        return s == null ? "" : s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /** Açıklama sipariş numarasını içeriyor mu (numaranın devamında rakam olmamalı: 000012 ≠ 000123). */
    static boolean mentions(String normDescription, String normOrderNo) {
        if (normOrderNo.isEmpty()) {
            return false;
        }
        for (int i = normDescription.indexOf(normOrderNo); i >= 0; i = normDescription.indexOf(normOrderNo, i + 1)) {
            int end = i + normOrderNo.length();
            if (end >= normDescription.length() || !Character.isDigit(normDescription.charAt(end))) {
                return true;
            }
        }
        return false;
    }

    /** 0-100: gönderen adı ile müşteri adındaki ortak sözcük oranı. */
    static int similarity(String a, String b) {
        Set<String> x = words(a);
        Set<String> y = words(b);
        if (x.isEmpty() || y.isEmpty()) {
            return 0;
        }
        long common = x.stream().filter(y::contains).count();
        return (int) Math.round(100.0 * common / Math.max(x.size(), y.size()));
    }

    private static Set<String> words(String s) {
        if (s == null) {
            return Set.of();
        }
        String f = java.text.Normalizer.normalize(s.replace('ı', 'i').replace('İ', 'i'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return java.util.Arrays.stream(f.split("[^a-z0-9]+")).filter(w -> w.length() > 1).collect(java.util.stream.Collectors.toSet());
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
