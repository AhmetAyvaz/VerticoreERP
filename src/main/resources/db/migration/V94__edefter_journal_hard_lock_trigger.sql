-- =====================================================================
-- PROGRESS madde 127 FAZ 5 - spec §8 (HARD LOCK) Layer 4 (Database) + spec §17
-- (numbering immutability). e-Defter müteselsil numarası atanmış (edefter_journal_number
-- IS NOT NULL) bir yevmiye fişi ARTIK:
--   * silinemez (DELETE)
--   * tutar / hesap kodu / tarih değiştirilemez (UPDATE debit/credit/account_code/entry_date)
--   * müteselsil numarası değiştirilemez (sessiz yeniden numaralandırma yasak)
--
-- Trigger yalnızca bu KRİTİK muhasebe alanlarını korur; teknik/audit/submission/archive
-- metadata (edefter_period_id dışındaki e-Defter alanları burada yok zaten) engellenmez.
-- Uygulama katmanı (EdefterJournalLockService) + API + UI zaten önce devreye girer;
-- bu, doğrudan SQL'e karşı son savunma hattıdır (spec §8 "Layer 4", §78).
-- =====================================================================

CREATE OR REPLACE FUNCTION edefter_block_locked_journal_entry() RETURNS trigger AS $$
BEGIN
    IF (TG_OP = 'DELETE') THEN
        IF OLD.edefter_journal_number IS NOT NULL THEN
            RAISE EXCEPTION 'PERIOD_LOCKED: e-Defter numarası atanmış yevmiye fişi silinemez (id=%, no=%)',
                OLD.id, OLD.edefter_journal_number
                USING ERRCODE = 'raise_exception';
        END IF;
        RETURN OLD;
    ELSE
        IF OLD.edefter_journal_number IS NOT NULL AND (
               NEW.edefter_journal_number IS DISTINCT FROM OLD.edefter_journal_number
            OR NEW.entry_date IS DISTINCT FROM OLD.entry_date
            OR NEW.company_id IS DISTINCT FROM OLD.company_id
            OR NEW.is_deleted IS DISTINCT FROM OLD.is_deleted
        ) THEN
            RAISE EXCEPTION 'PERIOD_LOCKED: e-Defter numarası atanmış yevmiye fişinin kritik alanları değiştirilemez (id=%)', OLD.id
                USING ERRCODE = 'raise_exception';
        END IF;
        RETURN NEW;
    END IF;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_edefter_lock_journal_entries ON journal_entries;
CREATE TRIGGER trg_edefter_lock_journal_entries
    BEFORE UPDATE OR DELETE ON journal_entries
    FOR EACH ROW EXECUTE FUNCTION edefter_block_locked_journal_entry();

-- journal_entry_lines: parent fişin numarası atanmışsa satır tutar/hesap/silme kilitli.
CREATE OR REPLACE FUNCTION edefter_block_locked_journal_line() RETURNS trigger AS $$
DECLARE
    parent_number BIGINT;
    rec RECORD;
BEGIN
    rec := CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
    SELECT je.edefter_journal_number INTO parent_number
      FROM journal_entries je WHERE je.id = rec.journal_entry_id;

    IF parent_number IS NOT NULL THEN
        IF (TG_OP = 'DELETE') THEN
            RAISE EXCEPTION 'PERIOD_LOCKED: e-Defter kilitli fişin satırı silinemez (entry_id=%)', OLD.journal_entry_id
                USING ERRCODE = 'raise_exception';
        ELSIF (TG_OP = 'UPDATE') AND (
               NEW.debit IS DISTINCT FROM OLD.debit
            OR NEW.credit IS DISTINCT FROM OLD.credit
            OR NEW.account_code IS DISTINCT FROM OLD.account_code
        ) THEN
            RAISE EXCEPTION 'PERIOD_LOCKED: e-Defter kilitli fişin satır tutarı/hesabı değiştirilemez (entry_id=%)', OLD.journal_entry_id
                USING ERRCODE = 'raise_exception';
        ELSIF (TG_OP = 'INSERT') THEN
            RAISE EXCEPTION 'PERIOD_LOCKED: e-Defter kilitli fişe yeni satır eklenemez (entry_id=%)', NEW.journal_entry_id
                USING ERRCODE = 'raise_exception';
        END IF;
    END IF;
    RETURN rec;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_edefter_lock_journal_lines ON journal_entry_lines;
CREATE TRIGGER trg_edefter_lock_journal_lines
    BEFORE INSERT OR UPDATE OR DELETE ON journal_entry_lines
    FOR EACH ROW EXECUTE FUNCTION edefter_block_locked_journal_line();
