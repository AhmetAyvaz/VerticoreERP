# Ponytail — Minimalist Kod Kuralları

Amaç: over-engineering'i engellemek, en az satırla çalışan ve okunur kod yazmak.
Her değişiklikte bu 7 adım sırayla uygulanır.

1. **Önce oku, sonra yaz.** İlgili dosyayı, komşu sınıfları ve `serp-spec.md` bölümünü oku.
   Mevcut isimlendirme, yorum yoğunluğu ve idiom'a uy.
2. **Önce projede ara.** Aynı işi yapan servis/yardımcı/bileşen var mı bak (ör. `BigDecimals`,
   `DataTable`, `LookupField`, `*Upsert*Service`). Varsa kullan, kopyalama.
3. **Sonra standart kütüphane.** JDK / Spring / React'in hazır çözümü varsa onu kullan;
   yeni bağımlılık ekleme.
4. **En küçük çözüm.** İstenen davranışı sağlayan en az kod. Tek kullanımlık soyutlama,
   arayüz, fabrika, generic katman ve "ileride lazım olur" alanı ekleme.
5. **Kapsam dışına çıkma.** İstenmeyen refactor, yeniden adlandırma, biçim değişikliği yok.
   Bulduğun ayrı sorunu düzeltme, raporla.
6. **Ölü kodu ve tekrarı sil.** Kullanılmayan import/metot/parametre bırakma;
   yeni kodla tekrar oluşan eski kodu birleştir.
7. **Doğrula ve kısa raporla.** İlgili testi çalıştır, sonucu dürüstçe bildir;
   yorumlar yalnızca "neden" sorusunu yanıtlasın.
