-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 - Faz S / S12. Havale/EFT ile ödemede müşteriye gösterilecek kurum banka hesapları (ERP Kasa/Banka hesaplarından, virgülle ayrık kimlikler).
ALTER TABLE storefronts ADD COLUMN transfer_account_ids VARCHAR(200);
