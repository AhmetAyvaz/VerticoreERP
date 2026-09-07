package com.serp.web.graphql;

import com.serp.domain.user.ErpModule;
import com.serp.domain.user.PermissionLevel;
import com.serp.repository.CustomerRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.ProductRepository;
import com.serp.security.AuthenticatedPrincipal;
import com.serp.service.ForbiddenOperationException;
import com.serp.service.MenuService;
import com.serp.service.PermissionService;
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
    private final PermissionService permissionService;
    private final UserPermissionService userPermissionService;

    public GraphQlQueryController(
            CustomerRepository customerRepository,
            ProductRepository productRepository,
            InvoiceRepository invoiceRepository,
            InvoiceMapper invoiceMapper,
            MenuService menuService,
            PermissionService permissionService,
            UserPermissionService userPermissionService) {
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceMapper = invoiceMapper;
        this.menuService = menuService;
        this.permissionService = permissionService;
        this.userPermissionService = userPermissionService;
    }

    /**
     * bkz. test.md SEC-06 - GraphQL sorguları eskiden yalnızca şirket izolasyonu uyguluyor,
     * modül RBAC'i uygulamıyordu ({@code RbacGuardInterceptor} yalnızca /api/** MVC yolunda).
     * Bir DEPO rolü GraphQL'den {@code customers}/{@code invoices} çekebiliyordu. Her sorgu
     * karşılık gelen ErpModule için VIEW yetkisi ister (legacy VEYA granular - union).
     */
    private void requireAnyModule(AuthenticatedPrincipal p, ErpModule... modules) {
        for (ErpModule m : modules) {
            if (permissionService.hasPermission(p.companyId(), p.role(), m, PermissionLevel.VIEW)
                    || userPermissionService.grantsModuleAccess(p.userId(), m.name(), PermissionLevel.VIEW)) {
                return;
            }
        }
        throw new ForbiddenOperationException(
                "Bu GraphQL sorgusu için yetkiniz yok (gerekli modül: " + modules[0] + ")");
    }

    @QueryMapping
    public List<CustomerDto> customers(@ContextValue(GraphQlEnabledInterceptor.PRINCIPAL_CONTEXT_KEY) AuthenticatedPrincipal principal) {
        requireAnyModule(principal, ErpModule.SALES);
        Long companyId = principal.companyId();
        return customerRepository.findAll().stream()
                .filter(c -> companyId.equals(c.getCompanyId()) && !Boolean.TRUE.equals(c.getIsDeleted()))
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
        Long companyId = principal.companyId();
        return productRepository.findAll().stream()
                .filter(p -> companyId.equals(p.getCompanyId()) && !Boolean.TRUE.equals(p.getIsDeleted()))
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
        requireAnyModule(principal, ErpModule.SALES);
        Long companyId = principal.companyId();
        return invoiceRepository.findAll().stream()
                .filter(i -> companyId.equals(i.getCompanyId()) && !Boolean.TRUE.equals(i.getIsDeleted()))
                .map(invoiceMapper::toDto)
                .toList();
    }

    @QueryMapping
    public List<MenuItemDto> menu(@ContextValue(GraphQlEnabledInterceptor.PRINCIPAL_CONTEXT_KEY) AuthenticatedPrincipal principal) {
        return menuService.getMenu(principal.companyId(), principal.role());
    }
}
