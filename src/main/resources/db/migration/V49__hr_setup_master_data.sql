-- bkz. "İNSAN KAYNAKLARI KURULUM MODÜLÜ VE DİNAMİK PARAMETRE ENTEGRASYONU" master prompt.
-- Departman/Ünvan/Çalışma Türü/İzin Türü artık (Vergi Dairesi/Para Birimi/KDV Oranı/Fatura
-- Senaryosu/Fatura Tipi/Ödeme Tipi ile AYNI, V17'de kurulan) master_data_items tablosunu
-- kullanan 4 YENİ kategori (HR_DEPARTMENT/HR_JOB_TITLE/HR_EMPLOYMENT_TYPE/HR_LEAVE_TYPE) -
-- yeni bir tablo İCAT EDİLMEDİ (V17'nin kendi "8 ayrı tablo yerine tek, parametrik desen"
-- ilkesiyle TUTARLI).
--
-- KOD SEÇİMİ (GÖREV'in "CAL-001"/"IZN-001" örneklerinden BİLİNÇLİ SAPMA): Çalışma Türü ve
-- İzin Türü, bu görevden ÖNCE de var olan gerçek Java enum'lardı (EmploymentType/LeaveType,
-- employees.employment_type/leave_requests.leave_type VARCHAR kolonlarında hâlâ o enum
-- adlarıyla - TAM_ZAMANLI/YARI_ZAMANLI/STAJYER, YILLIK/MAZERET/HASTALIK_RAPORU/UCRETSIZ -
-- saklanır). Bu satırların `code`si GÖREV'in "CAL-001" gibi sıra numaralı örnek formatı
-- YERİNE, mevcut/gerçek veriyle SIFIR veri taşıma riskiyle uyumlu kalması için bu enum
-- adlarının AYNISI olarak seçildi (bkz. PayrollService#generatePeriod - UCRETSIZ/
-- HASTALIK_RAPORU kodlarına göre "Eksik Gün Kesintisi" tetikleyen, DOKUNULMAYAN iş kuralı
-- bu sayede hiç bozulmaz) - ayrıca INVOICE_PROFILE (TEMEL_FATURA/TICARI_FATURA/EARSIV) ile
-- AYNI, bu projedeki YERLEŞİK "okunabilir enum-stili kod" konvansiyonuyla tutarlıdır.
-- Departman/Ünvan İSE bu görevden önce serbest metindi (hiçbir sabit/enum kısıtı yoktu),
-- bu yüzden GÖREV'in kendi "DEP-001"/"UNV-001" örnek formatı DOĞRUDAN uygulanabildi.
INSERT INTO master_data_items (company_id, category, code, name, extra_text, display_order)
VALUES
(1, 'HR_DEPARTMENT', 'DEP-001', 'Insan Kaynaklari', NULL, 1),
(1, 'HR_DEPARTMENT', 'DEP-002', 'Yazilim & AR-GE', NULL, 2),
(1, 'HR_DEPARTMENT', 'DEP-003', 'Satis & Pazarlama', NULL, 3),
(1, 'HR_DEPARTMENT', 'DEP-004', 'Muhasebe & Finans', NULL, 4),
(1, 'HR_DEPARTMENT', 'DEP-005', 'Operasyon', NULL, 5),
-- extra_text: Yabanci Dil Karsiligi (bkz. GÖREV bölüm 2.B).
(1, 'HR_JOB_TITLE', 'UNV-001', 'Uzman', 'Specialist', 1),
(1, 'HR_JOB_TITLE', 'UNV-002', 'Kidemli Yazilim Uzmani', 'Senior Software Engineer', 2),
(1, 'HR_JOB_TITLE', 'UNV-003', 'Mudur', 'Manager', 3),
(1, 'HR_JOB_TITLE', 'UNV-004', 'Genel Mudur', 'General Manager', 4),
-- bkz. yukarıdaki yorum - kod = mevcut EmploymentType enum adı (VERİ TAŞIMA YOK).
(1, 'HR_EMPLOYMENT_TYPE', 'TAM_ZAMANLI', 'Tam Zamanli', NULL, 1),
(1, 'HR_EMPLOYMENT_TYPE', 'YARI_ZAMANLI', 'Yari Zamanli', NULL, 2),
(1, 'HR_EMPLOYMENT_TYPE', 'STAJYER', 'Stajyer', NULL, 3),
-- extra_text: Ucret Durumu ('Ucretli'/'Ucretsiz', bkz. GÖREV bölüm 2.D) - kod = mevcut
-- LeaveType enum adı. HASTALIK_RAPORU 'Ucretsiz' olarak isaretlendi; bu SALT bilgilendirici
-- alandır (bkz. MasterDataSection.tsx extraOptions) - PayrollService'in eksik gün kesintisi
-- mantığı zaten (bu görevden ÖNCE de) HASTALIK_RAPORU'nu UCRETSIZ ile AYNI şekilde işliyordu
-- (kod DEĞİŞMEDİ, bu satır yalnızca o mevcut davranışla TUTARLI bir etiket ekliyor).
(1, 'HR_LEAVE_TYPE', 'YILLIK', 'Yillik Izin', 'Ucretli', 1),
(1, 'HR_LEAVE_TYPE', 'MAZERET', 'Mazeret', 'Ucretli', 2),
(1, 'HR_LEAVE_TYPE', 'HASTALIK_RAPORU', 'Hastalik/Rapor', 'Ucretsiz', 3),
(1, 'HR_LEAVE_TYPE', 'UCRETSIZ', 'Ucretsiz Izin', 'Ucretsiz', 4);
