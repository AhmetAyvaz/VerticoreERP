-- bkz. test.md 2. tur Alan 3 (Bordro) OBS-R2-G
--
-- V100 (madde 131) system_parameters.HR_SGK_EMPLOYEE_RATE değerini '15' olarak seed'ledi
-- (muhtemelen SGK işçi %14 + işsizlik işçi %1 birleşik düşünülerek). Oysa yasal bordro motoru
-- (LegalPayrollEngine / PayrollService) bu parametreyi YALNIZCA SGK işçi payı olarak kullanır ve
-- işsizlik payını AYRI bir parametreden (HR_UNEMPLOYMENT_EMPLOYEE_RATE, default '1') alır.
--
-- Gerçek çalışmada V103'ün payroll_parameter_versions tablosundaki '14' değeri öncelikli
-- olduğundan (PayrollService.paramStr önce oradan okur) etki gizli kalıyor; ANCAK V103'ten
-- SONRA oluşturulan bir şirkette payroll_parameter_versions boş olur ve system_parameters'taki
-- '15' kullanılır → SGK işçi kesintisi %15 + %1 = %16 (yasal %14+%1=%15 yerine).
--
-- Latent tuzağı kapatmak için system_parameters'taki '15' değerini '14'e düzelt.

UPDATE system_parameters
SET param_value = '14', updated_at = CURRENT_TIMESTAMP
WHERE param_key = 'HR_SGK_EMPLOYEE_RATE'
  AND param_value = '15';
