package com.serp.service;

import com.serp.domain.common.PartyType;
import com.serp.domain.deliverynote.DeliveryNote;
import com.serp.domain.deliverynote.DeliveryNoteItem;
import com.serp.domain.deliverynote.DeliveryNoteStatus;
import com.serp.domain.deliverynote.InvoiceDeliveryNote;
import com.serp.domain.deliverynote.PurchaseInvoiceDeliveryNote;
import com.serp.domain.inventory.Product;
import com.serp.domain.purchase.PurchaseInvoice;
import com.serp.domain.purchase.PurchaseInvoiceItem;
import com.serp.domain.sales.Invoice;
import com.serp.domain.sales.InvoiceItem;
import com.serp.domain.sales.PaymentType;
import com.serp.repository.CustomerRepository;
import com.serp.repository.DeliveryNoteRepository;
import com.serp.repository.InvoiceDeliveryNoteRepository;
import com.serp.repository.InvoiceRepository;
import com.serp.repository.PartyAddressRepository;
import com.serp.repository.ProductRepository;
import com.serp.repository.PurchaseInvoiceDeliveryNoteRepository;
import com.serp.repository.PurchaseInvoiceRepository;
import com.serp.repository.SupplierRepository;
import com.serp.service.PricingCalculator.LineTotals;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Acik irsaliye -&gt; fatura donusturme akisi (bkz. serp-spec.md SS1.3, SS2.3
 * ve SS15 madde 4a). Uretilen fatura stok hareketi tekrar olusturmaz - stok
 * zaten irsaliye olusturulurken dusurulmustur/artirilmistir; bu iliski
 * invoice_delivery_notes / purchase_invoice_delivery_notes ile isaretlenir
 * ve SalesInvoiceService/PurchaseInvoiceService onay aninda bu iliskiyi
 * kontrol ederek stok hareketini atlar.
 *
 * <p>delivery_note_items'ta KDV orani tutulmadigindan (bkz. SS13), donusum
 * sirasinda urun bazinda varsayilan KDV orani (%20, invoice_items'in kendi
 * varsayilanina esit) kullanilir. Acik irsaliyeden faturalandirma dogasi
 * geregi vadeli oldugundan payment_type=CREDIT atanir.
 */
@Service
public class DeliveryNoteToInvoiceService {


    private final DeliveryNoteRepository deliveryNoteRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository;
    private final PurchaseInvoiceRepository purchaseInvoiceRepository;
    private final PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository;
    private final DocumentNumberingService documentNumberingService;
    private final ProductRepository productRepository;
    private final FieldDefinitionValidationService fieldDefinitionValidationService;
    private final SalesRuleValidationService salesRuleValidationService;
    private final PurchaseInvoiceService purchaseInvoiceService;
    private final OrderReferenceValidator orderReferenceValidator;
    private final com.serp.service.pricing.DocumentPricingService documentPricingService;
    private final PartyAddressRepository partyAddressRepository;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final SystemParameterService systemParameterService;

    private static final String SALES_SCREEN_KEY = "sales.invoices.form";
    private static final String PURCHASE_SCREEN_KEY = "purchases.invoices.form";

    public DeliveryNoteToInvoiceService(
            DeliveryNoteRepository deliveryNoteRepository,
            InvoiceRepository invoiceRepository,
            InvoiceDeliveryNoteRepository invoiceDeliveryNoteRepository,
            PurchaseInvoiceRepository purchaseInvoiceRepository,
            PurchaseInvoiceDeliveryNoteRepository purchaseInvoiceDeliveryNoteRepository,
            DocumentNumberingService documentNumberingService,
            ProductRepository productRepository,
            FieldDefinitionValidationService fieldDefinitionValidationService,
            SalesRuleValidationService salesRuleValidationService,
            PurchaseInvoiceService purchaseInvoiceService,
            OrderReferenceValidator orderReferenceValidator,
            com.serp.service.pricing.DocumentPricingService documentPricingService,
            PartyAddressRepository partyAddressRepository,
            CustomerRepository customerRepository,
            SupplierRepository supplierRepository,
            SystemParameterService systemParameterService) {
        this.orderReferenceValidator = orderReferenceValidator;
        this.documentPricingService = documentPricingService;
        this.deliveryNoteRepository = deliveryNoteRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceDeliveryNoteRepository = invoiceDeliveryNoteRepository;
        this.purchaseInvoiceRepository = purchaseInvoiceRepository;
        this.purchaseInvoiceDeliveryNoteRepository = purchaseInvoiceDeliveryNoteRepository;
        this.documentNumberingService = documentNumberingService;
        this.productRepository = productRepository;
        this.fieldDefinitionValidationService = fieldDefinitionValidationService;
        this.salesRuleValidationService = salesRuleValidationService;
        this.purchaseInvoiceService = purchaseInvoiceService;
        this.partyAddressRepository = partyAddressRepository;
        this.customerRepository = customerRepository;
        this.supplierRepository = supplierRepository;
        this.systemParameterService = systemParameterService;
    }

    /** bkz. kullanıcının "cari kartındaki vade bilgisi" talimatı -
     * SalesInvoiceController#applyRequestToInvoice ile AYNI ilke: cari kartında vade bilgisi
     * TANIMLIYSA (0 dahil) fatura tarihine eklenir; TANIMLI DEĞİLSE (null) bu "peşin" demektir,
     * vade tarihi zorla üretilmez. */
    private LocalDate resolveDueDateFromCustomer(Long companyId, Long customerId, LocalDate invoiceDate) {
        if (customerId == null) {
            return null;
        }
        Integer termDays = customerRepository.findById(customerId)
                .map(com.serp.domain.sales.Customer::getPaymentTermDays)
                .orElse(null);
        return termDays == null ? null : invoiceDate.plusDays(termDays);
    }

    private LocalDate resolveDueDateFromSupplier(Long companyId, Long supplierId, LocalDate invoiceDate) {
        if (supplierId == null) {
            return null;
        }
        Integer termDays = supplierRepository.findById(supplierId)
                .map(com.serp.domain.purchase.Supplier::getPaymentTermDays)
                .orElse(null);
        return termDays == null ? null : invoiceDate.plusDays(termDays);
    }

    /** bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-2 - İrsaliye→Fatura dönüşümünde ÖNCEDEN
     * {@code billingAddressId} hiç set edilmiyordu (manuel fatura formunda - bkz.
     * SalesInvoiceController#create satır 422 - zaten dolduruluyordu); sonuç: GİB'e giden
     * UBL XML'inde alıcı posta adresi (sokak/il/ilçe/posta kodu) "-" ile gidiyordu. Müşterinin
     * "varsayılan fatura adresi" (isDefaultBilling=true) otomatik çözümlenir; birden fazla
     * veya hiç varsayılan yoksa null kalır (mevcut davranış - kullanıcı fatura ekranından
     * sonradan elle seçebilir).
     */
    private Long resolveDefaultBillingAddressId(Long companyId, Long customerId) {
        if (customerId == null) {
            return null;
        }
        return partyAddressRepository
                .findByCompanyIdAndPartyTypeAndPartyIdAndIsDeletedFalseOrderByIdAsc(
                        companyId, PartyType.CUSTOMER, customerId)
                .stream()
                .filter(a -> Boolean.TRUE.equals(a.getIsDefaultBilling()))
                .findFirst()
                .map(com.serp.domain.common.PartyAddress::getId)
                .orElse(null);
    }

    /**
     * bkz. PROGRESS.md madde 39 (3.A) - Irsaliye kaleminde Birim Fiyat artik OPSIYONEL
     * (irsaliye tutar/KDV icermez, salt bilgi amaclidir); faturaya donusturulurken null ise
     * urunun GUNCEL satis/alis fiyatina dusulur (0 TL'lik sahte bir fatura kalemi uretilmez).
     */
    private BigDecimal resolveUnitPrice(DeliveryNoteItem item, boolean forSales) {
        if (item.getUnitPrice() != null) {
            return item.getUnitPrice();
        }
        Product product = productRepository
                .findById(item.getProductId())
                .orElseThrow(() -> new IllegalStateException("Ürün bulunamadı: id=" + item.getProductId()));
        BigDecimal fallback = forSales ? product.getSalesPrice() : product.getPurchasePrice();
        return fallback == null ? BigDecimal.ZERO : fallback;
    }

    /** bkz. AUDIT_REPORT.md bulgu 1.1/2.1 - "DN→Fatura Dönüşümünde Sabit %20 KDV": eskiden
     * `delivery_note_items`'ta KDV oranı tutulmadığı gerekçesiyle HER satır koşulsuz %20 KDV
     * ile faturalanıyordu - ürünün KENDİ `salesVatRate`/`purchaseVatRate` alanı (ki bu alan
     * gerçekten var ve normal fatura akışında kullanılıyor) hiç okunmuyordu. Artık önce
     * ürünün kendi oranına bakılır, yalnızca o da null ise (çok nadir, veri eksikliği) %20
     * varsayılanına düşülür. */
    private BigDecimal resolveVatRate(Product product, boolean forSales) {
        BigDecimal productRate = forSales ? product.getSalesVatRate() : product.getPurchaseVatRate();
        BigDecimal rate = productRate == null
                ? systemParameterService.getBigDecimal(product.getCompanyId(), "SYS_DEFAULT_VAT_RATE", new BigDecimal("20")) : productRate;
        // bkz. PROGRESS madde 131 (test.md LOGIC-15) - irsaliye→fatura yolunda da KDV oranı
        // ORDER_ALLOWED_VAT_RATES beyaz listesiyle doğrulanır (eski %18 gibi mevzuat-dışı bir
        // ürün kartı oranı sessizce faturaya taşınmaz).
        java.util.Set<BigDecimal> allowed = orderReferenceValidator.allowedVatRates(product.getCompanyId());
        if (allowed.stream().noneMatch(a -> a.compareTo(rate) == 0)) {
            throw new BusinessRuleViolationException(
                    "Ürün '" + product.getProductName() + "' kartındaki KDV oranı (%"
                            + rate.stripTrailingZeros().toPlainString() + ") güncel mevzuata uygun değil. "
                            + "İrsaliye faturaya dönüştürülemedi - ürün kartını geçerli bir oranla güncelleyin ("
                            + allowed.stream().map(x -> "%" + x.stripTrailingZeros().toPlainString())
                                    .collect(java.util.stream.Collectors.joining(", ")) + ").");
        }
        return rate;
    }

    /** bkz. "SERP Fatura, e-İrsaliye, Stok, Finans, Yevmiye Fişi ve Bilanço Modülleri..." master
     * prompt bölüm 12 - "Miktar Geçiş Kuralı": Kısmi Kabul edilmiş bir irsaliye
     * faturalaştırılırken satır miktarı "Giden Miktar - Eksik Miktar" olarak otomatik
     * netleştirilir (fark zaten {@link DeliveryNoteService#respondPartiallyAccepted}'te
     * Karantina stoğuna yazılmıştı - burada yalnızca FATURA tutarının doğru netleşmesi
     * sağlanır). {@code acceptedQuantity} doldurulmamışsa (normal/Tam Kabul akışı) satırın
     * kendi miktarı DEĞİŞMEDEN kullanılır. */
    private BigDecimal effectiveQuantity(DeliveryNoteItem item) {
        return item.getAcceptedQuantity() != null ? item.getAcceptedQuantity() : item.getQuantity();
    }

    @Transactional
    public Invoice convertToSalesInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate) {
        return convertToSalesInvoice(deliveryNoteIds, invoiceDate, java.util.Map.of());
    }

    /**
     * bkz. PROGRESS madde 155 FAZ 3 ("Belge Çağır") - çoklu irsaliye + kalem-bazlı miktarla tek
     * faturada birleştirme. {@code lineQuantities} (irsaliye kalemi id → fatura miktarı) boşsa
     * her irsaliyenin TÜM (kabul edilen) miktarı faturalanır ve irsaliye INVOICED işaretlenir
     * (mevcut davranış); doluysa yalnızca haritadaki kalemler ve miktarlar (kalan fatura miktarını
     * AŞAMAZ), irsaliye durumu DEĞİŞTİRİLMEZ (kısmi faturalama — kalan `invoiced_quantity` ile izlenir).
     */
    @Transactional
    public Invoice convertToSalesInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate,
            java.util.Map<Long, BigDecimal> lineQuantities) {
        java.util.Map<Long, BigDecimal> lineQty = lineQuantities == null ? java.util.Map.of() : lineQuantities;
        boolean partial = !lineQty.isEmpty();
        List<DeliveryNote> deliveryNotes = loadOpenDeliveryNotes(deliveryNoteIds);
        DeliveryNote first = deliveryNotes.get(0);

        Invoice invoice = new Invoice();
        invoice.setCompanyId(first.getCompanyId());
        invoice.setInvoiceNumber(
                documentNumberingService.generate(
                        first.getCompanyId(), "SALES_INV_NUMBERING_FORMAT", "FAT", invoiceRepository.count() + 1));
        invoice.setCustomerId(first.getPartyId());
        invoice.setWarehouseId(first.getWarehouseId());
        // bkz. GIB_GONDERIM_DENETIM_RAPORU.md BUG-2 - müşterinin varsayılan fatura adresi
        // otomatik çözümlenir (bkz. resolveDefaultBillingAddressId javadoc'u).
        invoice.setBillingAddressId(resolveDefaultBillingAddressId(first.getCompanyId(), first.getPartyId()));
        // bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
        // Architecture" master prompt bölüm 4 - "Tarih Otomatik Senkronizasyonu": irsaliye(ler)
        // in tarihi faturaya OTOMATİK aktarılır, "tarih seçimi kullanıcı inisiyatifine
        // BIRAKILMAZ" - istemciden gelen `invoiceDate` yalnızca hiçbir irsaliyenin tarihi
        // yoksa (pratikte imkansız - delivery_date NOT NULL) yedek olarak kullanılır.
        invoice.setInvoiceDate(resolveInvoiceDate(deliveryNotes, invoiceDate));
        invoice.setPaymentType(PaymentType.CREDIT);
        invoice.setSource(first.getSource());
        // bkz. test.md SAT-02/SIS-05 - bu dönüşüm yolu invoiceProfile/invoiceType'ı hiç
        // doldurmuyordu (SalesOrderToInvoiceService#applyInvoiceDefaultsAndValidate ile AYNI
        // varsayılan parametreler kullanılır - iki dönüşüm yolu artık TUTARLI).
        invoice.setInvoiceProfile(systemParameterService.getString(first.getCompanyId(), "SALES_INV_DEFAULT_PROFILE", "TEMEL_FATURA"));
        invoice.setInvoiceType(systemParameterService.getString(first.getCompanyId(), "SALES_INV_DEFAULT_TYPE", "SATIS"));
        // bkz. GIB_GONDERIM_DENETIM_RAPORU.md ile aynı denetim - kullanıcının "cari kartındaki
        // vade bilgisi" talimatı: bu dönüşüm yolu ÖNCEDEN dueDate'i hiç set etmiyordu.
        invoice.setDueDate(resolveDueDateFromCustomer(first.getCompanyId(), invoice.getCustomerId(), invoice.getInvoiceDate()));

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (DeliveryNote deliveryNote : deliveryNotes) {
            for (DeliveryNoteItem dnItem : deliveryNote.getItems()) {
                // bkz. PROGRESS madde 155 FAZ 3 - kalem-bazlı miktar (Belge Çağır); boşsa tam (kabul edilen) miktar.
                BigDecimal qty = partial
                        ? lineQty.getOrDefault(dnItem.getId(), BigDecimal.ZERO)
                        : effectiveQuantity(dnItem);
                if (qty == null || qty.signum() <= 0) {
                    continue;
                }
                if (partial && qty.compareTo(dnItem.getRemainingInvoiceQuantity()) > 0) {
                    throw new BusinessRuleViolationException(
                            "Fatura miktarı kalan irsaliye miktarını aşamaz (kalem #" + dnItem.getId() + ").");
                }
                Product product = productRepository
                        .findById(dnItem.getProductId())
                        .orElseThrow(() -> new IllegalStateException("Ürün bulunamadı: id=" + dnItem.getProductId()));
                // bkz. AUDIT_REPORT.md bulgu 2.1 - normal Fatura Girişi'nde (SalesInvoiceController#
                // create) her satır için çağrılan AYNI doğrulama - bu dönüşüm yolu eskiden bunu
                // TAMAMEN atlıyordu (zorunlu alan kontrolleri hiç uygulanmıyordu).
                BigDecimal unitPrice = resolveUnitPrice(dnItem, true);
                // bkz. yukarıdaki yorum - `resolveUnitPrice`in ÇÖZÜMLENMİŞ (fallback uygulanmış)
                // değeri doğrulanır, irsaliyenin HAM (genelde boş - "irsaliye tutar içermez")
                // değeri DEĞİL; aksi halde fiyatsız irsaliyeler dönüştürülemez hale gelirdi.
                fieldDefinitionValidationService.validateLineItemCreate(
                        first.getCompanyId(),
                        SALES_SCREEN_KEY,
                        Map.of(
                                "product_id", dnItem.getProductId() == null ? "" : dnItem.getProductId(),
                                "quantity", effectiveQuantity(dnItem) == null ? "" : effectiveQuantity(dnItem),
                                "unit_price", unitPrice));
                BigDecimal vatRate = resolveVatRate(product, true);
                // bkz. PROGRESS madde 155 FAZ 4 - irsaliye kaleminde iskonto (sipariş zincirinden
                // taşınmış) varsa fatura matrahı bunları YANSITIR (eskiden null/null geçiliyordu).
                LineTotals totals = PricingCalculator.computeLine(qty, unitPrice,
                        dnItem.getDiscount1(), dnItem.getDiscount2(), dnItem.getDiscount3(), null, null, vatRate, BigDecimal.ONE);
                InvoiceItem invoiceItem = new InvoiceItem();
                invoiceItem.setProductId(dnItem.getProductId());
                invoiceItem.setQuantity(qty);
                invoiceItem.setUnitPrice(unitPrice);
                // bkz. "İADE FATURALARI STOK HAREKETLERİ..." master prompt bölüm 2 - satış
                // ANINDAKİ ürün maliyeti snapshot'ı (SalesInvoiceController#create ile AYNI ilke).
                invoiceItem.setUnitCost(product.getPurchasePrice());
                invoiceItem.setVatRate(vatRate);
                invoiceItem.setLineTotal(totals.grand());
                invoiceItem.setInvoice(invoice);
                // bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing
                // Architecture" master prompt bölüm 4.2 - Kalem Bazlı Kaynak İrsaliye
                // İzlenebilirliği: aynı ürün olsa dahi bu satır ASLA başka bir irsaliyenin
                // satırıyla EZİLMEZ, hangi irsaliyeden geldiği burada işaretlenir.
                invoiceItem.setSourceDespatchId(deliveryNote.getId());
                // bkz. PROGRESS madde 116 bölüm 14/21 - irsaliye satırı bir Satış Siparişinden
                // geliyorsa köken izi faturaya da taşınır (order invoiced_quantity takibi için).
                invoiceItem.setSourceOrderItemId(dnItem.getSourceOrderItemId());
                // bkz. PROGRESS madde 155 FAZ 1 - kalem-seviyesi irsaliye→fatura izleme (SourceNoteLineId).
                invoiceItem.setSourceDeliveryNoteItemId(dnItem.getId());
                // bkz. PROGRESS madde 155 FAZ 4 (DATA INTEGRITY) - iskonto (1/2/3) / lot / seri / SKT /
                // satır notu / fiyat kaynağı irsaliyeden faturaya BİREBİR taşınır (veri kaybı YOK).
                invoiceItem.setDiscount1(dnItem.getDiscount1());
                invoiceItem.setDiscount2(dnItem.getDiscount2());
                invoiceItem.setDiscount3(dnItem.getDiscount3());
                invoiceItem.setLotNo(dnItem.getLotNo());
                invoiceItem.setSerialNo(dnItem.getSerialNo());
                invoiceItem.setExpiryDate(dnItem.getExpiryDate());
                invoiceItem.setLineNote(dnItem.getNotes());
                invoiceItem.setPriceSourceType(dnItem.getPriceSource());
                invoice.getItems().add(invoiceItem);
                net = net.add(totals.net());
                vat = vat.add(totals.vat());
            }
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        // bkz. AUDIT_REPORT.md bulgu 2.1 - normal Fatura Girişi'nde ZATEN çağrılan risk limiti
        // kontrolü (bkz. SalesInvoiceController#create) - bu yol eskiden bunu atlıyordu.
        salesRuleValidationService.validateRiskLimit(first.getCompanyId(), invoice.getCustomerId(), invoice.getGrandTotal());

        Invoice savedInvoice = invoiceRepository.save(invoice);

        for (DeliveryNote deliveryNote : deliveryNotes) {
            // bkz. PROGRESS madde 155 FAZ 3 - kısmi faturalamada irsaliye OPEN kalır (kalan
            // `invoiced_quantity`/`RemainingInvoiceQuantity` ile izlenir, fatura ONAYINDA güncellenir).
            if (!partial) {
                deliveryNote.setStatus(DeliveryNoteStatus.INVOICED);
                deliveryNoteRepository.save(deliveryNote);
            }
            invoiceDeliveryNoteRepository.save(new InvoiceDeliveryNote(savedInvoice.getId(), deliveryNote.getId()));
        }

        return savedInvoice;
    }

    @Transactional
    public PurchaseInvoice convertToPurchaseInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate) {
        return convertToPurchaseInvoice(deliveryNoteIds, invoiceDate, java.util.Map.of());
    }

    /**
     * bkz. PROGRESS madde 161 FAZ 1 ("Belge Çağır" satın alma paritesi) —
     * {@link #convertToSalesInvoice(List, LocalDate, java.util.Map)} ile SİMETRİK: çoklu irsaliye
     * + kalem-bazlı miktarla tek satın alma faturasında birleştirme. {@code lineQuantities}
     * (irsaliye kalemi id → fatura miktarı) boşsa her irsaliyenin TÜM (kabul edilen) miktarı
     * faturalanır ve irsaliye INVOICED işaretlenir (mevcut davranış); doluysa yalnızca haritadaki
     * kalemler ve miktarlar (kalan fatura miktarını AŞAMAZ), irsaliye durumu DEĞİŞTİRİLMEZ
     * (kısmi faturalama — kalan {@code invoiced_quantity} ile izlenir).
     */
    @Transactional
    public PurchaseInvoice convertToPurchaseInvoice(List<Long> deliveryNoteIds, LocalDate invoiceDate,
            java.util.Map<Long, BigDecimal> lineQuantities) {
        java.util.Map<Long, BigDecimal> lineQty = lineQuantities == null ? java.util.Map.of() : lineQuantities;
        boolean partial = !lineQty.isEmpty();
        List<DeliveryNote> deliveryNotes = loadOpenDeliveryNotes(deliveryNoteIds);
        DeliveryNote first = deliveryNotes.get(0);
        // bkz. convertToSalesInvoice - "Tarih Otomatik Senkronizasyonu" AYNI ilke, numaralama
        // yılı da BU çözümlenmiş tarihe göre hesaplanır (tutarsız yıl/tarih ÜRETİLMEZ).
        LocalDate effectiveInvoiceDate = resolveInvoiceDate(deliveryNotes, invoiceDate);

        PurchaseInvoice invoice = new PurchaseInvoice();
        invoice.setCompanyId(first.getCompanyId());
        invoice.setInvoiceNumber(
                documentNumberingService.next("AFAT", effectiveInvoiceDate.getYear(), purchaseInvoiceRepository.count() + 1));
        invoice.setSupplierId(first.getPartyId());
        invoice.setWarehouseId(first.getWarehouseId());
        invoice.setInvoiceDate(effectiveInvoiceDate);
        // bkz. convertToSalesInvoice ile AYNI ilke - tedarikçi kartındaki vade bilgisi.
        invoice.setDueDate(resolveDueDateFromSupplier(first.getCompanyId(), invoice.getSupplierId(), effectiveInvoiceDate));

        BigDecimal net = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (DeliveryNote deliveryNote : deliveryNotes) {
            for (DeliveryNoteItem dnItem : deliveryNote.getItems()) {
                // bkz. PROGRESS madde 161 FAZ 1 - kalem-bazlı miktar (Belge Çağır); boşsa tam
                // (kabul edilen) miktar (convertToSalesInvoice ile AYNI ilke).
                BigDecimal qty = partial
                        ? lineQty.getOrDefault(dnItem.getId(), BigDecimal.ZERO)
                        : effectiveQuantity(dnItem);
                if (qty == null || qty.signum() <= 0) {
                    continue;
                }
                if (partial && qty.compareTo(dnItem.getRemainingInvoiceQuantity()) > 0) {
                    throw new BusinessRuleViolationException(
                            "Fatura miktarı kalan irsaliye miktarını aşamaz (kalem #" + dnItem.getId() + ").");
                }
                Product product = productRepository
                        .findById(dnItem.getProductId())
                        .orElseThrow(() -> new IllegalStateException("Ürün bulunamadı: id=" + dnItem.getProductId()));
                BigDecimal unitPrice = resolveUnitPrice(dnItem, false);
                // bkz. AUDIT_REPORT.md bulgu 2.1 - convertToSalesInvoice ile AYNI düzeltme
                // (ÇÖZÜMLENMİŞ unitPrice doğrulanır, irsaliyenin HAM değeri DEĞİL).
                fieldDefinitionValidationService.validateLineItemCreate(
                        first.getCompanyId(),
                        PURCHASE_SCREEN_KEY,
                        Map.of(
                                "product_id", dnItem.getProductId() == null ? "" : dnItem.getProductId(),
                                "quantity", effectiveQuantity(dnItem) == null ? "" : effectiveQuantity(dnItem),
                                "unit_price", unitPrice));
                BigDecimal vatRate = resolveVatRate(product, false);
                // bkz. test.md ALS-01 (madde 242 FAZ 4) - convertToSalesInvoice'taki (bu sınıfın
                // satış tarafı) AYNI iskonto taşıma deseni - eskiden burada dnItem'ın iskontosu
                // (sipariş zincirinden gelmiş olsa bile) tamamen yok sayılıyordu.
                LineTotals totals = PricingCalculator.computeLine(qty, unitPrice,
                        dnItem.getDiscount1(), dnItem.getDiscount2(), dnItem.getDiscount3(), null, null, vatRate, BigDecimal.ONE);
                PurchaseInvoiceItem invoiceItem = new PurchaseInvoiceItem();
                invoiceItem.setProductId(dnItem.getProductId());
                invoiceItem.setQuantity(qty);
                invoiceItem.setUnitPrice(unitPrice);
                invoiceItem.setVatRate(vatRate);
                invoiceItem.setDiscount1(dnItem.getDiscount1());
                invoiceItem.setDiscount2(dnItem.getDiscount2());
                invoiceItem.setDiscount3(dnItem.getDiscount3());
                invoiceItem.setLineTotal(totals.grand());
                invoiceItem.setPurchaseInvoice(invoice);
                invoiceItem.setSourceDespatchId(deliveryNote.getId());
                invoiceItem.setSourceOrderItemId(dnItem.getSourceOrderItemId());
                // bkz. PROGRESS madde 161 FAZ 1 - kalem-seviyesi irsaliye→fatura izleme (satış
                // tarafındaki SourceNoteLineId ile SİMETRİK).
                invoiceItem.setSourceDeliveryNoteItemId(dnItem.getId());
                invoice.getItems().add(invoiceItem);
                net = net.add(totals.net());
                vat = vat.add(totals.vat());
            }
        }
        invoice.setNetTotal(net);
        invoice.setVatTotal(vat);
        invoice.setGrandTotal(net.add(vat));

        // bkz. AUDIT_REPORT.md bulgu 2.1 - normal Fatura Girişi'nde ZATEN çağrılan mükerrer
        // belge no kontrolü (bkz. PurchaseInvoiceController#create) - bu yol eskiden bunu atlıyordu.
        purchaseInvoiceService.validateDuplicateDocumentNumber(first.getCompanyId(), invoice.getSupplierId(), invoice.getInvoiceNumber(), false);

        PurchaseInvoice savedInvoice = purchaseInvoiceRepository.save(invoice);

        for (DeliveryNote deliveryNote : deliveryNotes) {
            // bkz. PROGRESS madde 161 FAZ 1 - kısmi faturalamada irsaliye OPEN kalır (kalan
            // invoiced_quantity/RemainingInvoiceQuantity ile izlenir, fatura ONAYINDA güncellenir
            // — convertToSalesInvoice ile AYNI ilke).
            if (!partial) {
                deliveryNote.setStatus(DeliveryNoteStatus.INVOICED);
                deliveryNoteRepository.save(deliveryNote);
            }
            purchaseInvoiceDeliveryNoteRepository.save(
                    new PurchaseInvoiceDeliveryNote(savedInvoice.getId(), deliveryNote.getId()));
        }

        return savedInvoice;
    }

    /** bkz. "SERP UI Refactoring, IBAN Bypass, Multi-Despatch Invoicing & Driver Management
     * Architecture" master prompt bölüm 4 - "Tarih Otomatik Senkronizasyonu": birleştirilen
     * irsaliyelerin EN GEÇ (en güncel) `deliveryDate`si esas alınır - birden fazla irsaliye
     * farklı tarihlerde olabilir, faturanın gerçek kesim tarihi mantıksal olarak en son
     * sevkiyatın tarihidir. `delivery_date` şemada NOT NULL olduğundan `requestedDate`e düşme
     * yalnızca teorik bir güvenlik ağıdır. */
    private LocalDate resolveInvoiceDate(List<DeliveryNote> deliveryNotes, LocalDate requestedDate) {
        return deliveryNotes.stream()
                .map(DeliveryNote::getDeliveryDate)
                .filter(java.util.Objects::nonNull)
                .max(LocalDate::compareTo)
                .orElse(requestedDate);
    }

    private List<DeliveryNote> loadOpenDeliveryNotes(List<Long> deliveryNoteIds) {
        List<DeliveryNote> deliveryNotes = deliveryNoteRepository.findAllById(deliveryNoteIds);
        if (deliveryNotes.size() != deliveryNoteIds.size()) {
            throw new IllegalArgumentException("Bir veya daha fazla irsaliye bulunamadı");
        }
        deliveryNotes.forEach(dn -> {
            if (dn.getStatus() != DeliveryNoteStatus.OPEN) {
                throw new IllegalStateException("Sadece OPEN durumundaki irsaliyeler faturaya donusturulebilir: id=" + dn.getId());
            }
        });
        // bkz. "SERP UI Refactoring, IBAN Bypass & Multi-Despatch Invoicing Architecture"
        // master prompt bölüm 4.1 - "Strict Invoice Validation Guard": birleştirilen TÜM
        // irsaliyelerin customer_id (party) VE warehouse_id alanları BİREBİR AYNI olmalıdır -
        // aksi halde üretilen TEK fatura yanlış cariye/depoya (ilk irsaliyeninkine) atfedilir
        // (bkz. convertToSalesInvoice/convertToPurchaseInvoice - invoice.warehouseId TEK bir
        // değer olarak `first.getWarehouseId()`'den atanıyor, bu yüzden depo uyuşmazlığı SESSİZCE
        // yanlış sonuç üretirdi). `currency_code` ekseni BİLİNÇLİ OLARAK atlanır - {@link
        // DeliveryNote} şemasında hiç bir döviz alanı YOK (irsaliye salt miktar belgesidir,
        // döviz kavramı yalnızca faturada var - bkz. PROGRESS.md madde 70'teki AYNI kapsam
        // notu), bu eksen yapısal olarak DAİMA tektir. Frontend zaten yalnızca uyumlu
        // seçimlere izin verir (bkz. DeliveryNoteListPage.tsx) - burası sınır/API seviyesinde
        // AYNI kontrolü tekrarlayan bir savunma katmanıdır.
        long distinctParties = deliveryNotes.stream().map(DeliveryNote::getPartyId).distinct().count();
        long distinctWarehouses = deliveryNotes.stream().map(DeliveryNote::getWarehouseId).distinct().count();
        if (distinctParties > 1 || distinctWarehouses > 1) {
            throw new IllegalArgumentException(
                    "❌ Seçilen irsaliyelerin müşterileri, para birimleri veya depoları uyuşmamaktadır!");
        }
        return deliveryNotes;
    }
}
