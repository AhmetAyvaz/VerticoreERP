-- Bilanco yalnizca financial_statement_class dolu hesaplari toplar (AccountClassifier: ilk hane 1-5). Migration'larla / hesap
-- rolu varsayilanlariyla eklenen hesaplar (ornegin 500.01 SERMAYE, 360.xx, 108.02, 197.01, 397.01) bu alan bos kaldigi icin
-- Bilanco disinda kaliyor ve "Bilanco Denk Degil" hatasi veriyordu. Bos olanlar AccountClassifier ile ayni kuralla doldurulur.
UPDATE chart_of_accounts
SET financial_statement_class = CASE LEFT(account_code, 1)
        WHEN '1' THEN 'DONEN_VARLIK'
        WHEN '2' THEN 'DURAN_VARLIK'
        WHEN '3' THEN 'KV_YABANCI_KAYNAK'
        WHEN '4' THEN 'UV_YABANCI_KAYNAK'
        WHEN '5' THEN 'OZKAYNAK'
    END
WHERE financial_statement_class IS NULL
  AND LEFT(account_code, 1) IN ('1', '2', '3', '4', '5')
  AND NOT is_deleted;
