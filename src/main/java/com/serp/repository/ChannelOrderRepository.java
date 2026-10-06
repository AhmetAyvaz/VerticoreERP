package com.serp.repository;

import com.serp.domain.storefront.ChannelOrder;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** bkz. Faz S / S2d. */
public interface ChannelOrderRepository extends JpaRepository<ChannelOrder, Long> {

    Optional<ChannelOrder> findByIdAndCompanyId(Long id, Long companyId);

    Optional<ChannelOrder> findByCompanyIdAndSourceChannelAndExternalRef(Long companyId, String sourceChannel, String externalRef);

    Optional<ChannelOrder> findFirstByCompanyIdAndSalesOrderId(Long companyId, Long salesOrderId);

    List<ChannelOrder> findByCompanyIdAndStatusInOrderByIdDesc(Long companyId, Collection<String> statuses);

    long countByCompanyIdAndStatusIn(Long companyId, Collection<String> statuses);

    Optional<ChannelOrder> findFirstByCompanyIdAndStatusInOrderByStatusChangedAtDesc(Long companyId, Collection<String> statuses);

    @Query("select o from ChannelOrder o where o.companyId = :companyId and (:status is null or o.status = :status) "
            + "and (:storefrontId is null or o.storefrontId = :storefrontId) order by o.id desc")
    List<ChannelOrder> search(@Param("companyId") Long companyId, @Param("status") String status, @Param("storefrontId") Long storefrontId);
}
