package com.serp.domain.parameter;

import com.serp.domain.parameter.catalog.ScopeType;

/**
 * bkz. test.md FP-01 / §14 FAZ 2 - bir parametre çözümlemesi sırasında geçerli kapsam kimlikleri.
 * Çağıran, elindeki id'lerden inşa eder ({@code ScopeContext.warehouse(id)} vb.).
 * {@code null} alan = o kapsam bu çağrıda geçerli değil.
 */
public record ScopeContext(
        Long branchId,
        Long departmentId,
        Long warehouseId,
        Long customerId,
        Long productId,
        Long documentId) {

    public static final ScopeContext COMPANY_ONLY = new ScopeContext(null, null, null, null, null, null);

    public static ScopeContext company() {
        return COMPANY_ONLY;
    }

    public static ScopeContext warehouse(Long warehouseId) {
        return new ScopeContext(null, null, warehouseId, null, null, null);
    }

    public static ScopeContext customer(Long customerId) {
        return new ScopeContext(null, null, null, customerId, null, null);
    }

    public static ScopeContext product(Long productId) {
        return new ScopeContext(null, null, null, null, productId, null);
    }

    /** Bir {@link ScopeType} bu bağlamda hangi kimlikle geçerli? ({@code null} = geçerli değil). */
    public Long idFor(ScopeType type) {
        return switch (type) {
            case GLOBAL, COMPANY -> null;
            case BRANCH -> branchId;
            case DEPARTMENT -> departmentId;
            case WAREHOUSE -> warehouseId;
            case CUSTOMER -> customerId;
            case PRODUCT -> productId;
            case DOCUMENT -> documentId;
        };
    }

    /** COMPANY her zaman geçerlidir; diğerleri yalnız ilgili id verilmişse. */
    public boolean supports(ScopeType type) {
        return type == ScopeType.COMPANY || idFor(type) != null;
    }
}
