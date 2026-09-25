-- DENETIM D1: tam WMS — kapasite kontrolu, toplama (pick list), dalga, paketleme.
ALTER TABLE warehouse_locations ADD COLUMN max_capacity_qty NUMERIC(18,3);

CREATE TABLE wms_waves (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    wave_no VARCHAR(50) NOT NULL,
    status VARCHAR(15) NOT NULL DEFAULT 'OPEN',
    created_by BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_wms_waves_no ON wms_waves (company_id, wave_no);

ALTER TABLE wms_outbound_headers ADD COLUMN wave_id BIGINT REFERENCES wms_waves(id);
ALTER TABLE wms_outbound_items ADD COLUMN picked_qty NUMERIC(18,3) NOT NULL DEFAULT 0;
ALTER TABLE wms_outbound_items ADD COLUMN packed_qty NUMERIC(18,3) NOT NULL DEFAULT 0;

CREATE TABLE wms_pick_lines (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    outbound_item_id BIGINT NOT NULL REFERENCES wms_outbound_items(id) ON DELETE CASCADE,
    location_id BIGINT,
    qty NUMERIC(18,3) NOT NULL,
    picked_qty NUMERIC(18,3) NOT NULL DEFAULT 0
);
CREATE INDEX ix_wms_pick_lines_item ON wms_pick_lines (outbound_item_id);

CREATE TABLE wms_packages (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    outbound_id BIGINT NOT NULL REFERENCES wms_outbound_headers(id) ON DELETE CASCADE,
    package_no VARCHAR(60) NOT NULL,
    weight_kg NUMERIC(12,3),
    notes VARCHAR(200),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_wms_packages_no ON wms_packages (company_id, package_no);

CREATE TABLE wms_package_items (
    id BIGSERIAL PRIMARY KEY,
    package_id BIGINT NOT NULL REFERENCES wms_packages(id) ON DELETE CASCADE,
    outbound_item_id BIGINT NOT NULL REFERENCES wms_outbound_items(id) ON DELETE CASCADE,
    qty NUMERIC(18,3) NOT NULL
);

INSERT INTO system_parameters (company_id, module, param_key, data_type, param_value, description, is_active_logic, display_title, enum_options, unit_label)
SELECT c.id, 'INVENTORY', v.k, v.t, v.val, v.d, true, v.title, v.enums, ''
FROM companies c
CROSS JOIN (VALUES
    ('WMS_CAPACITY_POLICY', 'ENUM', 'WARN_AND_ALLOW',
     'Lokasyon kapasitesi aşıldığında yerleştirme: engelle (BLOCK), uyarıp izin ver (WARN_AND_ALLOW) veya kontrol yok (OFF). Depo bazında ezilebilir.',
     'Lokasyon Kapasite Politikası', 'BLOCK,WARN_AND_ALLOW,OFF'),
    ('WMS_PICK_REQUIRED', 'BOOLEAN', 'false',
     'Açıksa sevkiyat önce toplama (pick list) sonra sevk edilir; kapalıysa doğrudan sevk edilir.',
     'Toplama Zorunlu mu?', ''),
    ('WMS_SHORT_PICK_POLICY', 'ENUM', 'BLOCK',
     'Toplamada eksik bulunan miktar için: BLOCK = eksikle tamamlanamaz, ALLOW_PARTIAL = toplanan kadarı sevk edilir.',
     'Eksik Toplama Politikası', 'BLOCK,ALLOW_PARTIAL'),
    ('WMS_PICK_STRATEGY', 'ENUM', 'FEFO',
     'Toplama sırası: FEFO/FIFO = en eski girişli raftan başla, LIFO = en yeni girişli raftan başla. Lot tüketimi her durumda SKT''ye göre (FEFO) yapılır.',
     'Toplama Stratejisi', 'FEFO,FIFO,LIFO'),
    ('WMS_PACK_REQUIRED', 'BOOLEAN', 'false',
     'Açıksa toplanan mal paketlenmeden (koli/etiket) sevk edilemez.',
     'Paketleme Zorunlu mu?', '')
) AS v(k, t, val, d, title, enums)
WHERE NOT EXISTS (SELECT 1 FROM system_parameters p WHERE p.company_id = c.id AND p.param_key = v.k);
