-- P2: sürümlü sektör şablonları (paket + parametre seti) ve şirketin uygulanan şablonu.
CREATE TABLE IF NOT EXISTS company_templates (
    code        VARCHAR(30)  PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    plan_code   VARCHAR(30)  REFERENCES plans(code),
    parameters  TEXT         NOT NULL,   -- {"PARAM_KEY":"değer",...}
    version     INT          NOT NULL DEFAULT 1,
    sort_order  INT          NOT NULL DEFAULT 0
);

INSERT INTO company_templates (code, name, description, plan_code, parameters, sort_order) VALUES
    ('BAKKAL_MARKET', 'Bakkal / Market', 'POS açık; açık irsaliye ve sıcak satış kapalı', 'TEMEL',
     '{"POS_ENABLED":"true","SALES_OPEN_DELIVERY_NOTE_ENABLED":"false","SALES_VAN_SALES_ENABLED":"false"}', 1),
    ('KAFE_RESTORAN', 'Kafe / Restoran', 'POS açık; açık irsaliye ve sıcak satış kapalı', 'TEMEL',
     '{"POS_ENABLED":"true","SALES_OPEN_DELIVERY_NOTE_ENABLED":"false","SALES_VAN_SALES_ENABLED":"false"}', 2),
    ('TOPTANCI_DISTRIBUTOR', 'Toptancı / Distribütör', 'POS kapalı; açık irsaliye, sıcak satış ve çek/senet takibi açık', 'PROFESYONEL',
     '{"POS_ENABLED":"false","SALES_OPEN_DELIVERY_NOTE_ENABLED":"true","PURCH_OPEN_DELIVERY_NOTE_ENABLED":"true","SALES_VAN_SALES_ENABLED":"true","FIN_CHECK_NOTE_TRACKING_ENABLED":"true"}', 3)
ON CONFLICT (code) DO NOTHING;

ALTER TABLE companies ADD COLUMN IF NOT EXISTS template_code VARCHAR(30);
ALTER TABLE companies ADD COLUMN IF NOT EXISTS template_version INT;
