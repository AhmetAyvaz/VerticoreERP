package com.serp.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.order.SalesOrder;
import com.serp.domain.order.SalesOrderItem;
import com.serp.domain.pricing.CommercialAgreement;
import com.serp.domain.pricing.CommercialAgreementRule;
import com.serp.domain.pricing.PricingEnums.AgreementPartyType;
import com.serp.domain.pricing.PricingEnums.AgreementStatus;
import com.serp.domain.pricing.PricingEnums.PricingRuleType;
import com.serp.domain.pricing.PricingEnums.RuleScopeType;
import com.serp.domain.sales.Customer;
import com.serp.repository.CommercialAgreementRepository;
import com.serp.repository.CustomerRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SalesOrderRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.SalesOrderService;
import com.serp.web.dto.OrderDto;
import com.serp.web.dto.OrderItemDto;
import com.serp.web.mapper.OfferOrderMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. Faz S / S1e - Satış Siparişi kanal/teslimat/ödeme/fiyat-kilidi alanları. */
@SpringBootTest
@Transactional
class SalesOrderChannelFieldsTest {

    private static final Long COMPANY = 1L;

    @Autowired SalesOrderService orderService;
    @Autowired SalesOrderRepository orderRepository;
    @Autowired ProductRepository productRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CommercialAgreementRepository agreementRepository;
    @Autowired OfferOrderMapper mapper;

    private long seq = System.nanoTime() % 100000;

    @Test
    void existingFlow_defaultsToErpSalesOrder_andPersistsShipTo() {
        SalesOrder o = order(customer(), warehouse(), product(), "2", "100.00");
        o.setShipToName("Ali Veli");
        o.setShipToAddress("Atatürk Cad. No:1");
        o.setShipToCity("Ankara");
        o.setDeliveryMethod("SHIPMENT");

        SalesOrder saved = orderService.create(COMPANY, 1L, o);
        SalesOrder re = orderRepository.findById(saved.getId()).orElseThrow();

        assertThat(re.getSourceChannel()).isEqualTo("SALES_ORDER");
        assertThat(re.getPaymentStatus()).isEqualTo("NONE");
        assertThat(re.getShippingFee()).isEqualByComparingTo("0");
        assertThat(re.getPriceLockedAt()).isNull();
        assertThat(re.getShipToName()).isEqualTo("Ali Veli");
        assertThat(re.getDeliveryMethod()).isEqualTo("SHIPMENT");
    }

    @Test
    void invalidDeliveryMethod_isRejected() {
        SalesOrder o = order(customer(), warehouse(), product(), "1", "100.00");
        o.setDeliveryMethod("DRONE");
        assertThatThrownBy(() -> orderService.create(COMPANY, 1L, o)).isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("PICKUP");
    }

    @Test
    void priceLock_keepsPaymentTimePrice_whileUnlockedOrderIsRepricedByEngine() {
        Customer c = customer();
        Warehouse w = warehouse();
        Product p = product();
        CommercialAgreement a = agreement(c.getId());
        a.addRule(rule(p.getId(), "250.00"));
        agreementRepository.saveAndFlush(a);

        SalesOrder unlocked = orderService.create(COMPANY, 1L, order(c, w, p, "4", "999.00"));
        assertThat(orderRepository.findById(unlocked.getId()).orElseThrow().getItems().get(0).getUnitPrice())
                .isEqualByComparingTo("250.00");

        SalesOrder locked = order(c, w, p, "4", "999.00");
        locked.setPriceLockedAt(LocalDateTime.now());
        SalesOrder saved = orderService.create(COMPANY, 1L, locked);
        assertThat(orderRepository.findById(saved.getId()).orElseThrow().getItems().get(0).getUnitPrice())
                .isEqualByComparingTo("999.00");
        assertThat(saved.getNetTotal()).isEqualByComparingTo("3996.00");
    }

    @Test
    void restDtoCannotSetSystemManagedFields() {
        OrderDto dto = new OrderDto();
        dto.setCustomerId(1L);
        dto.setWarehouseId(1L);
        dto.setOrderDate(LocalDate.now());
        dto.setSourceChannel("B2C");
        dto.setChannelOrderNo("WEB-1");
        dto.setPaymentStatus("PAID");
        dto.setPaymentMethod("CREDIT_CARD");
        dto.setPaymentReference("ref");
        dto.setShippingFee(new BigDecimal("50"));
        dto.setPriceLockedAt(LocalDateTime.now());
        dto.setShipToCity("İzmir");
        dto.setDeliveryMethod("PICKUP");
        OrderItemDto item = new OrderItemDto();
        item.setProductId(1L);
        item.setQuantity(BigDecimal.ONE);
        item.setUnitPrice(BigDecimal.TEN);
        item.setVatRate(new BigDecimal("20"));
        dto.getItems().add(item);

        SalesOrder o = mapper.toSalesOrder(dto);

        assertThat(o.getSourceChannel()).isEqualTo("SALES_ORDER");
        assertThat(o.getChannelOrderNo()).isNull();
        assertThat(o.getPaymentStatus()).isEqualTo("NONE");
        assertThat(o.getPaymentMethod()).isNull();
        assertThat(o.getPaymentReference()).isNull();
        assertThat(o.getShippingFee()).isEqualByComparingTo("0");
        assertThat(o.getPriceLockedAt()).isNull();
        assertThat(o.getShipToCity()).isEqualTo("İzmir");
        assertThat(o.getDeliveryMethod()).isEqualTo("PICKUP");
        assertThat(mapper.toDto(o).getSourceChannel()).isEqualTo("SALES_ORDER");
    }

    private SalesOrder order(Customer c, Warehouse w, Product p, String qty, String price) {
        SalesOrder o = new SalesOrder();
        o.setCustomerId(c.getId());
        o.setWarehouseId(w.getId());
        o.setOrderDate(LocalDate.now());
        SalesOrderItem it = new SalesOrderItem();
        it.setProductId(p.getId());
        it.setQuantity(new BigDecimal(qty));
        it.setUnitPrice(new BigDecimal(price));
        it.setVatRate(new BigDecimal("20"));
        it.setOrder(o);
        o.getItems().add(it);
        return o;
    }

    private CommercialAgreement agreement(Long customerId) {
        CommercialAgreement a = new CommercialAgreement();
        a.setCompanyId(COMPANY);
        a.setAgreementNo("S1E-AGR-" + (seq++));
        a.setVersion(1);
        a.setPartyType(AgreementPartyType.CUSTOMER);
        a.setPartyId(customerId);
        a.setCurrency("TRY");
        a.setPriority(100);
        a.setStatus(AgreementStatus.ACTIVE);
        a.setValidFrom(LocalDateTime.of(2020, 1, 1, 0, 0));
        a.setValidTo(LocalDateTime.of(2035, 1, 1, 0, 0));
        return a;
    }

    private CommercialAgreementRule rule(Long productId, String value) {
        CommercialAgreementRule r = new CommercialAgreementRule();
        r.setScopeType(RuleScopeType.PRODUCT);
        r.setScopeId(productId);
        r.setRuleType(PricingRuleType.FIXED_PRICE);
        r.setValue(new BigDecimal(value));
        r.setCalculationOrder(1);
        r.setIsActive(true);
        r.setMinimumQuantity(BigDecimal.ZERO);
        return r;
    }

    private Customer customer() {
        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("S1E-C-" + (seq++));
        c.setCompanyName("S1E Müşteri");
        return customerRepository.saveAndFlush(c);
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("S1E-P-" + (seq++));
        p.setProductName("S1E Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("1000.00"));
        p.setPurchasePrice(new BigDecimal("1000.00"));
        p.setSalesVatRate(new BigDecimal("20"));
        p.setCurrentStock(new BigDecimal("1000"));
        p.setQtyReserved(BigDecimal.ZERO);
        p.setQtyOnWay(BigDecimal.ZERO);
        return productRepository.saveAndFlush(p);
    }

    private Warehouse warehouse() {
        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("S1E Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        return warehouseRepository.saveAndFlush(w);
    }
}
