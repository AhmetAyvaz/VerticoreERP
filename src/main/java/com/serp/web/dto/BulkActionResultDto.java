package com.serp.web.dto;

import java.util.List;

/** bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT..." master prompt bölüm 8 - her toplu işlem
 * endpoint'i, seçilen kayıtlar TEK TEK işlenip başarılı/başarısız olanların ayrı ayrı
 * raporlandığı bu ortak sonuç zarfını döner (bir kaydın başarısız olması diğerlerini
 * ENGELLEMEZ - "Onaylama/GİB Gönder/İptal" gibi bağımsız durum geçişleri için doğru model;
 * TEK bir ACID transaction gerektiren "Toplu Tahsilat" bunun İSTİSNASIdır, bkz.
 * BulkInvoiceActionsService#bulkPayment). */
public record BulkActionResultDto(List<Long> succeeded, List<BulkActionFailureDto> failed) {}
