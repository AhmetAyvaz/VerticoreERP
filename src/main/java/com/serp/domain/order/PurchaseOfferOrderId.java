package com.serp.domain.order;

import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
public class PurchaseOfferOrderId implements Serializable {

    private Long offerId;
    private Long orderId;

    public PurchaseOfferOrderId(Long offerId, Long orderId) {
        this.offerId = offerId;
        this.orderId = orderId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PurchaseOfferOrderId that)) return false;
        return Objects.equals(offerId, that.offerId) && Objects.equals(orderId, that.orderId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(offerId, orderId);
    }
}
