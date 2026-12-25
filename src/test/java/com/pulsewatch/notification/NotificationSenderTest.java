package com.pulsewatch.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.pulsewatch.TestDatabase;
import com.pulsewatch.incident.IncidentOpened;
import com.pulsewatch.incident.IncidentResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = {
        "pulsewatch.scheduling.enabled=false",
        "pulsewatch.notifications.recipients=oncall@example.com",
        "pulsewatch.notifications.from=pulsewatch@example.com",
        "pulsewatch.notifications.max-attempts=2"})
@ActiveProfiles("h2")
class NotificationSenderTest {

    @MockitoBean
    private JavaMailSender mailSender;

    @Autowired
    private NotificationSender sender;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void queueOneEmail() {
        TestDatabase.clear(jdbc);
        // The name contains a line break, as an attempt to add a Bcc header would.
        jdbc.update("""
                INSERT INTO monitors (owner_id, name, url, http_method, expected_status, interval_seconds, timeout_ms,
                                      enabled, created_at, updated_at)
                VALUES (?, ?, 'https://example.com', 'GET', 200, 60, 5000, TRUE, '2026-01-01', '2026-01-01')""",
                TestDatabase.operatorId(jdbc), "Orders\r\nBcc: someone@example.com");
        Long monitorId = jdbc.queryForObject("SELECT id FROM monitors", Long.class);
        jdbc.update("""
                INSERT INTO incidents (monitor_id, open_monitor_id, started_at, detected_at, reason)
                VALUES (?, ?, '2026-01-01', '2026-01-01', 'Connection failed')""", monitorId, monitorId);
        Long incidentId = jdbc.queryForObject("SELECT id FROM incidents", Long.class);
        Instant now = Instant.now();
        events.publishEvent(new IncidentOpened(
                new IncidentResponse(incidentId, monitorId, now, now, null, "Connection failed")));
    }

    @Test
    void retriesAfterAFailureOnlyOnceTheDelayHasPassed() {
        doThrow(new MailSendException("mail server down")).when(mailSender).send(any(SimpleMailMessage.class));
        sender.sendDue();
        assertThat(row()).containsEntry("status", "PENDING").containsEntry("attempts", 1)
                .containsEntry("last_error", "mail server down");

        doNothing().when(mailSender).send(any(SimpleMailMessage.class));
        sender.sendDue();
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));

        makeDue();
        sender.sendDue();
        assertThat(row()).containsEntry("status", "SENT").containsEntry("last_error", null);
        assertThat(row().get("sent_at")).isNotNull();
    }

    @Test
    void givesUpAfterTheLastAttempt() {
        doThrow(new MailSendException("mail server down")).when(mailSender).send(any(SimpleMailMessage.class));
        sender.sendDue();
        makeDue();
        sender.sendDue();
        makeDue();
        sender.sendDue();

        assertThat(row()).containsEntry("status", "FAILED").containsEntry("attempts", 2);
        verify(mailSender, times(2)).send(any(SimpleMailMessage.class));
    }

    @Test
    void subjectCannotContainLineBreaks() {
        assertThat(row().get("subject")).isEqualTo("[PulseWatch] DOWN: Orders Bcc: someone@example.com");
    }

    @Test
    void refusesToStartWithRecipientsButNoMailServer() {
        @SuppressWarnings("unchecked")
        ObjectProvider<org.springframework.mail.MailSender> noMailSender = mock(ObjectProvider.class);
        NotificationProperties properties =
                new NotificationProperties(List.of("oncall@example.com"), "pulsewatch@example.com", 5);

        assertThatThrownBy(() -> new NotificationSender(null, properties, noMailSender))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("spring.mail.host");
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("SELECT * FROM notifications");
    }

    private void makeDue() {
        jdbc.update("UPDATE notifications SET next_attempt_at = '2020-01-01 00:00:00'");
    }
}
