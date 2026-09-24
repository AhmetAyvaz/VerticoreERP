import type { HelpEntry } from '../types'

/** Özel rehberi henüz yazılmamış ekranlar için ortak liste/form kullanım rehberi. */
export const COMMON_HELP: HelpEntry = {
  title: 'Bu sayfa nasıl kullanılır?',
  summary:
    'Bu ekran, sol menüden açtığınız kayıt listesi veya formdur. Aşağıda tüm liste ve form ekranlarında ortak çalışan özellikler anlatılıyor.',
  steps: [
    'Listeler: yukarıdaki arama kutusuna yazarak kayıtları anında süzebilirsiniz.',
    'Süzgeç düğmeleri (Durum, Tip vb.) ve "Diğer Filtreler" ile sonucu daraltın; süzgeci kaldırmak için başlığı boş seçeneğe getirin.',
    'Bir sütun başlığına tıklayınca liste o sütuna göre sıralanır; tekrar tıklayınca ters sıralanır.',
    'Sütun çizgisini sürükleyerek genişliği değiştirebilir, çift tıklayarak içeriğe sığdırabilirsiniz.',
    'Satır sonundaki simgelerle düzenleyebilir veya silebilirsiniz; silme öncesi her zaman onay sorulur.',
    'Formlar: kırmızı yıldızlı (*) alanlar zorunludur. "Kaydet" ile kaydedersiniz, "Vazgeç" ile hiçbir değişiklik yapmadan listeye dönersiniz.',
  ],
  warnings: [
    'Onaylanmış/kesinleşmiş belgeler elle değiştirilemez; düzeltme için iptal veya ters kayıt gerekir.',
    'Bir sayfaya yetkiniz yoksa menüde görünmez; gerekiyorsa sistem yöneticinizden yetki isteyin.',
  ],
}
