-- bkz. docs/VITRIN_TASARIM_BELGESI.md §6.6 - Faz S / S10b. Pazaryeri siparişinin ERP satış siparişine çevrilmesi için kurum kararı: sağlayıcı başına sipariş cari hesabı (pazaryeri carisi) ve sevk deposu.
CREATE TABLE marketplace_settings (
    company_id BIGINT NOT NULL REFERENCES companies(id),
    provider_code VARCHAR(30) NOT NULL,
    customer_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    PRIMARY KEY (company_id, provider_code)
);
