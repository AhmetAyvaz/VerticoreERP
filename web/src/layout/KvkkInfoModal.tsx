import { Shield } from 'lucide-react'
import { useState } from 'react'
import { Modal } from '../components/Modal'

/**
 * KVKK aydınlatma metni: her çalışana (yalnızca yöneticilere değil) her an ulaşılabilir olmalı (bkz. denetim
 * bulgusu - hukuki risk: ekran ziyareti/denetim izi izlemesi kuruluyor ama bu metin önceden yalnızca yönetici
 * ekranındaki tek satırlık bir nottan ibaretti; veri sahibine [çalışana] fiilen ULAŞMIYORDU). Sidebar altında
 * her sayfadan açılabilen sabit bağlantı olarak sunulur.
 */
export function KvkkInfoModal({ showLabel }: { showLabel: boolean }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <button type="button" className="sidebar-collapse-btn" onClick={() => setOpen(true)} style={{ marginTop: 0 }} title={!showLabel ? 'KVKK Aydınlatma' : undefined}>
        <Shield size={14} strokeWidth={2.25} />
        {showLabel && <span>KVKK Aydınlatma</span>}
      </button>
      {open && (
        <Modal title="KVKK Aydınlatma Metni" onClose={() => setOpen(false)}>
          <div style={{ fontSize: '0.85rem', display: 'grid', gap: '0.75rem', maxHeight: '60vh', overflowY: 'auto' }}>
            <p>
              <strong>Veri Sorumlusu:</strong> Bu sistemi kullanan işvereniniz (şirketiniz). VertiCore, işvereninizin talimatlarıyla
              hareket eden <strong>veri işleyendir</strong> (6698 sayılı KVKK m.3).
            </p>
            <p>
              <strong>İşlenen Veriler ve Amaç:</strong> Kullanıcı adınız, giriş zamanlarınız, hangi ekranları ne kadar süreyle
              görüntülediğiniz ve sistemde yaptığınız ekleme/değiştirme/silme işlemleri; hizmet güvenliği, yetkisiz erişimin
              tespiti, hata/uyuşmazlık analizi ve yasal saklama yükümlülüklerinin yerine getirilmesi amacıyla işlenir.
            </p>
            <p>
              <strong>Hukuki Sebep:</strong> KVKK m.5/2-ç (bir hakkın tesisi/korunması için veri işlemenin zorunlu olması) ve
              m.5/2-f (veri sorumlusunun meşru menfaati), ölçülülük ilkesiyle sınırlı olarak.
            </p>
            <p>
              <strong>Kimlerle Paylaşılır:</strong> İşvereninizin yetkilendirdiği yöneticiler ve - yalnızca gerekçeli, süreli ve
              denetim izine kaydedilen destek/yapılandırma erişimlerinde - VertiCore platform ekibi. Kişi adınız varsayılan
              olarak maskelidir; açılması yazılı gerekçe ve denetim kaydı gerektirir.
            </p>
            <p>
              <strong>Saklama Süresi:</strong> Ekran ziyareti kayıtları en fazla 365 gün, denetim izi kayıtları ilgili mevzuatta
              belirtilen sürelerle (genellikle en az 1 yıl) saklanır; süresi dolan kayıtlar düzenli olarak silinir.
            </p>
            <p>
              <strong>Haklarınız (KVKK m.11):</strong> Verilerinizin işlenip işlenmediğini öğrenme, işlenmişse bilgi talep etme,
              işlenme amacına uygun kullanılıp kullanılmadığını öğrenme, aktarıldığı üçüncü kişileri bilme, düzeltilmesini/
              silinmesini isteme ve bu haklarınızın kullanılmasına ilişkin işveren nezdinde başvuru hakkınız bulunmaktadır.
              Başvurularınızı işvereninizin İnsan Kaynakları biriminize iletebilirsiniz.
            </p>
          </div>
        </Modal>
      )}
    </>
  )
}
