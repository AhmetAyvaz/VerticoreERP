package com.serp.service.einvoice;

import com.serp.service.einvoice.EInvoiceIntegratorClient.DocumentKind;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorQueryResult;
import com.serp.service.einvoice.EInvoiceIntegratorClient.IntegratorSendResult;
import com.serp.service.BusinessRuleViolationException;
import com.serp.service.einvoice.EInvoiceIntegratorClient.OfficialOutput;
import com.serp.service.integration.IntegrationContext;
import com.serp.service.integration.IntegrationResult;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * bkz. "Integration Hub" + "Tüm e-Dönüşüm Modülleri" talimatları - Uyumsoft e-Fatura / e-Arşiv /
 * e-İrsaliye / e-SMM / e-Müstahsil SOAP entegratörü. SOAP 1.1 + WS-Security {@code UsernameToken};
 * UBL-TR belge <b>ZIP (PKZip)</b> + Base64 ile sarılır (GZIP DEĞİL); JDK {@link HttpClient} (yeni
 * bağımlılık YOK).
 *
 * <p><b>Belge tipine göre dinamik endpoint + operasyon (talimat 3):</b>
 * <ul>
 *   <li>e-Fatura → {@code baseUrl + basicIntegrationPath} · {@code SendInvoice}</li>
 *   <li>e-Arşiv (profil EARSIV) → {@code baseUrl + eArchivePath} · {@code SaveEArchiveInvoice}</li>
 *   <li>e-İrsaliye → {@code baseUrl + basicIntegrationPath} · {@code SendDespatchAdvice}</li>
 *   <li>e-SMM / e-Müstahsil → {@code baseUrl + eSmmPath} · {@code eSmmOperation} (boşsa BasicIntegration/SendInvoice fallback)</li>
 * </ul>
 *
 * <p>Operasyon payload alan adları Uyumsoft BasicIntegration/EArchive arayüzüne göredir; kurulum
 * dokümanınızdaki WSDL ile küçük farklar olursa yalnız SOAP gövde metni güncellenir.
 */
@Component
public class UyumsoftEInvoiceClient {

    public static final String PROVIDER_CODE = "UYUMSOFT";
    // NOT: test ortamı host'u tireli — "efatura-test", "efaturatest" DEĞİL (ikincisi NXDOMAIN).
    public static final String DEFAULT_BASE_URL = "https://efatura-test.uyumsoft.com.tr";
    // Uyumsoft SOAP servisi WCF BasicHttpBinding: /Services/Integration (portType IIntegration).
    // ".svc" uzantısı YOK. e-Fatura + e-Arşiv aynı endpoint (profil XML'e göre yönlenir).
    public static final String DEFAULT_BASIC_PATH = "/Services/Integration";
    public static final String DEFAULT_EARCHIVE_PATH = "/Services/Integration";
    public static final String DEFAULT_DESPATCH_PATH = "/Services/DespatchIntegration";
    // e-SMM = Uyumsoft "Voucher" (Serbest Meslek Makbuzu), e-Müstahsil = "ProducerReceipt".
    public static final String DEFAULT_VOUCHER_PATH = "/Services/VoucherIntegration";
    public static final String DEFAULT_PRODUCER_PATH = "/Services/ProducerReceiptIntegration";

    private static final Logger log = LoggerFactory.getLogger(UyumsoftEInvoiceClient.class);
    private static final String NS = "http://tempuri.org/";
    private static final Pattern FAULT = Pattern.compile(
            "(?s)<(?:\\w+:)?Fault>.*?<(?:\\w+:)?(?:faultstring|Text|Reason)[^>]*>(.*?)</");
    private static final Pattern SEND_OK = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:IsSucceded|IsSuccess|Succeeded|IsSuccessful)>\\s*(true|false)\\s*</");
    private static final Pattern ENVELOPE_ID = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:EnvelopeUUID|EnvelopeId|EnvelopeUuid|ZarfUUID)>\\s*([0-9a-fA-F-]{8,})\\s*</");
    private static final Pattern GIB_DOC_NO = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:InvoiceNumber|DocumentNumber|GibDocumentNumber|Id)>\\s*([A-Z]{2,4}\\d{10,})\\s*</");
    private static final Pattern GIB_CODE = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:StatusCode|GibStatusCode|Code|EnvelopeStatusCode)>\\s*(\\d{3,4})\\s*</");
    private static final Pattern STATE_TEXT = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:State|Status|InvoiceStatus|EnvelopeStatus|StatusDescription)>\\s*([^<]+?)\\s*</");
    private static final Pattern MESSAGE = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:Message|Description|ExplanationText|StatusDescription)>(.*?)</");
    private static final Pattern SIGNED_XML = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:SignedXml|DocumentXml|UblXml|Content|Data)>(.*?)</");
    private static final Pattern HTML_OUT = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:Html|HtmlContent|PrintHtml|DocumentHtml)>(.*?)</");

    /** Gönderilen/gelen SOAP gövdesini {@code integration_execution_logs}'a yazar (opsiyonel - testte null). */
    private final com.serp.service.integration.IntegrationExecutor executor;

    // bkz. PROGRESS madde 153 - İKİ kurucu var; @Autowired OLMADAN Spring no-arg olanı seçip
    // executor'ı null bırakıyordu → send/query logCall'ları hiç yazılmıyordu (yalnız health check).
    @org.springframework.beans.factory.annotation.Autowired
    public UyumsoftEInvoiceClient(com.serp.service.integration.IntegrationExecutor executor) {
        this.executor = executor;
    }

    /** Sadece testlerde (statik yardımcılar + {@code routeFor}); loglama devre dışı. */
    public UyumsoftEInvoiceClient() {
        this.executor = null;
    }

    private void logExchange(IntegrationContext ctx, String action, Route route, String requestXml,
            HttpCall resp, boolean success, String error, long startNanos) {
        if (executor == null || ctx == null) {
            return;
        }
        int ms = (int) ((System.nanoTime() - startNanos) / 1_000_000);
        String req = "<!-- POST " + route.url + "  SOAPAction: " + NS + route.interfaceName + "/"
                + route.operation + " -->\n" + (requestXml == null ? "" : requestXml);
        executor.logCall(ctx, action, req, resp == null ? null : resp.body(),
                resp == null ? null : resp.status(), success, error, ms);
    }

    // ── EInvoiceIntegratorClient'ın çağırdığı yüzey ──

    // Uyumsoft yanıtları ATTRIBUTE tabanlı: <...Result IsSucceded="true" Message="..."><Value Id=".." Number=".."
    private static final Pattern ATTR_IS_SUCCEDED = Pattern.compile("IsSucce?e?ded=\"(true|false)\"");
    private static final Pattern ATTR_MESSAGE = Pattern.compile("(?s)Message=\"([^\"]*)\"");
    private static final Pattern ATTR_ID = Pattern.compile("\\bId=\"([^\"]+)\"");
    private static final Pattern ATTR_DOCUMENT_ID = Pattern.compile("\\bDocumentId=\"([^\"]+)\"");
    private static final Pattern ATTR_ETTN = Pattern.compile("\\bEttn=\"([^\"]+)\"");
    private static final Pattern ATTR_NUMBER = Pattern.compile("\\bNumber=\"([^\"]+)\"");
    private static final Pattern ATTR_ANY_NUMBER = Pattern.compile("\\b(?:Voucher|Receipt|Invoice)Number=\"([^\"]+)\"");
    private static final Pattern ATTR_STATUS = Pattern.compile("\\bStatus=\"([^\"]+)\"");
    private static final Pattern ATTR_STATUS_CODE = Pattern.compile("\\bStatusCode=\"(-?\\d+)\"");
    private static final Pattern ATTR_INVOICE_ID = Pattern.compile("\\bInvoiceId=\"([^\"]*)\"");
    private static final Pattern ATTR_ENV_CODE = Pattern.compile("\\bEnvelopeStatusCode=\"(-?\\d+)\"");
    private static final Pattern VIEW_HTML = Pattern.compile("(?s)<Html>(.*?)</Html>");
    /** Gönderim yanıtındaki sonuç elemanının attribute'ları (Value / InvoiceIdentity / *Identity) -
     * Id/Ettn/Number YALNIZ burada aranır (SOAP header'daki u:Id="_0" değil). */
    private static final Pattern RESULT_ELEM_ATTRS = Pattern.compile(
            "(?s)<(?:\\w+:)?(?:Value|[A-Za-z]*Identity)\\b([^>]*?)/?>");

    public IntegratorSendResult send(IntegrationContext ctx, DocumentKind kind, String profileType, String ublXml) {
        long t0 = System.nanoTime();
        String profile = (profileType == null || profileType.isBlank()) ? profileFromUbl(ublXml) : profileType;
        String localId = extractLocalId(ublXml, kind);

        if (kind == DocumentKind.E_SMM) {
            // bkz. PROGRESS madde 153 (Faz 2) — IVoucherIntegration.SendVoucher. WSDL: vouchers =
            // ArrayOfVoucherSource; array item <tem:VoucherSource> (tempuri, elementFormDefault=qualified),
            // içinde TAM <gib:eArsivVeriSerbestMeslekMakbuz> elemanı (earsiv ns) + <vch:LocalDocumentId>.
            Route route = routeFor(ctx, kind, profile).withOperation("SendVoucher");
            String makbuz = between(ublXml, "<gib:eArsivVeriSerbestMeslekMakbuz>", "</gib:eArsivVeriSerbestMeslekMakbuz>");
            String makbuzEl = makbuz == null ? stripXmlDeclaration(ublXml)
                    : "<gib:eArsivVeriSerbestMeslekMakbuz xmlns:gib=\"http://earsiv.efatura.gov.tr\">"
                            + makbuz + "</gib:eArsivVeriSerbestMeslekMakbuz>";
            String body = """
                    <tem:SendVoucher>
                      <tem:vouchers>
                        <tem:VoucherSource>
                          %s
                          <vch:LocalDocumentId xmlns:vch="urn:names:myinvoice:voucher">%s</vch:LocalDocumentId>
                        </tem:VoucherSource>
                      </tem:vouchers>
                    </tem:SendVoucher>
                    """.formatted(makbuzEl, xmlEscape(localId));
            HttpCall resp = call(ctx, route, body);
            IntegratorSendResult r = parseSend(resp, route, localId);
            logExchange(ctx, "SEND_" + kind.name(), route, ublXml, resp, r.success(), r.errorMessage(), t0);
            return r;
        }
        if (kind == DocumentKind.E_MUSTAHSIL) {
            // bkz. PROGRESS madde 153 (Faz 2) — IProducerReceiptIntegration.SendProducerReceipt. WSDL:
            // receipts = ArrayOfProducerReceiptInfo; array item <tem:ProducerReceiptInfo> içinde
            // <prd:LocalDocumentId> + ref q2:Receipt (CreditNote-2 ns → kök <CreditNote> → <Receipt>).
            Route route = routeFor(ctx, kind, profile).withOperation("SendProducerReceipt");
            String doc = stripXmlDeclaration(ublXml);
            String senderVkn = ctx.get("senderVkn", "");
            if (!senderVkn.isBlank()) {
                doc = overrideVknInBlock(doc, "<cac:AccountingSupplierParty>", "</cac:AccountingSupplierParty>", senderVkn);
                doc = overrideVknInBlock(doc, "<cac:Signature>", "</cac:Signature>", senderVkn);
            }
            doc = doc.replaceFirst("(?s)<CreditNote\\b", "<Receipt").replaceFirst("(?s)</CreditNote>\\s*$", "</Receipt>");
            String body = """
                    <tem:SendProducerReceipt>
                      <tem:receipts>
                        <tem:ProducerReceiptInfo>
                          <prd:LocalDocumentId xmlns:prd="urn:names:myinvoice:producerreceipt">%s</prd:LocalDocumentId>
                          %s
                        </tem:ProducerReceiptInfo>
                      </tem:receipts>
                    </tem:SendProducerReceipt>
                    """.formatted(xmlEscape(localId), doc);
            HttpCall resp = call(ctx, route, body);
            IntegratorSendResult r = parseSend(resp, route, localId);
            logExchange(ctx, "SEND_" + kind.name(), route, ublXml, resp, r.success(), r.errorMessage(), t0);
            return r;
        }

        boolean eArsiv = profile != null && profile.toUpperCase(java.util.Locale.ROOT).contains("ARSIV");
        String buyerVkn = extractBuyerVkn(ublXml);

        if (kind == DocumentKind.DESPATCH_ADVICE) {
            // bkz. PROGRESS madde 153 — e-İrsaliye "(2,2)" hatası fatura ile AYNI kök neden:
            // SendDespatch ham UBL <DespatchAdvice> DEĞİL <tem:ArrayOfDespatchInfo> bekler.
            // DespatchInfo: ref q1:DespatchAdvice (UBL DespatchAdvice-2 — TAM eleman, ns'leriyle;
            // InvoiceInfo'nun aksine tempuri'ye sarılmaz) + [TargetCustomer] + [Notification] +
            // @LocalDocumentId. Scenario / CreateDateUtc YOK.
            Route route = routeFor(ctx, kind, profile).withOperation("SendDespatch");
            String receiverVkn = extractReceiverVkn(ublXml);
            String alias = receiverVkn == null ? null : resolveAlias(ctx, receiverVkn);
            String despatchDoc = stripXmlDeclaration(ublXml);
            String senderVkn = ctx.get("senderVkn", "");
            if (!senderVkn.isBlank()) {
                despatchDoc = overrideVknInBlock(despatchDoc,
                        "<cac:DespatchSupplierParty>", "</cac:DespatchSupplierParty>", senderVkn);
                despatchDoc = overrideVknInBlock(despatchDoc, "<cac:Signature>", "</cac:Signature>", senderVkn);
            }
            // bkz. sendInvoice/extractBuyerName ile AYNI ilke - CustomerInfo (TargetCustomer)
            // tipinde Title özniteliği de var, alias çözümlenemeyen alıcılar için doldurulmalı.
            String receiverName = extractReceiverName(ublXml);
            StringBuilder di = new StringBuilder(4096);
            di.append("      <tem:DespatchInfo LocalDocumentId=\"").append(xmlEscape(localId)).append("\">\n");
            di.append("        ").append(despatchDoc).append('\n');
            if (receiverVkn != null || alias != null || receiverName != null) {
                di.append("        <tem:TargetCustomer");
                if (receiverVkn != null) {
                    di.append(" VknTckn=\"").append(xmlEscape(receiverVkn)).append('"');
                }
                if (alias != null) {
                    di.append(" Alias=\"").append(xmlEscape(alias)).append('"');
                }
                if (receiverName != null) {
                    di.append(" Title=\"").append(xmlEscape(receiverName)).append('"');
                }
                di.append(" />\n");
            }
            di.append("      </tem:DespatchInfo>");
            String body = """
                    <tem:SendDespatch>
                      <tem:despatches>
                    %s
                      </tem:despatches>
                    </tem:SendDespatch>
                    """.formatted(di);
            HttpCall resp = call(ctx, route, body);
            IntegratorSendResult r = parseSend(resp, route, localId);
            logExchange(ctx, "SEND_" + kind.name(), route, ublXml, resp, r.success(), r.errorMessage(), t0);
            return r;
        }

        // bkz. Uyumsoft IIntegration WSDL — "(2,2)" hatasının KÖK NEDENİ: SendInvoice/CompressedSendInvoice
        // ham UBL <Invoice> DEĞİL, <tem:ArrayOfInvoiceInfo> (elementFormDefault=qualified, ns http://tempuri.org/)
        // bekler. InvoiceInfo: Invoice(UBL) + TargetCustomer + [EArchiveInvoiceInfo] + Scenario(ZORUNLU:
        // Automated/eInvoice/eArchive) + CreateDateUtc(ZORUNLU xs:dateTime). Ham UBL kök tag'i sıyrılıp
        // <tem:Invoice> içine gömülür (cbc/cac/ext ns'leri SOAP zarfında tanımlı).
        Route route = routeFor(ctx, kind, profile).withOperation("SendInvoice");
        String alias = (eArsiv || buyerVkn == null) ? null : resolveAlias(ctx, buyerVkn);
        String scenario = eArsiv ? "eArchive" : "Automated";
        String createUtc = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString();
        // bkz. Uyumsoft hatası "kullanıcının VKN'si gönderici (AccountingSupplierParty) alanındakinden
        // farklıdır": e-Dönüşüm hesabının VKN'si ile faturadaki gönderici (AccountingSupplierParty) VKN'si
        // AYNI olmalı. Test portalında ortak hesap VKN'si 9000068418; şirket kaydının VKN'si farklıysa
        // `senderVkn` config'i ile ezilir (üretimde şirket VKN'si = hesap VKN'si olacağından boş bırakılır).
        // bkz. PROGRESS madde 153 - Satın alma faturasında da (test portalında "GİB'e Gönder" denemesi)
        // gönderici AccountingSupplierParty tedarikçidir; test portalı yine hesap VKN'si bekler.
        String innerBody = ublBody(ublXml);
        String senderVkn = ctx.get("senderVkn", "");
        if (!senderVkn.isBlank()
                && (kind == DocumentKind.SALES_INVOICE || kind == DocumentKind.PURCHASE_INVOICE)) {
            innerBody = overrideSupplierVkn(innerBody, senderVkn);
        }
        StringBuilder invoiceInfo = new StringBuilder(512);
        invoiceInfo.append("      <tem:InvoiceInfo LocalDocumentId=\"").append(xmlEscape(localId)).append("\">\n");
        invoiceInfo.append("        <tem:Invoice>").append(innerBody).append("</tem:Invoice>\n");
        // bkz. kullanıcının "neden Uyumsoft'a gönderilmiyor" sorusu (madde 160 devam) - GERÇEK
        // KÖK NEDEN (WSDL xsd0'dan doğrulandı, bkz. extractBuyerName javadoc'u): CustomerInfo
        // (TargetCustomer) tipinde VknTckn/Alias'ın YANINDA bir Title özniteliği DAHA var - e-
        // Fatura'da alias çözümlenince Uyumsoft alıcı unvanını KENDİ kaydından biliyordu (Title
        // boş kalsa sorun olmuyordu), e-Arşiv'de alias HER ZAMAN null olduğundan Uyumsoft alıcıyı
        // "en az iki karakter" bile tanımlayamıyordu ("Lütfen fatura alıcısını en az iki karakter
        // olarak belirtiniz" hatası TAM OLARAK budur - Title boş/0 karakter). Önceki deneme
        // (TargetCustomer'ı eArsiv'de TAMAMEN kaldırmak) BU YÜZDEN işe yaramadı - eksik olan
        // TargetCustomer'ın kendisi değil, içindeki Title'dı.
        String buyerName = extractBuyerName(ublXml);
        if (buyerVkn != null || alias != null || buyerName != null) {
            invoiceInfo.append("        <tem:TargetCustomer");
            if (buyerVkn != null) {
                invoiceInfo.append(" VknTckn=\"").append(xmlEscape(buyerVkn)).append('"');
            }
            if (alias != null) {
                invoiceInfo.append(" Alias=\"").append(xmlEscape(alias)).append('"');
            }
            if (buyerName != null) {
                invoiceInfo.append(" Title=\"").append(xmlEscape(buyerName)).append('"');
            }
            invoiceInfo.append(" />\n");
        }
        if (eArsiv) {
            invoiceInfo.append("        <tem:EArchiveInvoiceInfo DeliveryType=\"Electronic\" />\n");
        }
        invoiceInfo.append("        <tem:Scenario>").append(scenario).append("</tem:Scenario>\n");
        invoiceInfo.append("        <tem:CreateDateUtc>").append(createUtc).append("</tem:CreateDateUtc>\n");
        invoiceInfo.append("      </tem:InvoiceInfo>");

        String body = """
                <tem:SendInvoice>
                  <tem:invoices>
                %s
                  </tem:invoices>
                </tem:SendInvoice>
                """.formatted(invoiceInfo);

        HttpCall resp = call(ctx, route, body);
        IntegratorSendResult r = parseSend(resp, route, localId);
        String note = alias != null ? "\n<!-- alıcı VKN " + buyerVkn + " → posta kutusu " + alias + " -->" : "";
        logExchange(ctx, "SEND_" + kind.name(), route, ublXml + note, resp, r.success(), r.errorMessage(), t0);
        return r;
    }

    private static final Pattern VKN_ID_TAG = Pattern.compile(
            "(<cbc:ID schemeID=\"VKN(?:_TCKN)?\">)\\s*\\d{10,11}\\s*(</cbc:ID>)");

    /** Yalnız {@code <cac:Signature>} ve {@code <cac:AccountingSupplierParty>} bloklarındaki
     * VKN'yi verilen değerle değiştirir (alıcı = AccountingCustomerParty DOKUNULMAZ). */
    static String overrideSupplierVkn(String ublBody, String vkn) {
        if (ublBody == null || vkn == null || vkn.isBlank()) {
            return ublBody;
        }
        String out = overrideVknInBlock(ublBody, "<cac:Signature>", "</cac:Signature>", vkn);
        out = overrideVknInBlock(out, "<cac:AccountingSupplierParty>", "</cac:AccountingSupplierParty>", vkn);
        return out;
    }

    /** Verilen açık/kapanış etiketi arasındaki bloktaki 10-11 haneli {@code <cbc:ID schemeID="VKN...">}'yi
     * ezer (e-İrsaliye {@code DespatchSupplierParty} + fatura {@code AccountingSupplierParty}/Signature). */
    static String overrideVknInBlock(String xml, String open, String close, String vkn) {
        if (xml == null || vkn == null || vkn.isBlank()) {
            return xml;
        }
        String repl = "$1" + java.util.regex.Matcher.quoteReplacement(xmlEscape(vkn.trim())) + "$2";
        return replaceInBlock(xml, open, close, repl);
    }

    /** {@code <?xml ...?>} bildirimini atarak ham UBL belgesini (kök eleman ns'leriyle) döndürür —
     * {@code <tem:DespatchInfo>} içine TAM {@code <DespatchAdvice>} elemanı gömmek için. */
    static String stripXmlDeclaration(String xml) {
        return xml == null ? "" : xml.replaceFirst("(?s)^\\s*<\\?xml[^>]*\\?>\\s*", "").trim();
    }

    /** {@code open}/{@code close} etiketleri arasındaki (etiketler HARİÇ) içeriği döndürür; yoksa null. */
    static String between(String xml, String open, String close) {
        if (xml == null) {
            return null;
        }
        int s = xml.indexOf(open);
        int e = s < 0 ? -1 : xml.indexOf(close, s + open.length());
        return e < 0 ? null : xml.substring(s + open.length(), e);
    }

    /** e-İrsaliye alıcı VKN'si — {@code <cac:DeliveryCustomerParty>} bloğundaki ilk 10-11 haneli cbc:ID. */
    static String extractReceiverVkn(String ublXml) {
        if (ublXml == null) {
            return null;
        }
        int s = ublXml.indexOf("<cac:DeliveryCustomerParty>");
        if (s < 0) {
            return null;
        }
        int e = ublXml.indexOf("</cac:DeliveryCustomerParty>", s);
        if (e < 0) {
            return null;
        }
        Matcher m = Pattern.compile("<cbc:ID[^>]*>\\s*(\\d{10,11})\\s*</cbc:ID>").matcher(ublXml.substring(s, e));
        return m.find() ? m.group(1) : null;
    }

    /** bkz. extractBuyerName ile AYNI ilke - {@code <cac:DeliveryCustomerParty>} bloğundaki alıcı adı. */
    static String extractReceiverName(String ublXml) {
        if (ublXml == null) {
            return null;
        }
        int s = ublXml.indexOf("<cac:DeliveryCustomerParty>");
        if (s < 0) {
            return null;
        }
        int e = ublXml.indexOf("</cac:DeliveryCustomerParty>", s);
        if (e < 0) {
            return null;
        }
        Matcher name = Pattern.compile("(?s)<cac:PartyName>\\s*<cbc:Name>(.*?)</cbc:Name>").matcher(ublXml.substring(s, e));
        if (!name.find()) {
            return null;
        }
        String n = xmlUnescape(name.group(1)).trim();
        return n.isEmpty() || n.equals("-") ? null : n;
    }

    private static String replaceInBlock(String xml, String open, String close, String replacement) {
        int s = xml.indexOf(open);
        if (s < 0) {
            return xml;
        }
        int e = xml.indexOf(close, s);
        if (e < 0) {
            return xml;
        }
        e += close.length();
        String block = VKN_ID_TAG.matcher(xml.substring(s, e)).replaceAll(replacement);
        return xml.substring(0, s) + block + xml.substring(e);
    }

    /** Ham UBL belgesinden ({@code <?xml?>} + kök {@code <Invoice ...>}) yalnızca gövdeyi (ext/cbc/cac
     * prefiksli iç elemanlar) döndürür - {@code <tem:Invoice>} içine gömmek için. */
    static String ublBody(String ublXml) {
        if (ublXml == null) {
            return "";
        }
        String s = ublXml.replaceFirst("(?s)^\\s*<\\?xml[^>]*\\?>\\s*", "");
        int open = s.indexOf("<Invoice");
        int close = s.lastIndexOf("</Invoice>");
        if (open < 0 || close < 0) {
            return s.trim();
        }
        int gt = s.indexOf('>', open);
        if (gt < 0 || close <= gt) {
            return s.trim();
        }
        return s.substring(gt + 1, close).trim();
    }

    /** Gönderim yanıtında Id/Ettn/Number aramasının kapsamı: {@code <Value ...>} / {@code <*Identity ...>}
     * elemanının attribute'ları; bulunamazsa tüm gövde. SOAP güvenlik başlığındaki {@code u:Id="_0"}'ı
     * dışarıda bırakmak için (bkz. PROGRESS madde 153). */
    static String resultScope(String body) {
        String s = firstGroup(RESULT_ELEM_ATTRS, body);
        return s != null ? s : (body == null ? "" : body);
    }

    /** Gelen e-İrsaliyeye alıcı yanıtı (WSDL {@code SendReceiptAdvice}); miktarlar alıcının girdiği gerçek değerlerdir. */
    public IntegratorSendResult sendReceiptAdvice(IntegrationContext ctx, String inboxDespatchId, String localId, String note,
            java.time.LocalDateTime actualDelivery, java.util.List<ReceiptLine> lines) {
        long t0 = System.nanoTime();
        Route route = routeFor(ctx, DocumentKind.DESPATCH_ADVICE, null).withOperation("SendReceiptAdvice");
        StringBuilder l = new StringBuilder();
        for (ReceiptLine x : lines) {
            l.append("<tem:ReceiptAdviceLineInfos><tem:LineId>").append(xmlEscape(x.lineId())).append("</tem:LineId>")
                    .append("<tem:ReceivedQuantity>").append(x.received().toPlainString()).append("</tem:ReceivedQuantity>")
                    .append("<tem:RejectedQuantity>").append(x.rejected().toPlainString()).append("</tem:RejectedQuantity>")
                    .append("<tem:ShortQuantity>").append(x.rejected().toPlainString()).append("</tem:ShortQuantity>")
                    .append("<tem:OversupplyQuantity>0</tem:OversupplyQuantity></tem:ReceiptAdviceLineInfos>");
        }
        String now = java.time.LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString();
        String body = "<tem:SendReceiptAdvice><tem:receiptAdvices><tem:ReceiptAdviceInfo>"
                + "<tem:LocalDocumentId>" + xmlEscape(localId) + "</tem:LocalDocumentId>"
                + "<tem:InboxDespatchId>" + xmlEscape(inboxDespatchId) + "</tem:InboxDespatchId>"
                + "<tem:Note>" + xmlEscape(note == null ? "" : note) + "</tem:Note>"
                + "<tem:ActualDeliveryDate>" + actualDelivery.truncatedTo(java.time.temporal.ChronoUnit.SECONDS) + "</tem:ActualDeliveryDate>"
                + l + "<tem:IssueDate>" + now + "</tem:IssueDate>"
                + "</tem:ReceiptAdviceInfo></tem:receiptAdvices></tem:SendReceiptAdvice>";
        HttpCall resp = call(ctx, route, body);
        IntegratorSendResult r = parseSend(resp, route, localId);
        logExchange(ctx, "RECEIPT_ADVICE", route, body, resp, r.success(), r.errorMessage(), t0);
        return r;
    }

    /** İrsaliye yanıtı satırı: {@code lineId} = gelen irsaliyedeki satır no (1'den). */
    public record ReceiptLine(String lineId, java.math.BigDecimal received, java.math.BigDecimal rejected) {}

    /** Gelen (alış) ticari faturaya alıcı uygulama yanıtı: WSDL {@code SendDocumentResponse} (DocumentResponseInfo:
     * InvoiceId, ResponseStatus = Approved/Declined/Return, Reason). */
    public IntegratorSendResult sendDocumentResponse(IntegrationContext ctx, String invoiceId, String status, String reason) {
        long t0 = System.nanoTime();
        Route route = routeFor(ctx, DocumentKind.PURCHASE_INVOICE, null).withOperation("SendDocumentResponse");
        String body = """
                <tem:SendDocumentResponse>
                  <tem:responses>
                    <tem:DocumentResponseInfo>
                      <tem:InvoiceId>%s</tem:InvoiceId>
                      <tem:ResponseStatus>%s</tem:ResponseStatus>
                      <tem:Reason>%s</tem:Reason>
                    </tem:DocumentResponseInfo>
                  </tem:responses>
                </tem:SendDocumentResponse>
                """.formatted(xmlEscape(invoiceId), xmlEscape(status), xmlEscape(reason == null ? "" : reason));
        HttpCall resp = call(ctx, route, body);
        IntegratorSendResult r = parseSend(resp, route, invoiceId);
        logExchange(ctx, "RESPONSE_" + status, route, body, resp, r.success(), r.errorMessage(), t0);
        return r;
    }

    private IntegratorSendResult parseSend(HttpCall resp, Route route, String localId) {
        if (resp.status() == null) {
            return new IntegratorSendResult(false, null, null,
                    "Uyumsoft servisine (" + route.url + ") erişilemedi: " + resp.error());
        }
        String fault = faultOf(resp.body());
        if (fault != null) {
            return new IntegratorSendResult(false, resp.status(), clip(resp.body()), "Uyumsoft: " + fault);
        }
        if (resp.status() >= 400) {
            return new IntegratorSendResult(false, resp.status(), clip(resp.body()), "Uyumsoft: HTTP " + resp.status());
        }
        String b = resp.body() == null ? "" : resp.body();
        Matcher ok = ATTR_IS_SUCCEDED.matcher(b);
        boolean success = ok.find() && "true".equalsIgnoreCase(ok.group(1));
        String msg = firstGroup(ATTR_MESSAGE, b);
        // bkz. PROGRESS madde 153 - Id/Number YALNIZ sonuç elemanından (<Value ...> / <InvoiceIdentity ...>)
        // çekilir; aksi halde SOAP güvenlik başlığındaki <u:Timestamp u:Id="_0"> yakalanıp envelopeId "_0"
        // kaydediliyordu (→ "invoiceId parametresi bulunamadı").
        String scope = resultScope(b);
        String uyumsoftId = firstGroup(ATTR_ID, scope);
        if (uyumsoftId == null) {
            uyumsoftId = firstGroup(ATTR_DOCUMENT_ID, scope);
        }
        String ettn = firstGroup(ATTR_ETTN, scope);
        // GİB belge no: @Number / @VoucherNumber / @ReceiptNumber
        String number = firstGroup(ATTR_NUMBER, scope);
        if (number == null) {
            number = firstGroup(ATTR_ANY_NUMBER, scope);
        }
        if (uyumsoftId != null && uyumsoftId.matches("_\\d+")) {
            uyumsoftId = null; // güvenlik başlığı kalıntısı
        }
        return new IntegratorSendResult(success, resp.status(), clip(b),
                success ? null : "Uyumsoft belgeyi kabul etmedi: " + (msg != null ? msg : "bilinmeyen"),
                ettn != null ? ettn : localId, uyumsoftId, number, null);
    }

    public IntegratorQueryResult query(IntegrationContext ctx, DocumentKind kind, String identifier) {
        long t0 = System.nanoTime();
        String op;
        String idsElem;
        switch (kind) {
            case DESPATCH_ADVICE -> {
                // bkz. PROGRESS madde 153 - `queryOperation` config'i FATURA'ya özel
                // (GetOutboxInvoiceStatusWithLogs); e-İrsaliye kendi operasyonunu kullanır.
                op = "GetOutboxDespatchStatusWithLogs";
                idsElem = "despatchIds";
            }
            case E_SMM -> {
                op = "QueryVoucherStatusWithLogs";
                idsElem = "receiptIds";
            }
            case E_MUSTAHSIL -> {
                op = "QueryProducerReceiptStatusWithLogs";
                idsElem = "receiptIds";
            }
            default -> {
                op = ctx.get("queryOperation", "GetOutboxInvoiceStatusWithLogs");
                idsElem = "invoiceIds";
            }
        }
        Route route = routeFor(ctx, kind, null).withOperation(op);
        // bkz. PROGRESS madde 153 - "invoiceId parametresi bulunamadı" KÖK NEDENİ: WSDL'de
        // invoiceIds = tns:ArrayOfString (ns http://tempuri.org/, elementFormDefault=qualified) →
        // iç eleman <tem:string>, Microsoft Serialization/Arrays'in <arr:string>'i DEĞİL.
        String body = """
                <tem:%s>
                  <tem:%s>
                    <tem:string>%s</tem:string>
                  </tem:%s>
                </tem:%s>
                """.formatted(op, idsElem, xmlEscape(identifier), idsElem, op);

        HttpCall resp = call(ctx, route, body);
        IntegratorQueryResult r = parseQuery(resp);
        logExchange(ctx, "QUERY_" + kind.name(), route, body, resp, r.success(), r.errorMessage(), t0);
        return r;
    }

    private IntegratorQueryResult parseQuery(HttpCall resp) {
        if (resp.status() == null) {
            return new IntegratorQueryResult(false, null, "Uyumsoft servisine erişilemedi: " + resp.error());
        }
        String fault = faultOf(resp.body());
        if (fault != null) {
            return new IntegratorQueryResult(false, null, "Uyumsoft: " + fault);
        }
        if (resp.status() >= 400) {
            return new IntegratorQueryResult(false, null, "Uyumsoft: HTTP " + resp.status());
        }
        String b = resp.body() == null ? "" : resp.body();
        Matcher ok = ATTR_IS_SUCCEDED.matcher(b);
        if (ok.find() && "false".equalsIgnoreCase(ok.group(1))) {
            String m = firstGroup(ATTR_MESSAGE, b);
            return new IntegratorQueryResult(false, null,
                    "Uyumsoft sorgu başarısız" + (m != null && !m.isBlank() ? ": " + m : "")
                            + " (belge Uyumsoft'a ulaşmamış olabilir)");
        }
        String statusText = firstGroup(ATTR_STATUS, b);          // InvoiceStatus enum: Approved/Declined/...
        Integer statusCode = parseInt(firstGroup(ATTR_STATUS_CODE, b));
        Integer envCode = parseInt(firstGroup(ATTR_ENV_CODE, b));
        String invoiceId = firstGroup(ATTR_INVOICE_ID, b);
        String message = firstGroup(ATTR_MESSAGE, b);
        if (statusText == null && statusCode == null) {
            return new IntegratorQueryResult(false, null,
                    "Uyumsoft yanıtında durum alanı bulunamadı: " + clip(b));
        }
        String mapped = mapUyumsoftInvoiceStatus(statusText, envCode != null ? envCode : statusCode);
        return new IntegratorQueryResult(true, mapped, null, envCode != null ? envCode : statusCode,
                null, invoiceId, message != null ? message : statusText);
    }

    /** Uyumsoft {@code InvoiceStatus} enum'ı → ACCEPTED / REJECTED / PENDING. */
    static String mapUyumsoftInvoiceStatus(String statusText, Integer gibCode) {
        if (statusText != null) {
            String s = statusText.trim();
            if (s.equalsIgnoreCase("Approved") || s.equalsIgnoreCase("Signed")
                    || s.equalsIgnoreCase("Delivered") || s.equalsIgnoreCase("Succeed")) {
                // e-SMM (VoucherStatus) / e-Müstahsil (ProducerReceiptStatus): "Signed" = GİB'e
                // iletilip imzalandı = kesinleşti (e-Arşiv belgede onay adımı yok).
                return "ACCEPTED";
            }
            if (s.equalsIgnoreCase("Declined") || s.equalsIgnoreCase("Return")
                    || s.equalsIgnoreCase("Error") || s.equalsIgnoreCase("Canceled")
                    || s.equalsIgnoreCase("EArchivedCanceled") || s.equalsIgnoreCase("Deleted")
                    || s.equalsIgnoreCase("EVoucherCanceled") || s.equalsIgnoreCase("PReceiptCanceled")) {
                return "REJECTED";
            }
            // bkz. canlı bulgu (FAT-2026-000108) - NotPrepared/NotSend/Draft/Queued/Processing/
            // SentToGib/WaitingForAprovement: belge henüz KESİN olarak işlenmedi (ne kabul ne red).
            // Eskiden bu metin burada HİÇ kontrol edilmeden doğrudan aşağıdaki zarf-koduna
            // (fromEnvelopeCode) düşülüyordu; "Queued" durumuna denk gelen bazı kodlar (örn. 1195)
            // GibStatusMapper'ın 1160-1199 şema/imza hatası aralığına girdiğinden YANLIŞLIKLA
            // REJECTED'e dönüşüyordu. Metin zaten "kesinleşmedi" dediği için koda hiç BAKILMADAN
            // doğrudan PENDING döndürülür (bu satır olmadan önceki hatalı davranış).
            if (s.equalsIgnoreCase("NotPrepared") || s.equalsIgnoreCase("NotSend") || s.equalsIgnoreCase("Draft")
                    || s.equalsIgnoreCase("Queued") || s.equalsIgnoreCase("Processing")
                    || s.equalsIgnoreCase("SentToGib") || s.equalsIgnoreCase("WaitingForAprovement")) {
                return "PENDING";
            }
        }
        String byCode = GibStatusMapper.fromEnvelopeCode(gibCode);
        return byCode != null ? byCode : "PENDING";
    }

    /** bkz. talimat 2.B - GİB onaylı belgenin resmi görseli (HTML). Uyumsoft WSDL: {@code GetOutboxInvoiceView}. */
    public OfficialOutput fetchOfficialOutput(IntegrationContext ctx, DocumentKind kind, String identifier) {
        long t0 = System.nanoTime();
        String op;
        String idParam;
        switch (kind) {
            case DESPATCH_ADVICE -> {
                // bkz. PROGRESS madde 153 - `officialOutputOperation` config'i FATURA'ya özel.
                op = "GetOutboxDespatchView";
                idParam = "despatchId";
            }
            case E_SMM, E_MUSTAHSIL -> {
                op = "GetHtmlView";
                idParam = kind == DocumentKind.E_MUSTAHSIL ? "receiptId" : "documentId";
            }
            default -> {
                op = ctx.get("officialOutputOperation", "GetOutboxInvoiceView");
                idParam = "invoiceId";
            }
        }
        Route route = routeFor(ctx, kind, null).withOperation(op);
        String body = """
                <tem:%s>
                  <tem:%s>%s</tem:%s>
                </tem:%s>
                """.formatted(op, idParam, xmlEscape(identifier), idParam, op);

        HttpCall resp = call(ctx, route, body);
        OfficialOutput r = parseOfficial(resp);
        logExchange(ctx, "OFFICIAL_" + kind.name(), route, body, resp, r.success(), r.errorMessage(), t0);
        return r;
    }

    private OfficialOutput parseOfficial(HttpCall resp) {
        if (resp.status() == null) {
            return OfficialOutput.unavailable("Uyumsoft servisine erişilemedi: " + resp.error());
        }
        String fault = faultOf(resp.body());
        if (fault != null || resp.status() >= 400) {
            return OfficialOutput.unavailable("Uyumsoft: " + (fault != null ? fault : "HTTP " + resp.status()));
        }
        String html = decodeMaybeBase64(firstGroup(VIEW_HTML, resp.body()));
        if (html == null) {
            html = decodeMaybeBase64(firstGroup(HTML_OUT, resp.body()));
        }
        String signed = decodeMaybeBase64(firstGroup(SIGNED_XML, resp.body()));
        if (signed == null && html == null) {
            return OfficialOutput.unavailable("Uyumsoft yanıtında imzalı XML / HTML bulunamadı.");
        }
        return new OfficialOutput(true, signed, html, null);
    }

    // ─────────────────────────────── GELEN KUTUSU (PROGRESS madde 156) ───────────────────────────────
    // Gerçek Uyumsoft WSDL'ine göre (efatura-test /Services/Integration + /Services/DespatchIntegration,
    // 2026-09-10 doğrulandı):
    //   e-Fatura:   GetInboxInvoiceList(query: InboxInvoiceListQueryModel) → Value.List[].InvoiceId
    //               GetInboxInvoice(invoiceId) → Value.Invoice  (satır-içi UBL)
    //               SetInvoicesTaken(invoices: ArrayOfString)
    //   e-İrsaliye: GetInboxDespatchList(query: InboxDespatchListQueryModel) → Value.List[].DespatchId
    //               GetInboxDespatch(despatchId) → Value.DespatchAdvice (satır-içi UBL)
    //               SetDespatchesTaken(despatchIds: ArrayOfString)
    // Tüm alanlar http://tempuri.org/ namespace'inde (elementFormDefault=qualified) → tem: öneki.

    // Uyumsoft liste öğesinde InvoiceId = insan-okur belge NO (MRV2026...), DocumentId = GUID.
    // GetInboxInvoice(invoiceId) GUID bekler → DocumentId kullanılır. e-İrsaliye'de DespatchId zaten GUID.
    private static final Pattern INBOX_INVOICE_ID =
            Pattern.compile("(?is)<(?:\\w+:)?DocumentId>\\s*([0-9a-fA-F]{8}-[0-9a-fA-F-]{27,})\\s*</");
    private static final Pattern INBOX_DESPATCH_ID =
            Pattern.compile("(?is)<(?:\\w+:)?DespatchId>\\s*([0-9a-fA-F]{8}-[0-9a-fA-F-]{27,})\\s*</");
    private static final Pattern INBOX_IS_SUCCEEDED = Pattern.compile("(?i)<(?:\\w+:)?IsSucce?e?ded>\\s*(true|false)\\s*</");
    private static final Pattern INBOX_MESSAGE_ELEM = Pattern.compile("(?is)<(?:\\w+:)?Message>(.*?)</(?:\\w+:)?Message>");
    private static final Pattern INBOX_INLINE_INVOICE =
            Pattern.compile("(?is)(<(?:\\w+:)?Invoice[ >].*?</(?:\\w+:)?Invoice>)");
    private static final Pattern INBOX_INLINE_DESPATCH =
            Pattern.compile("(?is)(<(?:\\w+:)?DespatchAdvice[ >].*?</(?:\\w+:)?DespatchAdvice>)");
    private static final Pattern INBOX_DATA_B64 =
            Pattern.compile("(?is)<(?:\\w+:)?Data>\\s*([A-Za-z0-9+/=\\s]+?)\\s*</(?:\\w+:)?Data>");

    /**
     * bkz. PROGRESS madde 156 - entegratör gelen kutusundaki belge kimliklerini çeker
     * ({@code GetInboxInvoiceList} / {@code GetInboxDespatchList}). Operasyon adları
     * {@code inboxListOperation} / {@code inboxDespatchListOperation} config'leriyle override
     * edilebilir. SOAP fault veya {@code IsSucceded=false} → {@link BusinessRuleViolationException}.
     */
    @org.springframework.beans.factory.annotation.Autowired
    private com.serp.service.SystemParameterService systemParameterService;

    public java.util.List<String> listInboxUuids(IntegrationContext ctx, DocumentKind kind, java.time.LocalDate since) {
        long t0 = System.nanoTime();
        boolean despatch = kind == DocumentKind.DESPATCH_ADVICE;
        String op = despatch
                ? ctx.get("inboxDespatchListOperation", "GetInboxDespatchList")
                : ctx.get("inboxListOperation", "GetInboxInvoiceList");
        java.time.LocalDate from = since != null ? since : java.time.LocalDate.now().minusDays(
                systemParameterService.getInteger(ctx.companyId(), "EDOC_INBOX_LOOKBACK_DAYS", 30));
        java.time.LocalDate to = java.time.LocalDate.now().plusDays(1);
        int pageSize = ctx.getInt("inboxPageSize", 500);

        String query = despatch
                ? """
                    <tem:query xmlns:i="http://www.w3.org/2001/XMLSchema-instance" PageIndex="0" PageSize="%d" OnlyNewestDespatches="false">
                      <tem:ExecutionStartDate i:nil="true"/>
                      <tem:ExecutionEndDate i:nil="true"/>
                      <tem:ActualDespatchStartDate i:nil="true"/>
                      <tem:ActualDespatchEndDate i:nil="true"/>
                      <tem:CreateStartDate>%sT00:00:00</tem:CreateStartDate>
                      <tem:CreateEndDate>%sT00:00:00</tem:CreateEndDate>
                      <tem:SortColumn i:nil="true"/>
                      <tem:SortMode i:nil="true"/>
                      <tem:IsArchived i:nil="true"/>
                    </tem:query>
                    """.formatted(pageSize, from, to)
                : """
                    <tem:query xmlns:i="http://www.w3.org/2001/XMLSchema-instance" PageIndex="0" PageSize="%d" OnlyNewestInvoices="false">
                      <tem:ExecutionStartDate i:nil="true"/>
                      <tem:ExecutionEndDate i:nil="true"/>
                      <tem:CreateStartDate>%sT00:00:00</tem:CreateStartDate>
                      <tem:CreateEndDate>%sT00:00:00</tem:CreateEndDate>
                      <tem:Status i:nil="true"/>
                      <tem:SortColumn i:nil="true"/>
                      <tem:SortMode i:nil="true"/>
                      <tem:IsArchived i:nil="true"/>
                      <tem:IncludeTagList>false</tem:IncludeTagList>
                    </tem:query>
                    """.formatted(pageSize, from, to);
        String bodyXml = "<tem:" + op + ">\n" + query + "</tem:" + op + ">";

        Route route = routeFor(ctx, despatch ? DocumentKind.DESPATCH_ADVICE : DocumentKind.SALES_INVOICE, null)
                .withOperation(op);
        HttpCall resp = call(ctx, route, bodyXml);
        String fault = faultOf(resp.body());
        String bizError = businessError(resp.body());
        String err = fault != null ? fault : bizError;

        java.util.LinkedHashSet<String> uuids = new java.util.LinkedHashSet<>();
        if (err == null && resp.body() != null) {
            Matcher m = (despatch ? INBOX_DESPATCH_ID : INBOX_INVOICE_ID).matcher(resp.body());
            while (m.find()) {
                uuids.add(m.group(1).toLowerCase(java.util.Locale.ROOT));
            }
        }
        logExchange(ctx, "INBOX_LIST_" + kind.name(), route, bodyXml, resp, err == null, err, t0);
        if (err != null) {
            throw new BusinessRuleViolationException(
                    "Uyumsoft gelen kutusu listesi (" + op + ") hatası: " + err);
        }
        return new java.util.ArrayList<>(uuids);
    }

    /**
     * bkz. PROGRESS madde 156 - tek bir gelen belgenin UBL XML'ini çeker
     * ({@code GetInboxInvoice} → satır-içi {@code <Invoice>}; {@code GetInboxDespatch} → satır-içi
     * {@code <DespatchAdvice>}). Belge {@code <Data>} base64 (opsiyonel PKZip) olarak da gelebilir.
     */
    public String getInboxDocumentXml(IntegrationContext ctx, DocumentKind kind, String uuid) {
        long t0 = System.nanoTime();
        boolean despatch = kind == DocumentKind.DESPATCH_ADVICE;
        String op = despatch
                ? ctx.get("inboxDespatchGetOperation", "GetInboxDespatch")
                : ctx.get("inboxGetOperation", "GetInboxInvoice");
        String idParam = despatch ? "despatchId" : "invoiceId";
        String bodyXml = """
                <tem:%s>
                  <tem:%s>%s</tem:%s>
                </tem:%s>
                """.formatted(op, idParam, xmlEscape(uuid), idParam, op);
        Route route = routeFor(ctx, despatch ? DocumentKind.DESPATCH_ADVICE : DocumentKind.SALES_INVOICE, null)
                .withOperation(op);
        HttpCall resp = call(ctx, route, bodyXml);
        String err = fault(resp);

        String xml = null;
        if (err == null && resp.body() != null) {
            Matcher inline = (despatch ? INBOX_INLINE_DESPATCH : INBOX_INLINE_INVOICE).matcher(resp.body());
            if (inline.find()) {
                xml = xmlUnescape(inline.group(1));
            } else {
                xml = decodeMaybeZipBase64(firstGroup(INBOX_DATA_B64, resp.body()));
                if (xml == null) {
                    xml = decodeMaybeZipBase64(firstGroup(SIGNED_XML, resp.body()));
                }
            }
        }
        logExchange(ctx, "INBOX_GET_" + kind.name(), route, bodyXml, resp, xml != null, err, t0);
        if (xml == null) {
            throw new BusinessRuleViolationException(
                    "Uyumsoft gelen belge (" + uuid + ") indirilemedi: "
                            + (err != null ? err : "yanıtta belge içeriği yok"));
        }
        return xml;
    }

    /**
     * bkz. PROGRESS madde 156 - belgeyi entegratör gelen kutusunda "alındı" işaretle
     * ({@code SetInvoicesTaken} / {@code SetDespatchesTaken} - ArrayOfString). Hata yutulur.
     */
    public void markInboxProcessed(IntegrationContext ctx, DocumentKind kind, String uuid) {
        boolean despatch = kind == DocumentKind.DESPATCH_ADVICE;
        String op = despatch
                ? ctx.get("inboxDespatchMarkOperation", "SetDespatchesTaken")
                : ctx.get("inboxMarkOperation", "SetInvoicesTaken");
        String arrayParam = despatch ? "despatchIds" : "invoices";
        String bodyXml = """
                <tem:%s>
                  <tem:%s>
                    <tem:string>%s</tem:string>
                  </tem:%s>
                </tem:%s>
                """.formatted(op, arrayParam, xmlEscape(uuid), arrayParam, op);
        Route route = routeFor(ctx, despatch ? DocumentKind.DESPATCH_ADVICE : DocumentKind.SALES_INVOICE, null)
                .withOperation(op);
        try {
            call(ctx, route, bodyXml);
        } catch (RuntimeException e) {
            log.warn("Uyumsoft gelen kutusu 'alındı' işaretleme hatası ({}): {}", uuid, e.toString());
        }
    }

    /** SOAP fault veya {@code <IsSucceded>false</IsSucceded>} + {@code <Message>} → hata metni. */
    private static String fault(HttpCall resp) {
        if (resp.status() == null) {
            return "Uyumsoft servisine erişilemedi: " + resp.error();
        }
        String f = faultOf(resp.body());
        return f != null ? f : businessError(resp.body());
    }

    private static String businessError(String body) {
        if (body == null) {
            return null;
        }
        Matcher ok = INBOX_IS_SUCCEEDED.matcher(body);
        if (ok.find() && "false".equalsIgnoreCase(ok.group(1))) {
            Matcher msg = INBOX_MESSAGE_ELEM.matcher(body);
            return msg.find() && !msg.group(1).isBlank()
                    ? xmlUnescape(msg.group(1).trim()) : "işlem başarısız (IsSucceded=false)";
        }
        return null;
    }

    /** Base64 + (opsiyonel) PKZip çözer; düz XML ise olduğu gibi döner. */
    private static String decodeMaybeZipBase64(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = xmlUnescape(s.trim());
        if (t.startsWith("<")) {
            return t;
        }
        byte[] bytes;
        try {
            bytes = Base64.getMimeDecoder().decode(t.replaceAll("\\s", ""));
        } catch (IllegalArgumentException e) {
            return t;
        }
        if (bytes.length > 4 && bytes[0] == 0x50 && bytes[1] == 0x4B) {
            try (java.util.zip.ZipInputStream zip =
                    new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
                if (zip.getNextEntry() != null) {
                    return new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (Exception e) {
                return new String(bytes, StandardCharsets.UTF_8);
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * bkz. "Uyumsoft Health Check & Connection Fix" - WCF {@code .svc} servisleri ham HTTP GET/ping'e
     * yanıt vermez (UNREACHABLE'a yol açar). Sıra: (1) {@code {url}?wsdl} GET → HTTP 200 = ERİŞİLEBİLİR;
     * (2) WSDL çekilemezse minimal kimlik-doğrulamalı SOAP POST ({@code GetInboxInvoiceList}) - hem
     * erişim hem kullanıcı adı/şifre doğrular; (3) ikisi de başarısızsa GERÇEK hata (SSL/DNS/404/timeout)
     * mesaja yansıtılır. TLS 1.2/1.3 + HTTP/1.1 zorunlu ({@link #httpClient}).
     */
    /** Uyumsoft kontör (kredi) bilgisi: ürün, kalan kontör, son alınan miktar, sözleşme bitişi, ön ödemeli mi, satın alma gerekli mi. */
    public record CreditInfo(String product, Integer credits, Integer lastBoughtQuantity, java.time.LocalDate contractEnd,
            Boolean prepaid, Boolean needToBuy) {}

    /** {@code GetCustomerCreditInfo} sonucu; {@code error} doluysa sorgu başarısızdır. */
    public record CreditResult(boolean success, java.util.List<CreditInfo> items, String error) {}

    private static final Pattern CREDIT_ENTRY = Pattern.compile("(?s)<(?:\\w+:)?CustomerCreditInfo\\b([^>]*?)(?:/>|>(.*?)</(?:\\w+:)?CustomerCreditInfo>)");

    /**
     * bkz. Uyumsoft {@code Integration} WSDL — {@code GetCustomerCreditInfo} (parametresiz) müşteri kontör listesini döner
     * (VknTckn, Product, Credits, LastBuyedQuantity, ContractEndDate, IsPrepaid, IsNeedToBuy). Yanıt alanları hem öznitelik
     * hem alt eleman biçiminde ayrıştırılır (servis sürümüne göre değişebilir).
     */
    public CreditResult getCustomerCreditInfo(IntegrationContext ctx) {
        long t0 = System.nanoTime();
        if (ctx.get("username", "").isBlank() || ctx.get("password", "").isBlank()) {
            return new CreditResult(false, java.util.List.of(), "Uyumsoft kullanıcı adı / şifre girilmedi.");
        }
        Route route = routeFor(ctx, DocumentKind.SALES_INVOICE, null).withOperation("GetCustomerCreditInfo");
        String body = "<tem:GetCustomerCreditInfo/>";
        HttpCall resp = call(ctx, route, body);
        CreditResult result;
        if (resp.status() == null) {
            result = new CreditResult(false, java.util.List.of(), "Uyumsoft servisine erişilemedi: " + resp.error());
        } else {
            String fault = faultOf(resp.body());
            result = fault != null
                    ? new CreditResult(false, java.util.List.of(), fault)
                    : new CreditResult(true, parseCreditInfo(resp.body()), null);
        }
        logExchange(ctx, "CREDIT_INFO", route, body, resp, result.success(), result.error(), t0);
        return result;
    }

    /** Test edilebilir ayrıştırıcı: yanıt gövdesindeki tüm CustomerCreditInfo kayıtlarını çıkarır. */
    static java.util.List<CreditInfo> parseCreditInfo(String xml) {
        java.util.List<CreditInfo> out = new java.util.ArrayList<>();
        if (xml == null) {
            return out;
        }
        java.util.regex.Matcher m = CREDIT_ENTRY.matcher(xml);
        while (m.find()) {
            String attrs = m.group(1) == null ? "" : m.group(1);
            String inner = m.group(2) == null ? "" : m.group(2);
            out.add(new CreditInfo(
                    creditField("Product", attrs, inner),
                    toInt(creditField("Credits", attrs, inner)),
                    toInt(creditField("LastBuyedQuantity", attrs, inner)),
                    toDate(creditField("ContractEndDate", attrs, inner)),
                    toBool(creditField("IsPrepaid", attrs, inner)),
                    toBool(creditField("IsNeedToBuy", attrs, inner))));
        }
        return out;
    }

    private static String creditField(String name, String attrs, String inner) {
        java.util.regex.Matcher a = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(attrs);
        if (a.find()) {
            return a.group(1);
        }
        java.util.regex.Matcher e = Pattern.compile("(?s)<(?:\\w+:)?" + name + "\\b[^>]*>(.*?)</(?:\\w+:)?" + name + ">").matcher(inner);
        return e.find() ? e.group(1).trim() : null;
    }

    private static Integer toInt(String v) {
        try {
            return v == null || v.isBlank() ? null : Integer.valueOf(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static java.time.LocalDate toDate(String v) {
        try {
            return v == null || v.length() < 10 ? null : java.time.LocalDate.parse(v.substring(0, 10));
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    private static Boolean toBool(String v) {
        return v == null || v.isBlank() ? null : Boolean.valueOf(v.trim());
    }

    public IntegrationResult healthCheck(IntegrationContext ctx) {
        if (ctx.get("username", "").isBlank() || ctx.get("password", "").isBlank()) {
            return IntegrationResult.notConfigured("Uyumsoft kullanıcı adı / şifre girilmedi.");
        }
        Route route = routeFor(ctx, DocumentKind.SALES_INVOICE, null);
        int timeoutMs = ctx.getInt("timeoutMs", 30000);

        // (1) WSDL GET — .svc servisinin ayakta olduğunu en güvenilir kanıtlayan yöntem.
        String wsdlUrl = route.url + (route.url.contains("?") ? "&wsdl" : "?wsdl");
        HttpCall wsdl = httpGet(wsdlUrl, timeoutMs);
        boolean wsdlOk = wsdl.status() != null && wsdl.status() == 200
                && wsdl.body() != null
                && (wsdl.body().contains("wsdl:definitions") || wsdl.body().contains("<definitions")
                        || wsdl.body().contains("WSDL"));

        // (2) Kimlik doğrulamalı SOAP POST — IsEInvoiceUser (IIntegration kontratı, hafif, auth gerektirir).
        String soapBody = "<tem:IsEInvoiceUser><tem:vknTckn>11111111111</tem:vknTckn></tem:IsEInvoiceUser>";
        HttpCall soap = call(ctx, route.withOperation("IsEInvoiceUser"), soapBody);

        String fault = soap.body() == null ? null : firstGroup(FAULT, soap.body());
        boolean authLike = fault != null
                && fault.toLowerCase(java.util.Locale.ROOT).matches(".*(yetki|auth|credential|kullan|şifre|password|login|unauthorized).*");
        if ((soap.status() != null && (soap.status() == 401 || soap.status() == 403)) || authLike) {
            return new IntegrationResult("AUTH_ERROR", soap.status(), clip(soap.body()),
                    "Uyumsoft servisine erişildi ancak kimlik doğrulama reddedildi: "
                            + (fault != null ? fault : "HTTP " + soap.status()));
        }
        // 200 + IsSucceded=true → auth da doğrulandı.
        if (soap.status() != null && soap.status() == 200 && soap.body() != null
                && soap.body().contains("IsEInvoiceUserResponse")) {
            return new IntegrationResult("HEALTHY", 200, clip(soap.body()),
                    "Servise erişildi ve kimlik doğrulandı (IsEInvoiceUser).");
        }
        // SOAP yanıt verdi (fault dahil) veya WSDL 200 → servis ayakta.
        if (soap.status() != null && soap.status() < 500) {
            return new IntegrationResult("HEALTHY", soap.status(), clip(soap.body()),
                    fault != null ? "Servise erişildi (operasyon yanıtı: " + fault + ")" : "Servise erişildi.");
        }
        if (wsdlOk) {
            return new IntegrationResult("HEALTHY", 200, null, "WSDL erişilebilir (" + wsdlUrl + ").");
        }
        // Her iki yol da başarısız - gerçek nedeni göster.
        String why = soap.error() != null ? soap.error()
                : (wsdl.error() != null ? wsdl.error()
                        : "HTTP " + (soap.status() != null ? soap.status() : wsdl.status()));
        return new IntegrationResult("UNREACHABLE", soap.status() != null ? soap.status() : wsdl.status(),
                clip(soap.body() != null ? soap.body() : wsdl.body()),
                "Uyumsoft servisine (" + route.url + ") erişilemedi: " + why);
    }

    // ── endpoint yönlendirme ──

    record Route(String url, String interfaceName, String operation) {
        Route withOperation(String op) {
            return new Route(url, interfaceName, op);
        }
    }

    Route routeFor(IntegrationContext ctx, DocumentKind kind, String profileType) {
        String base = trimSlash(ctx.get("baseUrl", DEFAULT_BASE_URL));
        String basicPath = ctx.get("basicIntegrationPath", DEFAULT_BASIC_PATH);
        String archivePath = ctx.get("eArchivePath", DEFAULT_EARCHIVE_PATH);
        String despatchPath = ctx.get("eDespatchPath", DEFAULT_DESPATCH_PATH);
        boolean isEArchive = profileType != null && profileType.toUpperCase(java.util.Locale.ROOT).contains("ARSIV");

        // e-Arşiv Uyumsoft'ta ayrı servis DEĞİL — /Services/Integration · SendInvoice, profil XML'e göre.
        if (isEArchive) {
            return new Route(base + archivePath, "IIntegration", "SendInvoice");
        }
        return switch (kind) {
            case DESPATCH_ADVICE -> new Route(base + despatchPath, "IDespatchIntegration", "SendDespatch");
            case E_SMM -> new Route(base + ctx.get("eSmmPath", DEFAULT_VOUCHER_PATH),
                    "IVoucherIntegration", "SendVoucher");
            case E_MUSTAHSIL -> new Route(base + ctx.get("eMustahsilPath", DEFAULT_PRODUCER_PATH),
                    "IProducerReceiptIntegration", "SendProducerReceipt");
            default -> new Route(base + basicPath, "IIntegration", "SendInvoice");
        };
    }

    // ── HTTP / SOAP çekirdeği ──

    /** HTTP yanıtı + (varsa) taşıma hatası. {@code status == null} → istek hiç tamamlanmadı ({@code error} dolu). */
    record HttpCall(Integer status, String body, String error) {}

    /**
     * bkz. "Uyumsoft Health Check & Connection Fix" 3 - TLS 1.2/1.3 zorunlu + HTTP/1.1 (WCF {@code .svc}
     * servisleri HTTP/2 ile sorun çıkarabilir).
     */
    private static HttpClient httpClient(int timeoutMs) {
        javax.net.ssl.SSLParameters sp = new javax.net.ssl.SSLParameters();
        sp.setProtocols(new String[] {"TLSv1.3", "TLSv1.2"});
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .sslParameters(sp)
                .build();
    }

    private HttpCall httpGet(String url, int timeoutMs) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Accept", "text/xml, application/xml, */*")
                    .GET()
                    .build();
            HttpResponse<String> r = httpClient(timeoutMs).send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new HttpCall(r.statusCode(), r.body(), null);
        } catch (Exception e) {
            log.warn("Uyumsoft GET başarısız ({}): {}", url, e.toString());
            return new HttpCall(null, null, describe(e));
        }
    }

    private HttpCall call(IntegrationContext ctx, Route route, String bodyXml) {
        int timeoutMs = ctx.getInt("timeoutMs", 30000);
        String envelope = envelope(ctx.get("username", ""), ctx.get("password", ""), bodyXml);
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(route.url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "text/xml; charset=UTF-8")
                    .header("SOAPAction", "\"" + NS + route.interfaceName + "/" + route.operation + "\"")
                    .POST(HttpRequest.BodyPublishers.ofString(envelope, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> r = httpClient(timeoutMs).send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new HttpCall(r.statusCode(), r.body(), null);
        } catch (Exception e) {
            log.warn("Uyumsoft SOAP çağrısı başarısız ({} {}): {}", route.operation, route.url, e.toString());
            return new HttpCall(null, null, describe(e));
        }
    }

    private static String describe(Exception e) {
        // JDK HttpClient DNS hatasını çoğu zaman mesajsız ConnectException'a sarar — sebep zincirine bak.
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException) {
                return "Sunucu adı çözülemedi (DNS): '" + t.getMessage()
                        + "'. Taban Adres'teki host adını kontrol edin (Uyumsoft test host'u tireli: "
                        + "efatura-test.uyumsoft.com.tr).";
            }
        }
        if (e instanceof javax.net.ssl.SSLException) {
            return "TLS/SSL el sıkışma hatası: " + e.getMessage();
        }
        if (e instanceof java.net.ConnectException) {
            String m = e.getMessage();
            return m != null && !m.isBlank()
                    ? "Bağlantı kurulamadı: " + m
                    : "Bağlantı kurulamadı (sunucu adı çözülemedi ya da bağlantı reddedildi). "
                            + "Taban Adres ve servis yolunu kontrol edin.";
        }
        if (e instanceof java.net.http.HttpConnectTimeoutException
                || e instanceof java.net.http.HttpTimeoutException
                || e instanceof java.net.SocketTimeoutException) {
            return "Zaman aşımı — sunucuya ulaşıldı ama yanıt vermedi (ağ/firewall olabilir).";
        }
        return e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
    }

    static String envelope(String username, String password, String bodyXml) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:tem="http://tempuri.org/"
                    xmlns:ext="urn:oasis:names:specification:ubl:schema:xsd:CommonExtensionComponents-2"
                    xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2"
                    xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2">
                  <s:Header>
                    <wsse:Security s:mustUnderstand="1"
                        xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">
                      <wsse:UsernameToken>
                        <wsse:Username>%s</wsse:Username>
                        <wsse:Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText">%s</wsse:Password>
                      </wsse:UsernameToken>
                    </wsse:Security>
                  </s:Header>
                  <s:Body>
                %s
                  </s:Body>
                </s:Envelope>
                """.formatted(xmlEscape(username), xmlEscape(password), bodyXml);
    }

    /** bkz. talimat 3 - GZIP DEĞİL, standart ZipOutputStream (PKZip): tek {@code name} girdili zip → Base64. */
    static String zipBase64(String entryName, String xml) throws Exception {
        return Base64.getEncoder().encodeToString(zipBytes(entryName, xml));
    }

    /** PKZip bayt dizisi - Uyumsoft {@code Compressed*} operasyonları GZIP DEĞİL PKZip bekler (canlı doğrulandı). */
    static byte[] zipBytes(String entryName, String xml) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(xml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bos.toByteArray();
    }

    private static String md5Hex(byte[] data) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("MD5").digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte x : d) {
                sb.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    /** UBL {@code <cbc:UUID>} (belge ETTN'i). */
    static String extractUuid(String ublXml) {
        return firstGroup(Pattern.compile("<cbc:UUID>\\s*([^<\\s]+)\\s*</cbc:UUID>"), ublXml);
    }

    /** UBL {@code AccountingCustomerParty} VKN/TCKN (alıcı posta kutusu çözümü için). */
    static String extractBuyerVkn(String ublXml) {
        if (ublXml == null) {
            return null;
        }
        Matcher cust = Pattern.compile("(?s)<cac:AccountingCustomerParty>(.*?)</cac:AccountingCustomerParty>")
                .matcher(ublXml);
        if (!cust.find()) {
            return null;
        }
        Matcher id = Pattern.compile("<cbc:ID[^>]*>\\s*(\\d{10,11})\\s*</cbc:ID>").matcher(cust.group(1));
        return id.find() ? id.group(1) : null;
    }

    /** bkz. kullanıcının "e-Arşiv neden gönderilmiyor" sorusu (madde 160 devam) - GERÇEK KÖK
     * NEDEN: WSDL'deki {@code CustomerInfo} (TargetCustomer) tipinde VknTckn/Alias'ın YANINDA
     * bir {@code Title} özniteliği de VAR ve alıcı adı buradan okunuyor - e-Fatura'da alias
     * çözümlenince Uyumsoft kendi kayıtlı mükellef unvanını kullanabiliyordu (Title boş kalsa da
     * sorun olmuyordu), ama e-Arşiv'de alias HER ZAMAN null (alıcı kayıtlı mükellef DEĞİL) - Title
     * hiç gönderilmediğinden Uyumsoft alıcıyı "en az iki karakter" bile tanımlayamıyor, boş
     * karakter sayısına göre reddediyordu. Buyer adı UBL gövdesindeki
     * {@code AccountingCustomerParty/Party/PartyName/Name}'den çıkarılır. */
    static String extractBuyerName(String ublXml) {
        if (ublXml == null) {
            return null;
        }
        Matcher cust = Pattern.compile("(?s)<cac:AccountingCustomerParty>(.*?)</cac:AccountingCustomerParty>")
                .matcher(ublXml);
        if (!cust.find()) {
            return null;
        }
        Matcher name = Pattern.compile("(?s)<cac:PartyName>\\s*<cbc:Name>(.*?)</cbc:Name>").matcher(cust.group(1));
        if (!name.find()) {
            return null;
        }
        String n = xmlUnescape(name.group(1)).trim();
        return n.isEmpty() || n.equals("-") ? null : n;
    }

    /** Uyumsoft {@code GetUserAliasses(vknTckn)} → alıcının ilk GİB posta-kutusu (ReceiverboxAliases/@Alias). */
    String resolveAlias(IntegrationContext ctx, String vknTckn) {
        if (vknTckn == null || vknTckn.isBlank()) {
            return null;
        }
        Route route = routeFor(ctx, DocumentKind.SALES_INVOICE, null).withOperation("GetUserAliasses");
        String body = "<tem:GetUserAliasses><tem:vknTckn>" + xmlEscape(vknTckn) + "</tem:vknTckn></tem:GetUserAliasses>";
        HttpCall resp = call(ctx, route, body);
        if (resp.status() == null || resp.body() == null) {
            return null;
        }
        Matcher m = Pattern.compile("(?s)<ReceiverboxAliases[^>]*\\bAlias=\"([^\"]+)\"").matcher(resp.body());
        if (m.find()) {
            return m.group(1);
        }
        Matcher pb = Pattern.compile("PostboxAlias=\"([^\"]+)\"").matcher(resp.body());
        return pb.find() ? pb.group(1) : null;
    }

    private static String decodeMaybeBase64(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = xmlUnescape(s.trim());
        if (t.startsWith("<")) {
            return t; // zaten XML/HTML
        }
        try {
            byte[] dec = Base64.getMimeDecoder().decode(t.replaceAll("\\s", ""));
            return new String(dec, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return t;
        }
    }

    /** UBL-TR belgesindeki {@code <cbc:ProfileID>} (EARSIVFATURA / TEMELFATURA / TICARIFATURA / TEMELIRSALIYE). */
    static String profileFromUbl(String ublXml) {
        if (ublXml == null) {
            return null;
        }
        Matcher m = Pattern.compile("<cbc:ProfileID>\\s*([^<]+?)\\s*</cbc:ProfileID>").matcher(ublXml);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String extractLocalId(String ublXml, DocumentKind kind) {
        if (kind == DocumentKind.E_SMM) {
            String local = between(ublXml, "<vch:LocalDocumentId>", "</vch:LocalDocumentId>");
            if (local == null) {
                local = between(ublXml, "<gib:makbuzNo>", "</gib:makbuzNo>");
            }
            if (local != null && !local.isBlank()) {
                return local.trim();
            }
        }
        Matcher m = Pattern.compile("<cbc:ID>([^<]+)</cbc:ID>").matcher(ublXml);
        if (m.find()) {
            return m.group(1);
        }
        String pre = switch (kind) {
            case DESPATCH_ADVICE -> "IRS";
            case E_SMM -> "SMM";
            case E_MUSTAHSIL -> "MSM";
            default -> "FAT";
        };
        return pre + "-" + System.currentTimeMillis();
    }

    private static String faultOf(String body) {
        return body == null ? null : firstGroup(FAULT, body);
    }

    private static String firstGroup(Pattern p, String body) {
        if (body == null) {
            return null;
        }
        Matcher m = p.matcher(body);
        return m.find() ? m.group(1).trim() : null;
    }

    private static Integer parseInt(String s) {
        if (s == null) {
            return null;
        }
        try {
            return Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimSlash(String s) {
        String v = s == null || s.isBlank() ? DEFAULT_BASE_URL : s.trim();
        return v.endsWith("/") ? v.substring(0, v.length() - 1) : v;
    }

    private static String xmlEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static String xmlUnescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static String clip(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 3000 ? s.substring(0, 3000) + "…" : s;
    }
}
