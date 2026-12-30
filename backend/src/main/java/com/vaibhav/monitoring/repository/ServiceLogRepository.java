package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.LogLevel;
import com.vaibhav.monitoring.entity.ServiceLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface ServiceLogRepository extends JpaRepository<ServiceLog, Long> {

    @Query(value = """
            select l from ServiceLog l join fetch l.service s
            where (:serviceId is null or s.id = :serviceId)
            and (:level is null or l.level = :level)
            and (:from is null or l.loggedAt >= :from)
            and (:to is null or l.loggedAt <= :to)
            and (:q is null or lower(l.message) like lower(concat('%', :q, '%'))
                 or lower(l.loggerName) like lower(concat('%', :q, '%')))
            """,
            countQuery = """
            select count(l) from ServiceLog l
            where (:serviceId is null or l.service.id = :serviceId)
            and (:level is null or l.level = :level)
            and (:from is null or l.loggedAt >= :from)
            and (:to is null or l.loggedAt <= :to)
            and (:q is null or lower(l.message) like lower(concat('%', :q, '%'))
                 or lower(l.loggerName) like lower(concat('%', :q, '%')))
            """)
    Page<ServiceLog> search(@Param("serviceId") Long serviceId,
                            @Param("level") LogLevel level,
                            @Param("from") Instant from,
                            @Param("to") Instant to,
                            @Param("q") String q,
                            Pageable pageable);

    int deleteByServiceId(Long serviceId);
}
