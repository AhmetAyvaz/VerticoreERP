-- bkz. ISLETME_KURULUM_BULGULARI.md madde 28 - standart hesap planında 590 (Dönem Net Karı),
-- 591 (Dönem Net Zararı) ve 370 (Dönem Karı Vergi ve Yasal Yükümlülük Karşılığı) hesapları hiç
-- yoktu; NET_PROFIT_590/NET_LOSS_591/TAX_PROVISION_PAYABLE_370 rolleri atanamıyor, dönem sonu
-- kapanışı (7/A → 7/B, Mali Yıl Kapanışı) bloklanıyordu. Sistem referans şirketine (697, yeni
-- şirket kurulumunun kaynağı), test fixture'ına (1) ve 5 gerçek işletmeye (666-670) eklenir;
-- eksik ara sınıf (59, 37) da AccountClassifier ile TUTARLI şekilde açılır.
DO $$
DECLARE
    cid BIGINT;
BEGIN
    FOR cid IN SELECT id FROM companies WHERE id IN (1, 666, 667, 668, 669, 670, 697) LOOP
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '59') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '59', 'DÖNEM NET KARI (ZARARI)', '5', 'PASIF', 'SINIF', 'CREDIT', 'OZKAYNAK', true, false, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '590') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '590', 'DÖNEM NET KARI', '59', 'PASIF', 'ANA_HESAP', 'CREDIT', 'OZKAYNAK', true, false, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '590.01') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '590.01', 'Dönem Net Karı', '590', 'PASIF', 'ALT_HESAP', 'CREDIT', 'OZKAYNAK', true, true, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '591') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '591', 'Dönem Net Zararı (-)', '59', 'PASIF', 'ANA_HESAP', 'CREDIT', 'OZKAYNAK', true, false, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '591.01') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '591.01', 'Dönem Net Zararı (-)', '591', 'PASIF', 'ALT_HESAP', 'CREDIT', 'OZKAYNAK', true, true, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '37') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '37', 'DÖNEM KARI VERGİ VE DİĞER YASAL YÜKÜMLÜLÜK KARŞILIKLARI', '3', 'PASIF', 'SINIF', 'CREDIT', 'KV_YABANCI_KAYNAK', true, false, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '370') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '370', 'Dönem Karı Vergi ve Diğer Yasal Yükümlülük Karşılıkları', '37', 'PASIF', 'ANA_HESAP', 'CREDIT', 'KV_YABANCI_KAYNAK', true, false, false);
        END IF;
        IF NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = cid AND account_code = '370.01') THEN
            INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type,
                account_level, normal_balance, financial_statement_class, is_active, is_selectable, is_deleted)
            VALUES (cid, '370.01', 'Kurumlar/Gelir Vergisi Karşılığı', '370', 'PASIF', 'ALT_HESAP', 'CREDIT', 'KV_YABANCI_KAYNAK', true, true, false);
        END IF;

        -- bkz. AccountRole.legacyDefault - CompanyProvisioningService#seedDefaultAccountRoles ile
        -- AYNI değerler; hesap artık var olduğu için bu 3 rol de atanabilir hale gelir.
        IF NOT EXISTS (SELECT 1 FROM accounting_account_roles WHERE company_id = cid AND role_key = 'NET_PROFIT_590') THEN
            INSERT INTO accounting_account_roles (company_id, role_key, account_code) VALUES (cid, 'NET_PROFIT_590', '590.01');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM accounting_account_roles WHERE company_id = cid AND role_key = 'NET_LOSS_591') THEN
            INSERT INTO accounting_account_roles (company_id, role_key, account_code) VALUES (cid, 'NET_LOSS_591', '591.01');
        END IF;
        IF NOT EXISTS (SELECT 1 FROM accounting_account_roles WHERE company_id = cid AND role_key = 'TAX_PROVISION_PAYABLE_370') THEN
            INSERT INTO accounting_account_roles (company_id, role_key, account_code) VALUES (cid, 'TAX_PROVISION_PAYABLE_370', '370.01');
        END IF;
    END LOOP;
END $$;
