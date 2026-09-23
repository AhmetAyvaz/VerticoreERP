-- =====================================================================
-- test.md IK-06: kullanilmayan yillik izin ucreti SGK primine tabidir (5510 m.80) ama tazminat hesabi izin
-- ucretinden SGK kesmiyordu. Izin kaleminin kesinti kirilimi ayri kolonlarda tutulur (NULL = bu duzeltmeden
-- once hesaplanmis kayit: izin kesintisi brut - net farkindan okunur, davranis degismez).
-- =====================================================================
ALTER TABLE severance_calculations ADD COLUMN IF NOT EXISTS unused_leave_sgk_employee NUMERIC(18, 2);
ALTER TABLE severance_calculations ADD COLUMN IF NOT EXISTS unused_leave_unemployment_employee NUMERIC(18, 2);
ALTER TABLE severance_calculations ADD COLUMN IF NOT EXISTS unused_leave_income_tax NUMERIC(18, 2);
ALTER TABLE severance_calculations ADD COLUMN IF NOT EXISTS unused_leave_stamp_tax NUMERIC(18, 2);
ALTER TABLE severance_calculations ADD COLUMN IF NOT EXISTS unused_leave_sgk_employer NUMERIC(18, 2);
ALTER TABLE severance_calculations ADD COLUMN IF NOT EXISTS unused_leave_unemployment_employer NUMERIC(18, 2);
