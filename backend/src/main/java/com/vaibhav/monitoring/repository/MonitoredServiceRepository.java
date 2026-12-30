package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.HealthStatus;
import com.vaibhav.monitoring.entity.MonitoredService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MonitoredServiceRepository extends JpaRepository<MonitoredService, Long> {

    Optional<MonitoredService> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);

    List<MonitoredService> findByEnabledTrue();

    @Query("""
            select s from MonitoredService s
            where (:q is null or lower(s.name) like lower(concat('%', :q, '%'))
                   or lower(s.baseUrl) like lower(concat('%', :q, '%')))
            and (:enabled is null or s.enabled = :enabled)
            """)
    Page<MonitoredService> search(@Param("q") String q, @Param("enabled") Boolean enabled, Pageable pageable);

    long countByEnabledTrue();

    long countByLastStatus(HealthStatus status);
}
