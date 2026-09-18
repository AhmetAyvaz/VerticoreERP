-- bkz. PROGRESS madde 238 - "Personel Hesap Bağlantısı" (kişi/departman bazlı bordro hesap
-- eşleştirmesi). account_mapping_rules (Cari, V190) / product_account_mappings (Stok, V202) İLE
-- AYNI mimari: dimension_value_id bilinçli olarak FK DEĞİL (Employee.id/master_data_items.id
-- aynı id uzayını paylaşabileceğinden dimension_type ile ayırt edilir). base_code SERBEST METİN
-- (VatRateAccountMapping.base_code İLE AYNI yaklaşım) - bordroda 15+ farklı "hesap rolü" olduğundan
-- (PERSONEL_GIDERI/PERSONELE_BORCLAR/SGK_ISCI/SGK_ISVEREN/... bkz. PayrollAccountRole.java) sabit
-- bir enum yerine serbest kod kullanılır, yeni bir rol eklenmesi şema değişikliği GEREKTİRMEZ.
-- Opt-in: seed YOK, boş başlar (tanımlanmamış her personel/departman/rol bugünkü sabit hesaba
-- düşmeye devam eder - bkz. PayrollAccountMappingResolverService sınıf yorumu).
CREATE TABLE payroll_account_mappings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    dimension_type VARCHAR(20) NOT NULL,
    dimension_value_id BIGINT NOT NULL,
    base_code VARCHAR(50) NOT NULL,
    target_account_code VARCHAR(20) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_payroll_account_mappings_dim
    ON payroll_account_mappings (company_id, dimension_type, dimension_value_id, base_code);

-- bkz. PayrollService#recalculateLine sınıf yorumu - işverenin KENDİ SGK katkısı (LegalPayrollEngine
-- Breakdown#sgkEmployer) bugüne kadar hiç PERSİSTE edilmiyordu, yalnızca `sgkEmployer` alanının
-- (adına rağmen İŞÇİ+İŞVEREN+İŞSİZLİK toplamını taşıyan "361 kovası") İÇİNE karışıp kayboluyordu.
-- SGK_ISVEREN hesap rolünün kendi tutarını taşıyabilmesi için ayrı bir sütun gerekiyor.
ALTER TABLE payroll_lines ADD COLUMN sgk_employer_share NUMERIC(18,2) NOT NULL DEFAULT 0;

-- bkz. PROGRESS madde 237 FAZ 3 ("Bordro Kalem Tanımları") - devir dosyasında/PROGRESS'te "hesap
-- kodu alanı zaten var" diye belgelenmişti ama gerçekte HİÇ eklenmemişti (bu oturumda fark edildi,
-- düzeltiliyor). Her dinamik kazanç/kesinti kalem TANIMININ şirket-geneli bir varsayılan hesabı
-- olabilir - PayrollJournalBuilder bunu (tanımlıysa) doğrudan okur, personel/departman boyutuna
-- BAĞLI DEĞİLDİR (bkz. PayrollAccountRole.java sınıf yorumu).
ALTER TABLE payroll_item_definitions ADD COLUMN account_code VARCHAR(20);
