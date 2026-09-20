-- bkz. test.md MUH-05 - silinmis (is_deleted=true) veya artik var olmayan bir musteri/tedarikciye
-- isaret eden yetim account_mapping_rules satirlari (CustomerController/SupplierController
-- softDelete artik bunlari kendisi temizliyor - bkz. AccountMappingRuleService#deleteForParty).
DELETE FROM account_mapping_rules amr
 WHERE amr.party_type = 'CUSTOMER'
   AND NOT EXISTS (SELECT 1 FROM customers c WHERE c.id = amr.dimension_value_id AND c.is_deleted = false);

DELETE FROM account_mapping_rules amr
 WHERE amr.party_type = 'SUPPLIER'
   AND NOT EXISTS (SELECT 1 FROM suppliers s WHERE s.id = amr.dimension_value_id AND s.is_deleted = false);
