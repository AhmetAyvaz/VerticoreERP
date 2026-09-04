package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.Warehouse;
import com.serp.domain.inventory.WarehouseType;
import com.serp.domain.pos.PosShift;
import com.serp.domain.pos.PosTerminal;
import com.serp.domain.sales.Customer;
import com.serp.repository.CustomerRepository;
import com.serp.repository.PosShiftRepository;
import com.serp.repository.PosTerminalRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.SystemParameterRepository;
import com.serp.repository.WarehouseRepository;
import com.serp.web.dto.PosReceiptCreateRequestDto;
import com.serp.web.dto.PosReceiptItemRequestDto;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** bkz. PROGRESS madde 136 MODÜL 1 - çoklu kasa: kasa verilen POS satışı o kasada açık vardiya ister. */
@SpringBootTest
@Transactional
class Madde136PosShiftRegisterTest {

    private static final Long COMPANY = 1L;

    @Autowired PosReceiptService posReceiptService;
    @Autowired PosShiftRepository posShiftRepository;
    @Autowired PosTerminalRepository posTerminalRepository;
    @Autowired ProductRepository productRepository;
    @Autowired WarehouseRepository warehouseRepository;
    @Autowired CustomerRepository customerRepository;
    @Autowired SystemParameterRepository systemParameterRepository;

    private long seq = System.nanoTime() % 100000;

    @Test
    void posSale_withRegister_requiresOpenShift_andBindsShiftId() {
        systemParameterRepository.findByCompanyIdAndParamKey(COMPANY, "POS_ENABLED").ifPresent(sp -> {
            sp.setParamValue("true");
            systemParameterRepository.saveAndFlush(sp);
        });
        PosTerminal reg = new PosTerminal();
        reg.setCompanyId(COMPANY);
        reg.setStoreId(1L);
        reg.setTerminalCode("M136-" + (seq++));
        reg.setTerminalName("Test Kasa");
        reg.setCreatedAt(LocalDateTime.now());
        reg = posTerminalRepository.save(reg);

        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("M136SR-" + (seq++));
        p.setProductName("Kasa Ürün");
        p.setUnit("ADET");
        p.setSalesPrice(new BigDecimal("50"));
        p.setSalesVatRate(BigDecimal.ZERO);
        p.setCurrentStock(new BigDecimal("100"));
        p = productRepository.save(p);

        Warehouse w = new Warehouse();
        w.setCompanyId(COMPANY);
        w.setWarehouseName("M136SR Depo " + (seq++));
        w.setWarehouseType(WarehouseType.FIXED);
        w = warehouseRepository.save(w);

        Customer c = new Customer();
        c.setCompanyId(COMPANY);
        c.setCustomerCode("M136SR-" + (seq++));
        c.setCompanyName("Kasa Müşteri");
        c = customerRepository.save(c);

        final Long regId = reg.getId();
        final Long whId = w.getId();
        final Long custId = c.getId();
        final Long prodId = p.getId();

        // açık vardiya yokken → reddedilir
        assertThatThrownBy(() -> posReceiptService.create(COMPANY, 1L, req(whId, regId, custId, prodId)))
                .isInstanceOf(BusinessRuleViolationException.class);

        // vardiya aç
        PosShift shift = new PosShift();
        shift.setCompanyId(COMPANY);
        shift.setRegisterId(regId);
        shift.setCashierUserId(1L);
        shift.setOpeningFloat(new BigDecimal("100"));
        shift.setOpenedAt(LocalDateTime.now());
        shift = posShiftRepository.save(shift);

        var receipt = posReceiptService.create(COMPANY, 1L, req(whId, regId, custId, prodId));
        assertThat(receipt.getRegisterId()).isEqualTo(regId);
        assertThat(receipt.getShiftId()).isEqualTo(shift.getId());
    }

    private PosReceiptCreateRequestDto req(Long whId, Long regId, Long custId, Long prodId) {
        PosReceiptCreateRequestDto r = new PosReceiptCreateRequestDto();
        r.setWarehouseId(whId);
        r.setRegisterId(regId);
        r.setCustomerId(custId);
        r.setPaymentType("NAKIT");
        PosReceiptItemRequestDto line = new PosReceiptItemRequestDto();
        line.setProductId(prodId);
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(new BigDecimal("50"));
        line.setVatRate(BigDecimal.ZERO);
        r.setItems(List.of(line));
        r.setCashAmount(new BigDecimal("50"));
        return r;
    }
}
