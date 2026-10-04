-- bkz. docs/VITRIN_TASARIM_BELGESI.md §5.1 / §7 - Faz S / S3c. Vitrin hesaplarının KVKK/ticari ileti (İYS) rıza kayıtları: EKLEMELİ (append-only) ispat defteri.
-- Her değişiklik yeni satırdır; geçerli durum, (hesap, tür, kanal) için en son satırdır. Metin sürümü: sayfa kimliği + gövde SHA-256 özeti.
CREATE TABLE storefront_consents (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    storefront_id BIGINT NOT NULL REFERENCES storefronts(id),
    account_id BIGINT NOT NULL REFERENCES storefront_accounts(id),
    consent_type VARCHAR(20) NOT NULL,
    channel VARCHAR(10),
    granted BOOLEAN NOT NULL,
    page_id BIGINT,
    text_hash VARCHAR(64),
    source VARCHAR(20) NOT NULL,
    ip_address VARCHAR(45),
    user_agent VARCHAR(300),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT ck_storefront_consents_type CHECK (consent_type IN ('MEMBERSHIP_TERMS', 'KVKK_NOTICE', 'COMMERCIAL_MESSAGE')),
    CONSTRAINT ck_storefront_consents_channel CHECK (channel IS NULL OR channel IN ('EMAIL', 'SMS', 'CALL')),
    CONSTRAINT ck_storefront_consents_source CHECK (source IN ('REGISTRATION', 'ACCOUNT_SETTINGS', 'IYS_SYNC', 'ADMIN')),
    -- ticari ileti izni kanallıdır; diğer türlerde kanal olmaz
    CONSTRAINT ck_storefront_consents_channel_rule CHECK ((consent_type = 'COMMERCIAL_MESSAGE') = (channel IS NOT NULL))
);
CREATE INDEX ix_storefront_consents_account ON storefront_consents (account_id, consent_type, channel, id DESC);

-- Eklemeli defter: satır silinemez; güncellenirse yalnızca ip_address/user_agent (hesap anonimleştirmede kişisel veri temizliği) değişebilir.
-- Şirket kalıcı silme (CompanyPurgeService) aynı işlemde app.company_purge_in_progress=on ayarladığında geçilir (bkz. V301).
CREATE OR REPLACE FUNCTION storefront_consents_guard() RETURNS trigger AS $$
BEGIN
    IF current_setting('app.company_purge_in_progress', true) = 'on' THEN
        RETURN COALESCE(OLD, NEW);
    END IF;
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'storefront_consents silinemez (eklemeli ispat defteri): id=%', OLD.id;
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.company_id IS DISTINCT FROM OLD.company_id OR NEW.storefront_id IS DISTINCT FROM OLD.storefront_id
       OR NEW.account_id IS DISTINCT FROM OLD.account_id OR NEW.consent_type IS DISTINCT FROM OLD.consent_type
       OR NEW.channel IS DISTINCT FROM OLD.channel OR NEW.granted IS DISTINCT FROM OLD.granted OR NEW.page_id IS DISTINCT FROM OLD.page_id
       OR NEW.text_hash IS DISTINCT FROM OLD.text_hash OR NEW.source IS DISTINCT FROM OLD.source OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'storefront_consents degistirilemez (eklemeli ispat defteri): yalnizca ip_address/user_agent temizlenebilir. id=%', OLD.id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_storefront_consents_guard BEFORE UPDATE OR DELETE ON storefront_consents
    FOR EACH ROW EXECUTE FUNCTION storefront_consents_guard();
