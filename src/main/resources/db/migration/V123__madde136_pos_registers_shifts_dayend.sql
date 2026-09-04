-- bkz. PROGRESS madde 136 MODÜL 1 - POS Operasyon & Kasa Yönetimi Konsolu + Gün Sonu Mimarisi.
-- Çoklu kasa (register = mevcut pos_terminals) + vardiya/fiş ilişkilendirme + gün sonu izleme.

-- ═══ 1. VARDİYA — kasa (register) ilişkisi ═══
ALTER TABLE pos_shifts ADD COLUMN IF NOT EXISTS register_id BIGINT;   -- → pos_terminals.id
CREATE INDEX IF NOT EXISTS ix_pos_shifts_register ON pos_shifts (company_id, register_id, status);

-- ═══ 2. POS FİŞİ — kasa + vardiya + gün sonu izleme ═══
ALTER TABLE sales_pos_receipts ADD COLUMN IF NOT EXISTS register_id BIGINT;   -- → pos_terminals.id
ALTER TABLE sales_pos_receipts ADD COLUMN IF NOT EXISTS shift_id BIGINT;      -- → pos_shifts.id
ALTER TABLE sales_pos_receipts ADD COLUMN IF NOT EXISTS is_day_ended BOOLEAN NOT NULL DEFAULT false;
-- Kasadan doğrudan kesilen münferit kurumsal e-Fatura/e-Arşiv işareti (icmal havuzuna girmez).
ALTER TABLE sales_pos_receipts ADD COLUMN IF NOT EXISTS is_corporate_einvoice BOOLEAN NOT NULL DEFAULT false;
CREATE INDEX IF NOT EXISTS ix_pos_receipts_dayend
    ON sales_pos_receipts (company_id, invoice_status, is_day_ended, sale_datetime);

-- ═══ 3. OTOMATİK GÜN SONU PARAMETRESİ ═══
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'POS_AUTO_DAYEND_ENABLED', 'BOOLEAN', 'true',
       'Her gece 23:59 çalışan otomatik gün sonu icmali: faturalanmamış perakende fişler Nihai Tüketici adına tek e-Arşiv faturasına konsolide edilir.',
       true, 'Otomatik Gün Sonu İcmali', '', ''
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='POS_AUTO_DAYEND_ENABLED');
