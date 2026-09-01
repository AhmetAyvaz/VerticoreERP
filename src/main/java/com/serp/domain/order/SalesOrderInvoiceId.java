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
public class SalesOrderInvoiceId implements Serializable {

    private Long orderId;
    private Long invoiceId;

    public SalesOrderInvoiceId(Long orderId, Long invoiceId) {
        this.orderId = orderId;
        this.invoiceId = invoiceId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SalesOrderInvoiceId that)) return false;
        return Objects.equals(orderId, that.orderId) && Objects.equals(invoiceId, that.invoiceId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(orderId, invoiceId);
    }
}
