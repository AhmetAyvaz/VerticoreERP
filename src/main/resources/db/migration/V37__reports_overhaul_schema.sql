-- bkz. GÖREV "MEVCUT SATIŞ RAPORU SAYFASININ KALDIRILMASI VE 3 ADET YENİ RAPOR EKRANININ
-- EKLENMESİ (PRODUCTION-READY FULL-STACK PROMPT)" (PROGRESS.md madde 69). Eski, primitif
-- "/sales/reports" (SalesReportController - invoiceRepository.findAll() ile bellek-ici
-- agregasyon) tamamen kaldirildi; yerine 3 bagimsiz rapor ekrani geldi. Bu 3 ekranin her biri,
-- SERP'te su ana kadar HIC var olmayan bazi kavramlar gerektiriyordu - bu migration o gercek
-- kapsam bosluklarini dolduran YENI tablolari ekler (bkz. asagidaki her blogun kendi yorumu),
-- ayrica FIFO yaslandirma sorgusunun ("Performance Guard") indeksli calismasi icin gerekli
-- composite indeksleri ekler.

-- =====================================================================================
-- 1) DOVIZ KURU GECMISI (Rapor 1 - "Strict Historical Currency Guard" icin) - SERP'te su ana
-- kadar HICBIR kur tablosu yoktu (para birimi alanlari serbest metin/varsayilan TRY olarak
-- tutuluyordu). TCMB satis kurunun fatura tarihi itibariyle (gecmise donuk, GLOBAL - sirkete
-- ozel degil) sorgulanabilmesi icin currency_code+rate_date bazinda tek bir kayit tutulur;
-- "Tatil Gunu Istisnasi" (hafta sonu/resmi tatilde kur yayinlanmamissa bir onceki is gununun
-- kuru kullanilir) uygulama katmaninda "rate_date <= :tarih ORDER BY rate_date DESC LIMIT 1"
-- sorgusuyla cozulur - bu yuzden indeks (currency_code, rate_date DESC) olarak kurulur.
CREATE TABLE exchange_rates (
    id BIGSERIAL PRIMARY KEY,
    currency_code VARCHAR(3) NOT NULL,
    rate_date DATE NOT NULL,
    selling_rate NUMERIC(18, 6) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (currency_code, rate_date)
);
CREATE INDEX idx_exchange_rates_currency_date_desc ON exchange_rates (currency_code, rate_date DESC);

-- =====================================================================================
-- 2) SUBE / KASA-TERMINAL (Rapor 3 icin) - SERP'te su ana kadar fiziksel magaza/sube veya
-- kasa/POS terminali kavramini tasiyan HICBIR tablo yoktu ("POS" kelimesi yalnizca
-- cash_bank_accounts.account_type='POS' - bir ODEME TIPI - ve system_parameters.POS_ENABLED -
-- van/hizli satis EKRANI - olarak geciyordu; "fiziksel kasa/terminal" ayri bir kavram). Kasiyer
-- icin ayri bir tablo GEREKMEDI - users.role zaten 'KASIYER' degerini tasiyor (bkz. V1), pos_
-- sales.cashier_user_id dogrudan users'a referans verir.
CREATE TABLE stores (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    store_code VARCHAR(50) NOT NULL,
    store_name VARCHAR(255) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE,
    is_deleted BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_stores_company ON stores (company_id) WHERE is_deleted = false;

CREATE TABLE pos_terminals (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    store_id BIGINT NOT NULL REFERENCES stores(id),
    terminal_code VARCHAR(50) NOT NULL,
    terminal_name VARCHAR(255) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE,
    is_deleted BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_pos_terminals_store ON pos_terminals (store_id) WHERE is_deleted = false;

-- =====================================================================================
-- 3) SICAK SATIS / FIS KAYITLARI (Rapor 3 ana veri kaynagi) - SERP'te perakende "fis" bazli
-- satis islemini tutan bir tablo YOKTU (mevcut Invoice/DeliveryNote B2B fatura/irsaliye
-- akisidir, kasa fisi degil). Bu tablo o gercek kapsam boslugunu dolduran, gelecekteki fiili
-- bir POS entegrasyonu tarafindan da doldurulabilecek minimal ama gercek bir islem tablosudur -
-- rapor ekrani BUNUN UZERINDE agregasyon calistirir (naive in-memory findAll() DEGIL).
CREATE TABLE pos_sales (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    store_id BIGINT NOT NULL REFERENCES stores(id),
    pos_terminal_id BIGINT NOT NULL REFERENCES pos_terminals(id),
    cashier_user_id BIGINT REFERENCES users(id),
    receipt_number VARCHAR(50) NOT NULL,
    sale_datetime TIMESTAMP NOT NULL,
    payment_type VARCHAR(20) NOT NULL, -- NAKIT, KREDI_KARTI, YEMEK_KARTI, HEDIYE_CEKI, HAVALE
    gross_amount NUMERIC(18, 2) NOT NULL,
    is_deleted BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
-- Gorunum A/C agregasyonlari (kasa/terminal ve saatlik yogunluk) hep company+tarih araligi
-- bazinda filtrelenip terminal/saat bazinda GROUP BY yapildigindan bu composite indeks tam o
-- erisim yolunu karsilar (Performance Guard).
CREATE INDEX idx_pos_sales_company_datetime ON pos_sales (company_id, sale_datetime) WHERE is_deleted = false;
CREATE INDEX idx_pos_sales_terminal_datetime ON pos_sales (pos_terminal_id, sale_datetime) WHERE is_deleted = false;

-- =====================================================================================
-- 4) KASA MUTABAKATLARI (Rapor 3 - Gorunum B: "Fiziksel Sayilan Nakit" taslak/onay ve Gun
-- Sonu Kilit) - GÖREV metninde birebir bu isimle istendi.
CREATE TABLE kasa_mutabakatlari (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    pos_terminal_id BIGINT NOT NULL REFERENCES pos_terminals(id),
    business_date DATE NOT NULL,
    system_cash_amount NUMERIC(18, 2) NOT NULL,
    counted_cash_amount NUMERIC(18, 2),
    difference_amount NUMERIC(18, 2),
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT, CONFIRMED
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    confirmed_by BIGINT REFERENCES users(id),
    confirmed_at TIMESTAMP,
    UNIQUE (pos_terminal_id, business_date)
);

-- Gun Sonu Kasa Mutabakatini Onayla" butonu, o gunku TUM terminallerin mutabakati
-- CONFIRMED olunca bu tabloya tek bir satir yazip mali donemi kilitler (bkz.
-- PosSalesAnalysisService.confirmDayLock - GÖREV'in "o gunun mali donemini KILITLER" ifadesi
-- mevcut FiscalYear/donem kapama mekanizmasina DOKUNULMADAN, ayri/hafif bir kasa-gunu kilidi
-- olarak yorumlandi; bilincli kapsam karari, bkz. PROGRESS.md madde 69).
CREATE TABLE pos_day_locks (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    business_date DATE NOT NULL,
    locked_by BIGINT REFERENCES users(id),
    locked_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (company_id, business_date)
);

-- =====================================================================================
-- 5) YASLANDIRMA (Rapor 2) PERFORMANCE GUARD - acik bakiyeli faturalarin FIFO hesaplamasi
-- customer bazinda tarih sirali taranir; bu indeksler o erisim yolunu (WHERE company_id=? AND
-- payment_type='CREDIT' AND status='APPROVED' ORDER BY customer_id, invoice_date) tek bir
-- indeks taramasiyla karsilar - ham cari-hareket tablosu yerine bu indeksli yol kullanilir.
CREATE INDEX idx_invoices_aging_lookup ON invoices (company_id, payment_type, status, customer_id, invoice_date)
    WHERE is_deleted = false;
-- Rapor 1 (B2B Satış Analizi) icin: WHERE company_id=? AND status='APPROVED' AND invoice_date
-- BETWEEN ? AND ? erisim yolunu tek indeks taramasiyla karsilar.
CREATE INDEX idx_invoices_company_status_date ON invoices (company_id, status, invoice_date)
    WHERE is_deleted = false;
CREATE INDEX idx_payments_customer_lookup ON payments (party_id, party_type, status, payment_date)
    WHERE party_type = 'CUSTOMER';

-- =====================================================================================
-- 6) DEMO/SEED VERI - V2__seed_posting_rules.sql ile ayni ilke (company_id=1 sabit demo
-- sirketi zaten var sayilir, bkz. o dosyanin basi): rapor ekranlarinin bos veriyle degil
-- gercek, dogrulanabilir sayilarla test edilebilmesi icin kucuk, kendi icinde tutarli bir
-- seed veri seti eklenir (musteri/urun gibi degisken is verisine referans VERMEZ - yalnizca bu
-- migration'in kendi urettigi store/terminal/user'lara baglidir).
INSERT INTO stores (id, company_id, store_code, store_name) VALUES
    (1, 1, 'MRK', 'Merkez Magaza'),
    (2, 1, 'SUBE2', 'Sube 2 - AVM');
SELECT setval('stores_id_seq', 2);

INSERT INTO pos_terminals (id, company_id, store_id, terminal_code, terminal_name) VALUES
    (1, 1, 1, 'K1', 'Merkez Kasa 1'),
    (2, 1, 1, 'K2', 'Merkez Kasa 2'),
    (3, 1, 2, 'K1', 'Sube 2 Kasa 1');
SELECT setval('pos_terminals_id_seq', 3);

-- Gecmis 3 gun icin cesitli saat/odeme tipi/terminal kombinasyonlarinda ornek fis kayitlari -
-- biri Gece Vardiyasi Guard'ini (22:00-02:00, bitis ertesi gune tasar) test edebilecek sekilde
-- 23:xx ve ertesi gun 01:xx saatlerine yayilmis durumda.
INSERT INTO pos_sales (company_id, store_id, pos_terminal_id, cashier_user_id, receipt_number, sale_datetime, payment_type, gross_amount) VALUES
    (1, 1, 1, NULL, 'FS-0001', CURRENT_DATE - INTERVAL '2 days' + TIME '09:15', 'NAKIT', 250.00),
    (1, 1, 1, NULL, 'FS-0002', CURRENT_DATE - INTERVAL '2 days' + TIME '10:40', 'KREDI_KARTI', 480.50),
    (1, 1, 2, NULL, 'FS-0003', CURRENT_DATE - INTERVAL '2 days' + TIME '13:05', 'YEMEK_KARTI', 120.00),
    (1, 1, 1, NULL, 'FS-0004', CURRENT_DATE - INTERVAL '2 days' + TIME '19:30', 'NAKIT', 90.00),
    (1, 1, 1, NULL, 'FS-0005', CURRENT_DATE - INTERVAL '2 days' + TIME '23:10', 'KREDI_KARTI', 310.00),
    (1, 1, 1, NULL, 'FS-0006', CURRENT_DATE - INTERVAL '1 days' + TIME '01:20', 'NAKIT', 75.00),
    (1, 1, 2, NULL, 'FS-0007', CURRENT_DATE - INTERVAL '1 days' + TIME '11:00', 'HEDIYE_CEKI', 200.00),
    (1, 1, 2, NULL, 'FS-0008', CURRENT_DATE - INTERVAL '1 days' + TIME '16:45', 'HAVALE', 650.00),
    (1, 2, 3, NULL, 'FS-0009', CURRENT_DATE - INTERVAL '1 days' + TIME '12:10', 'NAKIT', 180.00),
    (1, 2, 3, NULL, 'FS-0010', CURRENT_DATE - INTERVAL '1 days' + TIME '18:25', 'KREDI_KARTI', 540.25),
    (1, 1, 1, NULL, 'FS-0011', CURRENT_DATE + TIME '08:50', 'NAKIT', 60.00),
    (1, 1, 1, NULL, 'FS-0012', CURRENT_DATE + TIME '09:55', 'KREDI_KARTI', 410.00),
    (1, 2, 3, NULL, 'FS-0013', CURRENT_DATE + TIME '10:30', 'NAKIT', 95.50);

-- Yakin tarihli USD/EUR TCMB satis kuru ornekleri - bugunden geriye 10 gun, HAFTA SONLARI
-- BILINCLI OLARAK ATLANDI (Tatil Gunu Istisnasi'nin geriye-donuk-en-yakin-is-gunu fallback'ini
-- dogrulanabilir kilmak icin - o gunlere denk gelen bir fatura tarihi bir onceki Cuma'nin
-- kurunu kullanmali).
INSERT INTO exchange_rates (currency_code, rate_date, selling_rate)
SELECT 'USD', d::date, 34.00 + (random() * 0.6)
FROM generate_series(CURRENT_DATE - INTERVAL '10 days', CURRENT_DATE, INTERVAL '1 day') d
WHERE EXTRACT(ISODOW FROM d) < 6
ON CONFLICT (currency_code, rate_date) DO NOTHING;

INSERT INTO exchange_rates (currency_code, rate_date, selling_rate)
SELECT 'EUR', d::date, 36.50 + (random() * 0.6)
FROM generate_series(CURRENT_DATE - INTERVAL '10 days', CURRENT_DATE, INTERVAL '1 day') d
WHERE EXTRACT(ISODOW FROM d) < 6
ON CONFLICT (currency_code, rate_date) DO NOTHING;
