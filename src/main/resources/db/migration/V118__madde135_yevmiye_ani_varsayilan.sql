-- bkz. PROGRESS madde 135 / test_audit_results.md [TC-MIZAN-003] - Satış Faturası yevmiye anı
-- varsayılanı ON_CONFIRM → ON_APPROVE (yardımcı defter = büyük defter senkron; APPROVED+PENDING
-- penceresinde 120 ALICILAR'ın mizanda görünmemesi sorunu). Yalnızca seed değerinde kalmış
-- (kullanıcının BİLİNÇLİ değiştirmediği) satırlar güncellenir.

UPDATE system_parameters
SET param_value = 'ON_APPROVE'
WHERE param_key = 'SALES_INV_JOURNAL_MOMENT' AND param_value = 'ON_CONFIRM';

UPDATE system_parameters
SET description = 'Satış Faturası yevmiye fişinin kesildiği an: ON_APPROVE (varsayılan - onay anında; yardımcı defter/cari = büyük defter/120 senkron) veya ON_CONFIRM (GİB Onaylandı anında). e-Arşiv/kağıt faturada GİB onay adımı olmadığından her koşulda ON_APPROVE gibi davranılır.'
WHERE param_key = 'SALES_INV_JOURNAL_MOMENT';
