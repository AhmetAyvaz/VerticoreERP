package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.service.ChannelOrderService.CreateRequest;
import com.serp.service.ChannelOrderService.OrderDto;
import com.serp.web.dto.StorefrontDto;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S2d - Kanal Siparişleri ara kaydı: oluşturma kuralları, durum makinesi, geçmiş, şirket izolasyonu. */
@SpringBootTest
@Transactional
class ChannelOrderServiceTest {

    private static final Long COMPANY = 1L;
    private static final Long OTHER = 666L;
    private static final Long USER = 42L;

    @Autowired ChannelOrderService service;
    @Autowired CompanyEntitlementService entitlements;
    @Autowired StorefrontService storefronts;

    private long seq = System.nanoTime() % 100000;

    @org.junit.jupiter.api.BeforeEach
    void allowStorefrontTypes() {
        entitlements.setAllowedStorefrontTypes(COMPANY, true, true);
    }

    @Test
    void create_setsInitialStatusByPaymentMethod_numbersPerChannel_andLogsFirstEvent() {
        OrderDto transfer = service.create(COMPANY, req("B2C", "BANK_TRANSFER"));
        assertThat(transfer.status()).isEqualTo("PAYMENT_PENDING");
        assertThat(transfer.paymentStatus()).isEqualTo("PENDING");
        assertThat(transfer.channelOrderNo()).startsWith("WEB-");
        assertThat(transfer.events()).hasSize(1);
        assertThat(transfer.events().get(0).fromStatus()).isNull();
        assertThat(transfer.events().get(0).toStatus()).isEqualTo("PAYMENT_PENDING");

        OrderDto card = service.create(COMPANY, req("B2C", "CREDIT_CARD"));
        assertThat(card.status()).isEqualTo("RECEIVED");
        assertThat(card.paymentStatus()).isEqualTo("PAID");
        assertThat(card.channelOrderNo()).isNotEqualTo(transfer.channelOrderNo());

        OrderDto onAccount = service.create(COMPANY, req("B2B", "ON_ACCOUNT"));
        assertThat(onAccount.status()).isEqualTo("RECEIVED");
        assertThat(onAccount.paymentStatus()).isEqualTo("NONE");
        assertThat(onAccount.channelOrderNo()).startsWith("B2B-");
        assertThatThrownBy(() -> service.create(COMPANY, req("MARKETPLACE", null))).hasMessageContaining("B2B veya B2C");

        assertThat(service.list(COMPANY, "PAYMENT_PENDING", null)).extracting(OrderDto::id).contains(transfer.id());
        assertThat(service.list(COMPANY, "PAYMENT_PENDING", null)).allSatisfy(o -> assertThat(o.status()).isEqualTo("PAYMENT_PENDING"));
    }

    @Test
    void attention_countsAwaitingAndProblemOrders_listAcceptsSeveralStatuses_andSalesOrderLookup() {
        var before = service.attention(COMPANY);
        OrderDto transfer = service.create(COMPANY, req("B2C", "BANK_TRANSFER"));
        OrderDto failing = service.create(COMPANY, req("B2B", "ON_ACCOUNT"));
        service.markError(COMPANY, failing.id(), "Cari bloke");

        var now = service.attention(COMPANY);
        assertThat(now.awaitingPayment()).isEqualTo(before.awaitingPayment() + 1);
        assertThat(now.problem()).isEqualTo(before.problem() + 1);
        assertThat(now.latestProblemNo()).isEqualTo(failing.channelOrderNo());
        assertThat(now.latestProblemReason()).isEqualTo("Cari bloke");
        assertThat(service.list(COMPANY, "PAYMENT_PENDING,ERROR", null)).extracting(OrderDto::id).contains(transfer.id(), failing.id());
        assertThat(service.list(COMPANY, "PAYMENT_PENDING,ERROR", null)).allSatisfy(o -> assertThat(o.status()).isIn("PAYMENT_PENDING", "ERROR"));
        assertThat(service.bySalesOrder(COMPANY, 999_999_999L)).isEmpty();
        OrderDto linked = service.create(COMPANY, req("B2B", "ON_ACCOUNT"));
        service.markProcessed(COMPANY, linked.id(), 777_001L);
        assertThat(service.bySalesOrder(COMPANY, 777_001L)).get().extracting(OrderDto::id).isEqualTo(linked.id());
    }

    @Test
    void create_validatesInput_isIdempotentOnExternalRef_andFlagsTestStorefronts() {
        assertThatThrownBy(() -> service.create(COMPANY, req("FAX", "ON_ACCOUNT"))).hasMessageContaining("Kanal");
        assertThatThrownBy(() -> service.create(COMPANY, req("B2C", "BITCOIN"))).hasMessageContaining("Ödeme yöntemi");
        assertThatThrownBy(() -> service.create(COMPANY, req("B2B", "COD"))).hasMessageContaining("Ödeme yöntemi"); // kapıda ödeme kaldırıldı
        CreateRequest badTotal = new CreateRequest(null, "B2C", null, null, "TRY", bd("100"), bd("20"), bd("10"), bd("999"), "ON_ACCOUNT", null, null);
        assertThatThrownBy(() -> service.create(COMPANY, badTotal)).hasMessageContaining("eşit");
        CreateRequest negative = new CreateRequest(null, "B2C", null, null, "TRY", bd("-1"), bd("0"), bd("0"), bd("-1"), "ON_ACCOUNT", null, null);
        assertThatThrownBy(() -> service.create(COMPANY, negative)).hasMessageContaining("negatif");
        CreateRequest badJson = new CreateRequest(null, "B2C", null, null, "TRY", bd("1"), bd("0"), bd("0"), bd("1"), "ON_ACCOUNT", null, "{not json");
        assertThatThrownBy(() -> service.create(COMPANY, badJson)).hasMessageContaining("JSON");
        CreateRequest foreignStorefront = new CreateRequest(999_999_999L, "B2C", null, null, "TRY", bd("1"), bd("0"), bd("0"), bd("1"), "ON_ACCOUNT", null, null);
        assertThatThrownBy(() -> service.create(COMPANY, foreignStorefront)).hasMessageContaining("Vitrin bulunamadı");

        String ref = "WEB-REF-" + seq;
        OrderDto first = service.create(COMPANY, new CreateRequest(null, "B2C", ref, null, "try", bd("100"), bd("20"), bd("10"), bd("130"), "ON_ACCOUNT",
                null, "{\"lines\":[{\"productId\":1,\"qty\":2}]}"));
        OrderDto again = service.create(COMPANY, new CreateRequest(null, "B2C", ref, null, "TRY", bd("100"), bd("20"), bd("10"), bd("130"), "ON_ACCOUNT", null, null));
        assertThat(again.id()).isEqualTo(first.id());
        assertThat(first.currency()).isEqualTo("TRY");
        assertThat(first.grandTotal()).isEqualByComparingTo("130.00");
        assertThat(service.create(COMPANY, new CreateRequest(null, "B2B", ref, null, "TRY", bd("1"), bd("0"), bd("0"), bd("1"), "ON_ACCOUNT", null, null)).id())
                .isNotEqualTo(first.id()); // aynı dış kimlik farklı kanalda ayrı sipariştir

        StorefrontDto sf = new StorefrontDto();
        sf.setCode("S2D-" + (seq++));
        sf.setName("Test Modu Vitrini");
        sf.setStorefrontType("B2C");
        sf.setStatus("TEST");
        StorefrontDto created = storefronts.create(COMPANY, sf);
        CreateRequest inTest = new CreateRequest(created.getId(), "B2C", null, null, "TRY", bd("1"), bd("0"), bd("0"), bd("1"), "ON_ACCOUNT", null, null);
        assertThat(service.create(COMPANY, inTest).isTest()).isTrue();
        assertThat(first.isTest()).isFalse();
    }

    @Test
    void operatorActions_followTheStateMachine_andAreLoggedWithActor() {
        OrderDto order = service.create(COMPANY, req("B2C", "BANK_TRANSFER"));

        OrderDto approved = service.approvePayment(COMPANY, order.id(), USER);
        assertThat(approved.status()).isEqualTo("RECEIVED");
        assertThat(approved.paymentStatus()).isEqualTo("PAID");
        assertThat(approved.events()).extracting(e -> e.toStatus()).containsExactly("PAYMENT_PENDING", "RECEIVED");
        assertThat(approved.events().get(1).actorUserId()).isEqualTo(USER);
        assertThatThrownBy(() -> service.approvePayment(COMPANY, order.id(), USER)).hasMessageContaining("onaylanabilir");

        OrderDto toReject = service.create(COMPANY, req("B2C", "BANK_TRANSFER"));
        assertThatThrownBy(() -> service.rejectPayment(COMPANY, toReject.id(), " ", USER)).hasMessageContaining("zorunludur");
        OrderDto rejected = service.rejectPayment(COMPANY, toReject.id(), "Havale gelmedi", USER);
        assertThat(rejected.status()).isEqualTo("CANCELLED");
        assertThat(rejected.paymentStatus()).isEqualTo("FAILED");
        assertThat(rejected.statusReason()).isEqualTo("Havale gelmedi");
        assertThatThrownBy(() -> service.approvePayment(COMPANY, toReject.id(), USER)).isInstanceOf(BusinessRuleViolationException.class);
        assertThatThrownBy(() -> service.cancel(COMPANY, toReject.id(), "tekrar", USER)).hasMessageContaining("geçirilemez");
    }

    @Test
    void systemFlow_verifyStockWaitingErrorRetryProcessed_andTerminalStatesStayTerminal() {
        OrderDto o = service.create(COMPANY, req("B2C", "CREDIT_CARD"));

        service.markPaymentVerifying(COMPANY, o.id(), "Fraud incelemesi");
        assertThat(service.get(COMPANY, o.id()).paymentStatus()).isEqualTo("VERIFYING");
        assertThat(service.approvePayment(COMPANY, o.id(), USER).status()).isEqualTo("RECEIVED");

        service.markStockWaiting(COMPANY, o.id(), "Stok yetersiz", null);
        assertThat(service.retry(COMPANY, o.id(), USER).status()).isEqualTo("RECEIVED");

        OrderDto failed = service.markError(COMPANY, o.id(), "ERP sipariş doğrulaması başarısız");
        assertThat(failed.status()).isEqualTo("ERROR");
        assertThat(failed.errorMessage()).contains("doğrulaması");
        OrderDto retried = service.retry(COMPANY, o.id(), USER);
        assertThat(retried.status()).isEqualTo("RECEIVED");
        assertThat(retried.errorMessage()).isNull();
        assertThatThrownBy(() -> service.retry(COMPANY, o.id(), USER)).hasMessageContaining("yeniden denenebilir");

        assertThatThrownBy(() -> service.markProcessed(COMPANY, o.id(), null)).hasMessageContaining("zorunlu");
        OrderDto done = service.markProcessed(COMPANY, o.id(), 777L);
        assertThat(done.status()).isEqualTo("PROCESSED");
        assertThat(done.salesOrderId()).isEqualTo(777L);
        assertThatThrownBy(() -> service.cancel(COMPANY, o.id(), "iptal", USER)).hasMessageContaining("geçirilemez");
        assertThatThrownBy(() -> service.markError(COMPANY, o.id(), "x")).hasMessageContaining("geçirilemez");
        assertThat(done.events()).extracting(e -> e.toStatus()).startsWith("RECEIVED", "PAYMENT_VERIFYING", "RECEIVED", "STOCK_WAITING");
    }

    @Test
    void otherCompany_cannotSeeOrActOnOrders() {
        OrderDto mine = service.create(COMPANY, req("B2C", "BANK_TRANSFER"));
        assertThatThrownBy(() -> service.get(OTHER, mine.id())).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.approvePayment(OTHER, mine.id(), USER)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.cancel(OTHER, mine.id(), "x", USER)).hasMessageContaining("bulunamadı");
        assertThatThrownBy(() -> service.retry(OTHER, mine.id(), USER)).hasMessageContaining("bulunamadı");
        assertThat(service.list(OTHER, null, null)).extracting(OrderDto::id).doesNotContain(mine.id());
        assertThat(service.get(COMPANY, mine.id()).status()).isEqualTo("PAYMENT_PENDING");
    }

    private CreateRequest req(String channel, String paymentMethod) {
        return new CreateRequest(null, channel, null, null, "TRY", bd("100"), bd("20"), bd("10"), bd("130"), paymentMethod, null, null);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }
}
