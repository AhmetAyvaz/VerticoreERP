-- bkz. test.md CON-07 - ApprovalWorkflowService.act eşzamanlı çift-verme koruması yoktu
-- (adım okunur → status==PENDING kontrol → yazılır; iki eşzamanlı çağrı ikisi de PENDING
-- görüp yazabiliyordu). @Version optimistic lock için version kolonu.

ALTER TABLE approval_steps ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
