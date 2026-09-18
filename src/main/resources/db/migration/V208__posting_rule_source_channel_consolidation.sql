-- bkz. "Yevmiye Otomasyonu" kural temizliği - kullanıcıyla yapılan mimari değerlendirme sonucu:
-- "Peşin Satış Faturası", "Satış Faturası İptali Nakit" ve "Tevkifatli Satis Faturasi (Pesin)"
-- her biri Kaynak (STANDARD/VAN_SALES/POS) için 3 AYRI, satır-satır BİREBİR AYNI kuraldan
-- oluşuyordu (yalnızca "source" koşulu farklıydı) - motor zaten IN operatörünü destekliyor
-- (bkz. "Nakit/Havale Tahsilat" kuralındaki account_type IN [KASA,BANKA] örneği), bu yüzden
-- 3 kural yerine TEK, source IN (...) koşullu bir kurala indirgeniyor. Davranış BİREBİR AYNI
-- kalır (üç kaynak da zaten birbirini dışlıyordu, motor priority+ilk-eşleşen mantığıyla
-- çalışıyor - bkz. PostingRuleEngine#resolve) - yalnızca kural sayısı ve bakım yükü azalıyor.
-- company_id'ye göre SINIRLANMADI (isim eşleşmesiyle tüm şirketler için idempotent çalışır).

-- ═══ 1. Peşin Satış Faturası (Standart/Sıcak Satış/POS → TEK kural) ═══
UPDATE posting_rules
SET name = 'Peşin Satış Faturası',
    condition_json = '{"all": [{"field": "payment_type", "value": "CASH", "operator": "EQUALS"}, {"field": "source", "operator": "IN", "value": ["STANDARD", "VAN_SALES", "POS"]}]}'::jsonb
WHERE name = 'Peşin Satış Faturası (Standart)';

DELETE FROM posting_rule_lines WHERE posting_rule_id IN (
    SELECT id FROM posting_rules WHERE name IN ('Peşin Satış Faturası (Sıcak Satış)', 'Peşin Satış Faturası (POS)'));
DELETE FROM posting_rules WHERE name IN ('Peşin Satış Faturası (Sıcak Satış)', 'Peşin Satış Faturası (POS)');

-- ═══ 2. Satış Faturası İptali Nakit (Standart/Sıcak Satış/POS → TEK kural) ═══
UPDATE posting_rules
SET name = 'Satış Faturası İptali Nakit',
    condition_json = '{"all": [{"field": "payment_type", "value": "CASH", "operator": "EQUALS"}, {"field": "source", "operator": "IN", "value": ["STANDARD", "VAN_SALES", "POS"]}]}'::jsonb
WHERE name = 'Satış Faturası İptali Nakit (Standart)';

DELETE FROM posting_rule_lines WHERE posting_rule_id IN (
    SELECT id FROM posting_rules WHERE name IN ('Satış Faturası İptali Nakit (Sıcak Satış)', 'Satış Faturası İptali Nakit (POS)'));
DELETE FROM posting_rules WHERE name IN ('Satış Faturası İptali Nakit (Sıcak Satış)', 'Satış Faturası İptali Nakit (POS)');

-- ═══ 3. Tevkifatli Satis Faturasi (Pesin) (Standart/Sıcak Satış/POS → TEK kural) ═══
UPDATE posting_rules
SET name = 'Tevkifatli Satis Faturasi (Pesin)',
    condition_json = '{"all": [{"field": "withholding_present", "value": "true", "operator": "EQUALS"}, {"field": "payment_type", "value": "CASH", "operator": "EQUALS"}, {"field": "source", "operator": "IN", "value": ["STANDARD", "VAN_SALES", "POS"]}]}'::jsonb
WHERE name = 'Tevkifatli Satis Faturasi (Pesin) (Standart)';

DELETE FROM posting_rule_lines WHERE posting_rule_id IN (
    SELECT id FROM posting_rules WHERE name IN ('Tevkifatli Satis Faturasi (Pesin) (Sıcak Satış)', 'Tevkifatli Satis Faturasi (Pesin) (POS)'));
DELETE FROM posting_rules WHERE name IN ('Tevkifatli Satis Faturasi (Pesin) (Sıcak Satış)', 'Tevkifatli Satis Faturasi (Pesin) (POS)');
