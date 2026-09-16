-- bkz. "Hesap Eşleştirme Kuralları" Faz 1 (Cari/Cari Grubu). Otomatik Yevmiye Kuralları motoru
-- yalnızca OLAY TİPİNE göre (satış/alış/iade) sabit bir hesap kullanıyordu (120.01/320.01, tüm
-- cariler için TEK); bu tablo belirli bir cariye ya da cari grubuna özel bir hesap kodu tanımlar.
-- dimension_value_id bilinçli olarak FK DEĞİL - party_groups/party_addresses ile AYNI polimorfik
-- desen (customer.id/supplier.id/party_groups.id aynı id uzayını paylaşabilir, party_type +
-- dimension_type ikilisiyle ayırt edilir). dimension_type Faz 2'de (Ürün Kategorisi/Tipi, Özel
-- Vergi Tanımı) yeni değerler alabilecek şekilde bir enum/string - şema değişikliği gerekmez.
CREATE TABLE account_mapping_rules (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    party_type VARCHAR(20) NOT NULL,
    dimension_type VARCHAR(30) NOT NULL,
    dimension_value_id BIGINT NOT NULL,
    target_account_code VARCHAR(20) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE UNIQUE INDEX ux_account_mapping_rules_dim
    ON account_mapping_rules (company_id, party_type, dimension_type, dimension_value_id);
