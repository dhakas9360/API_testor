package com.pulsewatch.notification;

import com.pulsewatch.common.Text;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Limit;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends queued emails and retries failures after 1, 2, 4, 8... minutes. */
@Component
class NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(NotificationSender.class);
    private static final int BATCH_SIZE = 20;

    private final NotificationRepository repository;
    private final NotificationProperties properties;
    private final MailSender mailSender;

    NotificationSender(NotificationRepository repository, NotificationProperties properties,
                       ObjectProvider<MailSender> mailSender) {
        this.repository = repository;
        this.properties = properties;
        this.mailSender = mailSender.getIfAvailable();
        if (properties.recipients().isEmpty()) {
            log.info("Email alerts are off: pulsewatch.notifications.recipients is empty");
        } else if (this.mailSender == null || properties.from().isBlank()) {
            throw new IllegalStateException("Email alerts have recipients, so spring.mail.host and "
                    + "pulsewatch.notifications.from must be set too");
        }
    }

    @Scheduled(fixedDelay = 5000)
    void sendDue() {
        if (mailSender == null) {
            return;
        }
        for (Notification notification : repository.findByStatusAndNextAttemptAtLessThanEqualOrderById(
                NotificationStatus.PENDING, now(), Limit.of(BATCH_SIZE))) {
            Duration delay = Duration.ofMinutes(1L << Math.min(notification.getAttempts(), 10));
            if (repository.claim(notification.getId(), notification.getAttempts(), now().plus(delay)) == 1) {
                send(notification, notification.getAttempts() + 1);
            }
        }
    }

    private void send(Notification notification, int attempt) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.from());
        message.setTo(notification.getRecipient());
        message.setSubject(notification.getSubject());
        message.setText(notification.getBody());
        try {
            mailSender.send(message);
        } catch (MailException e) {
            boolean giveUp = attempt >= properties.maxAttempts();
            log.warn("Email {} failed on attempt {} of {}{}: {}", notification.getId(), attempt,
                    properties.maxAttempts(), giveUp ? ", giving up" : "", e.getMessage());
            repository.recordFailure(notification.getId(),
                    giveUp ? NotificationStatus.FAILED : NotificationStatus.PENDING,
                    Text.truncate(String.valueOf(e.getMessage()), 500));
            return;
        }
        repository.markSent(notification.getId(), now());
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
