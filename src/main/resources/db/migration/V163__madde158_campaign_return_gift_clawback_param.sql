-- bkz. PROGRESS madde 158 F7 (spec §3 S10) - kısmi iade bir BUY_X_GET_Y kampanyasının alım
-- eşiğinin altına düşürdüğünde hediye ürünün otomatik ücretlendirilip ücretlendirilmeyeceği.
-- false (varsayılan) = yalnızca Fiyat İz Kayıtları'na uyarı; true = güncel hediye değeri cariye borç.
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description,
                               is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'SALES', 'CAMPAIGN_RETURN_GIFT_CLAWBACK', 'BOOLEAN', 'false',
       'Kismi iade bir BUY_X_GET_Y kampanyasinin alim esiginin altina dusuruyorsa, hediye urunun guncel satis degeri otomatik olarak cariye borc yazilsin mi? false = yalnizca Fiyat Iz Kayitlari''na uyari (varsayilan).',
       true, 'Iadede Kampanya Hediyesi Otomatik Ucretlendirilsin mi?', '', ''
FROM companies c
WHERE NOT EXISTS (
    SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = 'CAMPAIGN_RETURN_GIFT_CLAWBACK'
);
