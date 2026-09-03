-- bkz. PROGRESS madde 132 FAZ A / test_audit_results.md [TC-BORDRO-001/002/005/008/011/017] +
-- [TC-PUANTAJ-001] - Yasal Bordro Motoru (brütten hesap) + Puantaj + Kıdem/İhbar Tazminatı.

-- ═══ 1. EMPLOYEE — özlük / bordro alanları ═══
ALTER TABLE employees ADD COLUMN IF NOT EXISTS salary_type        VARCHAR(10) NOT NULL DEFAULT 'NET'; -- GROSS | NET
ALTER TABLE employees ADD COLUMN IF NOT EXISTS gross_salary       NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS disability_degree   INT NOT NULL DEFAULT 0;  -- 0=yok, 1/2/3. derece
ALTER TABLE employees ADD COLUMN IF NOT EXISTS sgk_registration_no VARCHAR(30);
ALTER TABLE employees ADD COLUMN IF NOT EXISTS occupation_code     VARCHAR(10);             -- ISCO-08 (APHB zorunlu)
ALTER TABLE employees ADD COLUMN IF NOT EXISTS marital_status      VARCHAR(10);             -- EVLI | BEKAR
ALTER TABLE employees ADD COLUMN IF NOT EXISTS child_count         INT NOT NULL DEFAULT 0;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS spouse_working      BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS birth_date          DATE;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS gender              VARCHAR(1);              -- E | K
ALTER TABLE employees ADD COLUMN IF NOT EXISTS bes_status          VARCHAR(10) NOT NULL DEFAULT 'HARIC'; -- DAHIL | CAYDI | HARIC
ALTER TABLE employees ADD COLUMN IF NOT EXISTS private_pension_rate NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS cost_center_code    VARCHAR(20);             -- 770 vs 720 vs 730 ayrımı
ALTER TABLE employees ADD COLUMN IF NOT EXISTS meal_allowance_daily NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS transport_allowance_daily NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE employees ADD COLUMN IF NOT EXISTS sgk_incentive_code  VARCHAR(10);             -- 5510 / 6111 / 7103 vb.
ALTER TABLE employees ADD COLUMN IF NOT EXISTS sgk_exit_code       VARCHAR(5);              -- SGK işten ayrılış nedeni

-- ═══ 2. PAYROLL_LINE — yasal bileşenler ═══
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS gross_salary               NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS sgk_employee               NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS unemployment_employee      NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS unemployment_employer      NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS income_tax_base            NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS income_tax_base_cumulative NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS income_tax                 NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS stamp_tax                  NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS minwage_income_tax_exemption NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS minwage_stamp_tax_exemption  NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS disability_deduction       NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS bes_deduction              NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS garnishment_deduction      NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS private_insurance_deduction NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS meal_allowance             NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS transport_allowance        NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS bonus                      NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS sgk_incentive_amount       NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS worked_days                NUMERIC(5,2) NOT NULL DEFAULT 30;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS missing_days               NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS missing_day_reason_code    VARCHAR(5);
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS overtime_50_hours          NUMERIC(8,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS overtime_100_hours         NUMERIC(8,2) NOT NULL DEFAULT 0;
ALTER TABLE payroll_lines ADD COLUMN IF NOT EXISTS overtime_amount            NUMERIC(18,2) NOT NULL DEFAULT 0;

-- ═══ 3. PUANTAJ (aylık devam cetveli) ═══
CREATE TABLE IF NOT EXISTS payroll_attendance (
    id                BIGSERIAL PRIMARY KEY,
    company_id        BIGINT      NOT NULL,
    payroll_period_id BIGINT      NOT NULL,
    employee_id       BIGINT      NOT NULL,
    work_day          DATE        NOT NULL,
    status_code       VARCHAR(5)  NOT NULL DEFAULT 'N',   -- N=normal, I=izinli(ücretli), U=ücretsiz, R=raporlu, T=tatil, X=devamsız
    sgk_absence_code  VARCHAR(5),                          -- eksik gün nedeni (01/03/04/05/...)
    normal_hours      NUMERIC(6,2) NOT NULL DEFAULT 0,
    ot50_hours        NUMERIC(6,2) NOT NULL DEFAULT 0,
    ot100_hours       NUMERIC(6,2) NOT NULL DEFAULT 0,
    night_hours       NUMERIC(6,2) NOT NULL DEFAULT 0,
    note              VARCHAR(200),
    UNIQUE (company_id, payroll_period_id, employee_id, work_day)
);
CREATE INDEX IF NOT EXISTS ix_payroll_attendance_period ON payroll_attendance (company_id, payroll_period_id);

-- SGK eksik gün neden kodları (referans)
CREATE TABLE IF NOT EXISTS sgk_absence_reasons (
    id         BIGSERIAL PRIMARY KEY,
    company_id BIGINT      NOT NULL,
    code       VARCHAR(5)  NOT NULL,
    name       VARCHAR(200) NOT NULL,
    is_active  BOOLEAN     NOT NULL DEFAULT TRUE
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_sgk_absence_reasons_company_code ON sgk_absence_reasons (company_id, code);
INSERT INTO sgk_absence_reasons (company_id, code, name)
SELECT c.id, v.code, v.name FROM companies c CROSS JOIN (VALUES
    ('01','İstirahat'),
    ('03','Disiplin cezası'),
    ('04','Gözaltına alınma'),
    ('05','Tutukluluk'),
    ('06','Kısmi istihdam'),
    ('07','Puantaj kayıtları'),
    ('08','Grev'),
    ('09','Lokavt'),
    ('10','Genel hayatı etkileyen olaylar'),
    ('11','Doğal afet'),
    ('12','Birden fazla neden'),
    ('13','Diğer nedenler'),
    ('15','Devamsızlık'),
    ('16','Fesih tarihinde çalışmamış'),
    ('17','Ev hizmetlerinde 30 günden az çalışma'),
    ('18','Yarım çalışma (analık/doğum sonrası)'),
    ('21','Diğer ücretsiz izin'),
    ('22','5510 Ek 10. madde kapsamında'),
    ('23','Yol izni (yıllık izinle birlikte)'),
    ('24','Ücretsiz doğum izni'),
    ('25','Ücretsiz yol izni'),
    ('26','Diğer'),
    ('27','Kısa çalışma ödeneği'),
    ('28','Pandemi ücretsiz izin (4857 geçici 10)')
) AS v(code, name)
WHERE NOT EXISTS (SELECT 1 FROM sgk_absence_reasons s WHERE s.company_id=c.id AND s.code=v.code);

-- ═══ 4. KIDEM / İHBAR TAZMİNATI ═══
CREATE TABLE IF NOT EXISTS severance_calculations (
    id                  BIGSERIAL PRIMARY KEY,
    company_id          BIGINT      NOT NULL,
    employee_id         BIGINT      NOT NULL,
    calc_date           DATE        NOT NULL,
    hire_date           DATE        NOT NULL,
    exit_date           DATE        NOT NULL,
    exit_reason         VARCHAR(50),
    service_years       INT         NOT NULL DEFAULT 0,
    service_months      INT         NOT NULL DEFAULT 0,
    service_days        INT         NOT NULL DEFAULT 0,
    gross_wage_base     NUMERIC(18,2) NOT NULL DEFAULT 0,   -- giydirilmiş brüt (aylık)
    daily_wage          NUMERIC(18,2) NOT NULL DEFAULT 0,
    severance_ceiling   NUMERIC(18,2) NOT NULL DEFAULT 0,
    severance_gross     NUMERIC(18,2) NOT NULL DEFAULT 0,
    severance_stamp_tax NUMERIC(18,2) NOT NULL DEFAULT 0,
    severance_net       NUMERIC(18,2) NOT NULL DEFAULT 0,
    notice_weeks        INT         NOT NULL DEFAULT 0,
    notice_gross        NUMERIC(18,2) NOT NULL DEFAULT 0,
    notice_income_tax   NUMERIC(18,2) NOT NULL DEFAULT 0,
    notice_stamp_tax    NUMERIC(18,2) NOT NULL DEFAULT 0,
    notice_net          NUMERIC(18,2) NOT NULL DEFAULT 0,
    unused_leave_days   INT         NOT NULL DEFAULT 0,
    unused_leave_gross  NUMERIC(18,2) NOT NULL DEFAULT 0,
    unused_leave_net    NUMERIC(18,2) NOT NULL DEFAULT 0,
    total_net           NUMERIC(18,2) NOT NULL DEFAULT 0,
    posted_journal_entry_id BIGINT,
    status              VARCHAR(20) NOT NULL DEFAULT 'DRAFT',  -- DRAFT | POSTED
    created_at          TIMESTAMP   NOT NULL DEFAULT now(),
    created_by          BIGINT
);
CREATE INDEX IF NOT EXISTS ix_severance_calc_employee ON severance_calculations (company_id, employee_id);

-- Kıdem/ihbar tazminatı yevmiye kuralı (giydirilmiş brüt üzerinden karşılık + ödeme)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'SEVERANCE_POSTED', NULL, 10, true, 'Kidem/Ihbar Tazminati Tahakkuku'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='SEVERANCE_POSTED');
INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('770.10','DEBIT','NET_TOTAL',1),     -- toplam tazminat gideri (giydirilmiş)
    ('335.01','CREDIT','GRAND_TOTAL',2),  -- personele ödenecek net
    ('360.01','CREDIT','COST_TOTAL',3)    -- ödenecek damga + gelir vergisi (ihbar/izin)
) AS x(acc, side, basis, ord)
WHERE r.event_type='SEVERANCE_POSTED'
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_active, is_selectable)
SELECT c.id, '770.10', 'Kidem/Ihbar Tazminati Gideri', '770',
       (SELECT account_type FROM chart_of_accounts WHERE company_id=c.id AND account_code='770'), 'ALT_HESAP', 'DEBIT', true, true
FROM companies c
WHERE EXISTS (SELECT 1 FROM chart_of_accounts x WHERE x.company_id=c.id AND x.account_code='770')
  AND NOT EXISTS (SELECT 1 FROM chart_of_accounts x WHERE x.company_id=c.id AND x.account_code='770.10');

-- ═══ 5. YIL-BAZLI BORDRO PARAMETRELERİ ═══
CREATE TABLE IF NOT EXISTS payroll_parameter_versions (
    id           BIGSERIAL PRIMARY KEY,
    company_id   BIGINT      NOT NULL,
    param_key    VARCHAR(60) NOT NULL,
    valid_from   DATE        NOT NULL,
    param_value  VARCHAR(300) NOT NULL,
    note         VARCHAR(200)
);
CREATE INDEX IF NOT EXISTS ix_payroll_param_versions ON payroll_parameter_versions (company_id, param_key, valid_from);

-- 2024 (2. yarı) ve 2025 asgari ücret + oran/tutar setleri
INSERT INTO payroll_parameter_versions (company_id, param_key, valid_from, param_value, note)
SELECT c.id, v.k, v.d::date, v.val, v.note FROM companies c CROSS JOIN (VALUES
    ('HR_MIN_WAGE_GROSS',            '2024-01-01', '20002.50', '2024 asgari ücret brüt'),
    ('HR_MIN_WAGE_GROSS',            '2025-01-01', '26005.50', '2025 asgari ücret brüt'),
    ('HR_SGK_CEILING',               '2024-01-01', '150018.90', '2024 SGK tavanı (7.5 × asgari)'),
    ('HR_SGK_CEILING',               '2025-01-01', '195041.40', '2025 SGK tavanı'),
    ('HR_SGK_EMPLOYEE_RATE',         '2024-01-01', '14',        'SGK işçi payı %'),
    ('HR_UNEMPLOYMENT_EMPLOYEE_RATE','2024-01-01', '1',         'İşsizlik işçi payı %'),
    ('HR_SGK_EMPLOYER_RATE',         '2024-01-01', '20.75',     'SGK işveren payı % (kısa vade dahil ~%22.75 - burada MPHB)'),
    ('HR_UNEMPLOYMENT_EMPLOYER_RATE','2024-01-01', '2',         'İşsizlik işveren payı %'),
    ('HR_STAMP_TAX_RATE',            '2024-01-01', '0.759',     'Damga vergisi %'),
    ('HR_INCOME_TAX_BRACKETS',       '2024-01-01', '110000:15,230000:20,870000:27,3000000:35,999999999:40', '2024 GV dilimleri (yıllık kümülatif)'),
    ('HR_INCOME_TAX_BRACKETS',       '2025-01-01', '158000:15,330000:20,1200000:27,4300000:35,999999999:40', '2025 GV dilimleri'),
    ('HR_DISABILITY_DEDUCTION_1',    '2024-01-01', '6900',      '1. derece engellilik indirimi (aylık)'),
    ('HR_DISABILITY_DEDUCTION_2',    '2024-01-01', '4000',      '2. derece'),
    ('HR_DISABILITY_DEDUCTION_3',    '2024-01-01', '1700',      '3. derece'),
    ('HR_BES_RATE',                  '2024-01-01', '3',         'BES otomatik katılım kesinti oranı %'),
    ('HR_SEVERANCE_CEILING',         '2024-07-01', '41828.42',  'Kıdem tazminatı tavanı 2024/H2'),
    ('HR_SEVERANCE_CEILING',         '2025-01-01', '46655.43',  'Kıdem tazminatı tavanı 2025/H1')
) AS v(k, d, val, note)
WHERE NOT EXISTS (SELECT 1 FROM payroll_parameter_versions p WHERE p.company_id=c.id AND p.param_key=v.k AND p.valid_from=v.d::date);

-- INV_TRACK_SERIAL_LOT_NUMBER / INV_VALUATION_METHOD gibi ölü parametreleri madde 132'nin
-- ilgili fazlarında canlandırıyoruz; burada yalnızca HR yıl-bazlı parametre altyapısı kuruldu.
