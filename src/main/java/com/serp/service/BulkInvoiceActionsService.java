package com.serp.service;

import com.serp.domain.common.EfaturaStatus;
import com.serp.domain.common.PartyType;
import com.serp.domain.finance.Payment;
import com.serp.domain.sales.Invoice;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PaymentRepository;
import com.serp.security.CurrentUser;
import com.serp.web.PaymentController;
import com.serp.web.dto.BulkActionFailureDto;
import com.serp.web.dto.BulkActionResultDto;
import com.serp.web.dto.BulkPaymentRequestDto;
import com.serp.web.dto.PaymentDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. "SERP ERP SYSTEM FEATURE ENHANCEMENT & MODULE REFACTORING" master prompt bölüm 8 -
 * Fatura Listesi Toplu İşlemler. Onaylama/GİB'e Gönder/İptal gibi BAĞIMSIZ durum geçişleri her
 * kayıt için AYRI AYRI denenir (bkz. {@link #runPerId} - biri başarısız olursa diğerleri
 * ETKİLENMEZ, sonuç {@link BulkActionResultDto} ile raporlanır). Toplu Tahsilat bunun
 * İSTİSNASIdır - TEK bir `@Transactional` içinde, FIFO dağıtımıyla çalışır (Strict ACID
 * Guard - herhangi bir satır başarısız olursa TÜMÜ geri alınır).
 */
@Service
public class BulkInvoiceActionsService {

    private final SalesInvoiceService salesInvoiceService;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentController paymentController;

    public BulkInvoiceActionsService(
            SalesInvoiceService salesInvoiceService,
            InvoiceRepository invoiceRepository,
            PaymentRepository paymentRepository,
            PaymentController paymentController) {
        this.salesInvoiceService = salesInvoiceService;
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.paymentController = paymentController;
    }

    private BulkActionResultDto runPerId(List<Long> ids, BiFunction<Long, Long, Object> action) {
        Long userId = CurrentUser.get().userId();
        List<Long> succeeded = new ArrayList<>();
        List<BulkActionFailureDto> failed = new ArrayList<>();
        for (Long id : ids) {
            try {
                action.apply(id, userId);
                succeeded.add(id);
            } catch (Exception e) {
                failed.add(new BulkActionFailureDto(id, e.getMessage()));
            }
        }
        return new BulkActionResultDto(succeeded, failed);
    }

    public BulkActionResultDto bulkApprove(List<Long> ids) {
        return runPerId(ids, salesInvoiceService::approve);
    }

    public BulkActionResultDto bulkSendToGib(List<Long> ids) {
        return runPerId(ids, salesInvoiceService::sendToGib);
    }

    /** bkz. GÖREV bölüm 8 - "Toplu İade / İptal Talebi": efaturaStatus'e göre doğru iptal
     * metodu (GİB'e gönderilmeden ÖNCE/SONRA) otomatik seçilir - {@link #runPerId} ile AYNI
     * "biri başarısız olursa diğerlerini ENGELLEMEZ" ilkesi. */
    public BulkActionResultDto bulkCancel(List<Long> ids) {
        return runPerId(ids, (id, userId) -> {
            Invoice invoice = invoiceRepository
                    .findById(id)
                    .filter(tg_ -> com.serp.security.TenantGuard.sameCompany(tg_.getCompanyId()))
                    .orElseThrow(() -> new IllegalArgumentException("Fatura bulunamadı: id=" + id));
            return invoice.getEfaturaStatus() == EfaturaStatus.NONE
                    ? salesInvoiceService.cancelBeforeGibSend(id, userId)
                    : salesInvoiceService.cancelApproved(id, userId);
        });
    }

    /** bkz. GÖREV bölüm 8 - "Toplu GİB Durum Sorgulama": bu sistemde GİB gönderimi zaten
     * SENKRON/simülasyon olduğundan (bkz. EfaturaStatus sınıf yorumu) "sorgulama" mevcut
     * durumun dürüstçe raporlanmasıdır - sahte bir ağ çağrısı UYDURULMAZ. */
    public List<InvoiceGibStatusDto> bulkGibStatus(List<Long> ids) {
        List<InvoiceGibStatusDto> result = new ArrayList<>();
        for (Long id : ids) {
            invoiceRepository
                    .findById(id)
                    .ifPresent(inv -> result.add(new InvoiceGibStatusDto(
                            inv.getId(), inv.getInvoiceNumber(), inv.getEfaturaStatus() == null ? null : inv.getEfaturaStatus().name())));
        }
        return result;
    }

    public record InvoiceGibStatusDto(Long invoiceId, String invoiceNumber, String efaturaStatus) {}

    /** bkz. GÖREV bölüm 8 - "Toplu Tahsilat Girişi" (Strict ACID FIFO Guard + Idempotency-Key).
     * Tek bir tutar, seçilen faturaların en ESKİ tarihlisinden başlayarak açık bakiyelerine
     * FIFO dağıtılır; her dilim GERÇEK {@link PaymentController#create} akışından (komisyon/
     * KDV hesabı, Kasa Yetersiz Bakiye Guard'ı, Yevmiye Fişi, cari bakiye güncellemesi TAMAMI
     * dahil) geçirilir - kod tekrarı/mantık kayması riski YOK. Idempotency-Key, batch'in İLK
     * dilimine "#1" son eki ile damgalanır; aynı anahtarla tekrar gelen istek bu sentinel'i
     * bulup TÜM batch'i zaten işlenmiş kabul eder (bkz. PaymentController#create'in kendi
     * anahtar-bazlı tekilleştirmesi).
     */
    @Transactional
    public List<PaymentDto> bulkPayment(BulkPaymentRequestDto request, String idempotencyKey) {
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Long companyId = CurrentUser.get().companyId();
            if (paymentRepository.findByCompanyIdAndIdempotencyKey(companyId, idempotencyKey + "#1").isPresent()) {
                // Zaten islenmis - bkz. sinif yorumu. Mukerrer POST zararsiz hale getirilir.
                return List.of();
            }
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("Tahsilat tutari sifirdan buyuk olmalıdır");
        }
        List<Invoice> invoices = invoiceRepository.findAllById(request.invoiceIds());
        if (invoices.size() != request.invoiceIds().size()) {
            throw new BusinessRuleViolationException("Bir veya daha fazla fatura bulunamadı");
        }
        invoices.sort(Comparator.comparing(Invoice::getInvoiceDate));

        BigDecimal remaining = request.amount();
        List<PaymentDto> created = new ArrayList<>();
        int index = 0;
        for (Invoice invoice : invoices) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal alreadyPaid = paymentRepository.findByCompanyIdAndMatchedInvoiceIdAndStatus(
                            invoice.getCompanyId(), invoice.getId(), "ACTIVE")
                    .stream()
                    .map(Payment::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal openBalance = invoice.getGrandTotal().subtract(alreadyPaid);
            if (openBalance.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal allocation = remaining.min(openBalance);

            PaymentDto dto = new PaymentDto();
            dto.setPaymentType("TAHSILAT");
            dto.setPaymentMethod(request.paymentMethod());
            dto.setPartyType(PartyType.CUSTOMER.name());
            dto.setPartyId(invoice.getCustomerId());
            dto.setCashBankAccountId(request.cashBankAccountId());
            dto.setAmount(allocation);
            dto.setPaymentDate(request.paymentDate());
            dto.setMatchedInvoiceId(invoice.getId());

            index++;
            String sliceKey = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey + "#" + index;
            created.add(paymentController.create(dto, sliceKey));
            remaining = remaining.subtract(allocation);
        }
        return created;
    }
}
