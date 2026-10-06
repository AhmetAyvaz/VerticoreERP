-- bkz. PROGRESS.md Faz T / T4a - vitrinde havale ile verilen siparişin ödemesi kaç gün beklensin (varsayılan 3). Süre dolunca sipariş iptal, bu sürede vitrin stoğu ayrılmış sayılır.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'STORE_TRANSFER_HOLD_DAYS', 'INTEGER', '3',
       'Vitrinde havale/EFT ile verilen siparisin odemesi kac gun beklensin? Bu surede urun miktari vitrinde ayrilmis sayilir; sure dolunca siparis otomatik iptal edilir ve musteriye bildirilir.',
       true, 'Vitrin: Havale Bekleme Suresi', '', 'gun'
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'STORE_TRANSFER_HOLD_DAYS'
);
