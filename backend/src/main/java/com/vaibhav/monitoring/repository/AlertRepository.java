package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.Alert;
import com.vaibhav.monitoring.entity.AlertStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AlertRepository extends JpaRepository<Alert, Long> {

    @EntityGraph(attributePaths = {"rule", "service"})
    @Query(value = """
            select a from Alert a
            where (:status is null or a.status = :status)
            and (:serviceId is null or (a.service is not null and a.service.id = :serviceId))
            """,
            countQuery = """
            select count(a) from Alert a
            where (:status is null or a.status = :status)
            and (:serviceId is null or (a.service is not null and a.service.id = :serviceId))
            """)
    Page<Alert> search(@Param("status") AlertStatus status, @Param("serviceId") Long serviceId, Pageable pageable);

    @EntityGraph(attributePaths = {"rule", "service"})
    @Query("select a from Alert a where a.id = :id")
    Optional<Alert> findDetailedById(@Param("id") Long id);

    boolean existsByRuleIdAndServiceIdAndStatusAndTriggeredAtAfter(
            Long ruleId, Long serviceId, AlertStatus status, Instant after);

    boolean existsByRuleIdAndServiceIdIsNullAndStatusAndTriggeredAtAfter(
            Long ruleId, AlertStatus status, Instant after);

    long countByStatus(AlertStatus status);

    @EntityGraph(attributePaths = {"rule", "service"})
    List<Alert> findTop10ByOrderByTriggeredAtDesc();

    boolean existsByServiceId(Long serviceId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("delete from Alert a where a.rule.id = :ruleId")
    int deleteByRuleId(@Param("ruleId") Long ruleId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("delete from Alert a where a.service.id = :serviceId")
    int deleteByServiceId(@Param("serviceId") Long serviceId);
}
