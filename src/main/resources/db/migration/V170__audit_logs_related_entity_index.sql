-- bkz. PROGRESS madde 162 FAZ 5 - "Bağlı Belgeler" çekmecesindeki yeni "İşlem Tarihçesi" sekmesi
-- (GET /api/audit-logs/by-entity) her belge açılışında bu iki sütuna göre sorgu atacağından,
-- mevcut (company_id, severity, created_at) / (company_id, action_type, created_at) indeksleri
-- bu deseni desteklemiyor.
CREATE INDEX IF NOT EXISTS idx_audit_logs_related
    ON audit_logs (company_id, related_entity, related_id, created_at DESC);
