-- Paket + İş Akışı entegrasyonu (kullanıcı direktifi): paket artık sadece modül/parametre değil,
-- hangi İş Akışı geçişlerinin açık/kapalı olacağını da taşıyabilir (bkz. CompanyEntitlementService#applyPlan).
-- Delta listesi - yalnızca AÇIKÇA belirtilen kenarları değiştirir, listede olmayan kenarlar
-- Şablon Şirket'ten geldiği hâliyle dokunulmadan kalır.
ALTER TABLE plans ADD COLUMN IF NOT EXISTS workflow_overrides TEXT NOT NULL DEFAULT '[]';
