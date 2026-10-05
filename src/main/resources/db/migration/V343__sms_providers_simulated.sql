-- SMS sağlayıcıları: İLETİ MERKEZİ (gerçek adaptör; anahtar girilince canlıya geçer) ve SIMULATED (anahtarsız geliştirme/deneme: mesaj gönderilmez, bu tabloya yazılır).
UPDATE system_parameters SET enum_options = 'NETGSM,ILETIMERKEZI,SIMULATED,IYS,HEADER_APIVENDOR,DIGER' WHERE param_key = 'SMS_PROVIDER';

CREATE TABLE simulated_sms (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL,
    phone VARCHAR(20) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_simulated_sms_company ON simulated_sms (company_id, id DESC);
