package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.AlertRule;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlertRuleRepository extends JpaRepository<AlertRule, Long> {

    @EntityGraph(attributePaths = "service")
    List<AlertRule> findAllByOrderByIdAsc();

    @EntityGraph(attributePaths = "service")
    List<AlertRule> findByEnabledTrue();

    boolean existsByNameIgnoreCase(String name);

    @EntityGraph(attributePaths = "service")
    Optional<AlertRule> findWithServiceById(Long id);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("delete from AlertRule r where r.service.id = :serviceId")
    int deleteByServiceId(@org.springframework.data.repository.query.Param("serviceId") Long serviceId);
}
