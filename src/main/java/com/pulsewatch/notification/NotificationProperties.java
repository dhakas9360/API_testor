package com.pulsewatch.notification;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * @param recipients  addresses that get every alert; empty turns email off
 * @param from        sender address, required when there are recipients
 * @param maxAttempts how often to try an email before giving up
 */
@Validated
@ConfigurationProperties("pulsewatch.notifications")
record NotificationProperties(
        @DefaultValue List<@NotBlank @Email String> recipients,
        @DefaultValue("") @Email String from,
        @DefaultValue("5") @Min(1) int maxAttempts) {
}
