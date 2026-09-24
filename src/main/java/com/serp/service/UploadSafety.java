package com.serp.service;

import java.util.Locale;
import java.util.Set;

/** Yüklenen dosyalar için izinli uzantı ve boyut denetimi; saklanan dosya adındaki uzantı yalnızca beyaz listeden gelir. */
public final class UploadSafety {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED = Set.of("pdf", "png", "jpg", "jpeg", "gif", "txt", "csv", "doc", "docx", "xls", "xlsx", "odt", "ods");

    private UploadSafety() {}

    /** Dosya adının uzantısını (noktalı, küçük harf) döndürür; izinli değilse veya boyut aşılmışsa hata fırlatır. */
    public static String checkedExtension(String originalName, long size) {
        if (size > MAX_BYTES) {
            throw new BusinessRuleViolationException("Dosya en fazla 10 MB olabilir.");
        }
        String name = originalName == null ? "" : originalName.replace((char) 92, (char) 47);
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(ext)) {
            throw new BusinessRuleViolationException("Bu dosya türü yüklenemez. İzinli türler: " + String.join(", ", new java.util.TreeSet<>(ALLOWED)));
        }
        return "." + ext;
    }
}
