-- bkz. PROGRESS madde 135 BÖLÜM D / test_audit_results.md
-- [TC-BORDRO-012/013] yemek/yol yardımı + prim/ikramiye motor bağlantısı
-- [TC-BORDRO-014] SGK teşvikleri
-- [TC-OZLUK-001] personel kartı SGK sicil / meslek kodu / masraf merkezi (DTO/UI'ya bağlama)
-- [TC-OZLUK-021] bordro parametrelerinin yıl-bazlı versiyonlanması kapsam genişletme
-- [TC-PUANTAJ-006/007] izin hak ediş motoru + yasal izin türü kural tablosu

-- ═══ 1. İZİN TÜRÜ KURALLARI (yasal gün / hak ediş) ═══
CREATE TABLE IF NOT EXISTS leave_type_rules (
    id                     BIGSERIAL PRIMARY KEY,
    company_id             BIGINT       NOT NULL,
    leave_type             VARCHAR(30)  NOT NULL,   -- YILLIK / EVLILIK / OLUM / DOGUM / SUT / REFAKAT / MAZERET / UCRETSIZ / HASTALIK_RAPORU
    label                  VARCHAR(100) NOT NULL,
    statutory_days         NUMERIC(5,1),            -- yasal üst sınır (NULL = sınırsız / hesaplanan)
    is_paid                BOOLEAN      NOT NULL DEFAULT TRUE,
    affects_annual_balance BOOLEAN      NOT NULL DEFAULT FALSE,   -- yıllık izin bakiyesinden düşer mi
    deducts_sgk_day        BOOLEAN      NOT NULL DEFAULT FALSE,   -- SGK eksik gün doğurur mu
    max_days_per_year      NUMERIC(5,1),            -- yıllık kullanım tavanı (NULL = yok)
    gender_restriction     VARCHAR(1),              -- E / K / NULL
    note                   VARCHAR(200),
    is_active              BOOLEAN      NOT NULL DEFAULT TRUE,
    UNIQUE (company_id, leave_type)
);
CREATE INDEX IF NOT EXISTS ix_leave_type_rules_company ON leave_type_rules (company_id);

INSERT INTO leave_type_rules
    (company_id, leave_type, label, statutory_days, is_paid, affects_annual_balance, deducts_sgk_day, max_days_per_year, gender_restriction, note)
SELECT c.id, v.lt, v.lbl, v.sd, v.paid, v.aab, v.sgk, v.mx, v.g, v.nt FROM companies c CROSS JOIN (VALUES
    ('YILLIK',          'Yıllık Ücretli İzin',        NULL::numeric, TRUE,  TRUE,  FALSE, NULL::numeric, NULL, '4857/53 - kıdeme göre 14/20/26; 18 yaş altı & 50 yaş üstü en az 20'),
    ('EVLILIK',         'Evlilik İzni',               3,   TRUE,  FALSE, FALSE, 3,    NULL, '4857 Ek 2 - evlenme'),
    ('OLUM',            'Ölüm İzni',                  3,   TRUE,  FALSE, FALSE, NULL, NULL, '4857 Ek 2 - ana/baba/eş/kardeş/çocuk'),
    ('DOGUM',           'Babalık (Doğum) İzni',       5,   TRUE,  FALSE, FALSE, NULL, 'E',  '4857 Ek 2 - eşi doğum yapan işçi'),
    ('SUT',             'Süt İzni',                   NULL, TRUE,  FALSE, FALSE, NULL, 'K',  '4857/74 - 1 yaşına kadar günde 1,5 saat'),
    ('REFAKAT',         'Refakat İzni',               10,  TRUE,  FALSE, FALSE, 10,   NULL, 'SGK raporlu refakat - iş kanunu mazeret'),
    ('MAZERET',         'Mazeret İzni',               NULL, TRUE,  FALSE, FALSE, NULL, NULL, 'İşveren takdiri'),
    ('ENGELLI_COCUK',   'Engelli Çocuk İzni',         10,  TRUE,  FALSE, FALSE, 10,   NULL, '4857 Ek 2 - en az %70 engelli çocuk tedavisi'),
    ('UCRETSIZ',        'Ücretsiz İzin',              NULL, FALSE, FALSE, TRUE,  NULL, NULL, 'SGK eksik gün (21/25 kodu)'),
    ('HASTALIK_RAPORU', 'Hastalık Raporu (İstirahat)', NULL, FALSE, FALSE, TRUE,  NULL, NULL, 'SGK istirahat - ilk 2 gün ödenmez (01 kodu)')
) AS v(lt, lbl, sd, paid, aab, sgk, mx, g, nt)
WHERE NOT EXISTS (SELECT 1 FROM leave_type_rules r WHERE r.company_id=c.id AND r.leave_type=v.lt);

-- ═══ 2. YIL-BAZLI HR PARAMETRELERİ — kapsam genişletme (yemek/yol istisnası, teşvik oranları) ═══
INSERT INTO payroll_parameter_versions (company_id, param_key, valid_from, param_value, note)
SELECT c.id, v.k, v.d::date, v.val, v.note FROM companies c CROSS JOIN (VALUES
    ('HR_MEAL_EXEMPT_DAILY',       '2024-01-01', '170.00',  'Yemek yardımı nakit günlük GV/SGK istisnası 2024'),
    ('HR_MEAL_EXEMPT_DAILY',       '2025-01-01', '240.00',  'Yemek yardımı nakit günlük istisna 2025'),
    ('HR_TRANSPORT_EXEMPT_DAILY',  '2024-01-01', '88.00',   'Yol yardımı günlük GV istisnası 2024'),
    ('HR_TRANSPORT_EXEMPT_DAILY',  '2025-01-01', '126.00',  'Yol yardımı günlük istisna 2025'),
    ('HR_SGK_INCENTIVE_5510_RATE', '2024-01-01', '5',       '5510/81-ı 5 puanlık işveren SGK indirimi %'),
    ('HR_SGK_INCENTIVE_6111_RATE', '2024-01-01', '5',       '6111 ilave istihdam - varsayılan işveren SGK indirimi %'),
    ('HR_SGK_INCENTIVE_7103_RATE', '2024-01-01', '5',       '7103 ilave istihdam teşviki - varsayılan indirim %'),
    ('HR_SGK_INCENTIVE_DEFAULT_RATE','2024-01-01','5',       'Tanımsız teşvik kodu için varsayılan işveren SGK indirimi %')
) AS v(k, d, val, note)
WHERE NOT EXISTS (SELECT 1 FROM payroll_parameter_versions p WHERE p.company_id=c.id AND p.param_key=v.k AND p.valid_from=v.d::date);

-- SystemParameter fallback (yıl-bazlı tablo boşsa)
INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'HR', v.k, 'DECIMAL', v.val, v.note, true, v.title, '', v.unit FROM companies c CROSS JOIN (VALUES
    ('HR_MEAL_EXEMPT_DAILY',        '240.00', 'Yemek yardımı nakit günlük GV/SGK istisnası (yıl-bazlı tablo boşsa).', 'Yemek Yardımı Günlük İstisna', 'TL'),
    ('HR_TRANSPORT_EXEMPT_DAILY',   '126.00', 'Yol yardımı günlük GV istisnası (yıl-bazlı tablo boşsa).', 'Yol Yardımı Günlük İstisna', 'TL'),
    ('HR_SGK_INCENTIVE_DEFAULT_RATE','5',     'SGK teşviki için varsayılan işveren SGK indirim oranı.', 'SGK Teşviki Varsayılan Oran', '%')
) AS v(k, val, note, title, unit)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters s WHERE s.company_id=c.id AND s.param_key=v.k);
