package com.pulsewatch.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import com.pulsewatch.TestDatabase;
import com.sun.net.httpserver.HttpServer;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/** The whole path: HTTP check, stored result, incident and delivered email. */
@SpringBootTest(properties = {
        "pulsewatch.scheduling.enabled=false",
        "pulsewatch.notifications.recipients=oncall@example.com,lead@example.com",
        // The test mail server has a self-signed certificate, which the application rightly rejects.
        "spring.mail.properties[mail.smtp.starttls.enable]=false",
        "pulsewatch.notifications.from=pulsewatch@example.com"})
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class MonitoringFlowTest {

    private static final GreenMail mailServer = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));
    private static HttpServer target;
    private static volatile int targetStatus;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private NotificationSender sender;

    @Autowired
    private ApplicationContext context;

    @DynamicPropertySource
    static void mailProperties(DynamicPropertyRegistry registry) {
        mailServer.start();
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> mailServer.getSmtp().getPort());
    }

    @BeforeAll
    static void startTarget() throws IOException {
        target = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        target.createContext("/", exchange -> {
            exchange.sendResponseHeaders(targetStatus, -1);
            exchange.close();
        });
        target.start();
    }

    @AfterAll
    static void stopServers() {
        target.stop(0);
        mailServer.stop();
    }

    @BeforeEach
    void reset() throws Exception {
        TestDatabase.clear(jdbc);
        mailServer.purgeEmailFromAllMailboxes();
        mvc.perform(post("/api/v1/monitors").contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "Orders API", "url": "http://127.0.0.1:%d/health"}
                """.formatted(target.getAddress().getPort()))).andExpect(status().isCreated());
    }

    @Test
    void opensOneIncidentAfterThreeFailuresAndResolvesItOnRecovery() throws Exception {
        checkWithStatus(200);
        checkWithStatus(500);
        checkWithStatus(500);
        mvc.perform(get("/api/v1/incidents")).andExpect(jsonPath("$", hasSize(0)));

        checkWithStatus(503);
        checkWithStatus(503);
        mvc.perform(get("/api/v1/incidents?openOnly=true"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].reason").value("Expected status 200 but got 503"))
                .andExpect(jsonPath("$[0].resolvedAt").isEmpty());
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM incidents i WHERE i.started_at =
                    (SELECT MIN(c.checked_at) FROM check_results c WHERE c.successful = FALSE)""", Integer.class))
                .as("incident starts at the first failure").isEqualTo(1);

        checkWithStatus(200);
        mvc.perform(get("/api/v1/incidents?openOnly=true")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/incidents"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].resolvedAt").isNotEmpty());

        sender.sendDue();
        sender.sendDue();
        assertThat(subjects()).containsExactlyInAnyOrder(
                "[PulseWatch] DOWN: Orders API", "[PulseWatch] DOWN: Orders API",
                "[PulseWatch] RECOVERED: Orders API", "[PulseWatch] RECOVERED: Orders API");
        assertThat(Arrays.stream(mailServer.getReceivedMessages()).map(MonitoringFlowTest::recipient))
                .containsOnly("oncall@example.com", "lead@example.com");
        assertThat(mailServer.getReceivedMessages()[0].getContent().toString())
                .contains("Reason: Expected status 200 but got 503");
    }

    @Test
    void successBetweenFailuresPreventsAnIncident() throws Exception {
        for (int status : new int[] {500, 500, 200, 500, 500}) {
            checkWithStatus(status);
        }
        mvc.perform(get("/api/v1/incidents")).andExpect(jsonPath("$", hasSize(0)));
        assertThat(count("notifications")).isZero();
    }

    @Test
    void secondOutageOpensANewIncident() throws Exception {
        for (int status : new int[] {500, 500, 500, 200, 500, 500, 500}) {
            checkWithStatus(status);
        }
        mvc.perform(get("/api/v1/incidents")).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/v1/incidents?openOnly=true")).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void aCustomersOutageIsNotEmailedToTheOperator() throws Exception {
        jdbc.update("INSERT INTO accounts (email, password_hash, created_at) VALUES ('asha@example.com', 'x', '2026-01-01')");
        jdbc.update("UPDATE monitors SET owner_id = (SELECT id FROM accounts WHERE email = 'asha@example.com')");

        for (int status : new int[] {500, 500, 500, 200}) {
            checkWithStatus(status);
        }

        assertThat(count("incidents")).isEqualTo(1);
        assertThat(count("notifications")).isZero();
    }

    @Test
    void checkHistoryIsNewestFirstAndLimited() throws Exception {
        checkWithStatus(200);
        checkWithStatus(500);
        Long id = jdbc.queryForObject("SELECT id FROM monitors", Long.class);

        mvc.perform(get("/api/v1/monitors/{id}/checks", id))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].successful").value(false))
                .andExpect(jsonPath("$[0].statusCode").value(500))
                .andExpect(jsonPath("$[1].successful").value(true));
        mvc.perform(get("/api/v1/monitors/{id}/checks?limit=1", id)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/v1/monitors/{id}/checks?limit=0", id)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/monitors/999999/checks")).andExpect(status().isNotFound());
    }

    /** Makes the monitor due and waits for its check to be stored. */
    private void checkWithStatus(int status) {
        targetStatus = status;
        int before = count("check_results");
        jdbc.update("UPDATE monitors SET next_check_at = '2020-01-01 00:00:00'");
        ReflectionTestUtils.invokeMethod(context.getBean("monitoringEngine"), "runDueChecks");
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(20))
                .until(() -> count("check_results") == before + 1);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private static List<String> subjects() throws Exception {
        return Arrays.stream(mailServer.getReceivedMessages()).map(message -> {
            try {
                return message.getSubject();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
    }

    private static String recipient(MimeMessage message) {
        try {
            return message.getAllRecipients()[0].toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
