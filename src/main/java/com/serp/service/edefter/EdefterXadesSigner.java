package com.serp.service.edefter;

import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.xml.XMLConstants;
import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.SignedInfo;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.keyinfo.KeyInfo;
import javax.xml.crypto.dsig.keyinfo.KeyInfoFactory;
import javax.xml.crypto.dsig.keyinfo.X509Data;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * GİB e-Defter'in istediği zarflı (enveloped) XAdES-BES imzası: RSA-SHA256, c14n (WithComments), tüm belgeye ({@code URI=""})
 * ve {@code xades:SignedProperties}'e referans; {@code xades:SigningTime} + {@code xades:SigningCertificate}; KeyInfo'da
 * X509 sertifika. Anahtar/sertifika çağırandan gelir (PKCS#12 dosyası, PKCS#11 Mali Mühür vb.) - bu sınıf anahtar tutmaz.
 *
 * <ul>
 *   <li>Defter (Y/K): imza, kök altındaki {@code HashValue} yer tutucusunun yerine {@code ds:Signature} olarak konur.</li>
 *   <li>Berat: önce defterin {@code ds:SignatureValue}'su berata {@code ds:SignatureValue} olarak eklenir, sonra berat imzalanır.</li>
 * </ul>
 */
public final class EdefterXadesSigner {

    private static final String DS = XMLSignature.XMLNS;
    private static final String XADES = "http://uri.etsi.org/01903/v1.3.2#";

    private EdefterXadesSigner() {}

    /** Defter (Y/K) XML'ini imzalar; imza değeri (Base64) {@link Signed#signatureValue()} içinde döner (berata taşınır). */
    public static Signed signDefter(String xml, PrivateKey key, X509Certificate cert) throws Exception {
        Document doc = parse(xml);
        Element root = doc.getDocumentElement();
        Node hash = firstChild(root, "HashValue");
        String sigId = "Signature_Id_" + UUID.randomUUID();
        Element signature = sign(doc, root, hash, key, cert, sigId);
        if (hash != null) {
            root.removeChild(hash);
        }
        return new Signed(serialize(doc), signatureValue(signature));
    }

    /** Berat (nosign) XML'ini imzalar: defterin imza değeri berata {@code ds:SignatureValue} olarak yazılır, ardından berat imzalanır. */
    public static String signBerat(String nosignBeratXml, String defterSignatureValue, PrivateKey key, X509Certificate cert) throws Exception {
        Document doc = parse(nosignBeratXml);
        Element root = doc.getDocumentElement();
        Element sv = doc.createElementNS(DS, "ds:SignatureValue");
        sv.setAttribute("Id", "SignatureValue_Id_" + UUID.randomUUID());
        sv.setTextContent(defterSignatureValue);
        root.appendChild(sv);
        sign(doc, root, null, key, cert, "Signature_Id_" + UUID.randomUUID());
        return serialize(doc);
    }

    /** Defter raporu (DR): yalnızca zarflı imza (SignatureValue/HashValue yok) kök elemanın sonuna eklenir. */
    public static String signRapor(String nosignXml, PrivateKey key, X509Certificate cert) throws Exception {
        Document doc = parse(nosignXml);
        sign(doc, doc.getDocumentElement(), null, key, cert, "Signature_Id_" + UUID.randomUUID());
        return serialize(doc);
    }

    public record Signed(String xml, String signatureValue) {}

    // ───────────────────────────── imza ─────────────────────────────

    private static Element sign(Document doc, Element root, Node before, PrivateKey key, X509Certificate cert, String sigId) throws Exception {
        XMLSignatureFactory fac = XMLSignatureFactory.getInstance("DOM");
        String propsId = "Prop_Id_" + UUID.randomUUID();

        // 1) xades:QualifyingProperties (ds:Object içinde)
        Element qp = doc.createElementNS(XADES, "xades:QualifyingProperties");
        qp.setAttribute("Target", "#" + sigId);
        Element sp = child(doc, qp, XADES, "xades:SignedProperties");
        sp.setAttribute("Id", propsId);
        sp.setIdAttribute("Id", true);
        Element ssp = child(doc, sp, XADES, "xades:SignedSignatureProperties");
        child(doc, ssp, XADES, "xades:SigningTime").setTextContent(
                OffsetDateTime.now(ZoneOffset.UTC).withNano(0).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        Element sc = child(doc, ssp, XADES, "xades:SigningCertificate");
        Element c = child(doc, sc, XADES, "xades:Cert");
        Element cd = child(doc, c, XADES, "xades:CertDigest");
        Element dm = doc.createElementNS(DS, "ds:DigestMethod");
        dm.setAttribute("Algorithm", DigestMethod.SHA256);
        cd.appendChild(dm);
        Element dv = doc.createElementNS(DS, "ds:DigestValue");
        dv.setTextContent(Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded())));
        cd.appendChild(dv);
        Element is = child(doc, c, XADES, "xades:IssuerSerial");
        Element in = doc.createElementNS(DS, "ds:X509IssuerName");
        in.setTextContent(cert.getIssuerX500Principal().getName());
        is.appendChild(in);
        Element sn = doc.createElementNS(DS, "ds:X509SerialNumber");
        sn.setTextContent(cert.getSerialNumber().toString());
        is.appendChild(sn);

        // 2) referanslar: tüm belge (enveloped) + SignedProperties
        Reference docRef = fac.newReference("", fac.newDigestMethod(DigestMethod.SHA256, null),
                List.of(fac.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null)), null, null);
        Reference propsRef = fac.newReference("#" + propsId, fac.newDigestMethod(DigestMethod.SHA256, null), null,
                "http://uri.etsi.org/01903#SignedProperties", "Prop_Ref_Id_" + UUID.randomUUID());
        SignedInfo si = fac.newSignedInfo(
                fac.newCanonicalizationMethod(CanonicalizationMethod.INCLUSIVE_WITH_COMMENTS, (C14NMethodParameterSpec) null),
                fac.newSignatureMethod("http://www.w3.org/2001/04/xmldsig-more#rsa-sha256", null), List.of(docRef, propsRef));

        KeyInfoFactory kif = fac.getKeyInfoFactory();
        X509Data x509 = kif.newX509Data(List.of(cert.getSubjectX500Principal().getName(), cert));
        KeyInfo ki = kif.newKeyInfo(List.of(x509));
        javax.xml.crypto.dsig.XMLObject obj = fac.newXMLObject(List.of(new javax.xml.crypto.dom.DOMStructure(qp)), null, null, null);

        DOMSignContext ctx = before == null ? new DOMSignContext(key, root) : new DOMSignContext(key, root, before);
        ctx.setDefaultNamespacePrefix("ds");
        ctx.setIdAttributeNS(sp, null, "Id");
        XMLSignature signature = fac.newXMLSignature(si, ki, List.of(obj), sigId, "Signature_Value_" + UUID.randomUUID());
        signature.sign(ctx);
        return (Element) root.getElementsByTagNameNS(DS, "Signature").item(root.getElementsByTagNameNS(DS, "Signature").getLength() - 1);
    }

    private static Element child(Document doc, Element parent, String ns, String name) {
        Element e = doc.createElementNS(ns, name);
        parent.appendChild(e);
        return e;
    }

    private static String signatureValue(Element signature) {
        return signature.getElementsByTagNameNS(DS, "SignatureValue").item(0).getTextContent();
    }

    private static Node firstChild(Element root, String localName) {
        for (Node n = root.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (localName.equals(n.getLocalName())) {
                return n;
            }
        }
        return null;
    }

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static String serialize(Document doc) throws Exception {
        TransformerFactory tf = TransformerFactory.newInstance();
        tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        Transformer t = tf.newTransformer();
        t.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        t.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        StringWriter w = new StringWriter();
        t.transform(new DOMSource(doc), new StreamResult(w));
        return w.toString();
    }
}
