package com.vaibhav.monitoring.repository;

import com.vaibhav.monitoring.entity.ErrorEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ErrorEventRepository extends JpaRepository<ErrorEvent, Long> {

    Optional<ErrorEvent> findByServiceIdAndFingerprint(Long serviceId, String fingerprint);

    @Query(value = """
            select e from ErrorEvent e join fetch e.service s
            where (:serviceId is null or s.id = :serviceId)
            and (:minOccurrences is null or e.occurrenceCount >= :minOccurrences)
            and (:from is null or e.lastSeen >= :from)
            and (:q is null or lower(e.message) like lower(concat('%', :q, '%'))
                 or lower(e.exceptionType) like lower(concat('%', :q, '%')))
            """,
            countQuery = """
            select count(e) from ErrorEvent e
            where (:serviceId is null or e.service.id = :serviceId)
            and (:minOccurrences is null or e.occurrenceCount >= :minOccurrences)
            and (:from is null or e.lastSeen >= :from)
            and (:q is null or lower(e.message) like lower(concat('%', :q, '%'))
                 or lower(e.exceptionType) like lower(concat('%', :q, '%')))
            """)
    Page<ErrorEvent> search(@Param("serviceId") Long serviceId,
                            @Param("minOccurrences") Integer minOccurrences,
                            @Param("from") Instant from,
                            @Param("q") String q,
                            Pageable pageable);

    List<ErrorEvent> findByLastSeenAfter(Instant from);

    long countByLastSeenAfter(Instant from);

    @Query("select coalesce(sum(e.occurrenceCount), 0) from ErrorEvent e where e.lastSeen >= :from")
    long sumOccurrencesSince(@Param("from") Instant from);

    int deleteByServiceId(Long serviceId);
}
