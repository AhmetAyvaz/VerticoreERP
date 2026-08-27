-- bkz. AUDIT_REPORT.md bulgu 1.1 "kur farkı" özelliğinin doğrulanması sırasında bulunan GERÇEK
-- bir hata: kur farkı ayarlanmış bir ödeme iptal edilince (PaymentController#cancel)
-- Payment.amount (GERÇEKTE hareket eden kasa/banka tutarı) carinin bakiyesine GERİ EKLENİYORDU
-- - ama create() sırasında cariden yalnızca booked TL tutarı kadar düşülmüştü. Bu, iptalde
-- cari bakiyede kur farkı kadar bir kalıntı tutarsızlık bırakıyordu. party_applied_amount
-- GERÇEKTEN carinin etkilendiği tutarı ayrı saklar (kur farkı yoksa amount ile aynıdır).
ALTER TABLE payments ADD COLUMN party_applied_amount NUMERIC(18,2);
UPDATE payments SET party_applied_amount = amount WHERE party_applied_amount IS NULL;
