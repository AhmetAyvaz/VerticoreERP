package com.serp.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.order.SalesOffer;
import com.serp.domain.order.SalesOfferItem;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.StorefrontRepository;
import com.serp.service.StoreCartService.Cart;
import com.serp.service.StoreCartService.Line;
import com.serp.service.StorefrontAccountService.SessionPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8c. Bayi teklif akışı (tam pazarlık döngüsü):
 * <ol>
 * <li>Bayi sepetini "Teklif İste" ile gönderir (REQUESTED; sepet boşalır) - yalnız bayi yöneticisi/sipariş veren, yalnız B2B.</li>
 * <li>Kurum çalışanı talepten ERP satış teklifi TASLAĞI üretir (fiyatlar bayiye özel motor fiyatı), normal Teklif ekranında düzenleyip gönderir (SENT) → bayide OFFERED.</li>
 * <li>Bayi teklifi görür ve KABUL (teklif kabul + ERP siparişi), RET ya da KARŞI TEKLİF (mesaj; durum COUNTERED) der; kurum mesajla yanıtlar, teklifi revize edip yeniden gönderir.</li>
 * </ol>
 * Fiyat/teklif ERP'dedir; burada yalnız talep ve mesajlar tutulur. Kabulde fiyat kilidi: sipariş, teklif satırlarının fiyatıyla açılır.
 */
@Service
public class StoreQuoteService {

    public record Message(String author, String body, LocalDateTime createdAt) {}

    public record OfferLine(Long productId, String name, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate, BigDecimal lineTotal) {}

    public record OfferView(String offerNumber, String status, LocalDate validUntil, BigDecimal net, BigDecimal vat, BigDecimal total, String currency, List<OfferLine> lines) {}

    public record Quote(Long id, String status, String note, LocalDateTime createdAt, List<Map<String, Object>> requested, OfferView offer, List<Message> messages) {}

    public record Request(Long id, Long customerId, String status, String note, Long salesOfferId, LocalDateTime createdAt) {}

    private static final Set<String> ROLES = Set.of("ADMIN", "ORDERER");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final StoreCartService carts;
    private final StoreCatalogService catalog;
    private final SalesOfferService offers;
    private final SalesOfferToOrderService offerToOrder;
    private final SalesOrderService salesOrders;
    private final StoreSystemActor systemActor;
    private final StorefrontRepository storefronts;

    public StoreQuoteService(JdbcTemplate jdbc, StoreCartService carts, StoreCatalogService catalog, SalesOfferService offers, SalesOfferToOrderService offerToOrder,
            SalesOrderService salesOrders, StoreSystemActor systemActor, StorefrontRepository storefronts) {
        this.jdbc = jdbc;
        this.carts = carts;
        this.catalog = catalog;
        this.offers = offers;
        this.offerToOrder = offerToOrder;
        this.salesOrders = salesOrders;
        this.systemActor = systemActor;
        this.storefronts = storefronts;
    }

    // ───────────────────────────── bayi ─────────────────────────────

    @Transactional
    public Long request(Storefront sf, SessionPrincipal who, String note) {
        dealer(sf, who);
        Cart cart = carts.priced(sf, who);
        if (cart.lines().isEmpty()) {
            throw new BusinessRuleViolationException("Sepetiniz boş.");
        }
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Line l : cart.lines()) {
            lines.add(Map.of("productId", l.productId(), "name", l.name(), "quantity", l.quantity()));
        }
        Long id = jdbc.queryForObject("INSERT INTO store_quotes (company_id, storefront_id, account_id, customer_id, note, lines_json) VALUES (?, ?, ?, ?, ?, ?) RETURNING id", Long.class,
                sf.getCompanyId(), sf.getId(), who.accountId(), who.customerId(), clip(note), json(lines));
        carts.clear(sf, who);
        return id;
    }

    @Transactional(readOnly = true)
    public List<Quote> list(Storefront sf, SessionPrincipal who) {
        dealerView(sf, who);
        return jdbc.queryForList("SELECT id FROM store_quotes WHERE company_id = ? AND customer_id = ? ORDER BY id DESC LIMIT 100", Long.class, sf.getCompanyId(), who.customerId()).stream()
                .map(id -> load(sf, who, id)).toList();
    }

    @Transactional(readOnly = true)
    public Quote get(Storefront sf, SessionPrincipal who, Long id) {
        dealerView(sf, who);
        return load(sf, who, id);
    }

    @Transactional
    public Quote accept(Storefront sf, SessionPrincipal who, Long id) {
        dealer(sf, who);
        Map<String, Object> q = own(sf, who, id);
        Long offerId = openOffer(q);
        Long companyId = sf.getCompanyId();
        SalesOffer offer = offers.get(companyId, offerId);
        if (offer.getValidUntilDate() != null && offer.getValidUntilDate().isBefore(LocalDate.now())) {
            throw new BusinessRuleViolationException("Teklifin geçerlilik süresi dolmuş; yeni teklif isteyin ya da karşı teklif yazın.");
        }
        Long orderId = systemActor.run(companyId, () -> {
            Long userId = systemActor.userId(companyId);
            offers.transition(companyId, offerId, com.serp.domain.order.OfferStatus.ACCEPTED);
            var order = offerToOrder.convert(companyId, userId, offerId, sf.getWarehouseId());
            if ("AUTO".equals(sf.getOrderApproval())) {
                salesOrders.approveFromAnyState(companyId, order.getId());
            }
            return order.getId();
        });
        jdbc.update("UPDATE store_quotes SET status = 'ACCEPTED', sales_order_id = ?, updated_at = now() WHERE id = ?", orderId, id);
        return load(sf, who, id);
    }

    @Transactional
    public Quote reject(Storefront sf, SessionPrincipal who, Long id) {
        dealer(sf, who);
        Long offerId = openOffer(own(sf, who, id));
        systemActor.run(sf.getCompanyId(), () -> offers.transition(sf.getCompanyId(), offerId, com.serp.domain.order.OfferStatus.REJECTED));
        jdbc.update("UPDATE store_quotes SET status = 'REJECTED', updated_at = now() WHERE id = ?", id);
        return load(sf, who, id);
    }

    @Transactional
    public Quote counter(Storefront sf, SessionPrincipal who, Long id, String message) {
        dealer(sf, who);
        Map<String, Object> q = own(sf, who, id);
        if (!Set.of("REQUESTED", "OFFERED", "COUNTERED").contains((String) q.get("status"))) {
            throw new BusinessRuleViolationException("Bu teklif talebi sonuçlanmış; yeni talep açın.");
        }
        if (message == null || message.isBlank()) {
            throw new BusinessRuleViolationException("Karşı teklif mesajı zorunludur.");
        }
        jdbc.update("INSERT INTO store_quote_messages (quote_id, author, body) VALUES (?, 'DEALER', ?)", id, clip(message));
        jdbc.update("UPDATE store_quotes SET status = 'COUNTERED', updated_at = now() WHERE id = ?", id);
        return load(sf, who, id);
    }

    // ───────────────────────────── kurum çalışanı ─────────────────────────────

    @Transactional(readOnly = true)
    public List<Request> requests(Long companyId, String status) {
        return jdbc.query("SELECT id, customer_id, status, note, sales_offer_id, created_at FROM store_quotes WHERE company_id = ? AND (?::text IS NULL OR status = ?) ORDER BY id DESC LIMIT 200",
                (rs, i) -> new Request(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getObject(5) == null ? null : rs.getLong(5), rs.getTimestamp(6).toLocalDateTime()), companyId, status, status);
    }

    /** Talepten ERP satış teklifi TASLAĞI üretir (bayiye özel motor fiyatı); çalışan Teklif ekranında düzenleyip gönderir. */
    @Transactional
    public Long createOffer(Long companyId, Long quoteId, Long userId) {
        Map<String, Object> q = jdbc.queryForMap("SELECT * FROM store_quotes WHERE id = ? AND company_id = ?", quoteId, companyId);
        if (q.get("sales_offer_id") != null) {
            throw new BusinessRuleViolationException("Bu talep için teklif zaten oluşturulmuş.");
        }
        Storefront sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(((Number) q.get("storefront_id")).longValue(), companyId)
                .orElseThrow(() -> new BusinessRuleViolationException("Vitrin bulunamadı."));
        SalesOffer o = new SalesOffer();
        o.setCustomerId(((Number) q.get("customer_id")).longValue());
        o.setOfferDate(LocalDate.now());
        o.setValidUntilDate(LocalDate.now().plusDays(7));
        o.setNotes("Vitrin teklif talebi #" + quoteId + (q.get("note") == null ? "" : ": " + q.get("note")));
        try {
            for (var l : JSON.readTree((String) q.get("lines_json"))) {
                SalesOfferItem it = new SalesOfferItem();
                it.setProductId(l.get("productId").asLong());
                it.setQuantity(l.get("quantity").decimalValue());
                it.setUnit(jdbc.queryForObject("SELECT unit FROM products WHERE id = ?", String.class, it.getProductId()));
                it.setUnitPrice(BigDecimal.ZERO); // motor bayiye özel fiyatı çözer
                it.setVatRate(jdbc.queryForObject("SELECT sales_vat_rate FROM products WHERE id = ?", BigDecimal.class, it.getProductId()));
                o.getItems().add(it);
            }
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Talep satırları okunamadı.");
        }
        SalesOffer saved = offers.create(companyId, userId, o);
        jdbc.update("UPDATE store_quotes SET sales_offer_id = ?, updated_at = now() WHERE id = ?", saved.getId(), quoteId);
        return saved.getId();
    }

    @Transactional
    public void reply(Long companyId, Long quoteId, String message) {
        if (message == null || message.isBlank()) {
            throw new BusinessRuleViolationException("Mesaj zorunludur.");
        }
        jdbc.queryForMap("SELECT id FROM store_quotes WHERE id = ? AND company_id = ?", quoteId, companyId);
        jdbc.update("INSERT INTO store_quote_messages (quote_id, author, body) VALUES (?, 'STAFF', ?)", quoteId, clip(message));
    }

    // ───────────────────────────── iç ─────────────────────────────

    private Quote load(Storefront sf, SessionPrincipal who, Long id) {
        Map<String, Object> q = own(sf, who, id);
        String status = (String) q.get("status");
        OfferView offer = null;
        if (q.get("sales_offer_id") != null) {
            SalesOffer so = offers.get(sf.getCompanyId(), ((Number) q.get("sales_offer_id")).longValue());
            // bayi yalnız GÖNDERİLMİŞ (ya da sonuçlanmış) teklifi görür; taslak kurum içidir
            if (so.getStatus() != com.serp.domain.order.OfferStatus.DRAFT) {
                List<OfferLine> lines = new ArrayList<>();
                for (SalesOfferItem it : so.getItems()) {
                    lines.add(new OfferLine(it.getProductId(), jdbc.queryForObject("SELECT product_name FROM products WHERE id = ?", String.class, it.getProductId()), it.getQuantity(), it.getUnitPrice(), it.getVatRate(), it.getLineTotal()));
                }
                offer = new OfferView(so.getOfferNumber(), so.getStatus().name(), so.getValidUntilDate(), so.getNetTotal(), so.getVatTotal(), so.getGrandTotal(), so.getCurrency(), lines);
                if (so.getStatus() == com.serp.domain.order.OfferStatus.SENT && ("REQUESTED".equals(status) || "COUNTERED".equals(status))) {
                    status = "OFFERED"; // kurum teklifi (yeniden) gönderdi
                }
            }
        }
        List<Message> messages = jdbc.query("SELECT author, body, created_at FROM store_quote_messages WHERE quote_id = ? ORDER BY id", (rs, i) -> new Message(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toLocalDateTime()), id);
        List<Map<String, Object>> requested;
        try {
            requested = JSON.readValue((String) q.get("lines_json"), new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            requested = List.of();
        }
        return new Quote(id, status, (String) q.get("note"), ((java.sql.Timestamp) q.get("created_at")).toLocalDateTime(), requested, offer, messages);
    }

    /** Teklif GÖNDERİLMİŞ (SENT) ve bayi cevap verebilir durumda mı. */
    private Long openOffer(Map<String, Object> q) {
        if (q.get("sales_offer_id") == null) {
            throw new BusinessRuleViolationException("Kurum henüz teklif hazırlamadı.");
        }
        Long offerId = ((Number) q.get("sales_offer_id")).longValue();
        var st = offers.get(((Number) q.get("company_id")).longValue(), offerId).getStatus();
        if (st != com.serp.domain.order.OfferStatus.SENT) {
            throw new BusinessRuleViolationException("Teklif şu an yanıtlanamaz (durum: " + st + ").");
        }
        return offerId;
    }

    private Map<String, Object> own(Storefront sf, SessionPrincipal who, Long id) {
        return jdbc.queryForList("SELECT * FROM store_quotes WHERE id = ? AND company_id = ? AND customer_id = ?", id, sf.getCompanyId(), who.customerId()).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Teklif bulunamadı."));
    }

    private void dealerView(Storefront sf, SessionPrincipal who) {
        if (!"B2B".equals(sf.getStorefrontType()) || who.customerId() == null) {
            throw new BusinessRuleViolationException("Teklif yalnızca bayi portalında kullanılabilir.");
        }
    }

    private void dealer(Storefront sf, SessionPrincipal who) {
        dealerView(sf, who);
        if (!ROLES.contains(who.dealerRole())) {
            throw new BusinessRuleViolationException("Teklif işlemleri için yetkiniz yok.");
        }
    }

    private static String clip(String s) {
        return s == null || s.isBlank() ? null : s.trim().substring(0, Math.min(s.trim().length(), 1000));
    }

    private static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new BusinessRuleViolationException("Talep kaydedilemedi.");
        }
    }
}
