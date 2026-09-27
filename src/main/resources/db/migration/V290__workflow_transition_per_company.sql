-- İş Akışı'nı şirket bazlı yap (kullanıcı direktifi): workflow_transition artık her şirketin
-- KENDİ geçiş grafiğine sahip - global paylaşılan tek grafik değil. workflow_definition (belge
-- tipleri/durumlar) yapısal sabit olduğundan GLOBAL kalır; yalnızca "hangi geçişler açık" artık
-- şirket bazlı - Şablon Şirket klonlamasıyla (bkz. CompanyProvisioningService#cloneWorkflowTransitions)
-- yeni şirkete taşınır ve /config/workflows (Yapılandırma Erişimi) üzerinden şirket bazlı düzenlenir.

ALTER TABLE workflow_transition ADD COLUMN company_id BIGINT;

-- Mevcut satırlar önce şirket 1'e (varsayılan şablon şirket) atanır.
UPDATE workflow_transition SET company_id = 1 WHERE company_id IS NULL;

-- Eski (company_id'siz) tekillik kısıtı, aşağıdaki çoklu-şirket klonlamasıyla ÇAKIŞIR -
-- yeni (company_id dahil) kısıt en altta zaten kuruluyor.
DROP INDEX ux_workflow_transition;

-- Mevcut davranış TÜM şirketler için AYNEN korunsun diye: şirket 1 dışındaki her şirkete
-- şirket 1'in bugünkü grafiğinin TAM bir kopyası verilir (migration sonrası davranış değişmez).
INSERT INTO workflow_transition
    (document_type, from_state, to_state, guard_expression, side_effects, approval_rule_id,
     active, note, created_by, updated_by, version, company_id)
SELECT wt.document_type, wt.from_state, wt.to_state, wt.guard_expression, wt.side_effects,
       wt.approval_rule_id, wt.active, wt.note, wt.created_by, wt.updated_by, 0, c.id
FROM workflow_transition wt
JOIN companies c ON c.id <> 1
WHERE wt.company_id = 1;

ALTER TABLE workflow_transition ALTER COLUMN company_id SET NOT NULL;
ALTER TABLE workflow_transition ADD CONSTRAINT fk_workflow_transition_company
    FOREIGN KEY (company_id) REFERENCES companies(id);

DROP INDEX ix_workflow_transition_lookup;
CREATE UNIQUE INDEX ux_workflow_transition ON workflow_transition (company_id, document_type, from_state, to_state);
CREATE INDEX ix_workflow_transition_lookup ON workflow_transition (company_id, document_type, from_state);
