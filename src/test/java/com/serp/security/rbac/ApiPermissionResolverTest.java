package com.serp.security.rbac;

import static org.assertj.core.api.Assertions.assertThat;

import com.serp.security.rbac.ApiPermissionResolver.Kind;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@link ApiPermissionResolver} kuralları (madde 242 adım 4) - Spring gerektirmeyen hızlı birim testi. */
class ApiPermissionResolverTest {

    private static java.util.List<String> keys(String method, String uri) {
        return ApiPermissionResolver.resolve(method, uri).keys();
    }

    @Test
    void httpMethodAndVerbMapToButtons() {
        // görüntüleme: ekranın kendisi + veriyi okuyan rapor ekranı
        assertThat(keys("GET", "/api/sales/invoices")).containsExactly("SALES.INVOICES", "SALES.MOVEMENTS_REPORT");
        assertThat(keys("POST", "/api/sales/invoices")).containsExactly("SALES.INVOICES.CREATE");
        assertThat(keys("PUT", "/api/sales/invoices/5")).containsExactly("SALES.INVOICES.UPDATE");
        assertThat(keys("DELETE", "/api/sales/invoices/5")).containsExactly("SALES.INVOICES.DELETE");
        assertThat(keys("POST", "/api/sales/invoices/5/approve")).containsExactly("SALES.INVOICES.APPROVE");
        assertThat(keys("POST", "/api/sales/invoices/bulk/approve")).containsExactly("SALES.INVOICES.APPROVE");
        assertThat(keys("POST", "/api/sales/invoices/5/send-to-gib")).containsExactly("SALES.INVOICES.SEND_GIB");
        assertThat(keys("POST", "/api/sales/invoices/5/cancel-before-gib")).containsExactly("SALES.INVOICES.CANCEL");
        assertThat(keys("POST", "/api/sales/orders/5/convert-to-invoice")).containsExactly("SALES.ORDERS.CONVERT_INVOICE");
        assertThat(keys("POST", "/api/accounting/journal-entries/5/post")).containsExactly("ACCOUNTING.JOURNAL_ENTRIES.POST");
        assertThat(keys("POST", "/api/accounting/fiscal-years/5/close")).containsExactly("ACCOUNTING.FISCAL_YEARS.APPROVE");
        // toplu işlem mevcut kayıtları değiştirir
        assertThat(keys("POST", "/api/users/bulk/deactivate")).containsExactly("USERS.LIST.UPDATE");
        assertThat(keys("POST", "/api/users/bulk/reinvite")).containsExactly("USERS.LIST.INVITE");
    }

    @Test
    void excelImportOfSetupListsUsesTheirOwnScreenNotPlatformOnlyControlPanel() {
        for (String[] e : new String[][] {{"CUSTOMER_GROUPS", "SALES.CUSTOMER_GROUPS"}, {"SUPPLIER_GROUPS", "PURCHASE.SUPPLIER_GROUPS"},
                {"MD_VAT_RATE", "ACCOUNTING.VAT_RATES"}, {"MD_HR_DEPARTMENT", "HR.DEPARTMENTS"}}) {
            var keys = ApiPermissionResolver.resolve("POST", "/api/settings/excel/import", Map.of("entity", e[0])).keys();
            assertThat(keys).allMatch(k -> k.startsWith(e[1])).noneMatch(k -> k.startsWith("SYSTEM."));
        }
    }

    @Test
    void longestPrefixWins() {
        assertThat(keys("GET", "/api/wms/inbound/putaway/pending")).containsExactly("WMS.PUTAWAY");
        assertThat(keys("GET", "/api/wms/inbound/5")).containsExactly("WMS.INBOUND");
        assertThat(keys("GET", "/api/hr/payroll/item-definitions")).containsExactly("HR.PAYROLL_ITEM_DEFINITIONS");
    }

    @Test
    void referenceReadsAreOpenButWritesAreNot() {
        assertThat(ApiPermissionResolver.resolve("GET", "/api/sales/customers").kind()).isEqualTo(Kind.AUTHENTICATED);
        assertThat(keys("PUT", "/api/sales/customers/5")).containsExactly("SALES.CUSTOMERS.UPDATE");
        assertThat(ApiPermissionResolver.resolve("GET", "/api/accounting/fiscal-years").kind()).isEqualTo(Kind.AUTHENTICATED);
        assertThat(keys("POST", "/api/accounting/fiscal-years/5/lock")).containsExactly("ACCOUNTING.FISCAL_YEARS.APPROVE");
    }

    @Test
    void sharedReadersOnlyForViewing() {
        assertThat(keys("GET", "/api/hr/employees")).contains("HR.EMPLOYEES", "HR.LEAVE_REQUESTS", "HR.SEVERANCE");
        assertThat(keys("POST", "/api/hr/employees")).containsExactly("HR.EMPLOYEES.CREATE");
        assertThat(keys("GET", "/api/delivery-notes")).contains("SALES.DELIVERY_NOTES", "PURCHASE.DELIVERY_NOTES",
                "SALES.MOVEMENTS_REPORT");
        assertThat(keys("POST", "/api/delivery-notes/5/approve"))
                .containsExactlyInAnyOrder("SALES.DELIVERY_NOTES.APPROVE", "PURCHASE.DELIVERY_NOTES.APPROVE");
    }

    @Test
    void sensitiveAndSecurityParametersNeedTheirOwnPermission() {
        assertThat(keys("PUT", "/api/settings/parameters/SALES_INV_DEFAULT_DUE_DAYS")).containsExactly("SYSTEM.CONTROL_PANEL.EDIT");
        assertThat(keys("PUT", "/api/settings/parameters/SEC_MIN_PASSWORD_LENGTH")).containsExactly("USERS.SECURITY_SETTINGS.EDIT");
        assertThat(keys("PUT", "/api/settings/parameters/SMTP_PASSWORD")).containsExactly("SYSTEM.SENSITIVE_PARAMETERS");
        assertThat(keys("PUT", "/api/settings/parameters/FX_REVAL_AR_ACCOUNT")).containsExactly("SYSTEM.SENSITIVE_PARAMETERS");
    }

    @Test
    void specialCases() {
        assertThat(keys("POST", "/api/sales/customers")).containsExactlyInAnyOrder("SALES.CUSTOMERS.CREATE",
                "SALES.POS_TERMINAL.CREATE");
        assertThat(keys("POST", "/api/finance/balance-offset")).containsExactly("FINANCE.BALANCE_OFFSET.CREATE");
        assertThat(ApiPermissionResolver.resolve("GET", "/api/settings/excel/export", Map.of("entity", "SUPPLIERS")).keys())
                .containsExactly("PURCHASE.SUPPLIERS.EXPORT");
        // e-Defter işlemlerini controller özel yetkiyle kontrol eder - kapıda ekranı görmek yeterli.
        assertThat(keys("POST", "/api/v1/edefter/periods/5/sign")).containsExactly("EDEFTER.PERIODS");
        assertThat(ApiPermissionResolver.resolve("POST", "/api/auth/login").kind()).isEqualTo(Kind.PUBLIC);
        assertThat(ApiPermissionResolver.resolve("GET", "/api/users/me/permissions").kind()).isEqualTo(Kind.AUTHENTICATED);
        // katalogda olmayan uç yalnızca yöneticiye
        assertThat(ApiPermissionResolver.resolve("GET", "/api/yok-boyle-bir-uc").keys()).isEmpty();
    }
}
