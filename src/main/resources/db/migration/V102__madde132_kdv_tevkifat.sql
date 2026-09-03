-- bkz. PROGRESS madde 132 FAZ A / test_audit_results.md [TC-VERGI-003] - KDV Tevkifatı
-- uçtan uca entegrasyonu: kalem bazında tevkifat kodu (GİB 601-627) + kesir + hesaplanan
-- tevkif KDV; belge toplamı; ürün varsayılanı; 360/191 yevmiye; UBL WithholdingTaxTotal.

-- ── Parametrik tevkifat kod tablosu (GİB Tebliğ ekleri; oran/kesir kullanıcı düzenleyebilir) ──
CREATE TABLE IF NOT EXISTS withholding_tax_codes (
    id           BIGSERIAL PRIMARY KEY,
    company_id   BIGINT      NOT NULL,
    code         VARCHAR(10) NOT NULL,   -- GİB tevkifat kodu (601, 603, 611, 618 ...)
    name         VARCHAR(200) NOT NULL,
    numerator    INT         NOT NULL,   -- kesir payı (ör. 7)
    denominator  INT         NOT NULL DEFAULT 10, -- kesir paydası (ör. 10)
    tax_type_code VARCHAR(4)  NOT NULL DEFAULT '0015', -- UBL TaxTypeCode (KDV=0015)
    is_active    BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_withholding_tax_codes_company_code
    ON withholding_tax_codes (company_id, code);

INSERT INTO withholding_tax_codes (company_id, code, name, numerator, denominator)
SELECT c.id, v.code, v.name, v.num, 10
FROM companies c
CROSS JOIN (VALUES
    ('601','Yapım işleri ile bu işlerle birlikte ifa edilen mühendislik-mimarlık ve etüt-proje hizmetleri', 4),
    ('602','Etüt, plan-proje, danışmanlık, denetim ve benzeri hizmetler', 9),
    ('603','Makine, teçhizat, demirbaş ve taşıtlara ait tadil, bakım ve onarım hizmetleri', 7),
    ('604','Yemek servis hizmeti', 5),
    ('605','Organizasyon hizmeti', 5),
    ('606','İşgücü temin hizmetleri', 9),
    ('607','Yapı denetim hizmetleri', 9),
    ('608','Fason olarak yaptırılan tekstil ve konfeksiyon işleri, çanta ve ayakkabı dikim işleri', 7),
    ('609','Turistik mağazalara verilen müşteri bulma / götürme hizmetleri', 9),
    ('610','Spor kulüplerinin yayın, reklâm ve isim hakkı gelirlerine konu işlemleri', 9),
    ('611','Temizlik, çevre ve bahçe bakım hizmetleri', 9),
    ('612','Servis taşımacılığı hizmeti', 5),
    ('613','Her türlü baskı ve basım hizmetleri', 7),
    ('614','5018 sayılı Kanuna ekli cetveller kapsamındaki idarelere yapılan diğer hizmetler', 5),
    ('615','Hurda ve atık teslimi (metal, plastik, lastik, kauçuk, kâğıt, cam)', 7),
    ('616','Metal, plastik, lastik, kauçuk, kâğıt, cam hurda ve atıklarından elde edilen hammadde teslimi', 9),
    ('617','Pamuk, tiftik, yün ve yapağı ile ham post ve deri teslimleri', 9),
    ('618','Ağaç ve orman ürünleri teslimi', 5),
    ('619','Yük taşımacılığı hizmeti (karayolu)', 2),
    ('620','Külçe metal teslimleri', 7),
    ('621','Bakır, çinko, alüminyum ve kurşun ürünlerinin teslimi', 7),
    ('622','İstisnadan vazgeçenlerin kiralama ve reklam verme işlemleri', 5),
    ('623','Reklam hizmetleri', 3),
    ('624','Diğer teslimler (tevkifat oranı 2/10)', 2),
    ('625','Demir-çelik ürünlerinin teslimi', 4),
    ('626','Ticari reklam hizmetleri (10/10)', 10),
    ('627','Diğer hizmetler (5/10)', 5)
) AS v(code, name, num)
WHERE NOT EXISTS (
    SELECT 1 FROM withholding_tax_codes w WHERE w.company_id = c.id AND w.code = v.code);

-- ── invoice_items: tevkifat kodu + kesir snapshot + hesaplanan tevkif KDV ──
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS withholding_code VARCHAR(10);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS withholding_numerator INT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS withholding_denominator INT;
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS withholding_tax_amount NUMERIC(18,2) NOT NULL DEFAULT 0;

-- ── invoices: belge toplam tevkif KDV ──
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS withholding_tax_total NUMERIC(18,2) NOT NULL DEFAULT 0;

-- ── products: varsayılan tevkifat (ürün seçilince kaleme otomatik) ──
ALTER TABLE products ADD COLUMN IF NOT EXISTS withholding_code VARCHAR(10);

-- ── Alış faturası (sorumlu sıfatıyla tevkifat) ──
ALTER TABLE purchase_invoices      ADD COLUMN IF NOT EXISTS withholding_tax_total NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS withholding_code VARCHAR(10);
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS withholding_numerator INT;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS withholding_denominator INT;
ALTER TABLE purchase_invoice_items ADD COLUMN IF NOT EXISTS withholding_tax_amount NUMERIC(18,2) NOT NULL DEFAULT 0;

-- ── Hesap planı: 360.03 Sorumlu Sıfatıyla Ödenecek KDV (tevkifat). 360.01=GV/DV, 191 mevcut ──
INSERT INTO chart_of_accounts (company_id, account_code, account_name, parent_code, account_type, account_level, is_active, is_selectable)
SELECT c.id, '360.03', 'Sorumlu Sifatiyla Odenecek KDV (Tevkifat)', '360',
       (SELECT account_type FROM chart_of_accounts WHERE company_id=c.id AND account_code='360'), 'ALT_HESAP', true, true
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM chart_of_accounts x WHERE x.company_id = c.id AND x.account_code = '360.03');

-- ── Yevmiye kuralları: tevkifatlı satış/alış faturası (priority 5-6, mevcut 10/20'den ÖNCE) ──
-- Satış tevkifatlı (vadeli): Dr 120 (grand - tevkKDV) / Cr 600 (matrah) / Cr 391 (KDV - tevkKDV)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'SALES_INVOICE_APPROVED',
       '{"all":[{"field":"withholding_present","operator":"EQUALS","value":"true"},{"field":"payment_type","operator":"EQUALS","value":"CREDIT"}]}',
       5, true, 'Tevkifatli Satis Faturasi (Vadeli)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='SALES_INVOICE_APPROVED' AND r.priority=5);

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('120.01','DEBIT','GRAND_MINUS_WITHHOLDING',1),
    ('{VAT_SUBACCOUNT_600}','CREDIT','NET_TOTAL',2),
    ('{VAT_SUBACCOUNT_391}','CREDIT','VAT_MINUS_WITHHOLDING',3)
) AS x(acc, side, basis, ord)
WHERE r.event_type='SALES_INVOICE_APPROVED' AND r.priority=5
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- Satış tevkifatlı (peşin): Dr Kasa (grand - tevkKDV) / Cr 600 / Cr 391 (KDV - tevkKDV)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'SALES_INVOICE_APPROVED',
       '{"all":[{"field":"withholding_present","operator":"EQUALS","value":"true"},{"field":"payment_type","operator":"EQUALS","value":"CASH"}]}',
       6, true, 'Tevkifatli Satis Faturasi (Pesin)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='SALES_INVOICE_APPROVED' AND r.priority=6);

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('{DEFAULT_CASH_ACCOUNT}','DEBIT','GRAND_MINUS_WITHHOLDING',1),
    ('{VAT_SUBACCOUNT_600}','CREDIT','NET_TOTAL',2),
    ('{VAT_SUBACCOUNT_391}','CREDIT','VAT_MINUS_WITHHOLDING',3)
) AS x(acc, side, basis, ord)
WHERE r.event_type='SALES_INVOICE_APPROVED' AND r.priority=6
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- Alış tevkifatlı: Dr 153 (matrah) / Dr 191 (tam KDV) / Cr 320 (grand - tevkKDV) / Cr 360 (tevkKDV, sorumlu sıfatıyla)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'PURCHASE_INVOICE_APPROVED',
       '{"all":[{"field":"withholding_present","operator":"EQUALS","value":"true"}]}',
       5, true, 'Tevkifatli Alis Faturasi (Sorumlu Sifatiyla)'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='PURCHASE_INVOICE_APPROVED' AND r.priority=5);

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('{VAT_SUBACCOUNT_153}','DEBIT','NET_TOTAL',1),
    ('{VAT_SUBACCOUNT_191}','DEBIT','VAT_TOTAL',2),
    ('320.01','CREDIT','GRAND_MINUS_WITHHOLDING',3),
    ('360.03','CREDIT','WITHHOLDING_VAT_TOTAL',4)
) AS x(acc, side, basis, ord)
WHERE r.event_type='PURCHASE_INVOICE_APPROVED' AND r.priority=5
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);

-- ── Sistem parametresi: tevkifat alt sınırı (KDV dahil; 2024 = 6.900 TL) ──
INSERT INTO system_parameters (company_id, param_key, data_type, param_value, module, description, is_active_logic)
SELECT c.id, 'VERGI_TEVKIFAT_ALT_SINIR', 'DECIMAL', '6900', 'ACCOUNTING',
       'KDV tevkifatı alt sınırı (bu tutarın altındaki KDV dahil işlemlerde tevkifat uygulanmaz - kısmi tevkifat)', true
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id=c.id AND p.param_key='VERGI_TEVKIFAT_ALT_SINIR');

-- ═══════════════════════════════════════════════════════════════════════════════
-- bkz. test_audit_results.md [TC-VERGI-046 / TC-VERGI-096 / TC-VERGI-107 / TC-FIYAT-002]
-- e-Fatura İstisna / Özel Matrah / GTİP / Incoterms / e-Arşiv İnternet Satışı + belge (dip) iskontosu
-- ═══════════════════════════════════════════════════════════════════════════════

-- Fatura başlık: istisna, döviz kuru, dip iskonto, e-Arşiv internet satış alanları
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS tax_exemption_reason_code VARCHAR(10);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS tax_exemption_reason      TEXT;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS exchange_rate             NUMERIC(18,6);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS header_discount_amount    NUMERIC(18,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS delivery_terms            VARCHAR(20);   -- Incoterms (EXW, FOB, CIF ...)
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS payment_means_code        VARCHAR(10);   -- UBL PaymentMeansCode
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_site_url           VARCHAR(300);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_payment_method     VARCHAR(30);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_payment_agent      VARCHAR(120);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_payment_date       DATE;
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_carrier_vkn        VARCHAR(11);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_carrier_name       VARCHAR(200);
ALTER TABLE invoices ADD COLUMN IF NOT EXISTS earsiv_shipment_date      DATE;

-- Fatura kalemi: istisna kodu + GTİP + menşe
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS tax_exemption_reason_code VARCHAR(10);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS gtip_code                 VARCHAR(20);
ALTER TABLE invoice_items ADD COLUMN IF NOT EXISTS origin_country            VARCHAR(3);

-- Ürün: GTİP + menşe (kaleme otomatik)
ALTER TABLE products ADD COLUMN IF NOT EXISTS gtip_code      VARCHAR(20);
ALTER TABLE products ADD COLUMN IF NOT EXISTS origin_country VARCHAR(3);

-- İstisna gerekçe kodu referans tablosu (GİB kod listesi - parametrik)
CREATE TABLE IF NOT EXISTS tax_exemption_reasons (
    id         BIGSERIAL PRIMARY KEY,
    company_id BIGINT       NOT NULL,
    code       VARCHAR(10)  NOT NULL,
    name       VARCHAR(300) NOT NULL,
    applies_to VARCHAR(20)  NOT NULL DEFAULT 'ISTISNA', -- ISTISNA | IHRACAT | OZELMATRAH | TEVKIFAT
    is_active  BOOLEAN      NOT NULL DEFAULT TRUE
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tax_exemption_reasons_company_code
    ON tax_exemption_reasons (company_id, code);

INSERT INTO tax_exemption_reasons (company_id, code, name, applies_to)
SELECT c.id, v.code, v.name, v.grp
FROM companies c
CROSS JOIN (VALUES
    ('301','Mal İhracatı', 'IHRACAT'),
    ('302','Hizmet İhracatı', 'IHRACAT'),
    ('303','Roaming hizmetleri', 'IHRACAT'),
    ('304','Türkiye''de ikamet etmeyenlere özel matrah (Bavul ticareti)', 'OZELMATRAH'),
    ('305','İhraç kayıtlı teslim', 'IHRACAT'),
    ('306','Dahilde işleme rejimi kapsamında teslim', 'ISTISNA'),
    ('307','Serbest bölgelere veya bölgeden yapılan teslim ve hizmetler', 'ISTISNA'),
    ('308','Yolcu beraberi eşya (Türkiye''de ikamet etmeyenlere KDV hesaplayarak yapılan teslimler)', 'ISTISNA'),
    ('350','İstisna kapsamındaki araç, kıymetli maden ve petrol aramaları', 'ISTISNA'),
    ('351','Liman ve hava meydanlarında yapılan hizmetler', 'ISTISNA'),
    ('352','Petrol aramaları ve boru hattıyla taşımacılık', 'ISTISNA'),
    ('353','Altın, gümüş, platin ile ilgili arama, işletme, zenginleştirme', 'ISTISNA'),
    ('354','Teşvik belgeli yatırım mallarının teslimi', 'ISTISNA'),
    ('355','Liman ve hava meydanlarının inşası, yenilenmesi ve genişletilmesi', 'ISTISNA'),
    ('356','Ulusal güvenlik amaçlı teslim ve hizmetler', 'ISTISNA'),
    ('357','Başbakanlık merkez teşkilatına yapılan araç teslimleri', 'ISTISNA'),
    ('358','Ürün senetlerinin ihtisas / ticaret borsaları aracılığıyla teslimi', 'ISTISNA'),
    ('359','Ar-Ge, yenilik ve tasarım faaliyetlerinde kullanılmak üzere teslim', 'ISTISNA'),
    ('360','Uluslararası kuruluşlara ve mensuplarına yapılan teslim ve hizmetler', 'ISTISNA'),
    ('361','İSMEP kapsamında İstanbul İl Özel İdaresine yapılan teslim ve hizmetler', 'ISTISNA'),
    ('701','Sosyal ve askeri amaçlı istisnalar (KDV 17)', 'ISTISNA'),
    ('702','Diğer istisnalar (KDV 17)', 'ISTISNA'),
    ('801','KDV 30/a - İstisna edilmiş işlemlere ilişkin alış (kısmi istisna)', 'ISTISNA'),
    ('802','Kısmi istisna - diğer', 'ISTISNA'),
    ('803','2. el motorlu kara taşıtı / taşınmaz ticaretinde özel matrah', 'OZELMATRAH')
) AS v(code, name, grp)
WHERE NOT EXISTS (
    SELECT 1 FROM tax_exemption_reasons t WHERE t.company_id = c.id AND t.code = v.code);

-- İstisna satış yevmiye kuralı: KDV hesaplanmaz (matrah 601'de bilgi amaçlı; 391 yok)
INSERT INTO posting_rules (company_id, event_type, condition_json, priority, is_active, name)
SELECT c.id, 'SALES_INVOICE_APPROVED',
       '{"all":[{"field":"invoice_type","operator":"EQUALS","value":"ISTISNA"}]}',
       7, true, 'KDV Istisnali / Ihracat Satis Faturasi'
FROM companies c
WHERE NOT EXISTS (SELECT 1 FROM posting_rules r WHERE r.company_id=c.id AND r.event_type='SALES_INVOICE_APPROVED' AND r.priority=7);

INSERT INTO posting_rule_lines (posting_rule_id, account_code, side, amount_basis, line_order)
SELECT r.id, x.acc, x.side, x.basis, x.ord
FROM posting_rules r
CROSS JOIN (VALUES
    ('120.01','DEBIT','NET_TOTAL',1),
    ('{VAT_SUBACCOUNT_600}','CREDIT','NET_TOTAL',2)
) AS x(acc, side, basis, ord)
WHERE r.event_type='SALES_INVOICE_APPROVED' AND r.priority=7
  AND NOT EXISTS (SELECT 1 FROM posting_rule_lines l WHERE l.posting_rule_id=r.id);
