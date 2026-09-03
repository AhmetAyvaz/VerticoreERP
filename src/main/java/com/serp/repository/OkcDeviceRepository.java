package com.serp.repository;

import com.serp.domain.pos.OkcDevice;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OkcDeviceRepository extends JpaRepository<OkcDevice, Long> {
    List<OkcDevice> findByCompanyIdOrderByDeviceSerialAsc(Long companyId);
    boolean existsByCompanyIdAndDeviceSerial(Long companyId, String deviceSerial);
}
