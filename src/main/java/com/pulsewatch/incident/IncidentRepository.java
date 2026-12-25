package com.pulsewatch.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface IncidentRepository extends JpaRepository<Incident, Long> {

    Optional<Incident> findByOpenMonitorId(Long monitorId);

    @Query("""
            select i from Incident i
            where i.monitorId in (select m.id from Monitor m where m.ownerId = :ownerId)
              and (:openOnly = false or i.openMonitorId is not null)
            order by i.id desc""")
    List<Incident> findByOwner(Long ownerId, boolean openOnly, Limit limit);
}
