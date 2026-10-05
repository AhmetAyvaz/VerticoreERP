-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.2 - Faz S / S8d. Kurum, bayi yöneticileri için iki adımlı doğrulamayı (TOTP) zorunlu kılabilir.
ALTER TABLE storefronts ADD COLUMN require_dealer_totp BOOLEAN NOT NULL DEFAULT FALSE;
