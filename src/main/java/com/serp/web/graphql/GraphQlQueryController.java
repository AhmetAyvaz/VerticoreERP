package com.serp.web.graphql;

import com.serp.domain.user.ErpModule;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.ForbiddenOperationException;
import com.serp.service.MenuService;
import com.serp.service.UserPermissionService;
import com.serp.web.dto.CustomerDto;
import com.serp.web.dto.InvoiceDto;
import com.serp.web.dto.MenuItemDto;
import com.serp.web.dto.ProductDto;
import com.serp.web.mapper.InvoiceMapper;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.graphql.data.method.annotation.ContextValue;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. serp-spec.md SS0.1/SS2A ve SS15 ek gorev 13. Ayni REST kaynaklarini
 * salt-okunur olarak GraphQL uzerinden sunar. companyId, {@link
 * GraphQlEnabledInterceptor} tarafindan JWT'den cozumlenip GraphQLContext'e
 * yerlestirilen principal'dan okunur (SecurityContextHolder yerine - bkz.
 * SecurityConfig'teki not).
 */
@Controller
public class GraphQlQueryController {

    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceMapper invoiceMapper;
    private final MenuService menuService;
    private final UserPermissionService userPermissionService;

    public GraphQlQueryController(
            CustomerRepository customerRepository,
            ProductRepository productRepository,
            InvoiceRepository invoiceRepository,
            InvoiceMapper invoiceMapper,
            MenuService menuService,
            UserPermissionService userPermissionService) {
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceMapper = invoiceMapper;
        this.menuService = menuService;
        this.userPermissionService = userPermissionService;
    }

    /**
     * bkz. test.md SEC-06 - GraphQL sorguları eskiden yalnızca şirket izolasyonu uyguluyor,
     * modül RBAC'i uygulamıyordu ({@code RbacGuardInterceptor} yalnızca /api/** MVC yolunda).
     * Bir DEPO rolü GraphQL'den {@code customers}/{@code invoices} çekebiliyordu. Her sorgu
     * ilgili modülde en az bir ekranı görebilmeyi ister (madde 242 adım 4 - tek izin ağacı).
     */
    private void requireAnyModule(AuthenticatedPrincipal p, ErpModule... modules) {
        for (ErpModule m : modules) {
            if (userPermissionService.hasAnyInModule(p.userId(), m.name())) {
                return;
            }
        }
        throw new ForbiddenOperationException(
                "Bu GraphQL sorgusu için yetkiniz yok (gerekli modül: " + modules[0] + ")");
    }

    @QueryMapping
    public List<CustomerDto> customers(@ContextValue(GraphQlEnabledInterceptor.PRINCIPAL_CONTEXT_KEY) AuthenticatedPrincipal principal) {
        requireAnyModule(principal, ErpModule.SALES, ErpModule.PURCHASE, ErpModule.FINANCE, ErpModule.ACCOUNTING);
        // bkz. test.md REG-10 - şirket-kapsamlı repo sorgusu (findAll().filter YERİNE).
        return customerRepository.findByCompanyIdAndIsDeletedFalse(principal.companyId()).stream()
                .map(c -> {
                    CustomerDto dto = new CustomerDto();
                    dto.setId(c.getId());
                    dto.setCompanyId(c.getCompanyId());
                    dto.setCustomerCode(c.getCustomerCode());
                    dto.setCompanyName(c.getCompanyName());
                    dto.setTaxNumber(c.getTaxNumber());
                    dto.setRiskLimit(c.getRiskLimit());
                    dto.setBalance(c.getBalance());
                    dto.setIsActive(c.getIsActive());
                    return dto;
                })
                .toList();
    }

    @QueryMapping
    public List<ProductDto> products(@ContextValue(GraphQlEnabledInterceptor.PRINCIPAL_CONTEXT_KEY) AuthenticatedPrincipal principal) {
        requireAnyModule(principal, ErpModule.INVENTORY, ErpModule.SALES, ErpModule.PURCHASE);
        // bkz. test.md REG-10 - şirket-kapsamlı repo sorgusu.
        return productRepository.findByCompanyIdAndIsDeletedFalse(principal.companyId()).stream()
                .map(p -> {
                    ProductDto dto = new ProductDto();
                    dto.setId(p.getId());
                    dto.setCompanyId(p.getCompanyId());
                    dto.setStockCode(p.getStockCode());
                    dto.setProductName(p.getProductName());
                    dto.setUnit(p.getUnit());
                    dto.setSalesPrice(p.getSalesPrice() == null ? BigDecimal.ZERO : p.getSalesPrice());
                    dto.setCurrentStock(p.getCurrentStock());
                    dto.setIsActive(p.getIsActive());
                    return dto;
                })
                .toList();
    }

    @QueryMapping
    @Transactional(readOnly = true)
    public List<InvoiceDto> invoices(@ContextValue(GraphQlEnabledInterceptor.PRINCIPAL_CONTEXT_KEY) AuthenticatedPrincipal principal) {
        if (!userPermissionService.hasAny(principal.userId(), List.of("SALES.INVOICES"))) {
            throw new ForbiddenOperationException("Bu GraphQL sorgusu için yetkiniz yok (gerekli izin: Giden Faturalar)");
        }
        // bkz. test.md REG-10 - şirket-kapsamlı repo sorgusu.
        return invoiceRepository.findByCompanyIdAndIsDeletedFalseOrderByIdDesc(principal.companyId()).stream()
                .map(invoiceMapper::toDto)
                .toList();
    }

    @QueryMapping
    public List<MenuItemDto> menu(@ContextValue(GraphQlEnabledInterceptor.PRINCIPAL_CONTEXT_KEY) AuthenticatedPrincipal principal) {
        return menuService.getMenu(principal.companyId(), principal.role(), principal.userId(), principal.support());
    }
}
