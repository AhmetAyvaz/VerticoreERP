-- "Siparis Onaylandiginda" (ORDER) tetikleme turu hicbir zaman uygulanmadi: ORDER secili depoda
-- Mal Kabul/Sevkiyat zemini isaretli olsa bile taslak dogmuyor, irsaliye stogu hemen etkiliyordu.
-- Secenek ekrandan kaldirildi; mevcut ORDER kayitlari calisan tek davranisa (INVOICE = Irsaliye/Fatura
-- kesildiginde) cevrilir. Zemini isaretli depolarda artik gercekten zemin devreye girer.
UPDATE warehouses SET inbound_trigger_type = 'INVOICE' WHERE inbound_trigger_type = 'ORDER';
UPDATE warehouses SET outbound_trigger_type = 'INVOICE' WHERE outbound_trigger_type = 'ORDER';
