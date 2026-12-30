package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.CheckResult;
import com.vaibhav.monitoring.entity.HealthStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface CheckResultRepository extends JpaRepository<CheckResult, Long> {

    @Query(value = "select c from CheckResult c join fetch c.service s where s.id = :serviceId",
            countQuery = "select count(c) from CheckResult c where c.service.id = :serviceId")
    Page<CheckResult> findByServiceId(@Param("serviceId") Long serviceId, Pageable pageable);

    List<CheckResult> findTop100ByServiceIdOrderByCheckedAtDesc(Long serviceId);

    List<CheckResult> findByCheckedAtAfter(Instant from);

    List<CheckResult> findByServiceIdAndCheckedAtAfter(Long serviceId, Instant from);

    @Query("select c.status, count(c) from CheckResult c where c.checkedAt >= :from group by c.status")
    List<Object[]> countByStatusSince(@Param("from") Instant from);

    @Query("""
            select c from CheckResult c join fetch c.service
            where c.checkedAt >= :from
            order by c.checkedAt desc
            """)
    List<CheckResult> findRecent(@Param("from") Instant from, Pageable pageable);

    long countByCheckedAtAfter(Instant from);

    long countByStatusAndCheckedAtAfter(HealthStatus status, Instant from);

    int deleteByServiceId(Long serviceId);
}
