-- DENETIM C4: gelen IADE tipli fatura satistan iade (credit_notes) taslagina donusur.
ALTER TABLE inbound_edocuments ADD COLUMN created_credit_note_id BIGINT;
