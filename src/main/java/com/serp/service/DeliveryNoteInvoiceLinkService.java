package com.serp.service;

import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.deliverynote.InvoiceDeliveryNote;
import com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNote;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * bkz. PROGRESS madde 162 FAZ 1 - {@link OfferOrderLinkService} ile AYNI "stateless resync"
 * deseni, aşağı yönde (İrsaliye → Fatura). En kritik olanı: bu servis İrsaliye'nin {@code
 * OPEN↔INVOICED} durum çevrimini de yönetir - {@code SalesInvoiceController}/{@code
 * PurchaseInvoiceController}'ın eskiden yalnızca {@code create()}'te çalışan {@code
 * linkSourceDeliveryNotes} mantığı buraya taşınmıştır (hem {@code create()} hem {@code update()}
 * artık AYNI kod yolunu kullanır).
 *
 * <p>Kaynak DN kümesi iki FK'nin BİRLEŞİMİNDEN çözülür: {@code sourceDespatchId} (belge-seviyesi,
 * {@code DeliveryNoteToInvoiceService}'in tam dönüşümü - zaten doğrudan bir İrsaliye id'sidir) VE
 * {@code sourceDeliveryNoteItemId} (kalem-seviyesi, "Belge Çağır" kısmi içe aktarımı - {@code
 * DeliveryNoteRepository#findDeliveryNoteIdsByItemIds} ile çözülür). Her iki yol da AYNI join
 * tablosuna yazar, dolayısıyla bu birleşim güncel bağlantı durumunu doğru yansıtır.
 *
 * <p>Kaldırılan bağlantı → {@link #reopenDeliveryNoteIfInvoiced} - eskiden {@code
 * SalesInvoiceService#reverseBusinessEffects} ve {@code PurchaseInvoiceService
 * #reactivateLinkedDeliveryNotes} içinde AYRI AYRI yazılmış birebir aynı mantığın TEK, paylaşılan
 * kopyası (ikisi de artık bunu çağırır).
 */
@Service
public class DeliveryNoteInvoiceLinkService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;

    public DeliveryNoteInvoiceLinkService(
            DeliveryNoteRepository deliveryNoteRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
    }

    /** bkz. eski {@code SalesInvoiceController.linkSourceDeliveryNotes} - Satış: yeni bağlanan
     * irsaliye KOŞULSUZ {@code INVOICED}'e çevrilir. */
    @Transactional
    public void sync(Invoice invoice) {
        Set<Long> nowIds = new HashSet<>();
        invoice.getItems().stream().map(InvoiceItem::getSourceDespatchId).filter(Objects::nonNull).forEach(nowIds::add);
        List<Long> viaItem = invoice.getItems().stream()
                .map(InvoiceItem::getSourceDeliveryNoteItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!viaItem.isEmpty()) {
            nowIds.addAll(deliveryNoteRepository.findDeliveryNoteIdsByItemIds(viaItem));
        }

        List<InvoiceDeliveryNote> existingJoins = invoiceDeliveryNoteRepository.findByIdInvoiceId(invoice.getId());
        Set<Long> wasIds = new HashSet<>();
        for (InvoiceDeliveryNote j : existingJoins) {
            wasIds.add(j.getId().getDeliveryNoteId());
        }

        for (Long dnId : nowIds) {
            if (wasIds.contains(dnId)) {
                continue;
            }
            DeliveryNote dn = deliveryNoteRepository.findById(dnId)
                    .orElseThrow(() -> new BusinessRuleViolationException("Irsaliye bulunamadi: id=" + dnId));
            if (dn.getStatus() != DeliveryNoteStatus.OPEN) {
                throw new BusinessRuleViolationException(
                        "Sadece Acik (OPEN) durumundaki irsaliyeler faturaya baglanabilir: id=" + dnId);
            }
            dn.setStatus(DeliveryNoteStatus.INVOICED);
            deliveryNoteRepository.save(dn);
            invoiceDeliveryNoteRepository.save(new InvoiceDeliveryNote(invoice.getId(), dnId));
        }
        for (InvoiceDeliveryNote j : existingJoins) {
            Long dnId = j.getId().getDeliveryNoteId();
            if (!nowIds.contains(dnId)) {
                invoiceDeliveryNoteRepository.delete(j);
                reopenDeliveryNoteIfInvoiced(dnId);
            }
        }
    }

    @Transactional
    public void revertAll(Invoice invoice) {
        invoiceDeliveryNoteRepository.findByIdInvoiceId(invoice.getId()).forEach(j -> {
            invoiceDeliveryNoteRepository.delete(j);
            reopenDeliveryNoteIfInvoiced(j.getId().getDeliveryNoteId());
        });
    }

    /** bkz. eski {@code PurchaseInvoiceController.linkSourceDeliveryNotes} - Satın Alma (madde
     * 161 FAZ 2 - kısmi faturalama): irsaliye yalnızca TÜM kalemleri (bu fatura taslağındaki
     * miktarlarla birlikte) tükendiyse {@code INVOICED} işaretlenir, aksi halde {@code OPEN}
     * kalır (kalan miktar başka bir faturada tekrar çekilebilir) - Satış'taki koşulsuz flip'ten
     * FARKLI, bu asimetri BİLİNÇLİ olarak korunur. */
    @Transactional
    public void sync(PurchaseInvoice invoice) {
        Set<Long> nowIds = new HashSet<>();
        invoice.getItems().stream().map(PurchaseInvoiceItem::getSourceDespatchId).filter(Objects::nonNull).forEach(nowIds::add);
        List<Long> viaItem = invoice.getItems().stream()
                .map(PurchaseInvoiceItem::getSourceDeliveryNoteItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!viaItem.isEmpty()) {
            nowIds.addAll(deliveryNoteRepository.findDeliveryNoteIdsByItemIds(viaItem));
        }

        List<PurchaseInvoiceDeliveryNote> existingJoins =
                purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(invoice.getId());
        Set<Long> wasIds = new HashSet<>();
        for (PurchaseInvoiceDeliveryNote j : existingJoins) {
            wasIds.add(j.getId().getDeliveryNoteId());
        }

        for (Long dnId : nowIds) {
            if (wasIds.contains(dnId)) {
                continue;
            }
            DeliveryNote dn = deliveryNoteRepository.findById(dnId)
                    .orElseThrow(() -> new BusinessRuleViolationException("Irsaliye bulunamadi: id=" + dnId));
            if (dn.getStatus() != DeliveryNoteStatus.OPEN) {
                throw new BusinessRuleViolationException(
                        "Sadece Acik (OPEN) durumundaki irsaliyeler faturaya baglanabilir: id=" + dnId);
            }
            boolean fullyConsumed = dn.getItems().stream().allMatch(dni -> {
                BigDecimal inThisInvoice = invoice.getItems().stream()
                        .filter(it -> dni.getId().equals(it.getSourceDeliveryNoteItemId()))
                        .map(PurchaseInvoiceItem::getQuantity)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                return dni.getRemainingInvoiceQuantity().subtract(inThisInvoice).signum() <= 0;
            });
            if (fullyConsumed) {
                dn.setStatus(DeliveryNoteStatus.INVOICED);
                deliveryNoteRepository.save(dn);
            }
            purchaseInvoiceDeliveryNoteRepository.save(new PurchaseInvoiceDeliveryNote(invoice.getId(), dnId));
        }
        for (PurchaseInvoiceDeliveryNote j : existingJoins) {
            Long dnId = j.getId().getDeliveryNoteId();
            if (!nowIds.contains(dnId)) {
                purchaseInvoiceDeliveryNoteRepository.delete(j);
                reopenDeliveryNoteIfInvoiced(dnId);
            }
        }
    }

    @Transactional
    public void revertAll(PurchaseInvoice invoice) {
        purchaseInvoiceDeliveryNoteRepository.findByIdPurchaseInvoiceId(invoice.getId()).forEach(j -> {
            purchaseInvoiceDeliveryNoteRepository.delete(j);
            reopenDeliveryNoteIfInvoiced(j.getId().getDeliveryNoteId());
        });
    }

    /** bkz. eski {@code SalesInvoiceService#reverseBusinessEffects} / {@code
     * PurchaseInvoiceService#reactivateLinkedDeliveryNotes} - AUDIT_REPORT.md bulgu 1.2: bağlantı
     * kopunca (fatura iptali/reddi/silinmesi VEYA madde 162'nin taslak-düzenleme unlink'i) irsaliye
     * `INVOICED`den `OPEN`e döner ki aynı sevkiyat başka bir faturayla yeniden faturalandırılabilsin
     * (stoka TEKRAR dokunulmaz - mal zaten fiziksel olarak teslim edilmiş/alınmıştı, bu hâlâ geçerli). */
    public void reopenDeliveryNoteIfInvoiced(Long deliveryNoteId) {
        deliveryNoteRepository.findById(deliveryNoteId).ifPresent(dn -> {
            if (dn.getStatus() == DeliveryNoteStatus.INVOICED) {
                dn.setStatus(DeliveryNoteStatus.OPEN);
                deliveryNoteRepository.save(dn);
            }
        });
    }
}
