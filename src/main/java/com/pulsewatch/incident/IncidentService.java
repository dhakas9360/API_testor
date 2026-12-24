package com.pulsewatch.incident;

import com.pulsewatch.engine.CheckCompleted;
import com.pulsewatch.engine.CheckHistory;
import com.pulsewatch.engine.CheckResultResponse;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IncidentService {

    private static final Logger log = LoggerFactory.getLogger(IncidentService.class);

    private final IncidentRepository repository;
    private final CheckHistory history;
    private final ApplicationEventPublisher events;
    private final int failureThreshold;

    IncidentService(IncidentRepository repository, CheckHistory history, ApplicationEventPublisher events,
                    IncidentProperties properties) {
        this.repository = repository;
        this.history = history;
        this.events = events;
        this.failureThreshold = properties.failureThreshold();
    }

    /** Runs in the transaction that stores the check, so a check and its incident are saved together. */
    @EventListener
    @Transactional
    public void onCheckCompleted(CheckCompleted event) {
        Optional<Incident> open = repository.findByOpenMonitorId(event.monitorId());
        if (event.result().successful()) {
            open.ifPresent(incident -> resolve(incident, event.result()));
        } else if (open.isEmpty()) {
            openIfThresholdReached(event);
        }
    }

    private void openIfThresholdReached(CheckCompleted event) {
        List<CheckResultResponse> latest = history.latest(event.monitorId(), failureThreshold);
        if (latest.size() < failureThreshold || latest.stream().anyMatch(CheckResultResponse::successful)) {
            return;
        }
        CheckResultResponse firstFailure = latest.get(latest.size() - 1);
        Incident incident = repository.save(new Incident(event.monitorId(), firstFailure.checkedAt(),
                event.result().checkedAt(), event.result().error()));
        log.warn("Incident {} opened for monitor {}: {}",
                incident.getId(), incident.getMonitorId(), incident.getReason());
        events.publishEvent(new IncidentOpened(IncidentResponse.from(incident)));
    }

    private void resolve(Incident incident, CheckResultResponse success) {
        incident.resolve(success.checkedAt());
        log.info("Incident {} resolved for monitor {}", incident.getId(), incident.getMonitorId());
        events.publishEvent(new IncidentResolved(IncidentResponse.from(incident)));
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<IncidentResponse> list(boolean openOnly, int count) {
        List<Incident> incidents = openOnly
                ? repository.findByOpenMonitorIdIsNotNullOrderByIdDesc(Limit.of(count))
                : repository.findAllByOrderByIdDesc(Limit.of(count));
        return incidents.stream().map(IncidentResponse::from).toList();
    }
}
