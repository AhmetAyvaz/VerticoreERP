package com.serp.service.edefter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * bkz. PROGRESS madde 127 - spec §45. e-Defter artifact depolama. Mevcut yerel-disk deseni
 * ({@code EmployeeDocumentService}) genişletildi - kök {@code edefter.storage.root} (varsayılan
 * {@code uploads/edefter}). Object storage (S3) soyutlaması bu projede YOK; DB'de yalnızca
 * {@code storage_key} + sha256 + boyut tutulur.
 *
 * <p><b>Not (bkz. memory - isolated-backend uploads path risk):</b> kök göreli bir yol
 * olduğundan CWD'ye bağlıdır; testler {@code edefter.storage.root}'u geçici bir dizine
 * yönlendirebilir.
 */
@Service
public class EdefterArtifactStorage {

    private final Path root;
    private final EdefterCryptoService cryptoService;

    public EdefterArtifactStorage(
            @Value("${edefter.storage.root:uploads/edefter}") String rootDir,
            EdefterCryptoService cryptoService) {
        this.root = Paths.get(rootDir);
        this.cryptoService = cryptoService;
    }

    public record Stored(String storageKey, long size, String sha256) {}

    /** UTF-8 metni {@code {company}/{period}/{fileName}} altına yazar; hash + boyut döner. */
    public Stored writeText(Long companyId, Long periodId, String fileName, String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        Path dir = root.resolve(String.valueOf(companyId)).resolve(String.valueOf(periodId));
        Path target = dir.resolve(fileName);
        try {
            Files.createDirectories(dir);
            Files.write(target, bytes);
        } catch (IOException e) {
            throw EdefterException.conflict("ARTIFACT_WRITE_FAILED",
                    "e-Defter dosyası yazılamadı: " + target + " (" + e.getMessage() + ")");
        }
        return new Stored(root.relativize(target).toString().replace('\\', '/'),
                bytes.length, cryptoService.sha256Hex(bytes));
    }

    /** bkz. spec §43 - ikincil kopya: verilen kök altına aynı göreli anahtarla yazar. */
    public Stored copyToSecondary(String secondaryRootDir, String storageKey) {
        byte[] bytes = readBytes(storageKey);
        Path target = Paths.get(secondaryRootDir).resolve(storageKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
        } catch (IOException e) {
            throw EdefterException.conflict("SECONDARY_COPY_FAILED",
                    "İkincil arşiv kopyası yazılamadı: " + target + " (" + e.getMessage() + ")");
        }
        return new Stored(storageKey, bytes.length, cryptoService.sha256Hex(bytes));
    }

    /** {@code root} verilirse o kök, yoksa birincil kök altında güncel hash (integrity scan). */
    public String currentHashUnder(String rootDir, String storageKey) {
        Path p = (rootDir == null || rootDir.isBlank() ? root : Paths.get(rootDir)).resolve(storageKey);
        if (!Files.isReadable(p)) {
            return null;
        }
        try {
            return cryptoService.sha256Hex(Files.readAllBytes(p));
        } catch (IOException e) {
            return null;
        }
    }

    public InputStream read(String storageKey) {
        try {
            return Files.newInputStream(root.resolve(storageKey));
        } catch (IOException e) {
            throw EdefterException.notFound("ARTIFACT_NOT_FOUND",
                    "e-Defter dosyası diskte bulunamadı: " + storageKey);
        }
    }

    public byte[] readBytes(String storageKey) {
        try {
            return Files.readAllBytes(root.resolve(storageKey));
        } catch (IOException e) {
            throw EdefterException.notFound("ARTIFACT_NOT_FOUND",
                    "e-Defter dosyası diskte bulunamadı: " + storageKey);
        }
    }

    /** Nightly integrity scan (FAZ 9) için: dosya var mı + güncel hash'i. */
    public String currentHashOrNull(String storageKey) {
        Path p = root.resolve(storageKey);
        if (!Files.isReadable(p)) {
            return null;
        }
        try {
            return cryptoService.sha256Hex(Files.readAllBytes(p));
        } catch (IOException e) {
            return null;
        }
    }
}
