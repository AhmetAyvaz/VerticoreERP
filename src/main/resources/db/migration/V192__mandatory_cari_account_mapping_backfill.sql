-- bkz. "Hesap Eşleştirme Kuralları" Faz 2 - artık her müşteri/tedarikçi için bir hesap
-- eşleştirmesi ZORUNLU. Halihazırda eşleştirmesi olmayan her cari, varsayılan kodla
-- (120.01/320.01 - CustomerOverrideAccountTokenStrategy/SupplierOverrideAccountTokenStrategy'deki
-- BASE_ACCOUNT_CODE sabitleriyle birebir aynı) seed edilir. NOT EXISTS ile zaten bir eşleştirmesi
-- olan cariler (ör. 120.02 gibi özel bir hesaba bağlı olanlar) ASLA ezilmez.

INSERT INTO account_mapping_rules
    (company_id, party_type, dimension_type, dimension_value_id, target_account_code, is_active)
SELECT c.company_id, 'CUSTOMER', 'CARI', c.id, '120.01', true
FROM customers c
WHERE c.is_deleted = false
  AND NOT EXISTS (
      SELECT 1 FROM account_mapping_rules r
      WHERE r.company_id = c.company_id AND r.party_type = 'CUSTOMER'
        AND r.dimension_type = 'CARI' AND r.dimension_value_id = c.id);

INSERT INTO account_mapping_rules
    (company_id, party_type, dimension_type, dimension_value_id, target_account_code, is_active)
SELECT s.company_id, 'SUPPLIER', 'CARI', s.id, '320.01', true
FROM suppliers s
WHERE s.is_deleted = false
  AND NOT EXISTS (
      SELECT 1 FROM account_mapping_rules r
      WHERE r.company_id = s.company_id AND r.party_type = 'SUPPLIER'
        AND r.dimension_type = 'CARI' AND r.dimension_value_id = s.id);
