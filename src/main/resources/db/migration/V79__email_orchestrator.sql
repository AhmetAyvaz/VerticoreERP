-- =====================================================================
-- PROGRESS madde 125 bölüm 3 - "Email Orchestrator & Template Studio".
--
-- email_templates : şirket-bazlı, key'li HTML e-posta şablonları ({{degisken}}
--                   yer tutucularıyla). Kayıtlı+aktif şablon varsa gönderimde
--                   kullanılır, yoksa koddaki sabit HTML'e düşülür (EmailTemplateService.render).
-- email_logs      : sistemden giden her mailin denetim kaydı (Tab 3).
-- =====================================================================

CREATE TABLE email_templates (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    template_key VARCHAR(50) NOT NULL,
    subject VARCHAR(500) NOT NULL,
    body_html TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP DEFAULT now(),
    updated_by BIGINT
);
CREATE UNIQUE INDEX ux_email_templates_company_key ON email_templates (company_id, template_key);

CREATE TABLE email_logs (
    id BIGSERIAL PRIMARY KEY,
    company_id BIGINT NOT NULL REFERENCES companies(id),
    to_email VARCHAR(320) NOT NULL,
    template_key VARCHAR(50),
    subject VARCHAR(500),
    document_number VARCHAR(50),
    status VARCHAR(20) NOT NULL,          -- SUCCESS | FAILED
    error_message TEXT,
    sent_at TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX ix_email_logs_company_sent ON email_logs (company_id, sent_at DESC);

-- Her şirket için 7 çekirdek şablonu varsayılan HTML ile seed'le.
INSERT INTO email_templates (company_id, template_key, subject, body_html)
SELECT c.id, t.k, t.subj, t.body
FROM companies c
CROSS JOIN (VALUES
    ('PASSWORD_RESET',
     'VertiCore SERP - Şifre Sıfırlama',
     '<p>Merhaba {{kullanici_adi}},</p><p>Şifrenizi sıfırlamak için aşağıdaki bağlantıyı kullanın:</p><p><a href="{{reset_link}}">{{reset_link}}</a></p><p>Bu bağlantı 2 saat geçerlidir. Bu talebi siz yapmadıysanız bu e-postayı yok sayabilirsiniz.</p><p>{{sirket_adi}}</p>'),
    ('USER_INVITE',
     '{{sirket_adi}} - VertiCore SERP Kullanıcı Daveti',
     '<p>Merhaba {{kullanici_adi}},</p><p>{{sirket_adi}} sizi VertiCore SERP sistemine davet etti. Hesabınızı oluşturmak için aşağıdaki bağlantıyı kullanın:</p><p><a href="{{davet_link}}">{{davet_link}}</a></p>'),
    ('SALES_INVOICE',
     '{{fatura_no}} numaralı faturanız',
     '<p>Sayın {{musteri_adi}},</p><p>{{fatura_tarihi}} tarihli <strong>{{fatura_no}}</strong> numaralı faturanız ektedir. Genel toplam: <strong>{{toplam_tutar}}</strong>.</p><p><a href="{{pdf_link}}">Faturayı görüntüle (PDF)</a></p><p>Saygılarımızla,<br/>{{sirket_adi}}</p>'),
    ('DELIVERY_NOTE',
     '{{irsaliye_no}} numaralı irsaliyeniz',
     '<p>Sayın {{musteri_adi}},</p><p>{{irsaliye_tarihi}} tarihli <strong>{{irsaliye_no}}</strong> numaralı irsaliyeniz ektedir.</p><p>Saygılarımızla,<br/>{{sirket_adi}}</p>'),
    ('OFFER_ORDER',
     '{{belge_no}} - Teklif / Sipariş Bilgilendirmesi',
     '<p>Sayın {{musteri_adi}},</p><p>{{belge_tarihi}} tarihli <strong>{{belge_no}}</strong> numaralı belgeniz ektedir. Toplam: <strong>{{toplam_tutar}}</strong>.</p><p>Saygılarımızla,<br/>{{sirket_adi}}</p>'),
    ('RECONCILIATION',
     '{{donem}} Dönemi Cari Mutabakat Mektubu',
     '<p>Sayın {{cari_adi}},</p><p>{{donem}} dönemi sonu itibarıyla hesabınızın bakiyesi <strong>{{bakiye}}</strong> olarak görünmektedir. Mutabık olup olmadığınızı bildirmenizi rica ederiz.</p><p>Saygılarımızla,<br/>{{sirket_adi}}</p>'),
    ('PAYMENT_REMINDER',
     'Ödeme Hatırlatması - Vadesi Geçen Bakiye',
     '<p>Sayın {{cari_adi}},</p><p>Hesabınızda vadesi geçmiş <strong>{{vadesi_gecen_tutar}}</strong> tutarında bakiye bulunmaktadır. En geç {{son_odeme_tarihi}} tarihine kadar ödeme yapmanızı rica ederiz.</p><p>Saygılarımızla,<br/>{{sirket_adi}}</p>')
) AS t(k, subj, body);
