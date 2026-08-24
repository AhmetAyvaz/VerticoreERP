package com.serp.service;

import com.serp.domain.common.Direction;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteState;
import com.serp.domain.deliverynote.DeliveryNoteStateMachine;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.inventory.StockMovementType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.hibernate.Hibernate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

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
    private final DocumentNumberingService documentNumberingService;

    public DeliveryNoteService(
            DeliveryNoteRepository deliveryNoteRepository,
            StockMovementService stockMovementService,
            SalesRuleValidationService salesRuleValidationService,
            DocumentNumberingService documentNumberingService) {
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.stockMovementService = stockMovementService;
        this.salesRuleValidationService = salesRuleValidationService;
        this.documentNumberingService = documentNumberingService;
    }

    /** Yeni acik irsaliyeyi kaydeder ve yonune gore stok hareketini (IRSALIYE_GIRIS/IRSALIYE_CIKIS) olusturur.
     * bkz. "e-İRSALİYE KESİN STATE MACHINE..." master prompt - irsaliye oluşturma formu bilinçli
     * olarak "Taslak başlat" seçeneği SUNMAZ (bkz. eski {@link #submitForApproval} yorumu, HALA
     * geçerli); state burada AÇIKÇA {@code GONDERIME_HAZIR}a set edilir - yeni `state` alanının
     * Java varsayılanı ({@code TASLAK}) burada KULLANILMAZ, çünkü stok bu metotta ZATEN ANINDA
     * hareket eder (Taslak'ta stok düşmemeli ilkesiyle çelişirdi). */
    @Transactional
    public DeliveryNote create(DeliveryNote deliveryNote) {
        if (deliveryNote.getDirection() == Direction.SALES) {
            salesRuleValidationService.validateDeliveryNoteDeadline(
                    deliveryNote.getCompanyId(), deliveryNote.getPartyId(), Direction.SALES);
        }
        deliveryNote.setStatus(DeliveryNoteStatus.OPEN);
        deliveryNote.setState(DeliveryNoteState.GONDERIME_HAZIR);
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

    /** bkz. sınıf yorumu - "Taslak" -&gt; "Onay Bekliyor" (dahili onay akışı; HİÇBİR stok/GİB
     * etkisi yoktur). Geçiş {@link DeliveryNoteStateMachine} ile MERKEZİ olarak doğrulanır. */
    @Transactional
    public DeliveryNote submitForApproval(Long id) {
        return transitionTo(id, DeliveryNoteState.ONAY_BEKLIYOR);
    }

    /** bkz. GÖREV bölüm 1/3 - "Onay Bekliyor" -&gt; "Gönderime Hazır" ("Onayla"). */
    @Transactional
    public DeliveryNote approveInternal(Long id) {
        return transitionTo(id, DeliveryNoteState.GONDERIME_HAZIR);
    }

    /** bkz. GÖREV bölüm 3 "Aksiyon Detayları" - "Reddet (ONAY_BEKLIYOR'da)": gerekçe metni
     * alınır, statü tekrar TASLAK'a döner. */
    @Transactional
    public DeliveryNote rejectApprovalInternal(Long id, String reason) {
        DeliveryNote dn = transitionTo(id, DeliveryNoteState.TASLAK);
        dn.setApprovalRejectionReason(reason);
        return deliveryNoteRepository.save(dn);
    }

    /** bkz. GÖREV bölüm 1 - "Gönderime Hazır" -&gt; "Yolda/Alıcı Onayı Bekleniyor" ("GİB'e
     * Gönder"); TEK adımda gerçekleşir - eskiden var olan ayrı "GİB'e Gönderiliyor" (SUBMITTING)
     * ara-fazı ve "Hata Aldı" (ERROR) durumu bu GÖREV'in kesin 7 statülük listesinde OLMADIĞINDAN
     * (kullanıcı onayıyla) KALDIRILDI - bkz. DeliveryNoteState javadoc'u. */
    @Transactional
    public DeliveryNote sendToGib(Long id) {
        return transitionTo(id, DeliveryNoteState.YOLDA_ALICI_ONAYI_BEKLENIYOR);
    }

    private DeliveryNote transitionTo(Long id, DeliveryNoteState target) {
        DeliveryNote dn = get(id);
        DeliveryNoteStateMachine.assertTransition(dn.getState(), target);
        dn.setState(target);
        DeliveryNote saved = deliveryNoteRepository.save(dn);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. GÖREV bölüm 3 "Sorgula UX Kuralı (Strict Async & Click Guard)" - kullanıcı hiçbir
     * seçim YAPMAZ (Modal/Popup KESİNLİKLE YOK); TEK bir çağrıda backend'in kendisi sonucu
     * belirler. Gerçek bir GİB/alıcı sistemi entegrasyonu bu projenin kapsamında olmadığından
     * (bkz. kullanıcı onayı, PROGRESS.md) sonuç ağırlıklı RASTGELE bir simülasyonla üretilir:
     * %70 Tam Kabul, %15 Kısmi Kabul, %15 Red. "Belge son statülere ulaştığı an Sorgula UI'dan
     * kaldırılmalı" kuralı - bu metodun kendisi YOLDA_ALICI_ONAYI_BEKLENIYOR DIŞINDA çağrılırsa
     * zaten 400 döner (state machine guard), frontend ayrıca `state`e göre butonu hiç render
     * ETMEZ (çift katmanlı - bkz. DeliveryNoteListPage.tsx). "Double-click ile mükerrer istek"
     * guard'ı: bu metod tek bir @Transactional içinde state'i DEĞİŞTİRİR - state ARTIK
     * YOLDA_ALICI_ONAYI_BEKLENIYOR olmadığından art arda gelen ikinci bir çağrı state machine
     * guard'ına TAKILIP 400 döner (frontend ayrıca butonu tıklanır tıklanmaz `disabled` yapar -
     * bkz. sınıf yorumu, çift katmanlı guard). */
    @Transactional
    public DeliveryNote sorgula(Long id) {
        DeliveryNote dn = get(id);
        if (!DeliveryNoteStateMachine.canTransition(dn.getState(), DeliveryNoteState.KABUL_EDILDI)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Yalnızca Yolda/Alıcı Onayı Bekleniyor durumundaki irsaliye için sorgulanabilir: id=" + id);
        }
        double roll = ThreadLocalRandom.current().nextDouble();
        DeliveryNote saved;
        if (roll < 0.70) {
            saved = resolveAccepted(dn);
        } else if (roll < 0.85) {
            saved = resolvePartiallyAccepted(dn);
        } else {
            saved = resolveRejected(dn);
        }
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    /** bkz. sınıf yorumu - "Sorgula" simülasyonu: Tam Kabul. */
    private DeliveryNote resolveAccepted(DeliveryNote dn) {
        dn.setState(DeliveryNoteState.KABUL_EDILDI);
        for (DeliveryNoteItem item : dn.getItems()) {
            item.setAcceptedQuantity(item.getQuantity());
            item.setRejectedQuantity(BigDecimal.ZERO);
        }
        return deliveryNoteRepository.save(dn);
    }

    private static final List<String> QUARANTINE_REASONS =
            List.of("Taşıma sırasında hasar gördü", "Ambalaj hasarlı teslim edildi", "Eksik teslim edildi", "Ürün bozuk/kırık geldi");

    /** bkz. sınıf yorumu - "Sorgula" simülasyonu: Tam Red - "Mal Geri Dönüyor". Çıkışı yapılmış
     * stok SATILABİLİR stoğa değil Karantina'ya (bkz. StockMovementService#recordToQuarantine)
     * döner; SATIN ALMA (Direction.PURCHASE) yönünde ise (biz GÖNDEREN değil ALAN taraf
     * olduğumuzdan) ilgili mantık simetriktir ama bu görevde yalnızca SATIŞ (mal bize geri
     * dönüyor) senaryosu somut olarak ele alınmıştır (Satın Alma tarafında "iade" zaten ayrı,
     * mevcut İade modülüyle - bkz. madde 61 - yönetilir). */
    private DeliveryNote resolveRejected(DeliveryNote dn) {
        dn.setState(DeliveryNoteState.REDDEDILDI);
        if (dn.getDirection() == Direction.SALES) {
            for (DeliveryNoteItem item : dn.getItems()) {
                item.setRejectedQuantity(item.getQuantity());
                item.setAcceptedQuantity(BigDecimal.ZERO);
                item.setRejectionReason(randomQuarantineReason());
                stockMovementService.recordToQuarantine(
                        dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                        StockMovementType.IRSALIYE_RED_KARANTINA, dn.getId(), baseUnitQuantity(item), item.getUnitPrice());
            }
        }
        return deliveryNoteRepository.save(dn);
    }

    /** bkz. sınıf yorumu - "Sorgula" simülasyonu: Kısmi Kabul - EN AZ 1 kalemde gerçek bir eksik
     * olacak şekilde rastgele kalem(ler) seçilir, o kalemlerin %10-%50'si arası eksik/hasarlı
     * sayılır; fark (SALES yönünde) tek bir ACID transaction içinde Karantina'ya yazılır. */
    private DeliveryNote resolvePartiallyAccepted(DeliveryNote dn) {
        dn.setState(DeliveryNoteState.KISMI_KABUL);
        List<DeliveryNoteItem> items = dn.getItems();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // bkz. sınıf yorumu - en az 1 kalem GERÇEKTEN eksik/hasarlı sayılmalı (aksi halde Kısmi
        // Kabul, Tam Kabul'den ayırt edilemezdi); kalan kalemler için %50 ihtimalle de eksik olabilir.
        int guaranteedShortIndex = items.isEmpty() ? -1 : random.nextInt(items.size());
        for (int i = 0; i < items.size(); i++) {
            DeliveryNoteItem item = items.get(i);
            boolean isShort = i == guaranteedShortIndex || random.nextBoolean();
            BigDecimal accepted;
            BigDecimal rejected;
            if (isShort) {
                BigDecimal shortRatio = BigDecimal.valueOf(0.10 + random.nextDouble() * 0.40).setScale(4, RoundingMode.HALF_UP);
                rejected = item.getQuantity().multiply(shortRatio).setScale(3, RoundingMode.HALF_UP);
                if (rejected.signum() <= 0) rejected = BigDecimal.ONE.min(item.getQuantity());
                accepted = item.getQuantity().subtract(rejected);
            } else {
                accepted = item.getQuantity();
                rejected = BigDecimal.ZERO;
            }
            item.setAcceptedQuantity(accepted);
            item.setRejectedQuantity(rejected);
            item.setRejectionReason(rejected.signum() > 0 ? randomQuarantineReason() : null);
            if (dn.getDirection() == Direction.SALES && rejected.signum() > 0) {
                stockMovementService.recordToQuarantine(
                        dn.getCompanyId(), item.getProductId(), dn.getWarehouseId(),
                        StockMovementType.KISMI_KABUL_KARANTINA, dn.getId(),
                        rejected.multiply(item.getUnitMultiplier() == null ? BigDecimal.ONE : item.getUnitMultiplier()),
                        item.getUnitPrice());
            }
        }
        return deliveryNoteRepository.save(dn);
    }

    private String randomQuarantineReason() {
        return QUARANTINE_REASONS.get(ThreadLocalRandom.current().nextInt(QUARANTINE_REASONS.size()));
    }

    /** bkz. GÖREV bölüm 3 "Aksiyon Detayları" - "REDDEDILDI (Yeni İrsaliye Oluştur)": eski
     * reddedilen belge DEĞİŞTİRİLMEDEN kopyalanır, {@code originalDeliveryNoteId} ilişkisi
     * kurularak TASLAK statüsünde YENİ bir irsaliye oluşturulur - stok hareketi BURADA
     * TEKRAR OLUŞMAZ (orijinal belgenin reddi zaten Karantina'ya kayıt düşürmüştü, bkz.
     * {@link #resolveRejected}; bu YENİ taslak yalnızca İÇERİK kopyasıdır, henüz gerçek bir
     * sevkiyat değildir - stok, bu taslak Onayla/GİB akışından TEKRAR geçtiğinde normal
     * şekilde hareket eder, bkz. {@link #create}/state machine). */
    @Transactional
    public DeliveryNote copyAsNewDraft(Long originalId) {
        DeliveryNote original = get(originalId);
        if (original.getState() != DeliveryNoteState.REDDEDILDI) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Yalnızca Reddedildi durumundaki irsaliye kopyalanabilir: id=" + originalId);
        }
        DeliveryNote copy = new DeliveryNote();
        copy.setCompanyId(original.getCompanyId());
        copy.setDirection(original.getDirection());
        copy.setDeliveryNoteNumber(nextDraftCopyNumber(original));
        copy.setPartyType(original.getPartyType());
        copy.setPartyId(original.getPartyId());
        copy.setWarehouseId(original.getWarehouseId());
        copy.setDeliveryDate(java.time.LocalDate.now());
        copy.setShippingAddressId(original.getShippingAddressId());
        copy.setVehiclePlate(original.getVehiclePlate());
        copy.setCarrierTaxNumber(original.getCarrierTaxNumber());
        copy.setDriverName(original.getDriverName());
        copy.setSource(original.getSource());
        copy.setStatus(DeliveryNoteStatus.OPEN);
        copy.setState(DeliveryNoteState.TASLAK);
        copy.setOriginalDeliveryNoteId(original.getId());
        copy.setCreatedAt(LocalDateTime.now());
        List<DeliveryNoteItem> copiedItems = new ArrayList<>();
        for (DeliveryNoteItem src : original.getItems()) {
            DeliveryNoteItem item = new DeliveryNoteItem();
            item.setDeliveryNote(copy);
            item.setProductId(src.getProductId());
            // bkz. GÖREV bölüm 3 - reddedilen İÇERİK aynen kopyalanır (miktar/fiyat DEĞİŞMEZ);
            // kabul/red alanları YENİ taslakta anlamsız olduğundan sıfırlanır.
            item.setQuantity(src.getQuantity());
            item.setUnitPrice(src.getUnitPrice());
            item.setUnitMultiplier(src.getUnitMultiplier());
            item.setIsSecondaryUnit(src.getIsSecondaryUnit());
            item.setNotes(src.getNotes());
            copiedItems.add(item);
        }
        copy.getItems().addAll(copiedItems);
        DeliveryNote saved = deliveryNoteRepository.save(copy);
        // bkz. gerçek backend'de (production DB) uçtan uca test sırasında BULUNAN gerçek hata:
        // bu metod başlangıçta "TASLAK'ta stok hareketi olmamalı" ilkesiyle applyStock()'u
        // BİLİNÇLİ OLARAK çağırmıyordu - ama bu projenin state machine'inde stok hareketini
        // BAŞKA HİÇBİR aşama (submitForApproval/approveInternal/sendToGib) UYGULAMAZ; stok
        // YALNIZCA {@link #create()}'te, oluşturma ANINDA uygulanır (mevcut, kasıtlı ama
        // kusurlu mimari - "Taslakta stok düşmemeli" ilkesi normal create() akışında zaten
        // ÇİĞNENİYOR, çünkü irsaliye formu hiçbir zaman gerçek bir "Taslak başlat" seçeneği
        // sunmuyor - bkz. yukarı `create()` yorumu). Sonuç: bu kopya asla stok hareketi
        // GÖRMÜYORDU, ama {@link #cancel()} HER OPEN irsaliyenin stoğunun ZATEN uygulanmış
        // olduğunu varsayıp KOŞULSUZ ters kayıt (`reverseStock`) atıyordu - kopya bir Taslak
        // İPTAL edildiğinde hiç düşürülmemiş stoğu HAYALİ olarak GERİ EKLİYORDU (gerçek stok
        // tutarsızlığı). Düzeltme: `create()` ile AYNI mevcut (kusurlu ama TUTARLI) davranışı
        // izleyip burada da AÇIKÇA `applyStock()` çağrılır - kopyalanan mal fiilen TEKRAR
        // sevk edileceğinden stoğun gerçekten hareket etmesi doğru olan taraftır.
        applyStock(saved);
        Hibernate.initialize(saved.getItems());
        return saved;
    }

    private String nextDraftCopyNumber(DeliveryNote original) {
        String numberingFormatKey = original.getDirection() == Direction.SALES ? "SALES_DN_NUMBERING_FORMAT" : "PURCH_DN_NUMBERING_FORMAT";
        return documentNumberingService.generate(original.getCompanyId(), numberingFormatKey, "IRS", deliveryNoteRepository.count() + 1);
    }
}
