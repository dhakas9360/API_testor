package com.pulsewatch.monitor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonitorService {

    private final MonitorRepository repository;
    private final RequestHeaders headers;

    MonitorService(MonitorRepository repository, RequestHeaders headers) {
        this.repository = repository;
        this.headers = headers;
    }

    @Transactional
    public MonitorResponse register(MonitorRequest request) {
        Monitor monitor = new Monitor(
                request.name().strip(),
                request.url(),
                request.method(),
                request.expectedStatus(),
                request.intervalSeconds(),
                request.timeoutMs());
        monitor.setEncryptedHeaders(headers.encrypt(request.headers()));
        return MonitorResponse.from(repository.save(monitor));
    }

    /** Also makes the monitor due, so the effect of the edit shows straight away. */
    @Transactional
    public MonitorResponse edit(Long id, MonitorRequest request) {
        Monitor monitor = find(id);
        monitor.setEncryptedHeaders(headers.encryptChanges(request.headers(), monitor, request.url()));
        monitor.edit(
                request.name().strip(),
                request.url(),
                request.method(),
                request.expectedStatus(),
                request.intervalSeconds(),
                request.timeoutMs());
        repository.scheduleAt(id, now());
        return MonitorResponse.from(monitor);
    }

    /** Pauses or resumes the checks. A resumed monitor is due at once. */
    @Transactional
    public MonitorResponse setEnabled(Long id, boolean enabled) {
        Monitor monitor = find(id);
        if (enabled && !monitor.isEnabled()) {
            repository.scheduleAt(id, now());
        }
        monitor.setEnabled(enabled);
        return MonitorResponse.from(monitor);
    }

    /** The database also deletes the monitor's checks, incidents and notifications. */
    @Transactional
    public void delete(Long id) {
        repository.delete(find(id));
    }

    @Transactional(readOnly = true)
    public MonitorResponse get(Long id) {
        return MonitorResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public boolean exists(Long id) {
        return repository.existsById(id);
    }

    @Transactional(readOnly = true)
    public List<MonitorResponse> list() {
        return repository.findAll(Sort.by("id")).stream()
                .map(MonitorResponse::from)
                .toList();
    }

    private Monitor find(Long id) {
        return repository.findById(id).orElseThrow(() -> new MonitorNotFoundException(id));
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
