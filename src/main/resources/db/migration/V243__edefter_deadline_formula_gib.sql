-- e-Defter berat yükleme son tarihi: v0-draft iskeleti (dönem sonu + 3 ay, ayın son günü) yanlıştı.
-- Doğrulanan kural (GİB e-Defter berat yükleme takvimi; NES/QNB/Nilvera 2026 tabloları):
--   aylık   : dönem ayını izleyen 4. ayın 14'ü (kurumlar) / 10'u (gelir vergisi)
--   3 aylık : çeyrek sonunu izleyen 3. ayın 14'ü / 10'u
--   son ay  : beyanname ayını izleyen ay (kurumlar +5, gelir vergisi +4)
--   son gün hafta sonu / resmi tatile denk gelirse izleyen ilk iş günü.
-- Sirküler ile verilen tek seferlik uzatmalar (ör. 2026 Ocak-Mart) bu formülde YOKTUR.
UPDATE edefter_rule_versions SET effective_to = DATE '2023-12-31'
 WHERE rule_code = 'DEADLINE_FORMULA' AND version = 'v0-draft' AND company_id IS NULL;

INSERT INTO edefter_rule_versions (company_id, rule_code, version, effective_from, value_json, source_reference)
VALUES (NULL, 'DEADLINE_FORMULA', 'v1-2026', DATE '2024-01-01',
  '{"type":"TR_EDEFTER_BERAT","monthlyMonthsAfter":4,"quarterlyMonthsAfter":3,"yearEndMonthsAfter":{"CORPORATE":5,"INDIVIDUAL":4},"dayByTaxpayer":{"CORPORATE":14,"INDIVIDUAL":10}}',
  'GIB e-Defter berat yukleme takvimi 2026 (VUK Genel Tebligi); mali musavir dogrulamasi bekliyor')
ON CONFLICT (company_id, rule_code, version) DO NOTHING;
