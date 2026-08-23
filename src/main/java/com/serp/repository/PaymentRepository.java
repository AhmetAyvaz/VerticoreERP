package com.serp.repository;

import com.serp.domain.finance.Payment;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByCompanyIdAndIdempotencyKey(Long companyId, String idempotencyKey);
}
