-- bkz. "İNSAN KAYNAKLARI (HR) MODÜLÜ UI/UX VE REFACTORING GELİŞTİRME SPESİFİKASYONU" master
-- prompt - sıfırdan İK modülü: Personel, İzin Talepleri, Bordro (Dönem+Satır), Resmi Tatil
-- takvimi (izin gün netlemesi için) ve Personel Dosya Eki (Attachment) tabloları.

CREATE TABLE employees (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    employee_no VARCHAR(30) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    tckn VARCHAR(11),
    iban VARCHAR(34),
    department VARCHAR(100),
    job_title VARCHAR(100),
    employment_type VARCHAR(20) NOT NULL DEFAULT 'TAM_ZAMANLI',
    hire_date DATE NOT NULL,
    termination_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    base_net_salary NUMERIC(18,2) NOT NULL DEFAULT 0,
    phone VARCHAR(30),
    email VARCHAR(150),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (company_id, employee_no)
);

CREATE TABLE public_holidays (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    holiday_date DATE NOT NULL,
    name VARCHAR(150) NOT NULL,
    UNIQUE (company_id, holiday_date)
);

CREATE TABLE leave_requests (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    employee_id BIGINT NOT NULL REFERENCES employees(id),
    leave_type VARCHAR(20) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    total_days NUMERIC(6,2) NOT NULL,
    net_days NUMERIC(6,2) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'BEKLIYOR',
    reason TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    decided_at TIMESTAMP
);

CREATE TABLE payroll_periods (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    period_year INT NOT NULL,
    period_month INT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    posted_journal_entry_id BIGINT,
    posted_at TIMESTAMP,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (company_id, period_year, period_month)
);

CREATE TABLE payroll_lines (
    id BIGSERIAL PRIMARY KEY,
    payroll_period_id BIGINT NOT NULL REFERENCES payroll_periods(id),
    employee_id BIGINT NOT NULL REFERENCES employees(id),
    net_salary NUMERIC(18,2) NOT NULL DEFAULT 0,
    overtime_bonus NUMERIC(18,2) NOT NULL DEFAULT 0,
    sgk_employer NUMERIC(18,2) NOT NULL DEFAULT 0,
    tax_withholding NUMERIC(18,2) NOT NULL DEFAULT 0,
    advance_deduction NUMERIC(18,2) NOT NULL DEFAULT 0,
    missing_day_deduction NUMERIC(18,2) NOT NULL DEFAULT 0,
    net_payable NUMERIC(18,2) NOT NULL DEFAULT 0,
    employer_cost NUMERIC(18,2) NOT NULL DEFAULT 0,
    UNIQUE (payroll_period_id, employee_id)
);

CREATE TABLE employee_documents (
    id BIGSERIAL PRIMARY KEY,
    employee_id BIGINT NOT NULL REFERENCES employees(id),
    doc_type VARCHAR(20) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    stored_path VARCHAR(500) NOT NULL,
    content_type VARCHAR(100),
    file_size BIGINT,
    uploaded_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_employees_company ON employees(company_id);
CREATE INDEX idx_leave_requests_company_employee ON leave_requests(company_id, employee_id);
CREATE INDEX idx_payroll_lines_period ON payroll_lines(payroll_period_id);
CREATE INDEX idx_employee_documents_employee ON employee_documents(employee_id);

-- bkz. GÖREV bölüm 3.C (Finans/Muhasebe Entegrasyonu) - "Toplu Maaş Tahakkuk Fişi" için
-- gereken hesap kodları. 770.01 "PERSONEL GİDERLERİ" (DEBIT) ZATEN VARDI (bkz. V32 - bu
-- görevden ÖNCE kurulmuştu); yalnızca eksik olan ALACAKLI hesaplar eklenir: 335 (Personele
-- Borçlar - Net Ödenecek) ve 361 (Ödenecek SGK Primleri). 360 "ÖDENECEK VERGİ VE FONLAR"
-- (Gelir/Damga Vergisi için) ZATEN VARDI, yalnızca postalanabilir bir ALT_HESAP (360.01)
-- eksikti.
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '33', 'DİĞER BORÇLAR', '3', 'PASIF', 'SINIF', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '33');

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '335', 'PERSONELE BORÇLAR', '33', 'PASIF', 'ANA_HESAP', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '335');

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '335.01', 'PERSONELE BORÇLAR', '335', 'PASIF', 'ALT_HESAP', 'CREDIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '335.01');

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '361', 'ÖDENECEK SOSYAL GÜVENLİK KESİNTİLERİ', '36', 'PASIF', 'ANA_HESAP', 'CREDIT', false
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '361');

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '361.01', 'SGK PRİMLERİ', '361', 'PASIF', 'ALT_HESAP', 'CREDIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '361.01');

INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, normal_balance, is_selectable)
SELECT 1, '360.01', 'ÖDENECEK GELİR VE DAMGA VERGİSİ', '360', 'PASIF', 'ALT_HESAP', 'CREDIT', true
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts WHERE company_id = 1 AND account_code = '360.01');

-- bkz. GÖREV bölüm 3.B "Hafta Sonu / Tatil Düşümü" - 2026 yılı Türkiye resmi tatilleri
-- (demo/gerçek şirket için makul, sınırlı bir başlangıç seti - dini bayramların kesin
-- tarihleri Diyanet takvimine göre yıldan yıla değiştiğinden yalnızca sabit/resmi tatiller
-- seedlenir, bilinçli kapsam sınırı).
INSERT INTO public_holidays (company_id, holiday_date, name)
SELECT 1, d, n FROM (VALUES
    ('2026-01-01'::date, 'Yılbaşı'),
    ('2026-04-23'::date, 'Ulusal Egemenlik ve Çocuk Bayramı'),
    ('2026-05-01'::date, 'Emek ve Dayanışma Günü'),
    ('2026-05-19'::date, 'Atatürk''ü Anma, Gençlik ve Spor Bayramı'),
    ('2026-07-15'::date, 'Demokrasi ve Milli Birlik Günü'),
    ('2026-08-30'::date, 'Zafer Bayramı'),
    ('2026-10-29'::date, 'Cumhuriyet Bayramı')
) AS t(d, n)
WHERE NOT EXISTS (SELECT 1 FROM public_holidays WHERE company_id = 1 AND holiday_date = t.d);
