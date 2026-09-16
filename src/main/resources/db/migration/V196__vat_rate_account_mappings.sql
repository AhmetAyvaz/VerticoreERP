-- bkz. "Hesap Eşleştirme Kuralları" - KDV Oranı × Taban Bazlı Hesap Yönlendirmesi. KDV hesabı
-- bugüne kadar TAMAMEN formülle ({taban}.{oran}) hesaplanıyordu, hiçbir şirket-bazlı override
-- yoktu - Cari/ÖTV'de zaten kurulan "override tablosu + formüle/varsayılana fallback" mimarisinin
-- KDV için tekrarı. rate_percent bilinçli olarak INT (VatSubAccounts.suffix'in zaten yaptığı
-- setScale(0,HALF_UP) normalizasyonuyla AYNI - ondalık ölçek uyuşmazlığı riski yok).

CREATE TABLE vat_rate_account_mappings (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    base_code VARCHAR(10) NOT NULL,
    rate_percent INT NOT NULL,
    target_account_code VARCHAR(20) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);
CREATE UNIQUE INDEX ux_vat_rate_account_mappings ON vat_rate_account_mappings (company_id, base_code, rate_percent);
