package com.serp.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.storefront.Storefront;
import com.serp.repository.CustomerRepository;
import com.serp.service.ChannelOrderService.CreateRequest;
import com.serp.service.ChannelOrderService.OrderDto;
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
 * bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1/§5.2 - Faz S / S5b. Sepetten sipariş: tutarlar yalnız sunucudaki güncel sepetten alınır (istemci tutar
 * göndermez), fiyat KİLİTLENİR (kanal siparişi payload'ı + ERP siparişinde {@code priceLockedAt}), kanal siparişi kaydı açılır ve ödeme yöntemine göre:
 * <ul>
 * <li>ON_ACCOUNT → ERP satış siparişi hemen üretilir ve (vitrin ayarı AUTO ise) onaylanıp stok rezerve edilir; MANUAL ise TASLAK kalır.</li>
 * <li>BANK_TRANSFER → kanal siparişi "Ödeme Bekliyor" kalır; ERP siparişi havale onayında üretilir (S5d). Rezerv ödeme onayına kadar yapılmaz.</li>
 * <li>CREDIT_CARD → iyzico akışı (S5c).</li>
 * </ul>
 * Tek işlem: ERP siparişi üretilemezse (risk limiti, depo, stok...) sipariş de, sepet temizliği de geri alınır; müşteri nedenini görür.
 */
@Service
public class StoreCheckoutService {

    public record Address(Long id, String title, String fullName, String phone, String city, String district, String neighborhood, String addressLine, String postalCode) {}

    public record AddressInput(String title, String fullName, String phone, String city, String district, String neighborhood, String addressLine, String postalCode) {}

    public record Invoice(String type, String title, String taxNumber, String taxOffice) {}

    /** Bayinin bildirdiği çek/senet (CHEQUE_NOTE ödemesi). Toplam tutar sipariş toplamına eşit olmalı; ön+arka fotoğraf ({@code imageIds}, önceden yüklenmiş) zorunlu. */
    public record Cheque(String type, String number, String bankName, String branchName, String accountNo, String drawerName, String drawerTaxNo, java.time.LocalDate issueDate,
            String issuePlace, String guarantorName, java.time.LocalDate dueDate, BigDecimal amount, List<Long> imageIds) {}

    public record CheckoutRequest(String idempotencyKey, String deliveryMethod, Long addressId, String paymentMethod, Invoice invoice, List<Cheque> cheques) {
        public CheckoutRequest(String idempotencyKey, String deliveryMethod, Long addressId, String paymentMethod, Invoice invoice) {
            this(idempotencyKey, deliveryMethod, addressId, paymentMethod, invoice, null);
        }
    }

    private static final Set<String> B2C_METHODS = Set.of("BANK_TRANSFER");
    private static final Set<String> B2B_METHODS = Set.of("ON_ACCOUNT", "BANK_TRANSFER", "CHEQUE_NOTE");
    private static final int MAX_ADDRESSES = 20;
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final JdbcTemplate jdbc;
    private final StoreCartService carts;
    private final ChannelOrderService channelOrders;
    private final SalesOrderService salesOrders;
    private final CustomerRepository customers;
    private final StoreSystemActor systemActor;
    private final StoreShippingService shipping;
    private final StoreNotificationService notifications;
    private final StockReservationService reservations;
    private final StoreChequeIntake cheques;
    private final SalesRuleValidationService salesRules;
    private final SystemParameterService params;

    /** ERP siparişi + (varsa) stok yetersizliği gerekçesi; gerekçe doluysa sipariş onaylanmadan taslak kalmıştır. */
    private record Created(Long salesOrderId, String shortage) {}

    public StoreCheckoutService(JdbcTemplate jdbc, StoreCartService carts, ChannelOrderService channelOrders, SalesOrderService salesOrders,
            CustomerRepository customers, StoreSystemActor systemActor, StoreShippingService shipping, StoreNotificationService notifications, StockReservationService reservations,
            StoreChequeIntake cheques, SalesRuleValidationService salesRules, SystemParameterService params) {
        this.salesRules = salesRules;
        this.params = params;
        this.cheques = cheques;
        this.notifications = notifications;
        this.reservations = reservations;
        this.jdbc = jdbc;
        this.carts = carts;
        this.channelOrders = channelOrders;
        this.salesOrders = salesOrders;
        this.customers = customers;
        this.systemActor = systemActor;
        this.shipping = shipping;
    }

    // ───────────────────────────── adres defteri ─────────────────────────────

    @Transactional(readOnly = true)
    public List<Address> addresses(Storefront sf, SessionPrincipal who) {
        return jdbc.query("SELECT * FROM storefront_account_addresses WHERE account_id = ? AND company_id = ? ORDER BY id",
                (rs, i) -> new Address(rs.getLong("id"), rs.getString("title"), rs.getString("full_name"), rs.getString("phone"), rs.getString("city"),
                        rs.getString("district"), rs.getString("neighborhood"), rs.getString("address_line"), rs.getString("postal_code")),
                who.accountId(), sf.getCompanyId());
    }

    @Transactional
    public Address addAddress(Storefront sf, SessionPrincipal who, AddressInput in) {
        // telefon teslimat/kargo için zorunludur (gerekçe: kargo firması alıcıya ulaşmak için ister)
        String title = required(in.title(), "Adres başlığı", 60);
        String name = required(in.fullName(), "Ad soyad", 150);
        String phone = required(in.phone(), "Telefon", 30);
        if (!phone.matches("[0-9+()\\-\\s]{7,30}")) {
            throw new BusinessRuleViolationException("Telefon numarası geçersiz.");
        }
        String city = required(in.city(), "İl", 100);
        String district = required(in.district(), "İlçe", 100);
        String line = required(in.addressLine(), "Açık adres", 500);
        if (addresses(sf, who).size() >= MAX_ADDRESSES) {
            throw new BusinessRuleViolationException("En fazla " + MAX_ADDRESSES + " adres kaydedilebilir.");
        }
        Long id = jdbc.queryForObject("INSERT INTO storefront_account_addresses (company_id, account_id, title, full_name, phone, city, district, neighborhood, address_line, postal_code) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id", Long.class, sf.getCompanyId(), who.accountId(), title, name, phone, city, district,
                optional(in.neighborhood(), 100), line, optional(in.postalCode(), 20));
        return addresses(sf, who).stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public void deleteAddress(Storefront sf, SessionPrincipal who, Long id) {
        jdbc.update("DELETE FROM storefront_account_addresses WHERE id = ? AND account_id = ? AND company_id = ?", id, who.accountId(), sf.getCompanyId());
    }

    // ───────────────────────────── sipariş ─────────────────────────────

    /** Doğrulanmış, kilitlenmiş sipariş bağlamı: sepet (fiyatlar bu andaki), teslimat, fatura. Kart akışında JSON olarak saklanıp ödeme sonrası aynen kullanılır. */
    public record Prepared(boolean b2b, String method, String delivery, Cart cart, Address ship, Long customerId, String lockedAt, Invoice invoice, BigDecimal shippingFee, List<Cheque> cheques) {}

    public record Totals(BigDecimal shippingFee, BigDecimal total) {}

    @Transactional
    public OrderDto place(Storefront sf, SessionPrincipal who, CheckoutRequest r) {
        return systemActor.run(sf.getCompanyId(), () -> placeAsSystem(sf, who, r));
    }

    private OrderDto placeAsSystem(Storefront sf, SessionPrincipal who, CheckoutRequest r) {
        boolean b2b = "B2B".equals(sf.getStorefrontType());
        String externalRef = externalRef(who.accountId(), r.idempotencyKey());
        var existing = jdbc.queryForList("SELECT id FROM channel_orders WHERE company_id = ? AND source_channel = ? AND external_ref = ?", Long.class, sf.getCompanyId(),
                b2b ? "B2B" : "B2C", externalRef);
        if (!existing.isEmpty()) {
            return channelOrders.get(sf.getCompanyId(), existing.get(0));
        }
        Prepared p = prepare(sf, who, r, false);
        OrderDto co = createOrder(sf, who.accountId(), p, externalRef, null);
        if (p.cheques() != null) {
            cheques.attach(sf.getCompanyId(), co.id(), p.cheques());
        }
        carts.clear(sf, who);
        notifications.orderEvent(sf.getCompanyId(), co.id(), "PLACED");
        if ("RECEIVED".equals(co.status()) && "ON_ACCOUNT".equals(p.method())) { // REVIEW seçiliyse (BLOCK hazırlıkta reddedilir) limit aşan sipariş onay bekler
            var risk = salesRules.riskProjection(sf.getCompanyId(), p.customerId(), p.cart().gross().add(p.shippingFee() == null ? BigDecimal.ZERO : p.shippingFee()));
            if (risk != null && risk.exceeded()) {
                return channelOrders.holdForLimitReview(sf.getCompanyId(), co.id(), "Risk limiti aşıldı - onay bekliyor. " + risk.detail());
            }
        }
        if ("RECEIVED".equals(co.status())) { // cari: ERP siparişi şimdi
            return finishErp(sf, co, createErpOrder(sf, co, p));
        }
        return channelOrders.get(sf.getCompanyId(), co.id());
    }

    /** Aynı istek tekrar gelirse (çift tıklama/yeniden deneme) aynı sipariş döner. */
    static String externalRef(Long accountId, String idempotencyKey) {
        return accountId + ":" + required(idempotencyKey, "İşlem anahtarı", 64);
    }

    /** Sepet, teslimat, adres ve ödeme yöntemini doğrular; hiçbir şey yazmaz. {@code allowCard}: kredi kartı yöntemi (iyzico akışı) kabul edilir. */
    public Prepared prepare(Storefront sf, SessionPrincipal who, CheckoutRequest r, boolean allowCard) {
        boolean b2b = "B2B".equals(sf.getStorefrontType());
        String method = r.paymentMethod();
        if (method == null || !((b2b ? B2B_METHODS : B2C_METHODS).contains(method) || allowCard && "CREDIT_CARD".equals(method))) {
            throw new BusinessRuleViolationException("Bu ödeme yöntemi şu an kullanılamıyor.");
        }
        if (b2b && who.customerId() == null) {
            throw new BusinessRuleViolationException("Hesabınız bir cariye bağlı değil.");
        }
        Cart cart = carts.priced(sf, who);
        if (!cart.checkoutAllowed()) {
            throw new BusinessRuleViolationException(cart.lines().isEmpty() ? "Sepetiniz boş." : "Sepetinizdeki sorunları giderin: " + String.join(" ", cart.warnings()));
        }
        String delivery = r.deliveryMethod();
        if (!"SHIPMENT".equals(delivery) && !"PICKUP".equals(delivery)) {
            throw new BusinessRuleViolationException("Teslimat yöntemi seçin.");
        }
        Address ship = null;
        if ("SHIPMENT".equals(delivery)) {
            ship = addresses(sf, who).stream().filter(a -> a.id().equals(r.addressId())).findFirst()
                    .orElseThrow(() -> new BusinessRuleViolationException("Teslimat adresi seçin."));
        }
        BigDecimal fee = shipping.quote(sf, cart, delivery, ship).total();
        var risk = b2b && "ON_ACCOUNT".equals(method) ? salesRules.riskProjection(sf.getCompanyId(), who.customerId(), cart.gross().add(fee)) : null;
        if (risk != null && risk.exceeded() && "BLOCK".equals(params.getString(sf.getCompanyId(), "STORE_ON_ACCOUNT_LIMIT_ACTION", "BLOCK"))) {
            throw new BusinessRuleViolationException("Açık hesap risk limitinizi aşıyor (limit " + risk.limit().toPlainString() + ", tahmini bakiye " + risk.projected().toPlainString()
                    + "). Havale/EFT ya da çek/senet ile ödeyin veya satış temsilcinizle görüşün.");
        }
        return new Prepared(b2b, method, delivery, cart, ship, b2b ? who.customerId() : retailCustomerId(sf), LocalDateTime.now().toString(),
                r.invoice() == null ? null : validInvoice(r.invoice()), fee, "CHEQUE_NOTE".equals(method) ? cheques.validate(sf.getCompanyId(), who.accountId(), who.customerId(), r.cheques(), cart.gross().add(fee)) : null);
    }

    /** Ödeme adımında müşteriye gösterilecek kargo ücreti ve genel toplam (sunucu hesabı). */
    public Totals quote(Storefront sf, SessionPrincipal who, CheckoutRequest r) {
        Prepared p = prepare(sf, who, r, true);
        return new Totals(p.shippingFee(), p.cart().gross().add(p.shippingFee()));
    }

    /** Kanal siparişi kaydını açar (fiyat, teslimat ve kargo ücreti görüntüsü kilitli). Ücret KDV dahildir. */
    @Transactional
    public OrderDto createOrder(Storefront sf, Long accountId, Prepared p, String externalRef, String paymentReference) {
        BigDecimal shipping = p.shippingFee() == null ? BigDecimal.ZERO : p.shippingFee();
        Cart cart = p.cart();
        OrderDto co = channelOrders.create(sf.getCompanyId(), new CreateRequest(sf.getId(), p.b2b() ? "B2B" : "B2C", externalRef, p.customerId(), cart.currency(), cart.net(),
                cart.vat(), shipping, cart.net().add(cart.vat()).add(shipping), p.method(), paymentReference, snapshot(p)));
        jdbc.update("UPDATE channel_orders SET account_id = ?, delivery_method = ?, price_locked_at = ? WHERE id = ?", accountId, p.delivery(), LocalDateTime.parse(p.lockedAt()), co.id());
        return co;
    }

    /** Kart ödemesi alındıktan sonra: kanal siparişi (ödendi) + sepet temizliği; fraud incelemesi sürüyorsa "Ödeme Doğrulanıyor". ERP siparişi ayrı adımda ({@link #processErp}). */
    @Transactional
    public OrderDto recordPaidOrder(Storefront sf, Long accountId, Prepared p, String externalRef, String paymentId, boolean verifying) {
        OrderDto co = createOrder(sf, accountId, p, externalRef, paymentId);
        jdbc.update("DELETE FROM store_cart_items WHERE cart_id IN (SELECT id FROM store_carts WHERE storefront_id = ? AND account_id = ?)", sf.getId(), accountId);
        notifications.orderEvent(sf.getCompanyId(), co.id(), "PLACED");
        return verifying ? channelOrders.markPaymentVerifying(sf.getCompanyId(), co.id(), "iyzico fraud incelemesi sürüyor") : co;
    }

    /** Ödenmiş (RECEIVED) kanal siparişi için ERP siparişini üretir ve kanal siparişini "işlendi" yapar. Başarısızlığı çağıran ayrı işlemde yakalar (para alındı, sipariş kaybolmaz). */
    @Transactional
    public OrderDto processErp(Storefront sf, OrderDto co, Prepared p) {
        return systemActor.run(sf.getCompanyId(), () -> finishErp(sf, co, createErpOrder(sf, co, p)));
    }

    private OrderDto finishErp(Storefront sf, OrderDto co, Created c) {
        return c.shortage() == null ? channelOrders.markProcessed(sf.getCompanyId(), co.id(), c.salesOrderId())
                : channelOrders.markStockWaiting(sf.getCompanyId(), co.id(), c.shortage(), c.salesOrderId());
    }

    /** B2C üyeleri ERP'de "Nihai Tüketici" carisine yazılır (TCKN/VKN üyelikte alınmaz); sipariş sahibi kanal siparişindeki hesap kimliğidir. */
    private Long retailCustomerId(Storefront sf) {
        return customers.findFirstByCompanyIdAndRetailDefaultTrueAndIsDeletedFalse(sf.getCompanyId()).map(c -> c.getId())
                .orElseThrow(() -> new BusinessRuleViolationException("Mağaza siparişi için ERP'de 'Nihai Tüketici' carisi tanımlı değil."));
    }

    /** Kilitli fiyatlarla ERP satış siparişi; sepet satırı fiyatı olduğu gibi yazılır (motor yeniden hesaplamaz), toplamlar sepetle birebir doğrulanır. */
    private Created createErpOrder(Storefront sf, OrderDto co, Prepared p) {
        Cart cart = p.cart();
        Address ship = p.ship();
        String method = p.method();
        if (sf.getWarehouseId() == null) {
            throw new BusinessRuleViolationException("Vitrin için sevk deposu tanımlı değil; sipariş oluşturulamadı.");
        }
        SalesOrder o = new SalesOrder();
        o.setCustomerId(p.customerId());
        o.setWarehouseId(sf.getWarehouseId());
        o.setOrderDate(LocalDate.now());
        o.setCurrency(cart.currency());
        o.setSourceChannel(co.sourceChannel());
        o.setChannelOrderNo(co.channelOrderNo());
        o.setDeliveryMethod(p.delivery());
        o.setShippingFee(p.shippingFee() == null ? BigDecimal.ZERO : p.shippingFee());
        o.setPaymentMethod(method);
        o.setPaymentStatus("CREDIT_CARD".equals(method) || "BANK_TRANSFER".equals(method) || "CHEQUE_NOTE".equals(method) ? "PAID" : "ON_ACCOUNT".equals(method) ? "PENDING" : "NONE"); // havale: sipariş yalnız para geldikten sonra açılır; çek/senet: finans teyidiyle açılır, tahsil ERP çek portföyünden izlenir
        o.setPaymentReference(co.channelOrderNo());
        o.setPriceLockedAt(LocalDateTime.parse(p.lockedAt()));
        o.setPriceLockSnapshot(co.channelOrderNo());
        if ("ON_ACCOUNT".equals(method)) {
            o.setPaymentTermId(sf.getPaymentTermId());
        }
        if (ship != null) {
            o.setShipToName(ship.fullName());
            o.setShipToPhone(ship.phone());
            o.setShipToAddress(ship.addressLine());
            o.setShipToCity(ship.city());
            o.setShipToDistrict(ship.district());
            o.setShipToPostalCode(ship.postalCode());
        }
        for (Line l : cart.lines()) {
            SalesOrderItem it = new SalesOrderItem();
            it.setProductId(l.productId());
            it.setQuantity(l.quantity());
            it.setUnit(unitOf(l.productId()));
            it.setUnitPrice(l.unitNet());
            it.setVatRate(l.vatRate());
            it.setDiscountRate(BigDecimal.ZERO);
            it.setPriceSource("STOREFRONT");
            o.getItems().add(it);
        }
        // stok yetmediği için "stok bekliyor"da kalmış siparişin yeniden denemesinde aynı taslak onaylanır (ikinci sipariş açılmaz)
        SalesOrder saved = co.salesOrderId() != null ? salesOrders.get(sf.getCompanyId(), co.salesOrderId())
                : salesOrders.create(sf.getCompanyId(), systemActor.userId(sf.getCompanyId()), o);
        if (saved.getNetTotal().compareTo(cart.net()) != 0 || saved.getVatTotal().compareTo(cart.vat()) != 0) {
            throw new BusinessRuleViolationException("Sipariş tutarı sepet tutarıyla uyuşmadı; işlem iptal edildi.");
        }
        String shortage = null;
        if ("AUTO".equals(sf.getOrderApproval())) {
            shortage = stockShortage(sf.getCompanyId(), cart);
            if (shortage == null) {
                salesOrders.approveFromAnyState(sf.getCompanyId(), saved.getId());
            }
        }
        return new Created(saved.getId(), shortage);
    }

    /** Stok politikası engelleyiciyse ve sepet kullanılabilir stoğu aşıyorsa kısa gerekçe, aksi halde null. */
    private String stockShortage(Long companyId, Cart cart) {
        List<String> missing = new ArrayList<>();
        for (Line l : cart.lines()) {
            BigDecimal m = reservations.shortage(companyId, l.productId(), l.quantity());
            if (m.signum() > 0) {
                missing.add(l.name() + " (eksik " + m.stripTrailingZeros().toPlainString() + ")");
            }
        }
        return missing.isEmpty() ? null : "Stok yetersiz, ERP siparişi taslak bekliyor: " + String.join(", ", missing);
    }

    private String unitOf(Long productId) {
        return jdbc.queryForObject("SELECT unit FROM products WHERE id = ?", String.class, productId);
    }

    /** Kilit anı görüntüsü: satırlar, adres, teslimat, fatura bilgisi. TCKN burada ASLA bulunmaz (yalnız kart ödemesi adımında istenir, saklanmaz). */
    private String snapshot(Prepared p) {
        Cart cart = p.cart();
        List<Map<String, Object>> lines = new ArrayList<>();
        for (Line l : cart.lines()) {
            lines.add(Map.of("productId", l.productId(), "slug", l.slug(), "name", l.name(), "quantity", l.quantity(), "unitNet", l.unitNet(), "vatRate", l.vatRate(),
                    "lineNet", l.lineNet(), "lineVat", l.lineVat()));
        }
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("lockedAt", p.lockedAt());
        m.put("lines", lines);
        m.put("delivery", p.delivery());
        m.put("shipTo", p.ship());
        m.put("invoice", p.invoice());
        m.put("shippingFee", p.shippingFee());
        m.put("cheques", p.cheques());
        try {
            return JSON.writeValueAsString(m);
        } catch (JsonProcessingException e) {
            throw new BusinessRuleViolationException("Sipariş görüntüsü oluşturulamadı.");
        }
    }

    private Invoice validInvoice(Invoice i) {
        if (!"INDIVIDUAL".equals(i.type()) && !"CORPORATE".equals(i.type())) {
            throw new BusinessRuleViolationException("Fatura türü bireysel ya da kurumsal olmalıdır.");
        }
        if ("CORPORATE".equals(i.type())) {
            required(i.title(), "Fatura unvanı", 200);
            if (i.taxNumber() == null || !i.taxNumber().matches("\\d{10}")) {
                throw new BusinessRuleViolationException("Vergi numarası 10 haneli olmalıdır.");
            }
        }
        return new Invoice(i.type(), optional(i.title(), 200), optional(i.taxNumber(), 10), optional(i.taxOffice(), 100));
    }

    private static String required(String v, String label, int max) {
        if (v == null || v.isBlank()) {
            throw new BusinessRuleViolationException(label + " zorunludur.");
        }
        if (v.trim().length() > max) {
            throw new BusinessRuleViolationException(label + " en fazla " + max + " karakter olabilir.");
        }
        return v.trim();
    }

    private static String optional(String v, int max) {
        return v == null || v.isBlank() ? null : required(v, "Alan", max);
    }
}
