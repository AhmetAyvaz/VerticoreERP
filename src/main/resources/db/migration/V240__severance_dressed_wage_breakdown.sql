-- madde 242 kapanis plani adim 7-8 (test.md IK-01 / IK-03) - kidem/ihbar hesabinin seffafligi:
--   bare_gross_wage          : ciplak brut aylik ucret (NET sozlesmede bordro motoruyla net'ten brute cikilir)
--   regular_benefits_monthly : duzenli yardimlar (yemek + yol, aylik) - giydirilmis brut = ciplak + yardimlar
--   cumulative_tax_base_before : ihbar/izin gelir vergisinin ustune eklendigi yil ici kumulatif GV matrahi
ALTER TABLE severance_calculations
    ADD COLUMN IF NOT EXISTS bare_gross_wage NUMERIC(18, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS regular_benefits_monthly NUMERIC(18, 2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS cumulative_tax_base_before NUMERIC(18, 2) NOT NULL DEFAULT 0;
