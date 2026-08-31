-- bkz. PROGRESS madde 115 QA bulgusu (FINDING-28): Bordro → Finans tahakkuku (335 Personele
-- Borçlar, 361 Ödenecek SGK Kesintileri) postalandığında Bilanço "Denk Değil" (Fark 110.250)
-- uyarısı veriyordu. Kök neden: bu bilanço-pasif hesaplarında chart_of_accounts.
-- financial_statement_class alanı NULL kalmış (seed eksikliği); Bilanço raporu bu hesapları
-- hiçbir Aktif/Pasif bölümüne koyamıyor, oysa Mizan'da (yaprak-bazlı) denklik korunuyor.
--
-- FinancialStatementClass yalnızca bilanço hesapları içindir ve TDHP grup no'nun İLK HANESİNDEN
-- türetilir (bkz. FinancialStatementClass javadoc): 1=Dönen Varlık, 2=Duran Varlık,
-- 3=KV Yabancı Kaynak, 4=UV Yabancı Kaynak, 5=Özkaynak. 6/7 (gelir tablosu) hesapları
-- bilanço DIŞIDIR, NULL kalır. Bu migration yalnızca 1-5 grubundaki NULL'ları ilk-haneye göre
-- doldurur (idempotent - zaten dolu olanlara dokunmaz).

UPDATE chart_of_accounts SET financial_statement_class = 'DONEN_VARLIK'
 WHERE financial_statement_class IS NULL AND account_code ~ '^1';

UPDATE chart_of_accounts SET financial_statement_class = 'DURAN_VARLIK'
 WHERE financial_statement_class IS NULL AND account_code ~ '^2';

UPDATE chart_of_accounts SET financial_statement_class = 'KV_YABANCI_KAYNAK'
 WHERE financial_statement_class IS NULL AND account_code ~ '^3';

UPDATE chart_of_accounts SET financial_statement_class = 'UV_YABANCI_KAYNAK'
 WHERE financial_statement_class IS NULL AND account_code ~ '^4';

UPDATE chart_of_accounts SET financial_statement_class = 'OZKAYNAK'
 WHERE financial_statement_class IS NULL AND account_code ~ '^5';
