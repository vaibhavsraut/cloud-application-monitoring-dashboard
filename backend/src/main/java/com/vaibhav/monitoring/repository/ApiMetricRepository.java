package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.ApiMetric;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface ApiMetricRepository extends JpaRepository<ApiMetric, Long> {

    @Query("""
            select m from ApiMetric m join fetch m.service s
            where m.recordedAt >= :from
            and (:serviceId is null or s.id = :serviceId)
            order by m.recordedAt asc
            """)
    List<ApiMetric> findInWindow(@Param("from") Instant from, @Param("serviceId") Long serviceId);

    @Query("""
            select m from ApiMetric m join fetch m.service s
            where m.recordedAt >= :from and m.recordedAt <= :to
            and (:serviceId is null or s.id = :serviceId)
            """)
    List<ApiMetric> findBetween(@Param("from") Instant from, @Param("to") Instant to, @Param("serviceId") Long serviceId);

    long countByRecordedAtAfter(Instant from);

    List<ApiMetric> findTop200ByOrderByRecordedAtDesc();

    int deleteByServiceId(Long serviceId);
}
