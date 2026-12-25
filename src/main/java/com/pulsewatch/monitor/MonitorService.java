package com.pulsewatch.monitor;

import com.pulsewatch.login.Accounts;
import com.pulsewatch.login.Accounts.Customer;
import com.pulsewatch.login.Plan;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Every method that serves a web request takes the account that sent it, and only touches that account's monitors. */
@Service
public class MonitorService {

    public record OwnedMonitor(Long ownerId, MonitorResponse monitor) {
    }

    private final MonitorRepository repository;
    private final RequestHeaders headers;
    private final Accounts accounts;

    MonitorService(MonitorRepository repository, RequestHeaders headers, Accounts accounts) {
        this.repository = repository;
        this.headers = headers;
        this.accounts = accounts;
    }

    /**
     * Read committed, because at the default level the count could miss a monitor that was added while this request
     * waited for the lock.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MonitorResponse register(Long ownerId, MonitorRequest request) {
        Plan plan = accounts.lockPlanOf(ownerId);
        long current = repository.countByOwnerId(ownerId);
        if (!plan.allowsAnotherMonitor(current)) {
            throw MonitorLimitException.whenAdding(plan, current);
        }
        Monitor monitor = new Monitor(
                ownerId,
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
    public MonitorResponse edit(Long ownerId, Long id, MonitorRequest request) {
        Monitor monitor = find(ownerId, id);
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

    /** Pauses or resumes the checks. A resumed monitor is due at once. After Pro, more may be saved than may run. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MonitorResponse setEnabled(Long ownerId, Long id, boolean enabled) {
        Plan plan = accounts.lockPlanOf(ownerId);
        Monitor monitor = find(ownerId, id);
        if (enabled && !monitor.isEnabled()) {
            if (!plan.allowsAnotherMonitor(repository.countByOwnerIdAndEnabledTrue(ownerId))) {
                throw MonitorLimitException.whenResuming(plan);
            }
            repository.scheduleAt(id, now());
        }
        monitor.setEnabled(enabled);
        return MonitorResponse.from(monitor);
    }

    /**
     * Pauses the newest monitors when more are running than the plan includes, or resumes those that an earlier plan
     * change paused. Nothing is deleted. The caller must have locked the account.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void fitTo(Plan plan, Long ownerId) {
        List<Monitor> monitors = repository.findByOwnerIdOrderById(ownerId);
        List<Long> running = monitors.stream().filter(Monitor::isEnabled).map(Monitor::getId).toList();
        int limit = plan.monitorLimit() == null ? Integer.MAX_VALUE : plan.monitorLimit();
        if (running.size() > limit) {
            repository.pauseForPlan(running.subList(limit, running.size()));
            return;
        }
        List<Long> resumable = monitors.stream().filter(Monitor::isPausedByPlan).map(Monitor::getId)
                .limit(limit - running.size()).toList();
        if (!resumable.isEmpty()) {
            repository.resumeForPlan(resumable, now());
        }
    }

    /** The database also deletes the monitor's checks, incidents and notifications. */
    @Transactional
    public void delete(Long ownerId, Long id) {
        repository.delete(find(ownerId, id));
    }

    @Transactional(readOnly = true)
    public MonitorResponse get(Long ownerId, Long id) {
        return MonitorResponse.from(find(ownerId, id));
    }

    /** Whoever owns it, so never use this to answer a web request. */
    @Transactional(readOnly = true)
    public OwnedMonitor getForAlert(Long id) {
        Monitor monitor = repository.findById(id).orElseThrow(() -> new MonitorNotFoundException(id));
        return new OwnedMonitor(monitor.getOwnerId(), MonitorResponse.from(monitor));
    }

    @Transactional(readOnly = true)
    public boolean exists(Long id) {
        return repository.existsById(id);
    }

    @Transactional(readOnly = true)
    public List<MonitorResponse> list(Long ownerId) {
        return repository.findByOwnerIdOrderById(ownerId).stream()
                .map(MonitorResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PlanResponse planOf(Long ownerId) {
        Customer customer = accounts.customer(ownerId);
        Plan plan = customer.plan();
        return new PlanResponse(
                plan.label(), repository.countByOwnerId(ownerId), plan.monitorLimit(), customer.proEndsAt());
    }

    /** Someone else's monitor is reported as not found, so nobody can learn which ids exist. */
    private Monitor find(Long ownerId, Long id) {
        return repository.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new MonitorNotFoundException(id));
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
