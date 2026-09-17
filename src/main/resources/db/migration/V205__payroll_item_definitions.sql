-- bkz. PROGRESS madde 237 FAZ 3 - "Genelleştirilmiş Kazanç/Kesinti Kalemi" sistemi. Bugüne
-- kadar Yemek/Yol dışında yeni bir yardım/ikramiye/kesinti TİPİ eklemek kod değişikliği
-- gerektiriyordu (bkz. hafıza hr-module-comprehensive-overhaul-plan.md). Bu iki tablo, tıpkı
-- master_data_items'ın Para Birimi/İzin Türü için yaptığı gibi, bordro kalem TİPLERİNİ ekrandan
-- tanımlanabilir hale getirir - ama tek bir "extra" alanla yetinen MasterDataSection'ın aksine
-- (item_type + tax_treatment + istisna parametre anahtarı gibi BİRDEN FAZLA tipli alan
-- gerektiğinden) özel bir CRUD (AccountMappingRule İLE AYNI iskelet) kullanır.
--
-- payroll_item_definitions: bir kalem TİPİNİ tanımlar (örn. "İkramiye", "Erzak Yardımı").
--   item_type: EARNING (kazanç, brüte/net'e eklenir) | DEDUCTION (kesinti, net'ten düşülür,
--     SGK/GV matrahını hiç ETKİLEMEZ - avans/icra ile AYNI mantık).
--   tax_treatment (yalnızca EARNING için anlamlı): TAXABLE (tamamı brüte eklenir, SGK+GV'ye
--     tabi) | FULLY_EXEMPT (tamamı SGK/GV matrahı DIŞINDA, doğrudan net'e eklenir) |
--     EXEMPT_WITH_DAILY_CAP (Yemek/Yol İLE AYNI desen: günlük istisna tavanı × çalışılan gün
--     kadarı istisna, kalanı brüte eklenir - tavan `exempt_daily_cap_param_key`'in gösterdiği
--     yıl-bazlı parametreden, örn. HR_MEAL_EXEMPT_DAILY, okunur).
-- payroll_line_items: bir bordro satırına (payroll_line) o dönem için eklenmiş somut kalemler
--   (kod+tutar). Motor tarafında hesaplanan taxable_amount/exempt_amount şeffaflık için saklanır
--   (satır-detay modalında gösterilir), her recalculateLine'da YENİDEN hesaplanıp üzerine yazılır.
CREATE TABLE payroll_item_definitions (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    code VARCHAR(50) NOT NULL,
    name VARCHAR(200) NOT NULL,
    item_type VARCHAR(20) NOT NULL,
    tax_treatment VARCHAR(30) NOT NULL DEFAULT 'TAXABLE',
    exempt_daily_cap_param_key VARCHAR(100),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_payroll_item_definitions_code
    ON payroll_item_definitions (company_id, code);

CREATE TABLE payroll_line_items (
    id BIGSERIAL PRIMARY KEY,
    payroll_line_id BIGINT NOT NULL REFERENCES payroll_lines(id) ON DELETE CASCADE,
    item_definition_id BIGINT NOT NULL REFERENCES payroll_item_definitions(id),
    amount NUMERIC(18,2) NOT NULL DEFAULT 0,
    taxable_amount NUMERIC(18,2) NOT NULL DEFAULT 0,
    exempt_amount NUMERIC(18,2) NOT NULL DEFAULT 0,
    note VARCHAR(500),
    created_at TIMESTAMP DEFAULT now()
);

CREATE INDEX idx_payroll_line_items_line ON payroll_line_items (payroll_line_id);
