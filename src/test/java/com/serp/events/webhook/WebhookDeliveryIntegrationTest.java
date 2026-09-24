package com.serp.events.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.serp.domain.common.Direction;
import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.returns.CreditNote;
import com.serp.domain.returns.CreditNoteItem;
import com.serp.domain.sales.Customer;
import com.serp.domain.user.User;
import com.serp.domain.user.UserRole;
import com.serp.domain.webhook.WebhookSubscription;
import com.serp.events.DomainEventType;
import com.serp.repository.CreditNoteRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.UserRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.repository.WebhookSubscriptionRepository;
import com.serp.service.ReturnService;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * RETURN_APPROVED webhook'unun gercekten HTTP POST olarak teslim edildigini
 * dogrular (bkz. serp-spec.md SS12 ve SS15 ek gorev 14). Gercek bir dis
 * sisteme ihtiyac duymadan, testin kendi acip kapadigi kucuk bir HTTP
 * sunucusu (com.sun.net.httpserver) hedef URL olarak kullanilir.
 */
@SpringBootTest
@Transactional
class WebhookDeliveryIntegrationTest {

    private static final Long COMPANY_ID = 1L;

    @Autowired
    private ReturnService returnService;

    @Autowired
    private WebhookSubscriptionRepository webhookSubscriptionRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CreditNoteRepository creditNoteRepository;

    private HttpServer receiverServer;
    private final List<String> receivedBodies = new CopyOnWriteArrayList<>();

    @AfterEach
    void stopReceiver() {
        if (receiverServer != null) {
            receiverServer.stop(0);
        }
    }

    @Test
    void returnApprovalDeliversWebhookToSubscribedTargetUrl() throws Exception {
        int port = startReceiver();

        WebhookSubscription subscription = new WebhookSubscription();
        subscription.setCompanyId(COMPANY_ID);
        subscription.setEventType(DomainEventType.RETURN_APPROVED);
        subscription.setTargetUrl("http://localhost:" + port + "/hook");
        subscription.setIsActive(true);
        subscription.setCreatedAt(LocalDateTime.now());
        webhookSubscriptionRepository.save(subscription);

        Customer customer = new Customer();
        customer.setCompanyId(COMPANY_ID);
        customer.setCustomerCode("WH-CUST-1");
        customer.setCompanyName("Webhook Test Müşteri");
        Customer savedCustomer = customerRepository.save(customer);

        Product product = new Product();
        product.setCompanyId(COMPANY_ID);
        product.setStockCode("WH-URN-1");
        product.setProductName("Webhook Test Ürün");
        product.setUnit("ADET");
        product.setCurrentStock(new BigDecimal("50"));
        Product savedProduct = productRepository.save(product);

        Warehouse warehouse = new Warehouse();
        warehouse.setCompanyId(COMPANY_ID);
        warehouse.setWarehouseName("Webhook Test Depo");
        warehouse.setWarehouseType(WarehouseType.FIXED);
        Warehouse savedWarehouse = warehouseRepository.save(warehouse);

        User user = new User();
        user.setCompanyId(COMPANY_ID);
        user.setUsername("webhook.test.user");
        user.setFullName("Webhook Test");
        user.setRole(UserRole.ADMIN);
        User savedUser = userRepository.save(user);

        CreditNote creditNote = new CreditNote();
        creditNote.setCompanyId(COMPANY_ID);
        creditNote.setDirection(Direction.SALES);
        creditNote.setCreditNoteNumber("WH-IADE-1");
        creditNote.setPartyType(PartyType.CUSTOMER);
        creditNote.setPartyId(savedCustomer.getId());
        creditNote.setWarehouseId(savedWarehouse.getId());
        creditNote.setCreditNoteDate(LocalDate.now());
        creditNote.setNetTotal(new BigDecimal("100.00"));
        creditNote.setVatTotal(new BigDecimal("20.00"));
        creditNote.setGrandTotal(new BigDecimal("120.00"));

        CreditNoteItem item = new CreditNoteItem();
        item.setProductId(savedProduct.getId());
        item.setQuantity(new BigDecimal("2"));
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setVatRate(new BigDecimal("20"));
        item.setLineTotal(new BigDecimal("120.00"));
        item.setCreditNote(creditNote);
        creditNote.getItems().add(item);

        CreditNote savedNote = creditNoteRepository.save(creditNote);

        returnService.approve(savedNote.getId(), savedUser.getId());

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(receivedBodies).isNotEmpty());
        assertThat(receivedBodies.get(0)).contains("RETURN_APPROVED").contains("WH-IADE-1");
    }

    private int startReceiver() throws Exception {
        receiverServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        receiverServer.createContext("/hook", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            receivedBodies.add(new String(body));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        receiverServer.start();
        return receiverServer.getAddress().getPort();
    }
}
