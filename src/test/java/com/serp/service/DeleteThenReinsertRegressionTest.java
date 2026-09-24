package com.serp.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.domain.hr.Employee;
import com.serp.domain.hr.EmployeeStatus;
import com.serp.domain.hr.PayrollAttendance;
import com.serp.domain.hr.PayrollPeriod;
import com.serp.domain.inventory.Product;
import com.serp.domain.inventory.ProductKitComponent;
import com.serp.domain.user.UserRole;
import com.serp.repository.EmployeeRepository;
import com.serp.repository.PayrollLineRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.ProductUnitRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.web.ProductController;
import com.serp.web.ProductKitController;
import com.serp.web.dto.ProductDto;
import com.serp.web.dto.ProductUnitDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * madde 242 kapanış planı adım 11 - türetilmiş {@code deleteBy*} + aynı anahtarla yeniden kayıt denetimi. Hibernate
 * IDENTITY kimlikli varlıkta INSERT'i hemen çalıştırır, türetilmiş silmenin DELETE'leri ise flush'a kadar kuyrukta
 * bekler: aynı tekil anahtar (ör. aynı gün puantajı, aynı set bileşeni, aynı ürün birimi, aynı dönem/personel bordro
 * satırı) yeniden kaydedilince tekil kısıt çakışıyordu (RoleController/UserService'te düzeltilen hata sınıfının aynısı).
 */
@SpringBootTest
@Transactional
class DeleteThenReinsertRegressionTest {

    private static final Long COMPANY = 1L;

    @Autowired PayrollAttendanceService payrollAttendanceService;
    @Autowired PayrollService payrollService;
    @Autowired PayrollLineRepository payrollLineRepository;
    @Autowired EmployeeRepository employeeRepository;
    @Autowired ProductRepository productRepository;
    @Autowired ProductUnitRepository productUnitRepository;
    @Autowired ProductKitController productKitController;
    @Autowired ProductController productController;

    private long seq = System.nanoTime() % 100000;

    @BeforeEach
    void auth() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthenticatedPrincipal(1L, COMPANY, "reinsert.test", UserRole.ADMIN, 0L), "x", List.of()));
    }

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void attendance_canBeReplacedWithTheSameDays() {
        Employee e = employee();
        PayrollPeriod period = payrollService.generatePeriod(COMPANY, 2042, 3);
        payrollAttendanceService.replaceForEmployee(COMPANY, period.getId(), e.getId(), List.of(day(2042, 3, 2), day(2042, 3, 3)));

        List<PayrollAttendance> again = payrollAttendanceService.replaceForEmployee(COMPANY, period.getId(), e.getId(),
                List.of(day(2042, 3, 2), day(2042, 3, 3)));

        assertThat(again).hasSize(2);
        assertThat(payrollAttendanceService.list(COMPANY, period.getId()).stream()
                .filter(a -> e.getId().equals(a.getEmployeeId()))).hasSize(2);
    }

    @Test
    void kitComponents_canBeResavedUnchanged() {
        Product kit = product();
        Product component = product();
        productKitController.replace(kit.getId(), List.of(kitLine(component)));

        List<ProductKitComponent> again = productKitController.replace(kit.getId(), List.of(kitLine(component)));

        assertThat(again).hasSize(1);
    }

    @Test
    void productUnits_canBeResavedUnchanged() {
        ProductDto request = new ProductDto();
        request.setProductName("Reinsert Birim Ürün " + (seq++));
        request.setUnit("BR-0001");
        request.setSalesPrice(new BigDecimal("10"));
        request.setPurchasePrice(new BigDecimal("5"));
        request.setSalesVatRate(new BigDecimal("20"));
        request.setPurchaseVatRate(new BigDecimal("20"));
        request.setUnits(List.of(unit("BR-0001", "1")));
        ProductDto created = productController.create(request);

        created.setUnits(List.of(unit("BR-0001", "1")));
        productController.update(created.getId(), created);

        assertThat(productUnitRepository.findByCompanyIdAndProductIdOrderBySortOrderAscUnitCodeAsc(COMPANY, created.getId()))
                .hasSize(1);
    }

    @Test
    void payrollPeriod_canBeRegenerated() {
        Employee e = employee();
        PayrollPeriod first = payrollService.generatePeriod(COMPANY, 2042, 4);

        PayrollPeriod again = payrollService.generatePeriod(COMPANY, 2042, 4);

        assertThat(again.getId()).isEqualTo(first.getId());
        assertThat(payrollLineRepository.findByPayrollPeriodId(again.getId()).stream()
                .filter(l -> e.getId().equals(l.getEmployeeId()))).hasSize(1);
    }

    private Employee employee() {
        Employee e = new Employee();
        e.setCompanyId(COMPANY);
        e.setEmployeeNo("RI-" + (seq++));
        e.setFullName("Reinsert Test " + seq);
        e.setEmploymentType("TAM_ZAMANLI");
        e.setSalaryType("GROSS");
        e.setGrossSalary(new BigDecimal("40000.00"));
        e.setBaseNetSalary(BigDecimal.ZERO);
        e.setBesStatus("HARIC");
        e.setStatus(EmployeeStatus.ACTIVE);
        e.setHireDate(LocalDate.of(2040, 1, 1));
        return employeeRepository.saveAndFlush(e);
    }

    private static PayrollAttendance day(int y, int m, int d) {
        PayrollAttendance a = new PayrollAttendance();
        a.setWorkDay(LocalDate.of(y, m, d));
        a.setStatusCode("N");
        a.setNormalHours(new BigDecimal("7.5"));
        return a;
    }

    private Product product() {
        Product p = new Product();
        p.setCompanyId(COMPANY);
        p.setStockCode("RI-" + (seq++));
        p.setProductName("Reinsert Ürün " + seq);
        p.setUnit("ADET");
        p.setCurrentStock(BigDecimal.ZERO);
        return productRepository.save(p);
    }

    private static ProductKitComponent kitLine(Product component) {
        ProductKitComponent c = new ProductKitComponent();
        c.setComponentProductId(component.getId());
        c.setQuantity(new BigDecimal("2"));
        return c;
    }

    private static ProductUnitDto unit(String code, String multiplier) {
        ProductUnitDto u = new ProductUnitDto();
        u.setUnitCode(code);
        u.setBaseMultiplier(new BigDecimal(multiplier));
        return u;
    }
}
