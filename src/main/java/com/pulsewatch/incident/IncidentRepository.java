package com.pulsewatch.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

interface IncidentRepository extends JpaRepository<Incident, Long> {

    Optional<Incident> findByOpenMonitorId(Long monitorId);

    List<Incident> findByOpenMonitorIdIsNotNullOrderByIdDesc(Limit limit);

    List<Incident> findAllByOrderByIdDesc(Limit limit);
}
