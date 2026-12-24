package com.pulsewatch.engine;

import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CheckHistory {

    private final CheckResultRepository repository;
    private final ApplicationEventPublisher events;

    CheckHistory(CheckResultRepository repository, ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Transactional
    void record(Long monitorId, CheckOutcome outcome) {
        CheckResult saved = repository.save(new CheckResult(monitorId, outcome));
        events.publishEvent(new CheckCompleted(monitorId, CheckResultResponse.from(saved)));
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<CheckResultResponse> latest(Long monitorId, int count) {
        return repository.findByMonitorIdOrderByIdDesc(monitorId, Limit.of(count)).stream()
                .map(CheckResultResponse::from)
                .toList();
    }
}
