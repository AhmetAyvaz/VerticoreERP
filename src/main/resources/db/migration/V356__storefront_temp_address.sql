-- bkz. PROGRESS.md Faz T / T8 - alan adı alınana kadar vitrin geçici adresle (IP:port) açılır; alan adı girilince bu kolon boşaltılır, kod değişmez.
ALTER TABLE storefronts ADD COLUMN temp_address VARCHAR(60);
CREATE UNIQUE INDEX ux_storefronts_temp_address ON storefronts (lower(temp_address)) WHERE temp_address IS NOT NULL AND is_deleted = FALSE;
