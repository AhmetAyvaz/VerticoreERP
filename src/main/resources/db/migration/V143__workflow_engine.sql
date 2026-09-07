-- bkz. test.md §15 (RC-4) - Workflow Engine FAZ 1. Belge durum-geçiş kuralları artık kod değil VERİ:
-- SalesOrderStateMachine / PurchaseOrderStateMachine / OfferStateMachine / DeliveryNoteStateMachine /
-- CheckNoteController.ALLOWED_TRANSITIONS statik EnumMap'leri bu tabloya taşındı. Generic WorkflowEngine
-- bu tabloyu okur; geçiş satırı yoksa → 400/409 (belge tipine göre). e-Defter kendi
-- EdefterStateTransitionService + edefter_state_transitions altyapısında kalır (kapsam dışı).

CREATE TABLE workflow_definition (
    document_type   VARCHAR(40) PRIMARY KEY,   -- SALES_ORDER | PURCHASE_ORDER | OFFER | DELIVERY_NOTE | CHECK_NOTE
    label           VARCHAR(120) NOT NULL,
    states          TEXT        NOT NULL,       -- tüm durumlar, virgülle ayrık (sıra = UI gösterim sırası)
    initial_state   VARCHAR(40) NOT NULL,
    terminal_states TEXT        NOT NULL DEFAULT '',
    note            VARCHAR(300)
);

CREATE TABLE workflow_transition (
    id               BIGSERIAL PRIMARY KEY,
    document_type    VARCHAR(40) NOT NULL REFERENCES workflow_definition(document_type),
    from_state       VARCHAR(40) NOT NULL,
    to_state         VARCHAR(40) NOT NULL,
    guard_expression VARCHAR(500),              -- FAZ 2: SpEL, ör. "#doc.total <= 50000"
    side_effects     VARCHAR(300),              -- FAZ 3: POST_JOURNAL,DEDUCT_STOCK,... virgülle
    approval_rule_id BIGINT,                    -- FAZ 3
    active           BOOLEAN     NOT NULL DEFAULT true,
    note             VARCHAR(300),
    created_by       BIGINT,
    created_at       TIMESTAMP   NOT NULL DEFAULT now(),
    updated_by       BIGINT,
    updated_at       TIMESTAMP,
    version          BIGINT      NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX ux_workflow_transition ON workflow_transition (document_type, from_state, to_state);
CREATE INDEX ix_workflow_transition_lookup ON workflow_transition (document_type, from_state);

INSERT INTO workflow_definition (document_type, label, states, initial_state, terminal_states, note) VALUES
 ('SALES_ORDER',    'Satış Siparişi',   'DRAFT,PENDING_APPROVAL,APPROVED,PARTIALLY_FULFILLED,FULFILLED,CANCELLED', 'DRAFT', 'CANCELLED',
    'V143: SalesOrderStateMachine''den taşındı. PARTIALLY_FULFILLED<->FULFILLED iç yeniden-hesap ile de oluşur.'),
 ('PURCHASE_ORDER', 'Satın Alma Siparişi','DRAFT,PENDING_APPROVAL,APPROVED,PARTIALLY_RECEIVED,FULFILLED,CANCELLED', 'DRAFT', 'CANCELLED',
    'V143: PurchaseOrderStateMachine''den taşındı.'),
 ('OFFER',          'Teklif',           'DRAFT,SENT,ACCEPTED,REJECTED,EXPIRED,CONVERTED_TO_ORDER,CANCELLED', 'DRAFT', 'CONVERTED_TO_ORDER,CANCELLED',
    'V143: OfferStateMachine''den taşındı. Satış + Satın Alma teklifleri aynı grafiği paylaşır.'),
 ('DELIVERY_NOTE',  'İrsaliye',         'TASLAK,KAYDEDILDI,ONAYLANDI,HATA_ALINDI,GIB_ONAYLANDI,KISMI_ONAYLANDI,GIB_REDDEDILDI', 'TASLAK', 'GIB_ONAYLANDI,KISMI_ONAYLANDI,GIB_REDDEDILDI',
    'V143: DeliveryNoteStateMachine''den taşındı. GIB_* terminal - ayrı belge üretilir.'),
 ('CHECK_NOTE',     'Çek / Senet',      'PORTFOYDE,TAHSILDE,TEMINATA_VERILDI,TAHSIL_EDILDI,CIRO_EDILDI,KARSILIKSIZ,IADE_EDILDI', 'PORTFOYDE', 'CIRO_EDILDI,KARSILIKSIZ,IADE_EDILDI',
    'V143: CheckNoteController.ALLOWED_TRANSITIONS''dan taşındı.');

INSERT INTO workflow_transition (document_type, from_state, to_state, note) VALUES
 -- SALES_ORDER
 ('SALES_ORDER', 'DRAFT',                'PENDING_APPROVAL',      NULL),
 ('SALES_ORDER', 'DRAFT',                'CANCELLED',             NULL),
 ('SALES_ORDER', 'PENDING_APPROVAL',     'APPROVED',              NULL),
 ('SALES_ORDER', 'PENDING_APPROVAL',     'DRAFT',                 NULL),
 ('SALES_ORDER', 'PENDING_APPROVAL',     'CANCELLED',             NULL),
 ('SALES_ORDER', 'APPROVED',             'PARTIALLY_FULFILLED',   NULL),
 ('SALES_ORDER', 'APPROVED',             'FULFILLED',             NULL),
 ('SALES_ORDER', 'APPROVED',             'CANCELLED',             NULL),
 ('SALES_ORDER', 'PARTIALLY_FULFILLED',  'FULFILLED',             NULL),
 ('SALES_ORDER', 'PARTIALLY_FULFILLED',  'APPROVED',              NULL),
 ('SALES_ORDER', 'PARTIALLY_FULFILLED',  'CANCELLED',             NULL),
 ('SALES_ORDER', 'FULFILLED',            'PARTIALLY_FULFILLED',   'Sevkiyat geri alınınca iç yeniden-hesap'),
 ('SALES_ORDER', 'FULFILLED',            'CANCELLED',             NULL),
 -- PURCHASE_ORDER
 ('PURCHASE_ORDER', 'DRAFT',             'PENDING_APPROVAL',      NULL),
 ('PURCHASE_ORDER', 'DRAFT',             'CANCELLED',             NULL),
 ('PURCHASE_ORDER', 'PENDING_APPROVAL',  'APPROVED',              NULL),
 ('PURCHASE_ORDER', 'PENDING_APPROVAL',  'DRAFT',                 NULL),
 ('PURCHASE_ORDER', 'PENDING_APPROVAL',  'CANCELLED',             NULL),
 ('PURCHASE_ORDER', 'APPROVED',          'PARTIALLY_RECEIVED',    NULL),
 ('PURCHASE_ORDER', 'APPROVED',          'FULFILLED',             NULL),
 ('PURCHASE_ORDER', 'APPROVED',          'CANCELLED',             NULL),
 ('PURCHASE_ORDER', 'PARTIALLY_RECEIVED','FULFILLED',             NULL),
 ('PURCHASE_ORDER', 'PARTIALLY_RECEIVED','APPROVED',              NULL),
 ('PURCHASE_ORDER', 'PARTIALLY_RECEIVED','CANCELLED',             NULL),
 ('PURCHASE_ORDER', 'FULFILLED',         'PARTIALLY_RECEIVED',    'Mal kabulü geri alınınca iç yeniden-hesap'),
 ('PURCHASE_ORDER', 'FULFILLED',         'CANCELLED',             NULL),
 -- OFFER
 ('OFFER', 'DRAFT',    'SENT',              NULL),
 ('OFFER', 'DRAFT',    'CANCELLED',         NULL),
 ('OFFER', 'SENT',     'ACCEPTED',          NULL),
 ('OFFER', 'SENT',     'REJECTED',          NULL),
 ('OFFER', 'SENT',     'EXPIRED',           NULL),
 ('OFFER', 'SENT',     'CANCELLED',         NULL),
 ('OFFER', 'ACCEPTED', 'CONVERTED_TO_ORDER','Yalnızca başarılı dönüşüm sonrası servis yazar'),
 ('OFFER', 'ACCEPTED', 'CANCELLED',         NULL),
 ('OFFER', 'REJECTED', 'SENT',              'Revize edilip yeniden gönderilebilir'),
 ('OFFER', 'REJECTED', 'CANCELLED',         NULL),
 ('OFFER', 'EXPIRED',  'SENT',              'Revize edilip yeniden gönderilebilir'),
 ('OFFER', 'EXPIRED',  'CANCELLED',         NULL),
 -- DELIVERY_NOTE
 ('DELIVERY_NOTE', 'TASLAK',      'KAYDEDILDI',      NULL),
 ('DELIVERY_NOTE', 'KAYDEDILDI',  'TASLAK',          'Reddet - stok yok'),
 ('DELIVERY_NOTE', 'KAYDEDILDI',  'ONAYLANDI',       'Onayla - stok burada uygulanır'),
 ('DELIVERY_NOTE', 'ONAYLANDI',   'TASLAK',          'Taslağa geri al - reverseStock'),
 ('DELIVERY_NOTE', 'ONAYLANDI',   'HATA_ALINDI',     NULL),
 ('DELIVERY_NOTE', 'ONAYLANDI',   'GIB_ONAYLANDI',   NULL),
 ('DELIVERY_NOTE', 'ONAYLANDI',   'KISMI_ONAYLANDI', NULL),
 ('DELIVERY_NOTE', 'ONAYLANDI',   'GIB_REDDEDILDI',  NULL),
 ('DELIVERY_NOTE', 'HATA_ALINDI', 'TASLAK',          'Stok geri alınır'),
 ('DELIVERY_NOTE', 'HATA_ALINDI', 'ONAYLANDI',       'Stok tekrar uygulanmadan yeniden gönderim'),
 -- CHECK_NOTE
 ('CHECK_NOTE', 'PORTFOYDE',        'TAHSILDE',         NULL),
 ('CHECK_NOTE', 'PORTFOYDE',        'TEMINATA_VERILDI', NULL),
 ('CHECK_NOTE', 'PORTFOYDE',        'CIRO_EDILDI',      NULL),
 ('CHECK_NOTE', 'PORTFOYDE',        'TAHSIL_EDILDI',    NULL),
 ('CHECK_NOTE', 'PORTFOYDE',        'KARSILIKSIZ',      NULL),
 ('CHECK_NOTE', 'PORTFOYDE',        'IADE_EDILDI',      NULL),
 ('CHECK_NOTE', 'TAHSILDE',         'PORTFOYDE',        NULL),
 ('CHECK_NOTE', 'TAHSILDE',         'TAHSIL_EDILDI',    NULL),
 ('CHECK_NOTE', 'TAHSILDE',         'KARSILIKSIZ',      NULL),
 ('CHECK_NOTE', 'TEMINATA_VERILDI', 'PORTFOYDE',        NULL),
 ('CHECK_NOTE', 'TAHSIL_EDILDI',    'KARSILIKSIZ',      NULL),
 ('CHECK_NOTE', 'TAHSIL_EDILDI',    'IADE_EDILDI',      NULL);
