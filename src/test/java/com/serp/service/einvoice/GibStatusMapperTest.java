package com.serp.service.einvoice;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** bkz. PROGRESS madde 163 - {@link GibStatusMapper#toDisplayLabel} kullanıcıya "GİB Reddetti" ile
 * karışmayacak, "hâlâ kuyrukta/işleniyor" bilgisini net gösteren Türkçe etiketler üretmeli. */
class GibStatusMapperTest {

    @Test
    void toDisplayLabel_translatesKnownUyumsoftStatuses() {
        assertThat(GibStatusMapper.toDisplayLabel("Queued")).isEqualTo("Kuyrukta");
        assertThat(GibStatusMapper.toDisplayLabel("SentToGib")).isEqualTo("GİB'e İletildi");
        assertThat(GibStatusMapper.toDisplayLabel("Processing")).isEqualTo("İşleniyor");
        assertThat(GibStatusMapper.toDisplayLabel("WaitingForAprovement")).isEqualTo("Onay Bekliyor");
        assertThat(GibStatusMapper.toDisplayLabel("Draft")).isEqualTo("Taslak");
    }

    @Test
    void toDisplayLabel_unknownTextReturnedAsIs_neverNullForNonBlankInput() {
        assertThat(GibStatusMapper.toDisplayLabel("SomeFutureUyumsoftStatus")).isEqualTo("SomeFutureUyumsoftStatus");
    }

    @Test
    void toDisplayLabel_blankOrNullReturnsNull() {
        assertThat(GibStatusMapper.toDisplayLabel(null)).isNull();
        assertThat(GibStatusMapper.toDisplayLabel("  ")).isNull();
    }

    @Test
    void fromEnvelopeCode_stillClassifiesKnownRanges() {
        assertThat(GibStatusMapper.fromEnvelopeCode(GibStatusMapper.SUCCESS_CODE)).isEqualTo("ACCEPTED");
        assertThat(GibStatusMapper.fromEnvelopeCode(1200)).isEqualTo("PENDING");
        assertThat(GibStatusMapper.fromEnvelopeCode(1195)).isEqualTo("REJECTED");
        assertThat(GibStatusMapper.fromEnvelopeCode(null)).isEqualTo("PENDING");
    }
}
