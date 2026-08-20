-- =====================================================================
-- SERP Faz 1 - docs/ui-patterns.md SS2 (Parametrik Silme Kurali).
-- Bagli hareketi (fatura, bakiye, stok hareketi) olan bir kaydin
-- silinmesi bu parametrelere gore kontrol edilir: BLOCK / WARN_AND_ALLOW
-- / ALLOW. Varsayilan WARN_AND_ALLOW - diger *_ACTION/*_POLICY
-- parametrelerinde oldugu gibi (bkz. V6) asiri kisitlayici olmayan
-- ama sessizce de gecistirmeyen orta yol.
-- =====================================================================

INSERT INTO system_parameters (company_id, param_key, param_value, data_type, module, description, is_active_logic) VALUES
    (1, 'SALES_CUST_DELETE_WITH_BALANCE_ACTION', 'WARN_AND_ALLOW', 'ENUM', 'SALES', 'Bakiyesi/faturasi olan musteri silinmek istendiginde: BLOCK, WARN_AND_ALLOW, ALLOW', true),
    (1, 'PURCH_SUPP_DELETE_WITH_BALANCE_ACTION', 'WARN_AND_ALLOW', 'ENUM', 'PURCHASE', 'Bakiyesi/faturasi olan tedarikci silinmek istendiginde: BLOCK, WARN_AND_ALLOW, ALLOW', true),
    (1, 'INV_PRODUCT_DELETE_WITH_MOVEMENT_ACTION', 'WARN_AND_ALLOW', 'ENUM', 'INVENTORY', 'Stok hareketi olan urun silinmek istendiginde: BLOCK, WARN_AND_ALLOW, ALLOW', true)
ON CONFLICT (company_id, param_key) DO NOTHING;
