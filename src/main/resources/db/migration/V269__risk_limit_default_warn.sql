-- Risk limiti tanımlı müşteride limit aşımı hiç uyarı vermiyordu (varsayılan ALLOW); en az uyarı + iz bırakılır.
UPDATE system_parameters SET param_value = 'WARN_AND_ALLOW'
WHERE param_key = 'SALES_CUST_RISK_EXCEEDED_ACTION' AND param_value = 'ALLOW';
