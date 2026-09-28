-- Satış faturası geriye dönük tarih sınırı (gün): arayüzde sabit 7 idi; devir yapan şirketlerin geçmiş dönem kaydı girebilmesi için parametre oldu.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'SALES_INV_MAX_BACKDATE_DAYS', 'INTEGER', '7',
       'Satış faturası formunda seçilebilecek en eski tarih (bugünden kaç gün geriye). Yasal e-Fatura/e-Arşiv düzenleme süresi 7 gündür; başka bir yazılımdan geçen (devir) şirketler geçmiş dönem kayıtlarını girmek için geçici olarak artırabilir.',
       true, 'Satış Faturası Geriye Dönük Tarih Sınırı', '', 'gün'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'SALES_INV_MAX_BACKDATE_DAYS');
