-- =====================================================================
-- SERP Faz 1 - serp-spec.md SS5.14/SS6.9/SS7.6/SS8.7/SS9.6/SS10.3'teki
-- tum isimlendirilmis parametreleri system_parameters tablosuna seed eder.
-- Bu satirlar olmadan Kurulum ekranlari (SS15 ek gorev 16) duzenlenecek
-- bir kayit bulamaz; servisler (SystemParameterService) zaten kod-tarafi
-- varsayilan degerlerle calisiyordu (bkz. SS15 ek gorev 8/9), bu migration
-- o varsayilanlari veritabaninda gorunur/duzenlenebilir hale getirir.
-- 4 parametre (DEFAULT_CASH_ACCOUNT_ID / DEFAULT_PAYMENT_ACCOUNT_ID) V2'de
-- zaten seed edilmisti; burada ON CONFLICT DO NOTHING ile atlanir.
-- =====================================================================

INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic) VALUES
    -- SATIS (SS5.14)
    (1, 'SALES_CUST_AUTO_CODE_FORMAT', 'MUS-{YYYY}-{SEQ:6}', 'STRING', 'SALES', 'Musteri kod formati', true),
    (1, 'SALES_CUST_SHOW_RISK_LIMIT', 'true', 'BOOLEAN', 'SALES', 'Risk limiti alani gorunsun mu?', true),
    (1, 'SALES_CUST_RISK_EXCEEDED_ACTION', 'ALLOW', 'ENUM', 'SALES', 'Risk limiti asilinca: ALLOW, WARN_AND_ALLOW, BLOCK', true),
    (1, 'SALES_CUST_TCKN_MANDATORY', 'false', 'BOOLEAN', 'SALES', 'TCKN/Vergi No zorunlu mu?', true),
    (1, 'SALES_CUST_SHOW_SALESMAN_ASSIGNMENT', 'false', 'BOOLEAN', 'SALES', 'Plasiyer atama alani gorunsun mu?', true),
    (1, 'SALES_CUST_BALANCE_DISPLAY_MODE', 'NET', 'ENUM', 'SALES', 'Bakiye gosterim modu: NET, SEPARATE', true),
    (1, 'SALES_INV_SHOW_LOGISTICS', 'true', 'BOOLEAN', 'SALES', 'Plaka/Surucu/Irsaliye alanlari gorunsun mu?', true),
    (1, 'SALES_INV_SHOW_DISCOUNT_2', 'false', 'BOOLEAN', 'SALES', 'Ikinci iskonto satiri acilsin mi?', true),
    (1, 'SALES_INV_SHOW_WITHHOLDING_TAX', 'false', 'BOOLEAN', 'SALES', 'Tevkifat alani goster (placeholder)', false),
    (1, 'SALES_INV_MAX_DISCOUNT_PERCENT', '20', 'DECIMAL', 'SALES', 'Maksimum iskonto limiti (%)', true),
    (1, 'SALES_INV_OVERDUE_POLICY', 'ALLOW', 'ENUM', 'SALES', 'Vade asimi politikasi: ALLOW, REQUIRE_PIN, BLOCK', true),
    (1, 'SALES_INV_STOCK_DEDUCT_MOMENT', 'ON_APPROVE', 'ENUM', 'SALES', 'Stok dusme ani: ON_SAVE, ON_APPROVE, ON_DELIVERY_NOTE', true),
    (1, 'SALES_INV_DEFAULT_DUE_DAYS', '30', 'INTEGER', 'SALES', 'Varsayilan vade (gun)', true),
    (1, 'SALES_INV_CANCEL_POLICY', 'REVERSAL_ENTRY', 'ENUM', 'SALES', 'Iptal politikasi: DRAFT_DELETE_ONLY, REVERSAL_ENTRY, BOTH_ALLOWED', true),
    (1, 'SALES_RETURN_DOCUMENT_MODE', 'CREDIT_NOTE', 'ENUM', 'SALES', 'Iade belge modu: CREDIT_NOTE, NEGATIVE_INVOICE', true),
    (1, 'SALES_INV_NUMBERING_FORMAT', 'FAT-{YYYY}-{SEQ:6}', 'STRING', 'SALES', 'Fatura numara formati', true),
    (1, 'POS_ENABLED', 'false', 'BOOLEAN', 'SALES', 'POS aktif mi?', true),
    (1, 'POS_DEFAULT_CUSTOMER_ID', '', 'INTEGER', 'SALES', 'POS varsayilan cari', true),
    (1, 'POS_PRINT_AUTO', 'false', 'BOOLEAN', 'SALES', 'Otomatik fis yazdir', true),
    (1, 'POS_ALLOW_PRICE_CHANGE', 'false', 'BOOLEAN', 'SALES', 'Kasiyer fiyat degistirebilir mi?', true),
    (1, 'SALES_TX_DEFAULT_DATE_RANGE', 'TODAY', 'ENUM', 'SALES', 'Varsayilan tarih araligi: TODAY, THIS_WEEK, THIS_MONTH', true),
    (1, 'SALES_REP_PROFIT_CALCULATION_BASE', 'WEIGHTED_AVERAGE_COST', 'ENUM', 'SALES', 'Karlilik hesap bazi: FIFO_COST, WEIGHTED_AVERAGE_COST, LAST_PURCHASE_PRICE', true),
    (1, 'SALES_REP_SHOW_SALESMAN_PERFORMANCE', 'false', 'BOOLEAN', 'SALES', 'Plasiyer performansi goster (placeholder)', false),
    (1, 'SALES_OPEN_DELIVERY_NOTE_ENABLED', 'false', 'BOOLEAN', 'SALES', 'Acik irsaliye aktif mi?', true),
    (1, 'SALES_DN_NUMBERING_FORMAT', 'IRS-{YYYY}-{SEQ:6}', 'STRING', 'SALES', 'Irsaliye numara formati', true),
    (1, 'SALES_DN_INVOICING_DEADLINE_DAYS', '7', 'INTEGER', 'SALES', 'Faturalandirma sure asimi (gun)', true),
    (1, 'SALES_DN_DEADLINE_ACTION', 'WARN', 'ENUM', 'SALES', 'Sure asimi aksiyonu: WARN, BLOCK_NEW_DN', true),
    (1, 'SALES_VAN_SALES_ENABLED', 'false', 'BOOLEAN', 'SALES', 'Sicak satis aktif mi?', true),
    (1, 'SALES_VAN_SALES_DOCUMENT_TYPE', 'OPEN_DELIVERY_NOTE', 'ENUM', 'SALES', 'Sicak satis belge tipi: OPEN_DELIVERY_NOTE, DIRECT_INVOICE', true),
    (1, 'SALES_INV_DEFAULT_CASH_ACCOUNT_ID', '1', 'INTEGER', 'SALES', 'Standart pesin fatura kasa/banka hesabi', true),
    (1, 'POS_DEFAULT_CASH_ACCOUNT_ID', '1', 'INTEGER', 'SALES', 'POS satislarinda kullanilacak kasa hesabi', true),
    (1, 'SALES_VAN_SALES_DEFAULT_CASH_ACCOUNT_ID', '1', 'INTEGER', 'SALES', 'Sicak satista dogrudan fatura kasa hesabi', true),

    -- SATIN ALMA (SS6.9)
    (1, 'PURCH_SUPP_AUTO_CODE_FORMAT', 'TED-{YYYY}-{SEQ:6}', 'STRING', 'PURCHASE', 'Tedarikci kod formati', true),
    (1, 'PURCH_SUPP_IBAN_MANDATORY', 'false', 'BOOLEAN', 'PURCHASE', 'IBAN zorunlu mu?', true),
    (1, 'PURCH_INV_UPDATE_PRODUCT_BUY_PRICE', 'true', 'BOOLEAN', 'PURCHASE', 'Alis fiyati otomatik guncellensin mi?', true),
    (1, 'PURCH_INV_AUTO_STOCK_ENTRY', 'true', 'BOOLEAN', 'PURCHASE', 'Fatura onaylaninca stok artsin mi?', true),
    (1, 'PURCH_INV_DUPLICATE_DOC_NO_ACTION', 'WARN', 'ENUM', 'PURCHASE', 'Yinelenen belge no aksiyonu: WARN, BLOCK', true),
    (1, 'PURCH_INV_CANCEL_POLICY', 'REVERSAL_ENTRY', 'ENUM', 'PURCHASE', 'Iptal politikasi: DRAFT_DELETE_ONLY, REVERSAL_ENTRY, BOTH_ALLOWED', true),
    (1, 'PURCH_RETURN_DOCUMENT_MODE', 'CREDIT_NOTE', 'ENUM', 'PURCHASE', 'Iade belge modu: CREDIT_NOTE, NEGATIVE_INVOICE', true),
    (1, 'PURCH_OPEN_DELIVERY_NOTE_ENABLED', 'false', 'BOOLEAN', 'PURCHASE', 'Acik irsaliye (tedarikci yonu) aktif mi?', true),
    (1, 'PURCH_DN_NUMBERING_FORMAT', 'GIRS-{YYYY}-{SEQ:6}', 'STRING', 'PURCHASE', 'Irsaliye kayit numara formati', true),
    (1, 'PURCH_DN_INVOICING_DEADLINE_DAYS', '7', 'INTEGER', 'PURCHASE', 'Takip suresi (gun)', true),
    (1, 'PURCH_INV_DEFAULT_PAYMENT_ACCOUNT_ID', '2', 'INTEGER', 'PURCHASE', 'Pesin alis faturasinin cikacagi kasa/banka hesabi', true),

    -- STOK (SS7.6)
    (1, 'INV_ALLOW_NEGATIVE_STOCK', 'ALLOW', 'ENUM', 'INVENTORY', 'Negatif stok politikasi: ALLOW, WARN_AND_ALLOW, BLOCK', true),
    (1, 'INV_SHOW_LOCATION_FIELDS', 'false', 'BOOLEAN', 'INVENTORY', 'Raf/Lokasyon alani gorunsun mu?', true),
    (1, 'INV_AUTO_EAN13_BARCODE', 'false', 'BOOLEAN', 'INVENTORY', 'Otomatik barkod uretilsin mi?', true),
    (1, 'INV_TRACK_SERIAL_LOT_NUMBER', 'false', 'BOOLEAN', 'INVENTORY', 'Seri/Lot takibi aktif mi?', true),
    (1, 'INV_TX_ALLOW_MANUAL_ADJUSTMENT', 'true', 'BOOLEAN', 'INVENTORY', 'Manuel stok duzeltme girilebilir mi?', true),
    (1, 'INV_VALUATION_METHOD', 'WEIGHTED_AVERAGE', 'ENUM', 'INVENTORY', 'Degerleme yontemi: FIFO, WEIGHTED_AVERAGE, LAST_PURCHASE_PRICE', true),
    (1, 'INV_MULTI_WAREHOUSE_ENABLED', 'false', 'BOOLEAN', 'INVENTORY', 'Coklu depo (placeholder)', false),
    (1, 'INV_CRITICAL_STOCK_ALERT_ENABLED', 'false', 'BOOLEAN', 'INVENTORY', 'Kritik stok uyarisi (placeholder)', false),

    -- FINANS (SS8.7)
    (1, 'FIN_MATCH_INVOICE_MANDATORY', 'false', 'BOOLEAN', 'FINANCE', 'Fatura eslestirme zorunlu mu?', true),
    (1, 'FIN_MAX_CASH_DAILY_LIMIT', '0', 'DECIMAL', 'FINANCE', 'Maksimum nakit islem limiti (0 = sinirsiz)', true),
    (1, 'FIN_CHECK_NOTE_TRACKING_ENABLED', 'false', 'BOOLEAN', 'FINANCE', 'Cek/Senet takibi aktif mi?', true),
    (1, 'FIN_CHECK_DUE_REMINDER_DAYS', '5', 'INTEGER', 'FINANCE', 'Vade uyari suresi (gun)', true),

    -- MUHASEBE (SS9.6)
    (1, 'ACCT_SUB_ACCOUNT_LENGTH_RULE', '3.2.2', 'STRING', 'ACCOUNTING', 'Alt hesap kod formati', true),
    (1, 'ACCT_JOURNAL_NUMBERING_FORMAT', 'YEV-{YYYY}-{SEQ:6}', 'STRING', 'ACCOUNTING', 'Yevmiye fisi numara formati', true),

    -- SISTEM (SS10.3)
    (1, 'SYS_COMPANY_MODE', 'SINGLE', 'ENUM', 'SYSTEM', 'Sirket modu: SINGLE, MULTI_SHARED_DB, MULTI_SAAS', true),
    (1, 'SYS_DELETE_POLICY', 'SOFT_DELETE', 'ENUM', 'SYSTEM', 'Silme politikasi: SOFT_DELETE, HARD_DELETE', true),
    (1, 'SYS_DEFAULT_CURRENCY', 'TRY', 'STRING', 'SYSTEM', 'Varsayilan para birimi', true),
    (1, 'EFATURA_PROVIDER', 'NONE', 'ENUM', 'SYSTEM', 'e-Fatura saglayici: NONE, FORIBA, UYUMSOFT, LOGO, QNB_EFINANS', true),
    (1, 'SYS_MESSAGE_QUEUE_PROVIDER', 'RABBITMQ', 'ENUM', 'SYSTEM', 'Mesaj kuyrugu saglayicisi: RABBITMQ, KAFKA', true),
    (1, 'SYS_WEBHOOK_ENABLED', 'true', 'BOOLEAN', 'SYSTEM', 'Webhook motoru aktif mi?', true),
    (1, 'SYS_GRAPHQL_ENABLED', 'true', 'BOOLEAN', 'SYSTEM', 'GraphQL uc noktasi aktif mi?', true)
ON CONFLICT (company_id, param_key) DO NOTHING;
