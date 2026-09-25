-- 2. plan: sabit limit/carpanlar Kontrol Paneli parametresi oldu (varsayilanlar eski sabitlerle ayni).
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, v.m, v.k, v.t, v.val, v.d, true, v.title, '', v.unit
FROM companies c
CROSS JOIN (VALUES
    ('HR', 'HR_OVERTIME_RATE_50', 'DECIMAL', '1.5', 'Yasal parametre: fazla çalışma saat ücreti = normal saat ücreti × bu çarpan (4857 sayılı İş Kanunu m.41: %50 zam → 1,5).', 'Fazla Mesai Çarpanı (%50 zamlı)', 'kat'),
    ('HR', 'HR_OVERTIME_RATE_100', 'DECIMAL', '2.0', 'Yasal parametre: %100 zamlı (ör. genel tatil çalışması, İş Kanunu m.47) saat ücreti çarpanı; varsayılan 2,0.', 'Fazla Mesai Çarpanı (%100 zamlı)', 'kat'),
    ('SYSTEM', 'SYS_UPLOAD_MAX_MB', 'INTEGER', '10', 'Personel belgesi ve sipariş eki gibi yüklemelerde izin verilen en büyük dosya boyutu.', 'Dosya Yükleme Üst Sınırı', 'MB'),
    ('SYSTEM', 'SYS_UPLOAD_ALLOWED_EXTENSIONS', 'STRING', 'pdf,png,jpg,jpeg,gif,txt,csv,doc,docx,xls,xlsx,odt,ods', 'Yüklemede kabul edilen uzantılar (virgülle). Çalıştırılabilir/aktif içerik uzantıları (exe, html, svg, js, php…) buraya yazılsa da HER ZAMAN reddedilir.', 'İzinli Dosya Uzantıları', ''),
    ('SALES', 'PRICING_CAMPAIGN_DEFAULT_MONTHS', 'INTEGER', '1', 'Bitiş tarihi girilmeyen kampanya, başlangıçtan itibaren bu kadar ay sürer.', 'Kampanya Varsayılan Süresi', 'ay'),
    ('PURCHASE', 'EDOC_INBOX_LOOKBACK_DAYS', 'INTEGER', '30', 'Gelen e-belge kutusu ilk taramada (başlangıç tarihi verilmediğinde) kaç gün geriye bakılacağı.', 'Gelen Kutusu Geriye Dönük Tarama', 'gün'),
    ('EDEFTER', 'EDEFTER_STUCK_JOB_MINUTES', 'INTEGER', '30', 'Çalışıyor durumunda bu süreden uzun kalan e-Defter işi takılı sayılıp Başarısız yapılır.', 'Takılı İş Zaman Aşımı', 'dakika')
) AS v(m, k, t, val, d, title, unit)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k);
