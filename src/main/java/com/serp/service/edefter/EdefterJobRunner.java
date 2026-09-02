package com.serp.service.edefter;

import com.serp.domain.edefter.EdefterEnums.EdefterJobOperation;
import com.serp.domain.edefter.EdefterJob;

/**
 * bkz. PROGRESS madde 127 FAZ 2 - spec §47. Bir e-Defter ağır işleminin fiili yürütücüsü.
 * FAZ 4+ (precheck / numbering / generation / signing / submission / archive / integrity)
 * bu arayüzü {@code @Component} olarak uygular; {@code EdefterJobService} operasyon türüne
 * göre doğru runner'ı bulur.
 *
 * <p>{@link #run} kendi transaction'ında çağrılır (executor thread'i). İstisna fırlatırsa job
 * {@code FAILED} olur ve hata kodu/mesajı kaydedilir - iş akışı ROLLBACK olmaz (job kaydının
 * kendisi ayrı bir işlemde güncellenir).
 */
public interface EdefterJobRunner {

    EdefterJobOperation operation();

    /**
     * @param job    yürütülecek job (status zaten RUNNING'e alınmış)
     * @param params enqueue sırasında verilen serbest parametreler (JSON'dan çözülmüş)
     * @return kısa bir sonuç özeti (job.progress_json / audit için); null olabilir
     */
    String run(EdefterJob job, java.util.Map<String, Object> params) throws Exception;
}
