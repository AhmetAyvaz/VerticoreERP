package com.serp.service;

import com.serp.domain.sales.Invoice;
import com.serp.repository.StorefrontRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * bkz. Faz S / S7d. Vitrin ayarı {@code invoice_moment = ON_SHIPMENT} ise, sipariş kargoya verildiğinde ERP'nin MEVCUT "siparişten faturaya" dönüşümü ({@link SalesOrderToInvoiceService#convert})
 * ile TASLAK satış faturası üretilir. Taslağın stok, cari, muhasebe ya da GİB üzerinde hiçbir etkisi yoktur: çalışan Satış > Faturalar'da inceler, onaylar ve gönderir (stok/cari/risk kuralları
 * ve e-fatura akışı ERP'nin kendi onay adımındadır; burada ONAYLANMAZ). Taslak üretimi sevki engellemez: kendi işleminde (sevk kaydedildikten sonra) çalışır, hata sipariş geçmişine not düşer.
 * Bilinen kapsam dışı: kargo/hizmet bedeli fatura satırına yansımaz; tahsilat kaydı (kart/kapıda/havale) ERP tahsilat ekranlarından yapılır.
 */
@Service
public class StoreInvoiceService {

    private static final Logger log = LoggerFactory.getLogger(StoreInvoiceService.class);

    private final JdbcTemplate jdbc;
    private final SalesOrderToInvoiceService orderToInvoice;
    private final StoreSystemActor systemActor;
    private final StorefrontRepository storefronts;
    private final StoreInvoiceService self;

    public StoreInvoiceService(JdbcTemplate jdbc, SalesOrderToInvoiceService orderToInvoice, StoreSystemActor systemActor, StorefrontRepository storefronts,
            @org.springframework.context.annotation.Lazy StoreInvoiceService self) {
        this.jdbc = jdbc;
        this.orderToInvoice = orderToInvoice;
        this.systemActor = systemActor;
        this.storefronts = storefronts;
        this.self = self;
    }

    /** Sevk kaydedildikten sonra (commit sonrası) taslak faturayı üretir; vitrin ayarı kapalıysa hiçbir şey yapmaz. */
    public void afterShipment(Long companyId, Long channelOrderId) {
        Runnable run = () -> {
            try {
                self.createDraftInNewTx(companyId, channelOrderId);
            } catch (RuntimeException e) {
                log.warn("Sevk sonrası taslak fatura üretilemedi (kanal siparişi {}): {}", channelOrderId, e.getMessage());
                jdbc.update("INSERT INTO channel_order_events (company_id, channel_order_id, from_status, to_status, reason) SELECT company_id, id, status, status, ? FROM channel_orders WHERE id = ?",
                        "Taslak fatura üretilemedi: " + clip(e.getMessage()), channelOrderId);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    run.run();
                }
            });
        } else {
            run.run();
        }
    }

    /** Commit sonrası çağrı için ayrı işlem (sevk kaydı zaten kalıcıdır). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String createDraftInNewTx(Long companyId, Long channelOrderId) {
        return createDraft(companyId, channelOrderId);
    }

    /** @return üretilen taslak fatura numarası; ayar kapalı / sipariş ERP'ye işlenmemiş / zaten faturalanmışsa null */
    @Transactional
    public String createDraft(Long companyId, Long channelOrderId) {
        var rows = jdbc.queryForList("SELECT o.sales_order_id, o.storefront_id, o.channel_order_no FROM channel_orders o WHERE o.id = ? AND o.company_id = ? AND o.status = 'PROCESSED'", channelOrderId, companyId);
        if (rows.isEmpty() || rows.get(0).get("sales_order_id") == null || rows.get(0).get("storefront_id") == null) {
            return null;
        }
        var sf = storefronts.findByIdAndCompanyIdAndIsDeletedFalse(((Number) rows.get(0).get("storefront_id")).longValue(), companyId).orElse(null);
        if (sf == null || !"ON_SHIPMENT".equals(sf.getInvoiceMoment())) {
            return null;
        }
        Long salesOrderId = ((Number) rows.get(0).get("sales_order_id")).longValue();
        if (jdbc.queryForObject("SELECT COUNT(*) FROM sales_order_invoices WHERE order_id = ?", Integer.class, salesOrderId) > 0) {
            return null; // zaten faturalanmış / taslağı var
        }
        Invoice inv = systemActor.run(companyId, () -> orderToInvoice.convert(companyId, systemActor.userId(companyId), salesOrderId, null));
        jdbc.update("INSERT INTO channel_order_events (company_id, channel_order_id, from_status, to_status, reason) VALUES (?, ?, 'PROCESSED', 'PROCESSED', ?)", companyId, channelOrderId,
                "Sevk sonrası taslak fatura üretildi: " + inv.getInvoiceNumber() + " (onay Satış > Faturalar'dan yapılır)");
        return inv.getInvoiceNumber();
    }

    private static String clip(String s) {
        return s == null ? "" : s.substring(0, Math.min(s.length(), 300));
    }
}
