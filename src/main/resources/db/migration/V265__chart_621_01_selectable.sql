-- V264 621.01'in seviyesini tamamladi ama is_selectable V44'te false kalmisti: yevmiye fisinde "Alt Hesap degil" hatasi veriyordu.
UPDATE chart_of_accounts SET is_selectable = true
WHERE account_code = '621.01' AND account_level = 'ALT_HESAP' AND NOT is_deleted;
