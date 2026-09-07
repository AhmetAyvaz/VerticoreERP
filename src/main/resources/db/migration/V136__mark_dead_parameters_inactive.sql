-- bkz. test.md FP-04 - asagidaki parametreler system_parameters'ta tanimli ama HICBIR kod
-- akisinda okunmuyor (backend `src/main/java` + frontend `web/src` tam-metin + dinamik-key
-- desen taramasi, 2026-09-07). Kullanici bunlari degistirdiginde sistem davranisi hic
-- degismedigi icin "parametrik ERP" algisi yaniltici kaliyordu.
--
-- Silmek yerine is_active_logic = false isaretlenir (kolon yorumu: "false: placeholder, is
-- mantigina henuz baglanmadi"). SystemControlPanelPage / ParameterCard bu parametreleri
-- "Henuz Aktif Degil" rozetiyle gosterir. Bir parametre ileride gercek bir kurala
-- baglandiginda yeni bir migration ile tekrar true yapilir.
--
-- NOT: SEC_SESSION_TIMEOUT_MINUTES bu listede DEGILDIR - denetim onu "UI-only" sanmisti ama
-- web/src/auth/AuthContext.tsx onu okuyup bosta-kalma oturum zaman asimini uyguluyor
-- (PROGRESS madde 135 [TC-UI-050]). E_INTEGRATION_IS_TEST_MODE de listede degil: backend
-- okumasa da IntegrationsSettingsPage'de kalici bir kullanici kontrolu.

UPDATE system_parameters SET is_active_logic = false
WHERE param_key IN (
    'SYS_COMPANY_MODE',
    'SYS_DEFAULT_CURRENCY',
    'SYS_DELETE_POLICY',
    'INV_MULTI_WAREHOUSE_ENABLED',
    'INV_TX_ALLOW_MANUAL_ADJUSTMENT',
    'ACCT_CORPORATE_TAX_RATE',
    'ACCT_SUB_ACCOUNT_LENGTH_RULE',
    'SALES_CUST_BALANCE_DISPLAY_MODE',
    'SALES_RETURN_DOCUMENT_MODE',
    'PURCH_RETURN_DOCUMENT_MODE',
    'SALES_REP_PROFIT_CALCULATION_BASE',
    'SALES_REP_SHOW_SALESMAN_PERFORMANCE',
    'SALES_TX_DEFAULT_DATE_RANGE',
    'PURCH_DN_INVOICING_DEADLINE_DAYS',
    'POS_PRINT_AUTO',
    'HR_MIN_LIVING_ALLOWANCE',
    'EFATURA_PROVIDER'
);
