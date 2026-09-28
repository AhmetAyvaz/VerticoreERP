-- Q5: tarihli satır bulunmayan tarihler için düz (system_parameters) bordro varsayılanları 2026 değerlerine çekilir.
-- Yalnızca eski tohum değerinde kalanlar güncellenir; şirketin kendi girdiği değerlere dokunulmaz.
UPDATE system_parameters SET param_value = '33030.00'
 WHERE param_key = 'HR_MIN_WAGE_GROSS' AND param_value IN ('26005.50', '26005.5');
UPDATE system_parameters SET param_value = '297270.00'
 WHERE param_key = 'HR_SGK_CEILING' AND param_value IN ('195000', '195041.40', '195041.4');
UPDATE system_parameters SET param_value = '190000:15,400000:20,1500000:27,5300000:35,999999999:40'
 WHERE param_key = 'HR_INCOME_TAX_BRACKETS' AND param_value = '110000:15,230000:20,870000:27,3000000:35,999999999:40';
UPDATE system_parameters SET param_value = '73729.87'
 WHERE param_key = 'HR_SEVERANCE_CEILING' AND param_value IN ('46655.43');
