-- Bakiyeli/hareketli cari silinmez (VUK/TTK saklama); varsayılan BLOCK, pasife alma önerilir.
UPDATE system_parameters SET param_value = 'BLOCK'
WHERE param_key IN ('SALES_CUST_DELETE_WITH_BALANCE_ACTION', 'PURCH_SUPP_DELETE_WITH_BALANCE_ACTION')
  AND param_value = 'WARN_AND_ALLOW';
