-- =====================================================================
-- Mizan "dengeli: false" hatasinin kok nedeni (dev verisinde 621.01 STMM borcu toplamlara girmiyordu):
-- V44, 621.01'i account_level/normal_balance/is_selectable OLMADAN ve olmayan ust hesap (621) ile ekledi;
-- mizan denkligi yalnizca ALT_HESAP seviyeli yapraklardan toplandigi icin bu satir disarida kaldi.
-- (1) Seviyesiz nokta-kodlu alt hesaplar tamamlanir.
-- (2) Alt hesabi olup ust hesabi hesap planinda bulunmayan ana hesap/sinif satirlari eklenir
--     (Tekdüzen Hesap Plani adlariyla); ozellikler (tur, bakiye yonu, tablo sinifi) cocuk satirdan alinir.
-- Yalnizca EKSIK olan sirket satirlarina dokunur; mevcut hesap ve bakiyeler degismez.
-- =====================================================================

UPDATE chart_of_accounts
SET account_level = 'ALT_HESAP',
    is_selectable = COALESCE(is_selectable, true),
    normal_balance = COALESCE(normal_balance, CASE WHEN account_type IN ('AKTIF', 'GIDER') THEN 'DEBIT' ELSE 'CREDIT' END)
WHERE account_level IS NULL AND account_code LIKE '%.%' AND NOT is_deleted;

-- Ana hesaplar (3 hane) once, sinif (2 hane) sonra: sinif satiri yeni eklenen ana hesabin cocugundan tur/yon alir.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, is_active,
                               account_level, normal_balance, financial_statement_class, is_selectable, is_deleted)
SELECT DISTINCT ON (c.company_id, p.code) c.company_id, p.code, p.name, p.parent, c.account_type, true,
       'ANA_HESAP', c.normal_balance, c.financial_statement_class, false, false
FROM chart_of_accounts c
JOIN (VALUES
    ('621', 'SATILAN TICARI MALLAR MALIYETI (-)', '62'),
    ('770', 'GENEL YONETIM GIDERLERI', '77'),
    ('771', 'GENEL YONETIM GIDERLERI YANSITMA HESABI', '77'),
    ('360', 'ODENECEK VERGI VE FONLAR', '36'),
    ('361', 'ODENECEK SOSYAL GUVENLIK KESINTILERI', '36'),
    ('103', 'VERILEN CEKLER VE ODEME EMIRLERI (-)', '10'),
    ('121', 'ALACAK SENETLERI', '12'),
    ('197', 'SAYIM VE TESELLUM NOKSANLARI', '19'),
    ('397', 'SAYIM VE TESELLUM FAZLALARI', '39')
) AS p(code, name, parent) ON c.parent_code = p.code
WHERE NOT c.is_deleted
  AND NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.company_id AND a.account_code = p.code)
ORDER BY c.company_id, p.code, c.account_code;

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, is_active,
                               account_level, normal_balance, financial_statement_class, is_selectable, is_deleted)
SELECT DISTINCT ON (c.company_id, p.code) c.company_id, p.code, p.name, p.parent, c.account_type, true,
       'SINIF', c.normal_balance, c.financial_statement_class, false, false
FROM chart_of_accounts c
JOIN (VALUES
    ('62', 'SATISLARIN MALIYETI (-)', '6'),
    ('77', 'GENEL YONETIM GIDERLERI', '7'),
    ('36', 'ODENECEK VERGI VE DIGER YUKUMLULUKLER', '3'),
    ('50', 'ODENMIS SERMAYE', '5')
) AS p(code, name, parent) ON c.parent_code = p.code
WHERE NOT c.is_deleted
  AND NOT EXISTS (SELECT 1 FROM chart_of_accounts a WHERE a.company_id = c.company_id AND a.account_code = p.code)
ORDER BY c.company_id, p.code, c.account_code;
