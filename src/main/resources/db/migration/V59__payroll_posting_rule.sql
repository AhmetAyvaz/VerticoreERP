-- bkz. AUDIT_REPORT.md bulgu 1.3/2.2 - "Bordro (Payroll) Postalaması Kilitli Dönem Korumasını
-- ve Parametrik Hesap Planını Tamamen Bypass Ediyor". PayrollService.postToFinance() artık
-- (diğer TÜM modüller gibi) PostingRuleEngine üzerinden postalıyor - hesap kodları burada,
-- Kontrol Paneli'nden yönetilebilir hale geldi (eskiden Java kaynak kodunda sabitti).
--
-- PostingContext'in 4 genel tutar alanı (netTotal/vatTotal/grandTotal/costTotal), bordronun
-- 4 bağımsız tutarını (işveren maliyeti/SGK/net ödenecek/vergi) taşımak için BİLİNÇLİ olarak
-- yeniden kullanılır (bkz. PayrollService#postToFinance yorumu) - yeni bir AmountBasis
-- enum'u eklemek yerine (4 sabit "genel" tutar zaten motorun desteklediği tek şekil).

INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
VALUES (1, 'HR_PAYROLL_POSTED', NULL, 10, true, 'Toplu Maaş Tahakkuk Fişi');

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT id, '770.01', 'DEBIT', 'NET_TOTAL', 1 FROM posting_rules WHERE company_id = 1 AND event_type = 'HR_PAYROLL_POSTED'
UNION ALL
SELECT id, '335.01', 'CREDIT', 'GRAND_TOTAL', 2 FROM posting_rules WHERE company_id = 1 AND event_type = 'HR_PAYROLL_POSTED'
UNION ALL
SELECT id, '361.01', 'CREDIT', 'VAT_TOTAL', 3 FROM posting_rules WHERE company_id = 1 AND event_type = 'HR_PAYROLL_POSTED'
UNION ALL
SELECT id, '360.01', 'CREDIT', 'COST_TOTAL', 4 FROM posting_rules WHERE company_id = 1 AND event_type = 'HR_PAYROLL_POSTED';
