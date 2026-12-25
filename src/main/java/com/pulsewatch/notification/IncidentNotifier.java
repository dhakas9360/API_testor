package com.pulsewatch.notification;

import com.pulsewatch.common.Text;
import com.pulsewatch.incident.IncidentOpened;
import com.pulsewatch.incident.IncidentResolved;
import com.pulsewatch.incident.IncidentResponse;
import com.pulsewatch.login.Accounts;
import com.pulsewatch.monitor.MonitorResponse;
import com.pulsewatch.monitor.MonitorService;
import com.pulsewatch.monitor.MonitorService.OwnedMonitor;
import java.time.Duration;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Queues emails in the transaction that opens or resolves an incident, so neither is saved without the other. */
@Component
class IncidentNotifier {

    private final NotificationRepository repository;
    private final MonitorService monitors;
    private final Accounts accounts;
    private final NotificationProperties properties;

    IncidentNotifier(NotificationRepository repository, MonitorService monitors, Accounts accounts,
                     NotificationProperties properties) {
        this.repository = repository;
        this.monitors = monitors;
        this.accounts = accounts;
        this.properties = properties;
    }

    @EventListener
    @Transactional
    void onOpened(IncidentOpened event) {
        IncidentResponse incident = event.incident();
        OwnedMonitor owned = monitors.getForAlert(incident.monitorId());
        MonitorResponse monitor = owned.monitor();
        queue(incident, owned.ownerId(), "[PulseWatch] DOWN: " + monitor.name(), """
                %s is failing.

                URL: %s %s
                Reason: %s
                Failing since: %s
                """.formatted(monitor.name(), monitor.method(), monitor.url(),
                incident.reason(), incident.startedAt()));
    }

    @EventListener
    @Transactional
    void onResolved(IncidentResolved event) {
        IncidentResponse incident = event.incident();
        OwnedMonitor owned = monitors.getForAlert(incident.monitorId());
        MonitorResponse monitor = owned.monitor();
        queue(incident, owned.ownerId(), "[PulseWatch] RECOVERED: " + monitor.name(), """
                %s is working again.

                URL: %s %s
                Failing since: %s
                Recovered at: %s
                Downtime: %s
                """.formatted(monitor.name(), monitor.method(), monitor.url(),
                incident.startedAt(), incident.resolvedAt(),
                format(Duration.between(incident.startedAt(), incident.resolvedAt()))));
    }

    private void queue(IncidentResponse incident, Long ownerId, String subject, String body) {
        if (ownerId != accounts.operatorId()) {
            return; // the recipients are the operator's; customers get no email until their addresses are verified
        }
        // A line break in a monitor's name must not be able to add email headers.
        String safeSubject = Text.truncate(subject.replaceAll("\\p{Cntrl}+", " "), 200);
        for (String recipient : properties.recipients()) {
            repository.save(new Notification(incident.id(), recipient, safeSubject, Text.truncate(body, 4000)));
        }
    }

    private static String format(Duration duration) {
        return "%dh %dm %ds".formatted(duration.toHours(), duration.toMinutesPart(), duration.toSecondsPart());
    }
}
