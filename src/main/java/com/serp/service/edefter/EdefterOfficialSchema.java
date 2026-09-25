package com.serp.service.edefter;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.w3c.dom.ls.LSInput;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * GİB e-Defter Paketi'nin (edefter.gov.tr/dosyalar/paketler/e-Defter_Paketi.rar, sürüm bilgisi
 * {@code /edefter/PAKET-SURUMU.txt}) resmî XSD dosyalarına karşı doğrulama. Şemalar classpath'te
 * ({@code /edefter/xsd}) durur; {@code edefter.xsd}'nin internetten (xbrl.org, etsi.org) çektiği import'lar
 * çevrimdışı çözülür: dış kaynağa hiç erişilmez (ağ bağımlılığı ve SSRF yok).
 */
@Component
public class EdefterOfficialSchema {

    private static final String ROOT = "edefter-bundled:/edefter/xsd/";
    private static final String ENTRY = ROOT + "edefter.xsd";
    private static final String ENVANTER_ENTRY = ROOT + "envanter.xsd";

    private volatile Schema schema;
    private volatile Schema envanterSchema;

    /** Defter (yevmiye/kebir/berat/defter raporu) XML'ini resmî şemaya göre doğrular; tüm hataları döndürür (boş liste = geçerli). */
    public List<String> validate(String xml) {
        return validate(xml, false);
    }

    /** Envanter defteri / envanter beratı için (envanter.xsd). */
    public List<String> validateEnvanter(String xml) {
        return validate(xml, true);
    }

    private List<String> validate(String xml, boolean envanter) {
        List<String> errors = new ArrayList<>();
        try {
            Validator validator = schema(envanter).newValidator();
            validator.setErrorHandler(new ErrorHandler() {
                @Override public void warning(SAXParseException e) { }
                @Override public void error(SAXParseException e) { errors.add(format(e)); }
                @Override public void fatalError(SAXParseException e) throws SAXException { errors.add(format(e)); throw e; }
            });
            validator.validate(new StreamSource(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))));
        } catch (SAXException | IOException e) {
            if (errors.isEmpty()) {
                errors.add(e.getMessage());
            }
        }
        return errors;
    }

    private static String format(SAXParseException e) {
        return "satır " + e.getLineNumber() + ": " + e.getMessage();
    }

    private Schema schema(boolean envanter) throws SAXException {
        synchronized (this) {
            if (envanter) {
                if (envanterSchema == null) {
                    envanterSchema = load(ENVANTER_ENTRY);
                }
                return envanterSchema;
            }
            if (schema == null) {
                schema = load(ENTRY);
            }
            return schema;
        }
    }

    private static Schema load(String entry) throws SAXException {
        SchemaFactory sf = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        sf.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        sf.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        sf.setResourceResolver((type, namespaceURI, publicId, systemId, baseURI) -> {
            if (systemId == null) {
                return null;
            }
            URI target = resolve(baseURI, systemId);
            try {
                InputStream in = open(target);
                return in == null ? null : new BundledInput(in, target.toString());
            } catch (IOException e) {
                return null;
            }
        });
        try (InputStream in = open(URI.create(entry))) {
            if (in == null) {
                throw new SAXException("Paketlenmiş e-Defter şeması bulunamadı: " + entry);
            }
            return sf.newSchema(new StreamSource(in, entry));
        } catch (IOException e) {
            throw new SAXException(e);
        }
    }

    /** Göreli yolu bağlı olduğu şemaya göre çözer; http(s) adresleri (xbrl.org, etsi.org) paketteki aynı adlı dosyaya eşlenir. */
    private static URI resolve(String baseURI, String systemId) {
        URI sys = URI.create(systemId.replace(" ", "%20"));
        if (sys.getScheme() != null && sys.getScheme().startsWith("http")) {
            String path = sys.getPath();
            return URI.create(ROOT + path.substring(path.lastIndexOf('/') + 1));
        }
        URI base = baseURI == null ? URI.create(ENTRY) : URI.create(baseURI);
        return base.resolve(sys).normalize();
    }

    private static InputStream open(URI uri) throws IOException {
        if (uri.getScheme() == null || !"edefter-bundled".equals(uri.getScheme())) {
            return null;
        }
        String path = uri.getPath().substring(1); // "edefter/xsd/..."
        ClassPathResource resource = new ClassPathResource(path);
        return resource.exists() ? resource.getInputStream() : null;
    }

    private static final class BundledInput implements LSInput {
        private final InputStream stream;
        private final String systemId;

        BundledInput(InputStream stream, String systemId) {
            this.stream = stream;
            this.systemId = systemId;
        }

        @Override public java.io.Reader getCharacterStream() { return null; }
        @Override public void setCharacterStream(java.io.Reader characterStream) { }
        @Override public InputStream getByteStream() { return stream; }
        @Override public void setByteStream(InputStream byteStream) { }
        @Override public String getStringData() { return null; }
        @Override public void setStringData(String stringData) { }
        @Override public String getSystemId() { return systemId; }
        @Override public void setSystemId(String systemId) { }
        @Override public String getPublicId() { return null; }
        @Override public void setPublicId(String publicId) { }
        @Override public String getBaseURI() { return null; }
        @Override public void setBaseURI(String baseURI) { }
        @Override public String getEncoding() { return null; }
        @Override public void setEncoding(String encoding) { }
        @Override public boolean getCertifiedText() { return false; }
        @Override public void setCertifiedText(boolean certifiedText) { }
    }
}
