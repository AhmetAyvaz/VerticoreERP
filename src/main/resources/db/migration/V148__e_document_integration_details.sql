-- bkz. "Tüm e-Dönüşüm Modülleri" talimatı bölüm 1 - tüm e-belgeler için polimorfik entegrasyon
-- detay tablosu. ADDITIVE: belge statüsü HALA ilgili entity'de (Invoice.efatura_status /
-- delivery_notes.state / professional_receipts.status); bu tablo zengin GİB/entegratör detayını
-- (ETTN, zarf ID, GİB kodu, imzalı UBL, resmi XSLT HTML) + ayna statüyü tutar.

CREATE TABLE e_document_integration_details (
    id                  BIGSERIAL PRIMARY KEY,
    company_id          BIGINT       NOT NULL,
    document_type       VARCHAR(30)  NOT NULL,   -- SALES_INVOICE | PURCHASE_INVOICE | DESPATCH_ADVICE | E_SMM | E_MUSTAHSIL
    document_id         BIGINT       NOT NULL,
    ettn                VARCHAR(36),             -- UUID; belge taslaktan GİB'e gönderilirken backend üretir
    gib_document_number VARCHAR(40),             -- FAT2026000000102 / IRS.. / SMM.. / MSM..
    envelope_id         VARCHAR(36),             -- GİB Zarf ID (UUID)
    gib_status_code     INT,                     -- 1300 (onaylandı) / 1200 (işleniyor) / 1163 (hata) ...
    gib_status_message  TEXT,                    -- GİB / Uyumsoft ham yanıt veya hata mesajı
    profile_type        VARCHAR(30),             -- TEMELFATURA | TICARIFATURA | EARSIV | TEMELIRSALIYE ...
    provider_code       VARCHAR(50),             -- integration_configs.provider_code (GENERIC | UYUMSOFT)
    outgoing_ubl_xml    TEXT,                    -- backend'in ürettiği/gönderdiği ham UBL-TR XML
    signed_ubl_xml      TEXT,                    -- Uyumsoft/GİB tarafından imzalanmış/gönderilmiş ham UBL
    official_xslt_html  TEXT,                    -- Uyumsoft'un resmi XSLT şablonuyla ürettiği HTML
    last_sent_at        TIMESTAMP,
    last_query_at       TIMESTAMP,
    created_at          TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at          TIMESTAMP,
    CONSTRAINT uk_edoc_detail_doc  UNIQUE (company_id, document_type, document_id),
    CONSTRAINT uk_edoc_detail_ettn UNIQUE (company_id, ettn)
);
CREATE INDEX ix_edoc_detail_ettn     ON e_document_integration_details (ettn);
CREATE INDEX ix_edoc_detail_envelope ON e_document_integration_details (envelope_id);

-- e-SMM / e-Müstahsil: e-belge yaşam döngüsü alanları (ADDITIVE - status kolonu iş/muhasebe
-- döngüsünü [DRAFT/POSTED/CANCELLED] sürdürür, DEĞİŞMEZ).
ALTER TABLE professional_receipts
    ADD COLUMN edocument_status  VARCHAR(15) NOT NULL DEFAULT 'NONE',   -- NONE|PENDING|CONFIRMED|REJECTED|CANCELLED
    ADD COLUMN edocument_sent_at TIMESTAMP,
    ADD COLUMN edocument_error   TEXT,
    ADD COLUMN profile_type      VARCHAR(30);
