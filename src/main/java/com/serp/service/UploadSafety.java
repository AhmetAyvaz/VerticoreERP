package com.serp.service;

import java.util.Locale;
import java.util.Set;

/** Yüklenen dosyalar için izinli uzantı ve boyut denetimi; saklanan dosya adındaki uzantı yalnızca beyaz listeden gelir. */
public final class UploadSafety {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED = Set.of("pdf", "png", "jpg", "jpeg", "gif", "txt", "csv", "doc", "docx", "xls", "xlsx", "odt", "ods");

    /** Parametreye izinli listeye eklense bile ASLA yüklenemeyen çalıştırılabilir/aktif içerik uzantıları. */
    private static final Set<String> NEVER = Set.of("exe", "bat", "cmd", "sh", "js", "mjs", "html", "htm", "xhtml", "svg", "php", "jsp",
            "asp", "aspx", "jar", "war", "dll", "msi", "com", "ps1", "vbs", "scr");
    public static final String DEFAULT_ALLOWED = "pdf,png,jpg,jpeg,gif,txt,csv,doc,docx,xls,xlsx,odt,ods";

    private UploadSafety() {}

    /** Şirket parametrelerine (SYS_UPLOAD_MAX_MB, SYS_UPLOAD_ALLOWED_EXTENSIONS) göre denetler; tehlikeli uzantılar her zaman reddedilir. */
    public static String checkedExtension(String originalName, long size, int maxMb, String allowedCsv) {
        Set<String> allowed = new java.util.TreeSet<>();
        for (String e : (allowedCsv == null || allowedCsv.isBlank() ? DEFAULT_ALLOWED : allowedCsv).split(",")) {
            String x = e.trim().toLowerCase(Locale.ROOT).replace(".", "");
            if (!x.isEmpty() && !NEVER.contains(x)) {
                allowed.add(x);
            }
        }
        return check(originalName, size, Math.max(1, maxMb) * 1024L * 1024L, maxMb, allowed);
    }

    /** Dosya adının uzantısını (noktalı, küçük harf) döndürür; izinli değilse veya boyut aşılmışsa hata fırlatır. */
    public static String checkedExtension(String originalName, long size) {
        return check(originalName, size, MAX_BYTES, 10, ALLOWED);
    }

    private static String check(String originalName, long size, long maxBytes, int maxMb, Set<String> allowed) {
        if (size > maxBytes) {
            throw new BusinessRuleViolationException("Dosya en fazla " + maxMb + " MB olabilir.");
        }
        String name = originalName == null ? "" : originalName.replace((char) 92, (char) 47);
        name = name.substring(name.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!allowed.contains(ext)) {
            throw new BusinessRuleViolationException("Bu dosya türü yüklenemez. İzinli türler: " + String.join(", ", new java.util.TreeSet<>(allowed)));
        }
        return "." + ext;
    }
}
