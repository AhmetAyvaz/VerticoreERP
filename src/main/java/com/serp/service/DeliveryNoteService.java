package com.serp.service;

import com.serp.domain.common.DocumentStatus;
import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.deliverynote.DespatchEfaturaStatus;
import com.serp.domain.inventory.StockMovementType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.serp.repository.DeliveryNoteRepository;

/**
 * Acik irsaliye onayi (stok hareketi) ve iptali (otomatik ters stok kaydi)
 * (bkz. serp-spec.md SS1.7, SS2.6 ve SS15 madde 4b). delivery_notes
 * semasinda ayri bir DRAFT/APPROVED durumu yoktur (durum OPEN olarak
 * baslar); bu nedenle "onay", irsaliyenin olusturuldugu anda stok
 * hareketiyle birlikte uygulanir.
 */
@Service
public class DeliveryNoteService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final StockMovementService stockMovementService;
    private final SalesRuleValidationService salesRuleValidationService;

    public DeliveryNoteService(
            DeliveryNoteRepository deliveryNoteRepository,
            StockMovementService stockMovementService,
            SalesRuleValidationService salesRuleValidationService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.salesRuleValidationService = salesRuleValidationService;
    }

    /** Yeni acik irsaliyeyi kaydeder ve yonune gore stok hareketini (IRSALIYE_GIRIS/IRSALIYE_CIKIS) olusturur. */
    @Transactional
    public DeliveryNote create(DeliveryNote deliveryNote) {
        if (deliveryNote.getDirection() == Direction.SALES) {
            salesRuleValidationService.validateDeliveryNoteDeadline(
                    deliveryNote.getCompanyId(), deliveryNote.getPartyId(), Direction.SALES);
        }
        deliveryNote.setStatus(DeliveryNoteStatus.OPEN);
        deliveryNote.setCreatedAt(LocalDateTime.now());
        DeliveryNote saved = deliveryNoteRepository.save(deliveryNote);
        applyStock(saved);
        return saved;
    }

    /**
     * Irsaliye iptali: stok otomatik olarak ters kayitla (IRSALIYE_IPTAL)
     * duzeltilir - manuel duzeltme gerekmez (bkz. SS1.7 [YENI]).
     */
    @Transactional
    public DeliveryNote cancel(Long deliveryNoteId) {
        DeliveryNote deliveryNote = deliveryNoteRepository
                .findById(deliveryNoteId)
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadi: id=" + deliveryNoteId));
        if (deliveryNote.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new IllegalStateException("Sadece OPEN durumundaki irsaliye iptal edilebilir: id=" + deliveryNoteId);
        }
        reverseStock(deliveryNote);
        deliveryNote.setStatus(DeliveryNoteStatus.CANCELLED);
        return deliveryNoteRepository.save(deliveryNote);
    }

    /**
     * bkz. PROGRESS.md madde 39 - Irsaliye Listesi "Duzenle" aksiyonu: yalnizca OPEN irsaliye
     * icin. Irsaliye olusturulunca stok ANINDA hareket ettigi icin (bkz. create()), duzenlemede
     * ONCE eski kalemlerin stok etkisi ters kayitla (IRSALIYE_IPTAL) geri alinir, SONRA yeni
     * kalemlerle stok tekrar hareket ettirilir (IRSALIYE_GIRIS/CIKIS) - net etki, kullanicinin
     * yeni girdigi miktarlarla birebir eslesir; durum/kayit numarasi degismez.
     */
    @Transactional
    public DeliveryNote update(Long deliveryNoteId, DeliveryNote updated) {
        DeliveryNote existing = deliveryNoteRepository
                .findById(deliveryNoteId)
                .orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadi: id=" + deliveryNoteId));
        if (existing.getStatus() != DeliveryNoteStatus.OPEN) {
            throw new IllegalStateException("Sadece OPEN durumundaki irsaliye duzenlenebilir: id=" + deliveryNoteId);
        }
        reverseStock(existing);

        existing.setPartyType(updated.getPartyType());
        existing.setPartyId(updated.getPartyId());
        existing.setWarehouseId(updated.getWarehouseId());
        existing.setDeliveryDate(updated.getDeliveryDate());
        existing.setShippingAddressId(updated.getShippingAddressId());
        existing.setActualShipDate(updated.getActualShipDate());
        existing.setVehiclePlate(updated.getVehiclePlate());
        existing.setCarrierTaxNumber(updated.getCarrierTaxNumber());
        existing.setDriverName(updated.getDriverName());
        existing.getItems().clear();
        for (DeliveryNoteItem item : updated.getItems()) {
            item.setDeliveryNote(existing);
            existing.getItems().add(item);
        }

        DeliveryNote saved = deliveryNoteRepository.save(existing);
        applyStock(saved);
        return saved;
    }

    private void applyStock(DeliveryNote saved) {
        StockMovementType movementType =
                saved.getDirection() == Direction.SALES ? StockMovementType.IRSALIYE_CIKIS : StockMovementType.IRSALIYE_GIRIS;
        for (DeliveryNoteItem item : saved.getItems()) {
            if (saved.getDirection() == Direction.SALES) {
                stockMovementService.recordOut(
                        saved.getCompanyId(), item.getProductId(), saved.getWarehouseId(), movementType, saved.getId(),
                        baseUnitQuantity(item), item.getUnitPrice());
            } else {
                stockMovementService.recordIn(
                        saved.getCompanyId(), item.getProductId(), saved.getWarehouseId(), movementType, saved.getId(),
                        baseUnitQuantity(item), item.getUnitPrice());
            }
        }
    }

    /** Orijinal hareket SALES ise stok cikisiydi -> ters kayit giris; PURCHASE ise tam tersi. */
    private void reverseStock(DeliveryNote deliveryNote) {
        for (DeliveryNoteItem item : deliveryNote.getItems()) {
            if (deliveryNote.getDirection() == Direction.SALES) {
                stockMovementService.recordIn(
                        deliveryNote.getCompanyId(), item.getProductId(), deliveryNote.getWarehouseId(),
                        StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(), baseUnitQuantity(item), item.getUnitPrice());
            } else {
                stockMovementService.recordOut(
                        deliveryNote.getCompanyId(), item.getProductId(), deliveryNote.getWarehouseId(),
                        StockMovementType.IRSALIYE_IPTAL, deliveryNote.getId(), baseUnitQuantity(item), item.getUnitPrice());
            }
        }
    }

    /** bkz. GÖREV bölüm 4 (madde 46) - stok DAİMA Ana Birim cinsinden hareket eder; İkincil
     * Birim (orn. KOLİ) seçilen bir satırda gerçek stok etkisi Miktar × Çarpan kadardır. */
    private BigDecimal baseUnitQuantity(DeliveryNoteItem item) {
        BigDecimal multiplier = item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier();
        return item.getQuantity().multiply(multiplier);
    }

    // =========================================================================================
    // bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
    // prompt bölüm 12/13 - e-İrsaliye Statü ve Lojistik Yönetimi State Machine.
    // =========================================================================================

    private DeliveryNote get(Long id) {
        return deliveryNoteRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Irsaliye bulunamadi: id=" + id));
    }

    /** bkz. sınıf yorumu - "Taslak" -&gt; "Onay Bekliyor" (dahili onay akışı; bkz.
     * SalesInvoiceService#submitForApproval AYNI ilke - HİÇBİR stok/GİB etkisi yoktur).
     * <b>Bilinçli kapsam sınırı:</b> yeni irsaliyeler mevcut, DEĞİŞTİRİLMEMİŞ create()
     * akışında {@code approvalStatus=APPROVED} olarak (stokla BİRLİKTE, anında) doğar - bu
     * ekran/endpoint'ler var ve DOĞRU çalışır ama irsaliye oluşturma formu bilinçli olarak
     * "Taslak başlat" seçeneği SUNMAZ (stok hareketinin zamanlamasını değiştirmek - Taslak'ta
     * stok düşmemeli - bu görevin kapsamının çok ötesinde bir mimari değişiklik gerektirirdi,
     * bkz. PROGRESS.md). */
    @Transactional
    public DeliveryNote submitForApproval(Long id) {
        DeliveryNote dn = get(id);
        if (dn.getApprovalStatus() != DocumentStatus.DRAFT) {
            throw new BusinessRuleViolationException("Yalnızca Taslak durumundaki irsaliye onaya gönderilebilir: id=" + id);
        }
        dn.setApprovalStatus(DocumentStatus.PENDING_APPROVAL);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    @Transactional
    public DeliveryNote approveInternal(Long id) {
        DeliveryNote dn = get(id);
        if (dn.getApprovalStatus() != DocumentStatus.DRAFT && dn.getApprovalStatus() != DocumentStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException("Yalnızca Taslak veya Onay Bekliyor durumundaki irsaliye onaylanabilir: id=" + id);
        }
        dn.setApprovalStatus(DocumentStatus.APPROVED);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    @Transactional
    public DeliveryNote rejectApprovalInternal(Long id, String reason) {
        DeliveryNote dn = get(id);
        if (dn.getApprovalStatus() != DocumentStatus.PENDING_APPROVAL) {
            throw new BusinessRuleViolationException("Yalnızca Onay Bekliyor durumundaki irsaliye reddedilebilir: id=" + id);
        }
        dn.setApprovalStatus(DocumentStatus.DRAFT);
        dn.setApprovalRejectionReason(reason);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. "SERP Yevmiye Fişi UI Revizyonu..." master prompt bölüm 3 (satır 3/4) - "Onaylandı"
     * -&gt; "GİB'e Gönderiliyor": API tetiklenir, karekod üretilir; henüz alıcıya İLETİLMEMİŞTİR
     * ({@link #confirmGibSubmission}/{@link #rejectGibSubmission} ile ilerler). */
    @Transactional
    public DeliveryNote sendToGib(Long id) {
        DeliveryNote dn = get(id);
        if (dn.getApprovalStatus() != DocumentStatus.APPROVED || dn.getEdespatchStatus() != DespatchEfaturaStatus.NONE) {
            throw new BusinessRuleViolationException("Yalnızca Onaylanmış ve GİB'e henüz gönderilmemiş irsaliye gönderilebilir: id=" + id);
        }
        dn.setEdespatchStatus(DespatchEfaturaStatus.SUBMITTING);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        // bkz. izole ortamda bulunup düzeltilen gerçek hata (SalesInvoiceService#cancelBeforeGibSend
        // ile AYNI kalıp) - bu metod items'i initialize ETMİYORDU, controller'ın (transaction
        // dışındaki) toDto() çağrısı LazyInitializationException ile patlıyordu.
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. GÖREV bölüm 3 (satır 4) - "[Sorgula]" simülasyonu: GİB şema/format kontrolünü
     * BAŞARIYLA geçti, irsaliye artık fiilen alıcıya iletiliyor ("Yolda/Alıcı Onayı Bekleniyor"). */
    @Transactional
    public DeliveryNote confirmGibSubmission(Long id) {
        DeliveryNote dn = requireSubmitting(id);
        dn.setEdespatchStatus(DespatchEfaturaStatus.PENDING);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. GÖREV bölüm 3 (satır 9) - "[Sorgula]" simülasyonu: GİB şema/format hatasıyla
     * REDDETTİ ("Hata Aldı") - irsaliye alıcıya hiç iletilmemiştir, {@code gibErrorMessage}
     * [Hata Detayı] butonuyla gösterilir. */
    @Transactional
    public DeliveryNote rejectGibSubmission(Long id, String errorMessage) {
        DeliveryNote dn = requireSubmitting(id);
        dn.setEdespatchStatus(DespatchEfaturaStatus.ERROR);
        dn.setGibErrorMessage(errorMessage == null || errorMessage.isBlank() ? "GİB şema/format hatası (simülasyon)" : errorMessage);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    private DeliveryNote requireSubmitting(Long id) {
        DeliveryNote dn = get(id);
        if (dn.getEdespatchStatus() != DespatchEfaturaStatus.SUBMITTING) {
            throw new BusinessRuleViolationException("Yalnızca GİB'e Gönderiliyor durumundaki irsaliye için gönderim sorgusu işlenebilir: id=" + id);
        }
        return dn;
    }

    /** bkz. sınıf yorumu bölüm 12 - "Alıcı Onayı" simülasyonu: Tam Kabul. */
    @Transactional
    public DeliveryNote respondAccepted(Long id) {
        DeliveryNote dn = requirePending(id);
        dn.setEdespatchStatus(DespatchEfaturaStatus.ACCEPTED);
        for (DeliveryNoteItem item : dn.getItems()) {
            item.setAcceptedQuantity(item.getQuantity());
            item.setRejectedQuantity(BigDecimal.ZERO);
        }
        return deliveryNoteRepository.save(dn);
    }

    /** bkz. sınıf yorumu bölüm 12 - "Alıcı Onayı" simülasyonu: Tam Red - "Mal Geri Dönüyor".
     * Çıkışı yapılmış stok SATILABİLİR stoğa değil Karantina'ya (bkz. StockMovementService#
     * recordToQuarantine) döner; SATIN ALMA (Direction.PURCHASE) yönünde ise (biz GÖNDEREN
     * değil ALAN taraf olduğumuzdan) ilgili mantık simetriktir ama bu görevde yalnızca SATIŞ
     * (mal bize geri dönüyor) senaryosu somut olarak ele alınmıştır (Satın Alma tarafında
     * "iade" zaten ayrı, mevcut İade modülüyle - bkz. madde 61 - yönetilir). */
    @Transactional
    public DeliveryNote respondRejected(Long id) {
        DeliveryNote dn = requirePending(id);
        dn.setEdespatchStatus(DespatchEfaturaStatus.REJECTED);
        if (dn.getDirection() == Direction.SALES) {
            for (DeliveryNoteItem item : dn.getItems()) {
                item.setRejectedQuantity(item.getQuantity());
                item.setAcceptedQuantity(BigDecimal.ZERO);
                stockMovementService.recordToQuarantine(
                        dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                        StockMovementType.IRSALIYE_RED_KARANTINA, dn.getId(), baseUnitQuantity(item), item.getUnitPrice());
            }
        }
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        // bkz. SALES olmayan (PURCHASE) yönde yukarıdaki döngü hiç çalışmadığından items proxy'si
        // dokunulmamış kalır - burada AÇIKÇA initialize edilir (bkz. sendToGib'te bulunan hata).
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. sınıf yorumu bölüm 12/13 - "Alıcı Onayı" simülasyonu: Kısmi Kabul - satır bazında
     * kabul edilen/reddedilen miktarlar kaydedilir, fark Karantina'ya yazılır. */
    @Transactional
    public DeliveryNote respondPartiallyAccepted(Long id, Map<Long, PartialAcceptLine> linesByItemId) {
        DeliveryNote dn = requirePending(id);
        dn.setEdespatchStatus(DespatchEfaturaStatus.PARTIALLY_ACCEPTED);
        for (DeliveryNoteItem item : dn.getItems()) {
            PartialAcceptLine line = linesByItemId.get(item.getId());
            BigDecimal accepted = line != null && line.acceptedQuantity() != null ? line.acceptedQuantity() : item.getQuantity();
            if (accepted.compareTo(item.getQuantity()) > 0) {
                throw new BusinessRuleViolationException("Kabul edilen miktar (" + accepted + ") giden miktardan (" + item.getQuantity() + ") fazla olamaz: kalem id=" + item.getId());
            }
            BigDecimal rejected = item.getQuantity().subtract(accepted);
            item.setAcceptedQuantity(accepted);
            item.setRejectedQuantity(rejected);
            item.setRejectionReason(line != null ? line.reason() : null);
            if (dn.getDirection() == Direction.SALES && rejected.signum() > 0) {
                stockMovementService.recordToQuarantine(
                        dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                        StockMovementType.KISMI_KABUL_KARANTINA, dn.getId(), rejected.multiply(item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier()),
                        item.getUnitPrice());
            }
        }
        return deliveryNoteRepository.save(dn);
    }

    private DeliveryNote requirePending(Long id) {
        DeliveryNote dn = get(id);
        if (dn.getEdespatchStatus() != DespatchEfaturaStatus.PENDING) {
            throw new BusinessRuleViolationException("Yalnızca GİB Onayı Bekleniyor durumundaki irsaliye için alıcı yanıtı işlenebilir: id=" + id);
        }
        return dn;
    }

    /** bkz. bölüm 13 - Kısmi Kabul yanıtı isteğinin bir satırı (kalem id -&gt; kabul edilen
     * miktar + red gerekçesi). */
    public record PartialAcceptLine(BigDecimal acceptedQuantity, String reason) {}
}
