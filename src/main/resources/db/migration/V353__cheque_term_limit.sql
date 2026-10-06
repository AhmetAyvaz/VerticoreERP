-- bkz. PROGRESS.md Faz T / T6b - carinin vitrinde verebileceği çek/senetlerin azami ORTALAMA vadesi (gün; boş = sınırsız) ve ortalamanın hesap yöntemi.
ALTER TABLE customers ADD COLUMN max_cheque_term_days INTEGER CHECK (max_cheque_term_days IS NULL OR max_cheque_term_days > 0);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'STORE_CHEQUE_TERM_METHOD', 'ENUM', 'WEIGHTED',
       'Bayi vitrinde birden cok cek/senet verdiginde ortalama vade nasil hesaplansin? WEIGHTED = tutarla agirlikli, SIMPLE = evrak sayisina gore basit ortalama. Carinin azami ortalama vadesiyle karsilastirilir.',
       true, 'Vitrin: Cek/Senet Ortalama Vade Yontemi', 'WEIGHTED,SIMPLE', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'STORE_CHEQUE_TERM_METHOD'
);
