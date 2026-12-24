package com.pulsewatch.monitor;

import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonitorService {

    private final MonitorRepository repository;

    MonitorService(MonitorRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public MonitorResponse register(RegisterMonitorRequest request) {
        Monitor monitor = new Monitor(
                request.name().strip(),
                request.url(),
                request.method(),
                request.expectedStatus(),
                request.intervalSeconds(),
                request.timeoutMs());
        return MonitorResponse.from(repository.save(monitor));
    }

    @Transactional(readOnly = true)
    public MonitorResponse get(Long id) {
        return repository.findById(id)
                .map(MonitorResponse::from)
                .orElseThrow(() -> new MonitorNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public List<MonitorResponse> list() {
        return repository.findAll(Sort.by("id")).stream()
                .map(MonitorResponse::from)
                .toList();
    }
}
